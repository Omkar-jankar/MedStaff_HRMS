// Automated tests for MedStaff HRMS Phase 32 Cloudflare Workers + D1 Auth Backend.
//
// TEST SCOPE DISCLOSURE:
// - Uses REAL Node.js SQLite (`node:sqlite` DatabaseSync) initialized with the exact
//   production schema from `migrations/0001_auth_runtime_state.sql`.
// - Uses REAL Web Crypto API RS256 signing & verification (`createFirebaseCustomToken`,
//   `verifyFirebaseIdToken`, SHA-256, timingSafeEqualHex).
// - Uses IN-MEMORY MOCKS for Firebase Identity Toolkit REST & Named Firestore REST
//   (these tests DO NOT contact live Firebase or live Cloudflare D1).

import test from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import { DatabaseSync } from 'node:sqlite';

import {
  HR_PERMISSION_KEYS,
  base64UrlDecodeToBytes,
  base64UrlDecodeToString,
  sha256Hex,
} from '../src/constants.mjs';
import {
  createFirebaseCustomToken,
  signRs256Jwt,
  verifyFirebaseIdToken,
} from '../src/crypto.mjs';
import { D1AuthStore } from '../src/d1-store.mjs';
import { AccountService, bootstrapSuperAdminOnce } from '../src/account-service.mjs';
import { createWorkerHandler } from '../src/index.mjs';

const __dirname = path.dirname(fileURLToPath(import.meta.url));
const MIGRATION_SQL = fs.readFileSync(
  path.join(__dirname, '../migrations/0001_auth_runtime_state.sql'),
  'utf8',
);

const PROJECT_ID = 'gen-lang-client-0733329842';
const BASE_URL = 'https://auth.test.medstaff.local';

// Thin Cloudflare D1-compatible wrapper over real node:sqlite DatabaseSync
function createRealSqliteD1() {
  const db = new DatabaseSync(':memory:');
  db.exec(MIGRATION_SQL);

  return {
    rawDb: db,
    prepare(sql) {
      const stmt = db.prepare(sql);
      return {
        bind(...params) {
          const normalized = params.map((p) => (p === undefined ? null : p));
          return {
            async first() {
              const row = stmt.get(...normalized);
              return row ? { ...row } : null;
            },
            async all() {
              const rows = stmt.all(...normalized);
              return { results: rows.map((r) => ({ ...r })) };
            },
            async run() {
              const info = stmt.run(...normalized);
              return { success: true, meta: { changes: info.changes } };
            },
          };
        },
      };
    },
  };
}

// In-memory Mock Firestore supporting getDoc/setDoc/createDocIfAbsent/patchDoc/commitWrites
function createMockFirestore() {
  const docs = new Map();
  const clone = (v) => {
    if (v instanceof Date) return v.getTime();
    if (Array.isArray(v)) return v.map(clone);
    if (v && typeof v === 'object') {
      const out = {};
      for (const [k, val] of Object.entries(v)) out[k] = clone(val);
      return out;
    }
    return v;
  };
  const clean = (p) => String(p).replace(/^\/+/, '');

  return {
    docs,
    seed(docPath, data) {
      docs.set(clean(docPath), clone(data));
    },
    async getDoc(docPath) {
      const v = docs.get(clean(docPath));
      return v ? clone(v) : null;
    },
    async setDoc(docPath, data) {
      docs.set(clean(docPath), clone(data));
      return clone(data);
    },
    async createDocIfAbsent(docPath, data) {
      const k = clean(docPath);
      if (docs.has(k)) {
        const err = new Error('DOCUMENT_ALREADY_EXISTS');
        err.code = 'ALREADY_EXISTS';
        throw err;
      }
      docs.set(k, clone(data));
      return clone(data);
    },
    async patchDoc(docPath, data) {
      const k = clean(docPath);
      const prev = docs.get(k) || {};
      const next = { ...prev, ...clone(data) };
      docs.set(k, next);
      return clone(next);
    },
    async commitWrites(writes) {
      // Pre-validate all preconditions atomically before mutating
      for (const w of writes) {
        const k = clean(w.path);
        if (w.exists === false && docs.has(k)) {
          const err = new Error('PRECONDITION_FAILED');
          err.code = 'ALREADY_EXISTS';
          throw err;
        }
        if (w.exists === true && !docs.has(k)) {
          const err = new Error('PRECONDITION_FAILED');
          err.code = 'NOT_FOUND';
          throw err;
        }
      }
      for (const w of writes) {
        const k = clean(w.path);
        if (w.type === 'delete') {
          docs.delete(k);
        } else if (w.updateMask && w.updateMask.length > 0) {
          const prev = docs.get(k) || {};
          const merged = { ...prev };
          for (const field of w.updateMask) {
            merged[field] = clone(w.data[field]);
          }
          docs.set(k, merged);
        } else {
          docs.set(k, clone(w.data));
        }
      }
      return { writeResults: writes.map(() => ({})) };
    },
  };
}

// In-memory Mock Firebase Identity Toolkit REST client
function createMockIdentity() {
  const usersByUid = new Map();
  const uidByEmail = new Map();
  const calls = { createUser: 0, updateUser: 0, deleteUser: [] };
  let seq = 0;

  return {
    usersByUid,
    calls,
    seedUser({
      uid,
      email,
      password,
      displayName = 'User',
      disabled = false,
      emailVerified = true,
      providerUserInfo = [{ providerId: 'password' }],
    }) {
      const emailNorm = email.toLowerCase();
      usersByUid.set(uid, {
        uid,
        email: emailNorm,
        password,
        displayName,
        disabled,
        emailVerified,
        providerUserInfo,
        revokedCount: 0,
      });
      uidByEmail.set(emailNorm, uid);
    },
    async lookupUserByEmail(email) {
      const uid = uidByEmail.get(String(email).toLowerCase());
      const user = uid ? usersByUid.get(uid) : null;
      if (!user) return null;
      return {
        localId: user.uid,
        email: user.email,
        displayName: user.displayName,
        disabled: user.disabled,
        emailVerified: user.emailVerified,
        providerUserInfo: user.providerUserInfo,
      };
    },
    async signInWithPassword(email, password) {
      const uid = uidByEmail.get(String(email).toLowerCase());
      const user = uid ? usersByUid.get(uid) : null;
      if (!user || user.disabled || user.password !== password) {
        const err = new Error('INVALID_LOGIN_CREDENTIALS');
        err.firebaseCode = 'INVALID_LOGIN_CREDENTIALS';
        throw err;
      }
      return { uid: user.uid, email: user.email, idToken: `mock-id-${user.uid}` };
    },
    async createUser({ email, password, displayName, disabled = false }) {
      calls.createUser += 1;
      const emailNorm = String(email).toLowerCase();
      if (uidByEmail.has(emailNorm)) {
        const err = new Error('EMAIL_EXISTS');
        err.firebaseCode = 'EMAIL_EXISTS';
        throw err;
      }
      seq += 1;
      const uid = `mock_uid_${seq}`;
      usersByUid.set(uid, {
        uid,
        email: emailNorm,
        password,
        displayName,
        disabled,
        emailVerified: false,
        providerUserInfo: [{ providerId: 'password' }],
        revokedCount: 0,
      });
      uidByEmail.set(emailNorm, uid);
      return { uid, email: emailNorm };
    },
    async updateUser(uid, updates) {
      calls.updateUser += 1;
      const user = usersByUid.get(uid);
      if (!user) throw new Error('USER_NOT_FOUND');
      if (updates.email !== undefined) {
        uidByEmail.delete(user.email);
        user.email = updates.email.toLowerCase();
        uidByEmail.set(user.email, uid);
      }
      if (updates.password !== undefined) user.password = updates.password;
      if (updates.displayName !== undefined) user.displayName = updates.displayName;
      if (updates.disabled !== undefined) user.disabled = Boolean(updates.disabled);
      return user;
    },
    async deleteUser(uid) {
      calls.deleteUser.push(uid);
      const user = usersByUid.get(uid);
      if (user) {
        uidByEmail.delete(user.email);
        usersByUid.delete(uid);
      }
    },
    async revokeRefreshTokens(uid) {
      const user = usersByUid.get(uid);
      if (user) user.revokedCount += 1;
    },
  };
}

// Build a full test harness using real SQLite D1 + real RS256 Web Crypto + mocked Firebase REST
async function buildHarness(envOverrides = {}) {
  const pair = await crypto.subtle.generateKey(
    {
      name: 'RSASSA-PKCS1-v1_5',
      modulusLength: 2048,
      publicExponent: new Uint8Array([1, 0, 1]),
      hash: 'SHA-256',
    },
    true,
    ['sign', 'verify'],
  );
  const pkcs8 = await crypto.subtle.exportKey('pkcs8', pair.privateKey);
  const b64 = btoa(String.fromCharCode(...new Uint8Array(pkcs8)));
  const privateKeyPem = `-----BEGIN PRIVATE KEY-----\n${b64.match(/.{1,64}/g).join('\n')}\n-----END PRIVATE KEY-----`;

  const sqliteD1 = createRealSqliteD1();
  const d1Store = new D1AuthStore(sqliteD1);
  const firestore = createMockFirestore();
  const identity = createMockIdentity();
  const accountService = new AccountService({ firestore, identity, d1Store, configCacheMs: 0 });

  let clockMs = 1_760_000_000_000;
  const getNowMs = () => clockMs;
  const advanceMs = (ms) => { clockMs += ms; };

  const serviceAccountEmail = 'auth-worker@gen-lang-client-0733329842.iam.gserviceaccount.com';
  const mintCustomToken = (uid) =>
    createFirebaseCustomToken({
      serviceAccountEmail,
      privateKeyPem,
      uid,
      nowSec: Math.floor(clockMs / 1000),
    });

  const makeIdToken = async (uid) => {
    const nowSec = Math.floor(clockMs / 1000);
    return signRs256Jwt(
      privateKeyPem,
      {
        iss: `https://securetoken.google.com/${PROJECT_ID}`,
        aud: PROJECT_ID,
        sub: uid,
        iat: nowSec,
        exp: nowSec + 3600,
      },
      { kid: 'test-kid-1' },
    );
  };

  const verifyIdToken = (idToken) =>
    verifyFirebaseIdToken({
      idToken,
      projectId: PROJECT_ID,
      customKeyResolver: async () => pair.publicKey,
      nowSec: Math.floor(clockMs / 1000),
    });

  const env = {
    FIREBASE_PROJECT_ID: PROJECT_ID,
    FIREBASE_DATABASE_ID: 'ai-studio-android-medstaff-c1fce70a-8d53-4d75-a73d-6c4ab59f393a',
    OTP_DELIVERY_MODE: 'NOT_CONFIGURED',
    DB: sqliteD1,
    ...envOverrides,
  };

  const handler = createWorkerHandler({
    firestore,
    identity,
    d1Store,
    accountService,
    mintCustomToken,
    verifyIdToken,
    nowMs: getNowMs,
  });

  async function req(method, pathName, { body = null, bearer = null, ip = '203.0.113.10', protocol = 'https:' } = {}) {
    const url = `${protocol}//auth.test.medstaff.local${pathName}`;
    const headers = new Headers({ 'cf-connecting-ip': ip });
    if (body !== null) headers.set('content-type', 'application/json');
    if (bearer) headers.set('authorization', `Bearer ${bearer}`);
    const request = new Request(url, {
      method,
      headers,
      body: body !== null ? JSON.stringify(body) : undefined,
    });
    const response = await handler.fetch(request, env);
    const json = await response.json();
    return { status: response.status, json };
  }

  // Seed baseline valid Super Admin + Hospital A + Hospital B + Admin A + Admin B
  const seedBase = () => {
    const futureExpiry = clockMs + 30 * 86400 * 1000;
    firestore.seed('hospitals/hosp_a', {
      hospitalId: 'hosp_a',
      name: 'Hospital A',
      active: true,
      status: 'ACTIVE',
      subscriptionStatus: 'ACTIVE',
      subscriptionExpiryAt: futureExpiry,
    });
    firestore.seed('hospitals/hosp_b', {
      hospitalId: 'hosp_b',
      name: 'Hospital B',
      active: true,
      status: 'ACTIVE',
      subscriptionStatus: 'ACTIVE',
      subscriptionExpiryAt: futureExpiry,
    });

    // Super Admin
    identity.seedUser({ uid: 'uid_sa', email: 'sa@medstaff.test', password: 'Strong@Password123' });
    firestore.seed('superAdmins/uid_sa', { uid: 'uid_sa', email: 'sa@medstaff.test', active: true });
    firestore.seed('users/uid_sa', {
      uid: 'uid_sa',
      email: 'sa@medstaff.test',
      displayName: 'Platform Super Admin',
      role: 'SUPER_ADMIN',
      hospitalId: null,
      employeeId: null,
      active: true,
    });
    sqliteD1.rawDb
      .prepare('INSERT INTO auth_user_state (uid, user_id_norm, auth_email, must_change_password, updated_at_ms) VALUES (?, ?, ?, 0, ?)')
      .run('uid_sa', 'SUPERADMIN01', 'sa@medstaff.test', clockMs);

    // Hospital Admin A
    identity.seedUser({ uid: 'uid_admin_a', email: 'admin.a@medstaff.test', password: 'AdminA@Password123' });
    firestore.seed('users/uid_admin_a', {
      uid: 'uid_admin_a',
      email: 'admin.a@medstaff.test',
      displayName: 'Admin Alpha',
      role: 'HOSPITAL_ADMIN',
      hospitalId: 'hosp_a',
      employeeId: null,
      active: true,
    });
    firestore.seed('hospitalAdminIndex/hosp_a', {
      hospitalId: 'hosp_a',
      adminUid: 'uid_admin_a',
      adminUserId: 'ADMINA01',
      adminEmailLower: 'admin.a@medstaff.test',
      active: true,
      status: 'ACTIVE',
      mustChangePasswordOnFirstLogin: false,
    });
    firestore.seed('adminUserIdIndex/admina01', { hospitalId: 'hosp_a', userId: 'ADMINA01' });

    // Hospital Admin B
    identity.seedUser({ uid: 'uid_admin_b', email: 'admin.b@medstaff.test', password: 'AdminB@Password123' });
    firestore.seed('users/uid_admin_b', {
      uid: 'uid_admin_b',
      email: 'admin.b@medstaff.test',
      displayName: 'Admin Beta',
      role: 'HOSPITAL_ADMIN',
      hospitalId: 'hosp_b',
      employeeId: null,
      active: true,
    });
    firestore.seed('hospitalAdminIndex/hosp_b', {
      hospitalId: 'hosp_b',
      adminUid: 'uid_admin_b',
      adminUserId: 'ADMINB01',
      adminEmailLower: 'admin.b@medstaff.test',
      active: true,
      status: 'ACTIVE',
      mustChangePasswordOnFirstLogin: false,
    });
  };

  return {
    sqliteD1,
    d1Store,
    firestore,
    identity,
    accountService,
    publicKey: pair.publicKey,
    req,
    makeIdToken,
    getNowMs,
    advanceMs,
    seedBase,
  };
}

// -----------------------------------------------------------------------------
// Required 18+ Automated Test Cases (mocked Firebase REST + real SQLite + real RS256)
// -----------------------------------------------------------------------------

test('Health check, HTTPS enforcement, and absence of public bootstrap route', async () => {
  const h = await buildHarness();
  const health = await h.req('GET', '/health');
  assert.equal(health.status, 200);
  assert.equal(health.json.otpDeliveryMode, 'NOT_CONFIGURED');

  const httpRejected = await h.req('GET', '/health', { protocol: 'http:' });
  assert.equal(httpRejected.status, 400);
  assert.equal(httpRejected.json.code, 'HTTPS_REQUIRED');

  const noBootstrap = await h.req('POST', '/v1/auth/bootstrap', { body: { userId: 'HACKER' } });
  assert.equal(noBootstrap.status, 404);
});

test('1. Valid login returns exact Android contract and real RS256-verifiable customToken', async () => {
  const h = await buildHarness();
  h.seedBase();

  const res = await h.req('POST', '/v1/auth/login', {
    body: { userId: 'admina01', password: 'AdminA@Password123', deviceReference: 'pixel-9' },
  });
  assert.equal(res.status, 200);
  assert.equal(res.json.uid, 'uid_admin_a');
  assert.equal(res.json.userId, 'ADMINA01');
  assert.equal(res.json.role, 'HOSPITAL_ADMIN');
  assert.equal(res.json.hospitalId, 'hosp_a');
  assert.equal(res.json.hospitalName, 'Hospital A');
  assert.equal(res.json.accountStatus, 'ACTIVE');
  assert.equal(res.json.mustChangePassword, false);
  assert.ok(res.json.sessionId.startsWith('sess_'));
  assert.ok(res.json.refreshToken.length > 20);
  assert.ok(res.json.expiresInSeconds > 0);
  assert.ok(res.json.refreshExpiresInSeconds > 0);

  // Verify the minted Firebase Custom Token signature using the REAL public key
  const [hdr, pay, sig] = res.json.customToken.split('.');
  const header = JSON.parse(base64UrlDecodeToString(hdr));
  const payload = JSON.parse(base64UrlDecodeToString(pay));
  assert.equal(header.alg, 'RS256');
  assert.equal(payload.uid, 'uid_admin_a');
  assert.equal(payload.exp - payload.iat, 3600);
  const validSig = await crypto.subtle.verify(
    { name: 'RSASSA-PKCS1-v1_5' },
    h.publicKey,
    base64UrlDecodeToBytes(sig),
    new TextEncoder().encode(`${hdr}.${pay}`),
  );
  assert.equal(validSig, true);

  // Verify raw refresh token is NOT stored in D1 (only SHA-256 hash)
  const dbRow = h.sqliteD1.rawDb
    .prepare('SELECT refresh_token_hash FROM auth_sessions WHERE session_id = ?')
    .get(res.json.sessionId);
  assert.equal(dbRow.refresh_token_hash, await sha256Hex(res.json.refreshToken));
  assert.notEqual(dbRow.refresh_token_hash, res.json.refreshToken);
});

test('2 & 3. Invalid password and unknown User ID return identical generic 401 (anti-enumeration)', async () => {
  const h = await buildHarness();
  h.seedBase();

  const badPass = await h.req('POST', '/v1/auth/login', {
    body: { userId: 'ADMINA01', password: 'WrongPassword!1' },
  });
  const unknownUser = await h.req('POST', '/v1/auth/login', {
    body: { userId: 'NO_SUCH_USER_99', password: 'WrongPassword!1' },
  });

  assert.equal(badPass.status, 401);
  assert.equal(unknownUser.status, 401);
  assert.equal(badPass.json.code, 'INVALID_CREDENTIALS');
  assert.equal(unknownUser.json.code, 'INVALID_CREDENTIALS');
  assert.equal(badPass.json.message, unknownUser.json.message);
  assert.equal(badPass.json.attemptsRemaining, 4);
  assert.equal(unknownUser.json.attemptsRemaining, 4);
});

test('4. Inactive account is rejected with 403 ACCOUNT_INACTIVE', async () => {
  const h = await buildHarness();
  h.seedBase();
  h.firestore.seed('users/uid_admin_a', {
    ...(await h.firestore.getDoc('users/uid_admin_a')),
    active: false,
  });

  const res = await h.req('POST', '/v1/auth/login', {
    body: { userId: 'ADMINA01', password: 'AdminA@Password123' },
  });
  assert.equal(res.status, 403);
  assert.equal(res.json.code, 'ACCOUNT_INACTIVE');
});

test('5. Suspended hospital is rejected with 403 HOSPITAL_SUSPENDED', async () => {
  const h = await buildHarness();
  h.seedBase();
  h.firestore.seed('hospitals/hosp_a', {
    ...(await h.firestore.getDoc('hospitals/hosp_a')),
    active: false,
    status: 'SUSPENDED',
  });

  const res = await h.req('POST', '/v1/auth/login', {
    body: { userId: 'ADMINA01', password: 'AdminA@Password123' },
  });
  assert.equal(res.status, 403);
  assert.equal(res.json.code, 'HOSPITAL_SUSPENDED');
});

test('6. Expired subscription blocks login and refresh with 403 SUBSCRIPTION_EXPIRED while /me reports snapshot', async () => {
  const h = await buildHarness();
  h.seedBase();
  const loginOk = await h.req('POST', '/v1/auth/login', {
    body: { userId: 'ADMINA01', password: 'AdminA@Password123' },
  });
  assert.equal(loginOk.status, 200);

  // Expire Hospital A subscription
  h.firestore.seed('hospitals/hosp_a', {
    ...(await h.firestore.getDoc('hospitals/hosp_a')),
    subscriptionStatus: 'ACTIVE',
    subscriptionExpiryAt: h.getNowMs() - 10_000,
  });

  // New login blocked (no custom token minted)
  const loginExpired = await h.req('POST', '/v1/auth/login', {
    body: { userId: 'ADMINA01', password: 'AdminA@Password123' },
    ip: '203.0.113.11',
  });
  assert.equal(loginExpired.status, 403);
  assert.equal(loginExpired.json.code, 'SUBSCRIPTION_EXPIRED');
  assert.equal(loginExpired.json.customToken, undefined);

  // Refresh blocked and revokes session
  const refreshExpired = await h.req('POST', '/v1/auth/refresh', {
    body: { sessionId: loginOk.json.sessionId, refreshToken: loginOk.json.refreshToken },
  });
  assert.equal(refreshExpired.status, 403);
  assert.equal(refreshExpired.json.code, 'SUBSCRIPTION_EXPIRED');

  // GET /v1/auth/me returns snapshot so Android can show SubscriptionExpiredScreen cleanly
  const bearer = await h.makeIdToken('uid_admin_a');
  const me = await h.req('GET', `/v1/auth/me?sessionId=${loginOk.json.sessionId}`, { bearer });
  assert.equal(me.status, 200);
  assert.equal(me.json.subscriptionStatus, 'EXPIRED');
});

test('7 & 8. Wrong role and cross-hospital provisioning attempts are denied with 403', async () => {
  const h = await buildHarness();
  h.seedBase();
  const adminAToken = await h.makeIdToken('uid_admin_a');

  // Hospital Admin cannot provision another hospital's admin (Super Admin only)
  const wrongRole = await h.req('POST', '/v1/admin/hospitals/hosp_a/admin-account', {
    bearer: adminAToken,
    body: {
      fullName: 'Sneaky Admin',
      mobile: '9876543210',
      email: 'sneaky@hosp.test',
      userId: 'SNEAKY01',
    },
  });
  assert.equal(wrongRole.status, 403);
  assert.equal(wrongRole.json.code, 'UNAUTHORIZED_ROLE');

  // Hospital A Admin cannot create HR in Hospital B (cross-tenant denial)
  const crossHospitalHr = await h.req('POST', '/v1/hospitals/hosp_b/hr-accounts', {
    bearer: adminAToken,
    body: {
      hrUserId: 'HR_CROSS_01',
      fullName: 'Cross Tenant HR',
      mobileNormalized: '+919876543211',
      emailLower: 'cross@hosp.test',
      joiningDateIso: '2026-01-10',
      status: 'ACTIVE',
      permissions: {},
    },
  });
  assert.equal(crossHospitalHr.status, 403);
  assert.equal(crossHospitalHr.json.code, 'UNAUTHORIZED_ROLE');

  // Hospital A Admin cannot provision Employee in Hospital B
  const crossHospitalEmp = await h.req('POST', '/v1/hospitals/hosp_b/employees/provision', {
    bearer: adminAToken,
    body: {
      employeeCode: 'EMPCROSS01',
      fullName: 'Cross Emp',
      mobileNormalized: '+919876543212',
      emailLower: 'crossemp@hosp.test',
      departmentId: 'dept_1',
      designationId: 'desg_1',
      joiningDateIso: '2026-01-10',
    },
  });
  assert.equal(crossHospitalEmp.status, 403);
});

test('9 & 10. Refresh-token rotation and replay detection revoke ALL user sessions', async () => {
  const h = await buildHarness();
  h.seedBase();

  const s1 = await h.req('POST', '/v1/auth/login', {
    body: { userId: 'ADMINA01', password: 'AdminA@Password123', deviceReference: 'dev-1' },
  });
  const s2 = await h.req('POST', '/v1/auth/login', {
    body: { userId: 'ADMINA01', password: 'AdminA@Password123', deviceReference: 'dev-2' },
    ip: '203.0.113.12',
  });
  assert.equal(s1.status, 200);
  assert.equal(s2.status, 200);

  // Rotate s1 -> new token issued
  const rot1 = await h.req('POST', '/v1/auth/refresh', {
    body: { sessionId: s1.json.sessionId, refreshToken: s1.json.refreshToken, deviceReference: 'dev-1' },
  });
  assert.equal(rot1.status, 200);
  assert.notEqual(rot1.json.refreshToken, s1.json.refreshToken);

  // Replaying old refresh token triggers reuse detection and revokes ALL sessions for uid_admin_a
  const replay = await h.req('POST', '/v1/auth/refresh', {
    body: { sessionId: s1.json.sessionId, refreshToken: s1.json.refreshToken, deviceReference: 'dev-1' },
  });
  assert.equal(replay.status, 401);
  assert.equal(replay.json.code, 'SESSION_REVOKED');

  // Even the unrelated s2 session is now revoked
  const s2After = await h.req('POST', '/v1/auth/refresh', {
    body: { sessionId: s2.json.sessionId, refreshToken: s2.json.refreshToken, deviceReference: 'dev-2' },
  });
  assert.equal(s2After.status, 401);
  assert.equal(s2After.json.code, 'SESSION_REVOKED');
});

test('11. Logout revokes session and /v1/auth/me reports sessionRevoked = true', async () => {
  const h = await buildHarness();
  h.seedBase();
  const login = await h.req('POST', '/v1/auth/login', {
    body: { userId: 'ADMINA01', password: 'AdminA@Password123' },
  });
  const bearer = await h.makeIdToken('uid_admin_a');

  const out = await h.req('POST', '/v1/auth/logout', {
    bearer,
    body: { sessionId: login.json.sessionId },
  });
  assert.equal(out.status, 200);
  assert.equal(out.json.sessionRevoked, true);

  const me = await h.req('GET', `/v1/auth/me?sessionId=${login.json.sessionId}`, { bearer });
  assert.equal(me.status, 200);
  assert.equal(me.json.sessionRevoked, true);

  const refresh = await h.req('POST', '/v1/auth/refresh', {
    body: { sessionId: login.json.sessionId, refreshToken: login.json.refreshToken },
  });
  assert.equal(refresh.status, 401);
});

test('12. Rate limiting triggers 429 RATE_LIMITED when per-user threshold exceeded', async () => {
  const h = await buildHarness();
  h.seedBase();
  h.firestore.seed('platformSettings/authSecurityConfig', {
    rateLimitMaxRequests: 3,
    rateLimitWindowSeconds: 60,
    maxFailedLoginAttempts: 10,
  });

  for (let i = 0; i < 3; i++) {
    const r = await h.req('POST', '/v1/auth/login', {
      body: { userId: 'RATE_USER_01', password: 'wrong' },
      ip: `203.0.113.${20 + i}`,
    });
    assert.equal(r.status, 401);
  }
  const blocked = await h.req('POST', '/v1/auth/login', {
    body: { userId: 'RATE_USER_01', password: 'wrong' },
    ip: '203.0.113.25',
  });
  assert.equal(blocked.status, 429);
  assert.equal(blocked.json.code, 'RATE_LIMITED');
});

test('13. Account lockout triggers after max failed attempts and resets on valid login after expiry', async () => {
  const h = await buildHarness();
  h.seedBase();
  h.firestore.seed('platformSettings/authSecurityConfig', {
    maxFailedLoginAttempts: 3,
    lockoutDurationMinutes: 15,
    rateLimitMaxRequests: 20,
    rateLimitWindowSeconds: 60,
  });

  assert.equal((await h.req('POST', '/v1/auth/login', { body: { userId: 'ADMINA01', password: 'bad' } })).status, 401);
  assert.equal((await h.req('POST', '/v1/auth/login', { body: { userId: 'ADMINA01', password: 'bad' } })).status, 401);
  const lockedRes = await h.req('POST', '/v1/auth/login', { body: { userId: 'ADMINA01', password: 'bad' } });
  assert.equal(lockedRes.status, 429);
  assert.equal(lockedRes.json.code, 'ACCOUNT_LOCKED');

  // Even correct password is blocked while locked
  const whileLocked = await h.req('POST', '/v1/auth/login', { body: { userId: 'ADMINA01', password: 'AdminA@Password123' } });
  assert.equal(whileLocked.status, 429);
  assert.equal(whileLocked.json.code, 'ACCOUNT_LOCKED');

  // Advance clock past lockout window -> valid login succeeds and resets lockout row
  h.advanceMs(16 * 60 * 1000);
  const ok = await h.req('POST', '/v1/auth/login', { body: { userId: 'ADMINA01', password: 'AdminA@Password123' } });
  assert.equal(ok.status, 200);
  const lockRow = h.sqliteD1.rawDb
    .prepare('SELECT * FROM auth_lockouts WHERE user_id_norm = ?')
    .get('ADMINA01');
  assert.equal(lockRow, undefined);
});

test('14, 15 & 16. HR provisioning writes doc ID = authUid, 63 default-false permissions, and blocks duplicate User ID / mobile', async () => {
  const h = await buildHarness();
  h.seedBase();
  const adminAToken = await h.makeIdToken('uid_admin_a');

  const createHr = await h.req('POST', '/v1/hospitals/hosp_a/hr-accounts', {
    bearer: adminAToken,
    body: {
      hrUserId: 'HRA_MANAGER_01',
      fullName: 'Priya Sharma',
      mobileNormalized: '+919876500001',
      emailLower: 'priya.hr@hospa.test',
      joiningDateIso: '2026-01-15',
      status: 'ACTIVE',
      permissions: { employeeProfileMgmt: true }, // only 1 enabled, rest 62 MUST default to false
    },
  });
  assert.equal(createHr.status, 201);
  assert.equal(createHr.json.hrId, createHr.json.authUid);
  assert.ok(createHr.json.temporaryPassword.length >= 12);

  // Verify Firestore doc ID === authUid AND authUid field === authUid
  const hrDoc = await h.firestore.getDoc(`hospitals/hosp_a/hrAccounts/${createHr.json.authUid}`);
  assert.ok(hrDoc);
  assert.equal(hrDoc.authUid, createHr.json.authUid);
  assert.equal(hrDoc.mustChangePasswordOnFirstLogin, true);
  assert.equal(Object.keys(hrDoc.permissions).length, 63);
  for (const key of HR_PERMISSION_KEYS) {
    assert.equal(typeof hrDoc.permissions[key], 'boolean');
    assert.equal(hrDoc.permissions[key], key === 'employeeProfileMgmt');
  }

  // Verify newly provisioned HR can log in and gets mustChangePassword = true
  const hrLogin = await h.req('POST', '/v1/auth/login', {
    body: { userId: 'HRA_MANAGER_01', password: createHr.json.temporaryPassword },
  });
  assert.equal(hrLogin.status, 200);
  assert.equal(hrLogin.json.role, 'HR_MANAGER');
  assert.equal(hrLogin.json.mustChangePassword, true);

  // First-login password change clears mustChangePassword across D1 and Firestore
  const hrBearer = await h.makeIdToken(createHr.json.authUid);
  const changed = await h.req('POST', '/v1/auth/change-password', {
    bearer: hrBearer,
    body: {
      currentPassword: createHr.json.temporaryPassword,
      newPassword: 'NewStrong@HrPass99',
      confirmPassword: 'NewStrong@HrPass99',
    },
  });
  assert.equal(changed.status, 200);
  const hrDocAfter = await h.firestore.getDoc(`hospitals/hosp_a/hrAccounts/${createHr.json.authUid}`);
  assert.equal(hrDocAfter.mustChangePasswordOnFirstLogin, false);

  // Duplicate User ID -> 409
  const dupUserId = await h.req('POST', '/v1/hospitals/hosp_a/hr-accounts', {
    bearer: adminAToken,
    body: {
      hrUserId: 'HRA_MANAGER_01',
      fullName: 'Duplicate User',
      mobileNormalized: '+919876500002',
      emailLower: 'dup1@hospa.test',
      joiningDateIso: '2026-01-15',
      status: 'ACTIVE',
      permissions: {},
    },
  });
  assert.equal(dupUserId.status, 409);
  assert.equal(dupUserId.json.field, 'hrUserId');

  // Duplicate mobile -> 409
  const dupMobile = await h.req('POST', '/v1/hospitals/hosp_a/hr-accounts', {
    bearer: adminAToken,
    body: {
      hrUserId: 'HRA_MANAGER_02',
      fullName: 'Duplicate Mobile',
      mobileNormalized: '+919876500001',
      emailLower: 'dup2@hospa.test',
      joiningDateIso: '2026-01-15',
      status: 'ACTIVE',
      permissions: {},
    },
  });
  assert.equal(dupMobile.status, 409);
  assert.equal(dupMobile.json.field, 'mobile');
});

test('17. Protected one-time Super Admin bootstrap succeeds once and rejects second run', async () => {
  const h = await buildHarness();
  const first = await bootstrapSuperAdminOnce({
    firestore: h.firestore,
    identity: h.identity,
    d1Store: h.d1Store,
    userId: 'ROOTADMIN01',
    email: 'root@medstaff.test',
    displayName: 'Root Super Admin',
    nowMs: h.getNowMs(),
  });
  assert.ok(first.uid);
  assert.equal(first.mustChangePassword, true);
  assert.ok(first.initialPassword.length >= 16);

  const lockDoc = await h.firestore.getDoc('platformConfig/superAdminLock');
  assert.equal(lockDoc.initialized, true);
  assert.equal(lockDoc.superAdminUid, first.uid);

  const superDoc = await h.firestore.getDoc(`superAdmins/${first.uid}`);
  assert.equal(superDoc.active, true);

  await assert.rejects(
    () =>
      bootstrapSuperAdminOnce({
        firestore: h.firestore,
        identity: h.identity,
        d1Store: h.d1Store,
        userId: 'ROOTADMIN02',
        email: 'root2@medstaff.test',
        nowMs: h.getNowMs(),
      }),
    /SUPER_ADMIN_ALREADY_BOOTSTRAPPED/,
  );
});

test('18. Employee provisioning creates new employee AND activates existing PENDING_BACKEND employee', async () => {
  const h = await buildHarness();
  h.seedBase();
  const adminAToken = await h.makeIdToken('uid_admin_a');

  // A. Activate existing offline PENDING_BACKEND employee record
  h.firestore.seed('hospitals/hosp_a/employees/emp_pending_1', {
    hospitalId: 'hosp_a',
    userId: 'pending_emp_pending_1',
    employeeCode: 'EMPA100',
    fullName: 'Dr. Kavita Rao',
    mobileNormalized: '+919811112222',
    emailLower: 'kavita@hospa.test',
    departmentId: 'dept_cardio',
    designationId: 'desg_doctor',
    joiningDateIso: '2026-01-01',
    provisioningStatus: 'PENDING_BACKEND',
    loginActive: false,
    active: true,
  });
  h.firestore.seed('globalUserIdIndex/empa100', {
    value: 'EMPA100',
    role: 'EMPLOYEE',
    hospitalId: 'hosp_a',
    ownerId: 'emp_pending_1',
  });

  const activated = await h.req('POST', '/v1/hospitals/hosp_a/employees/emp_pending_1/provision', {
    bearer: adminAToken,
    body: {},
  });
  assert.equal(activated.status, 201);
  assert.equal(activated.json.employeeId, 'emp_pending_1');
  assert.equal(activated.json.mustChangePassword, true);

  const empDoc = await h.firestore.getDoc('hospitals/hosp_a/employees/emp_pending_1');
  assert.equal(empDoc.userId, activated.json.authUid);
  assert.equal(empDoc.provisioningStatus, 'ACTIVE');
  assert.equal(empDoc.loginActive, true);

  // Double activation rejected with 409
  const dupActivate = await h.req('POST', '/v1/hospitals/hosp_a/employees/emp_pending_1/provision', {
    bearer: adminAToken,
    body: {},
  });
  assert.equal(dupActivate.status, 409);

  // Employee login succeeds immediately
  const empLogin = await h.req('POST', '/v1/auth/login', {
    body: { userId: 'EMPA100', password: activated.json.temporaryPassword },
  });
  assert.equal(empLogin.status, 200);
  assert.equal(empLogin.json.role, 'EMPLOYEE');
  assert.equal(empLogin.json.employeeId, 'emp_pending_1');

  // B. Create & provision brand-new employee directly
  const created = await h.req('POST', '/v1/hospitals/hosp_a/employees/provision', {
    bearer: adminAToken,
    body: {
      employeeCode: 'EMPA101',
      fullName: 'Nurse Meera Joshi',
      mobileNormalized: '+919811113333',
      emailLower: 'meera@hospa.test',
      departmentId: 'dept_icu',
      designationId: 'desg_nurse',
      joiningDateIso: '2026-01-05',
      employmentType: 'PERMANENT',
    },
  });
  assert.equal(created.status, 201);
  assert.equal(created.json.employeeCode, 'EMPA101');
  assert.equal(created.json.mustChangePassword, true);
});

test('Bonus: Forgot-password reports honest 503 NOT_CONFIGURED and hashed OTP lifecycle enforces single-use & attempt cap', async () => {
  const h = await buildHarness({ OTP_DELIVERY_MODE: 'NOT_CONFIGURED' });
  h.seedBase();

  const forgot = await h.req('POST', '/v1/auth/forgot-password', {
    body: { userId: 'ADMINA01' },
  });
  assert.equal(forgot.status, 503);
  assert.match(forgot.json.message, /NOT_CONFIGURED/);

  // Verify D1 hashed OTP storage, wrong-code attempt tracking, and single-use consumption
  await h.d1Store.createResetOtp({
    userIdNorm: 'ADMINA01',
    uid: 'uid_admin_a',
    rawOtp: '482910',
    expiryMinutes: 10,
    maxAttempts: 3,
    deliveryStatus: 'TEST',
    nowMs: h.getNowMs(),
  });
  const storedOtp = h.sqliteD1.rawDb
    .prepare('SELECT otp_hash FROM password_reset_otps WHERE user_id_norm = ?')
    .get('ADMINA01');
  assert.notEqual(storedOtp.otp_hash, '482910');
  assert.equal(storedOtp.otp_hash, await sha256Hex('482910'));

  const wrong = await h.d1Store.verifyAndConsumeResetOtp({
    userIdNorm: 'ADMINA01',
    rawCode: '000000',
    nowMs: h.getNowMs(),
  });
  assert.equal(wrong.ok, false);
  assert.equal(wrong.attemptsRemaining, 2);

  const valid = await h.d1Store.verifyAndConsumeResetOtp({
    userIdNorm: 'ADMINA01',
    rawCode: '482910',
    nowMs: h.getNowMs(),
  });
  assert.equal(valid.ok, true);
  assert.equal(valid.uid, 'uid_admin_a');

  // Re-use of consumed OTP fails
  const reused = await h.d1Store.verifyAndConsumeResetOtp({
    userIdNorm: 'ADMINA01',
    rawCode: '482910',
    nowMs: h.getNowMs(),
  });
  assert.equal(reused.ok, false);
});

test('Phase 32.1: Super Admin email bootstrap enforces uppercase D1 user_id_norm, lowercase auth_email, rejects wrong D1 casing, and accepts mixed-case login', async () => {
  const h = await buildHarness();
  const targetEmail = 'omkarjankar1010@gmail.com';
  const expectedUpperUserId = 'OMKARJANKAR1010@GMAIL.COM';

  // Run bootstrap with d1Store: null (matching CLI script behavior — no auto D1 write)
  const created = await bootstrapSuperAdminOnce({
    firestore: h.firestore,
    identity: h.identity,
    d1Store: null,
    userId: targetEmail,
    email: targetEmail,
    displayName: 'Omkar Super Admin',
    nowMs: h.getNowMs(),
  });

  // Verify exact casing returned by bootstrap
  assert.equal(created.userId, expectedUpperUserId);
  assert.equal(created.email, targetEmail);
  assert.equal(created.mustChangePassword, true);
  assert.ok(created.uid);
  assert.ok(created.initialPassword.length >= 16);

  // Verify Firestore /superAdmins/{uid} & /users/{uid} store exact uid and lowercase email
  const superDoc = await h.firestore.getDoc(`superAdmins/${created.uid}`);
  assert.equal(superDoc.uid, created.uid);
  assert.equal(superDoc.email, targetEmail);
  assert.equal(superDoc.active, true);

  const userDoc = await h.firestore.getDoc(`users/${created.uid}`);
  assert.equal(userDoc.uid, created.uid);
  assert.equal(userDoc.email, targetEmail);
  assert.equal(userDoc.role, 'SUPER_ADMIN');
  assert.equal(userDoc.hospitalId, null);

  // Incorrect D1 casing (lowercase user_id_norm) MUST fail login lookup with 401
  h.sqliteD1.rawDb
    .prepare('INSERT INTO auth_user_state (uid, user_id_norm, auth_email, must_change_password, updated_at_ms) VALUES (?, ?, ?, 1, ?)')
    .run(created.uid, targetEmail, targetEmail, h.getNowMs());

  const wrongCasingLogin = await h.req('POST', '/v1/auth/login', {
    body: { userId: targetEmail, password: created.initialPassword },
    ip: '203.0.113.50',
  });
  assert.equal(wrongCasingLogin.status, 401);
  assert.equal(wrongCasingLogin.json.code, 'INVALID_CREDENTIALS');

  // Fix D1 row to required uppercase user_id_norm + lowercase auth_email
  h.sqliteD1.rawDb
    .prepare('UPDATE auth_user_state SET user_id_norm = ?, auth_email = ? WHERE uid = ?')
    .run(expectedUpperUserId, targetEmail, created.uid);

  const storedRow = h.sqliteD1.rawDb
    .prepare('SELECT uid, user_id_norm, auth_email, must_change_password FROM auth_user_state WHERE uid = ?')
    .get(created.uid);
  assert.equal(storedRow.user_id_norm, expectedUpperUserId);
  assert.equal(storedRow.auth_email, targetEmail);
  assert.equal(storedRow.must_change_password, 1);

  // Mixed-case email login input MUST succeed
  const mixedCaseLogin = await h.req('POST', '/v1/auth/login', {
    body: { userId: 'OmkarJankar1010@Gmail.com', password: created.initialPassword },
    ip: '203.0.113.51',
  });
  assert.equal(mixedCaseLogin.status, 200);
  assert.equal(mixedCaseLogin.json.uid, created.uid);
  assert.equal(mixedCaseLogin.json.userId, expectedUpperUserId);
  assert.equal(mixedCaseLogin.json.role, 'SUPER_ADMIN');
  assert.equal(mixedCaseLogin.json.mustChangePassword, true);

  // One-time bootstrap lock remains enforced
  await assert.rejects(
    () =>
      bootstrapSuperAdminOnce({
        firestore: h.firestore,
        identity: h.identity,
        d1Store: null,
        userId: 'other@medstaff.test',
        email: 'other@medstaff.test',
        nowMs: h.getNowMs(),
      }),
    /SUPER_ADMIN_ALREADY_BOOTSTRAPPED/,
  );
});

test('Phase 33.1: Existing verified Email/Password Super Admin links safely preserving UID & password with must_change_password=0', async () => {
  const h = await buildHarness();
  const targetEmail = 'omkarjankar1010@gmail.com';
  const expectedUpperUserId = 'OMKARJANKAR1010@GMAIL.COM';
  const existingUid = 'existing_firebase_uid_xyz';
  const originalPassword = 'ExistingUser@Pass#2026';

  h.identity.seedUser({
    uid: existingUid,
    email: targetEmail,
    password: originalPassword,
    emailVerified: true,
    disabled: false,
    providerUserInfo: [{ providerId: 'password' }],
  });

  // Missing opt-in flag MUST reject without mutating Auth or Firestore
  await assert.rejects(
    () =>
      bootstrapSuperAdminOnce({
        firestore: h.firestore,
        identity: h.identity,
        d1Store: h.d1Store,
        userId: targetEmail,
        email: targetEmail,
        linkExistingAuthUser: false,
        nowMs: h.getNowMs(),
      }),
    /EXISTING_USER_LINK_OPT_IN_REQUIRED/,
  );
  assert.equal(h.identity.calls.createUser, 0);
  assert.equal(h.identity.calls.updateUser, 0);
  assert.equal(h.identity.calls.deleteUser.length, 0);

  // Explicit opt-in succeeds, preserves UID & password, sets mustChangePassword=false
  const linked = await bootstrapSuperAdminOnce({
    firestore: h.firestore,
    identity: h.identity,
    d1Store: h.d1Store,
    userId: targetEmail,
    email: targetEmail,
    displayName: 'Omkar Super Admin',
    linkExistingAuthUser: true,
    nowMs: h.getNowMs(),
  });

  assert.equal(linked.uid, existingUid);
  assert.equal(linked.userId, expectedUpperUserId);
  assert.equal(linked.email, targetEmail);
  assert.equal(linked.linkedExistingUser, true);
  assert.equal(linked.initialPassword, null);
  assert.equal(linked.mustChangePassword, false);
  assert.equal(h.identity.calls.createUser, 0);
  assert.equal(h.identity.calls.updateUser, 0);
  assert.equal(h.identity.calls.deleteUser.length, 0);
  assert.equal(h.identity.usersByUid.get(existingUid).password, originalPassword);

  // Verify Firestore lock, superAdmins, users
  const lockDoc = await h.firestore.getDoc('platformConfig/superAdminLock');
  assert.equal(lockDoc.initialized, true);
  assert.equal(lockDoc.superAdminUid, existingUid);
  assert.equal(lockDoc.bootstrapMethod, 'CLI_LINK_EXISTING');

  const superDoc = await h.firestore.getDoc(`superAdmins/${existingUid}`);
  assert.equal(superDoc.uid, existingUid);
  assert.equal(superDoc.email, targetEmail);

  // Verify D1 row has uppercase user_id_norm, lowercase auth_email, must_change_password=0
  const d1Row = h.sqliteD1.rawDb
    .prepare('SELECT uid, user_id_norm, auth_email, must_change_password FROM auth_user_state WHERE uid = ?')
    .get(existingUid);
  assert.equal(d1Row.uid, existingUid);
  assert.equal(d1Row.user_id_norm, expectedUpperUserId);
  assert.equal(d1Row.auth_email, targetEmail);
  assert.equal(d1Row.must_change_password, 0);

  // Login works with existing password and mixed-case email; mustChangePassword=false
  const login = await h.req('POST', '/v1/auth/login', {
    body: { userId: 'OmkarJankar1010@Gmail.com', password: originalPassword },
    ip: '203.0.113.60',
  });
  assert.equal(login.status, 200);
  assert.equal(login.json.uid, existingUid);
  assert.equal(login.json.role, 'SUPER_ADMIN');
  assert.equal(login.json.mustChangePassword, false);

  // Second bootstrap attempt is permanently rejected
  await assert.rejects(
    () =>
      bootstrapSuperAdminOnce({
        firestore: h.firestore,
        identity: h.identity,
        d1Store: h.d1Store,
        userId: targetEmail,
        email: targetEmail,
        linkExistingAuthUser: true,
        nowMs: h.getNowMs(),
      }),
    /SUPER_ADMIN_ALREADY_BOOTSTRAPPED/,
  );
});

test('Phase 33.1: Rollback NEVER deletes an existing Firebase Auth user on Firestore commit failure', async () => {
  const h = await buildHarness();
  const existingUid = 'precious_existing_uid';
  h.identity.seedUser({
    uid: existingUid,
    email: 'omkarjankar1010@gmail.com',
    password: 'KeepMe@Password123',
    emailVerified: true,
    disabled: false,
    providerUserInfo: [{ providerId: 'password' }],
  });

  const failingFirestore = {
    ...h.firestore,
    async commitWrites() {
      throw new Error('SIMULATED_FIRESTORE_FAILURE');
    },
  };

  await assert.rejects(
    () =>
      bootstrapSuperAdminOnce({
        firestore: failingFirestore,
        identity: h.identity,
        d1Store: null,
        userId: 'omkarjankar1010@gmail.com',
        email: 'omkarjankar1010@gmail.com',
        linkExistingAuthUser: true,
        nowMs: h.getNowMs(),
      }),
    /SIMULATED_FIRESTORE_FAILURE/,
  );

  // Existing user MUST still exist and deleteUser MUST NOT have been called
  assert.equal(h.identity.calls.deleteUser.length, 0);
  assert.ok(h.identity.usersByUid.has(existingUid));
});

test('Phase 33.1: Rejects disabled, unverified, non-password, and Firestore/D1 conflicting accounts safely', async () => {
  // 1. Disabled user
  {
    const h = await buildHarness();
    h.identity.seedUser({
      uid: 'u_disabled',
      email: 'omkarjankar1010@gmail.com',
      password: 'Valid@Password123',
      emailVerified: true,
      disabled: true,
      providerUserInfo: [{ providerId: 'password' }],
    });
    await assert.rejects(
      () =>
        bootstrapSuperAdminOnce({
          firestore: h.firestore,
          identity: h.identity,
          d1Store: h.d1Store,
          userId: 'omkarjankar1010@gmail.com',
          email: 'omkarjankar1010@gmail.com',
          linkExistingAuthUser: true,
        }),
      /EXISTING_USER_DISABLED/,
    );
  }

  // 2. Unverified user
  {
    const h = await buildHarness();
    h.identity.seedUser({
      uid: 'u_unverified',
      email: 'omkarjankar1010@gmail.com',
      password: 'Valid@Password123',
      emailVerified: false,
      disabled: false,
      providerUserInfo: [{ providerId: 'password' }],
    });
    await assert.rejects(
      () =>
        bootstrapSuperAdminOnce({
          firestore: h.firestore,
          identity: h.identity,
          d1Store: h.d1Store,
          userId: 'omkarjankar1010@gmail.com',
          email: 'omkarjankar1010@gmail.com',
          linkExistingAuthUser: true,
        }),
      /EXISTING_USER_NOT_VERIFIED/,
    );
  }

  // 3. Google-only user (no password provider)
  {
    const h = await buildHarness();
    h.identity.seedUser({
      uid: 'u_google_only',
      email: 'omkarjankar1010@gmail.com',
      password: '',
      emailVerified: true,
      disabled: false,
      providerUserInfo: [{ providerId: 'google.com' }],
    });
    await assert.rejects(
      () =>
        bootstrapSuperAdminOnce({
          firestore: h.firestore,
          identity: h.identity,
          d1Store: h.d1Store,
          userId: 'omkarjankar1010@gmail.com',
          email: 'omkarjankar1010@gmail.com',
          linkExistingAuthUser: true,
        }),
      /PASSWORD_PROVIDER_REQUIRED/,
    );
  }

  // 4. Firestore email index conflict
  {
    const h = await buildHarness();
    h.identity.seedUser({
      uid: 'u_conflict',
      email: 'omkarjankar1010@gmail.com',
      password: 'Valid@Password123',
      emailVerified: true,
      disabled: false,
      providerUserInfo: [{ providerId: 'password' }],
    });
    h.firestore.seed('globalEmailIndex/omkarjankar1010_gmail_com', { ownerId: 'other_user' });
    await assert.rejects(
      () =>
        bootstrapSuperAdminOnce({
          firestore: h.firestore,
          identity: h.identity,
          d1Store: h.d1Store,
          userId: 'omkarjankar1010@gmail.com',
          email: 'omkarjankar1010@gmail.com',
          linkExistingAuthUser: true,
        }),
      /FIRESTORE_EMAIL_INDEX_CONFLICT/,
    );
  }

  // 5. D1 user state conflict
  {
    const h = await buildHarness();
    h.identity.seedUser({
      uid: 'u_d1_conflict',
      email: 'omkarjankar1010@gmail.com',
      password: 'Valid@Password123',
      emailVerified: true,
      disabled: false,
      providerUserInfo: [{ providerId: 'password' }],
    });
    h.sqliteD1.rawDb
      .prepare('INSERT INTO auth_user_state (uid, user_id_norm, auth_email, must_change_password, updated_at_ms) VALUES (?, ?, ?, 0, ?)')
      .run('other_uid', 'OMKARJANKAR1010@GMAIL.COM', 'other@medstaff.test', h.getNowMs());
    await assert.rejects(
      () =>
        bootstrapSuperAdminOnce({
          firestore: h.firestore,
          identity: h.identity,
          d1Store: h.d1Store,
          userId: 'omkarjankar1010@gmail.com',
          email: 'omkarjankar1010@gmail.com',
          linkExistingAuthUser: true,
        }),
      /D1_USER_STATE_CONFLICT/,
    );
  }

  // 6. Existing Firestore users/{uid} profile conflict (never overwrite)
  {
    const h = await buildHarness();
    h.identity.seedUser({
      uid: 'u_profile_conflict',
      email: 'omkarjankar1010@gmail.com',
      password: 'Valid@Password123',
      emailVerified: true,
      disabled: false,
      providerUserInfo: [{ providerId: 'password' }],
    });
    h.firestore.seed('users/u_profile_conflict', { uid: 'u_profile_conflict', role: 'EMPLOYEE' });
    await assert.rejects(
      () =>
        bootstrapSuperAdminOnce({
          firestore: h.firestore,
          identity: h.identity,
          d1Store: h.d1Store,
          userId: 'omkarjankar1010@gmail.com',
          email: 'omkarjankar1010@gmail.com',
          linkExistingAuthUser: true,
        }),
      /EXISTING_FIRESTORE_PROFILE_CONFLICT/,
    );
  }
});


