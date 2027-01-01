// MedStaff HRMS — Phase 32 Cloudflare Workers Free + D1 Free Auth Backend
// Implements exact existing Android API contracts from SuperAdminAuthBackendClient.kt.
// Zero passwords stored or hashed inside Worker; Firebase Auth verifies passwords via REST.
// No public Super Admin bootstrap endpoint exists.

import {
  errorResponse,
  generateNumericOtp,
  isValidSafeId,
  isValidUserIdFormat,
  jsonResponse,
  maskIdentifier,
  normalizeUserId,
  validatePasswordStrength,
} from './constants.mjs';
import { createFirebaseCustomToken, verifyFirebaseIdToken } from './crypto.mjs';
import { D1AuthStore } from './d1-store.mjs';
import { FirebaseIdentityClient, FirestoreRestClient, getGoogleAccessToken } from './firebase.mjs';
import { AccountService } from './account-service.mjs';

const MAX_BODY_BYTES = 32 * 1024;
const GENERIC_FORGOT_MSG =
  'If an eligible account exists, verification instructions have been sent to the registered recovery channel.';

function getClientIp(request) {
  return (
    request.headers.get('cf-connecting-ip') ||
    request.headers.get('x-forwarded-for')?.split(',')[0]?.trim() ||
    'unknown'
  );
}

function getBearerToken(request) {
  const header = request.headers.get('authorization') || '';
  if (!header.toLowerCase().startsWith('bearer ')) return '';
  return header.slice(7).trim();
}

async function readJsonBody(request) {
  const raw = await request.text();
  if (raw.length > MAX_BODY_BYTES) {
    return { error: 'Request payload too large.' };
  }
  if (!raw.trim()) return { data: {} };
  try {
    const parsed = JSON.parse(raw);
    if (!parsed || typeof parsed !== 'object' || Array.isArray(parsed)) {
      return { error: 'JSON object body required.' };
    }
    return { data: parsed };
  } catch {
    return { error: 'Malformed JSON body.' };
  }
}

function isAllowedHttps(request) {
  const proto = new URL(request.url).protocol;
  // Allow HTTPS strictly; allow http://127.0.0.1 / localhost only for local Wrangler dev
  if (proto === 'https:') return true;
  const host = new URL(request.url).hostname;
  return host === '127.0.0.1' || host === 'localhost';
}

function buildDeps(env, overrides = {}) {
  if (overrides.accountService && overrides.d1Store && overrides.identity && overrides.firestore) {
    return overrides;
  }
  const projectId = env.FIREBASE_PROJECT_ID;
  const databaseId = env.FIREBASE_DATABASE_ID;
  const serviceAccountEmail = env.FIREBASE_SERVICE_ACCOUNT_EMAIL;
  const privateKeyPem = env.FIREBASE_PRIVATE_KEY;
  const webApiKey = env.FIREBASE_WEB_API_KEY;

  const getAccessToken = () =>
    getGoogleAccessToken({ serviceAccountEmail, privateKeyPem });

  const firestore =
    overrides.firestore ||
    new FirestoreRestClient({ projectId, databaseId, getAccessToken });
  const identity =
    overrides.identity ||
    new FirebaseIdentityClient({ projectId, webApiKey, getAccessToken });
  const d1Store = overrides.d1Store || new D1AuthStore(env.DB);
  const accountService =
    overrides.accountService || new AccountService({ firestore, identity, d1Store });

  return {
    firestore,
    identity,
    d1Store,
    accountService,
    verifyIdToken:
      overrides.verifyIdToken ||
      ((idToken) => verifyFirebaseIdToken({ idToken, projectId })),
    mintCustomToken:
      overrides.mintCustomToken ||
      ((uid) => createFirebaseCustomToken({ serviceAccountEmail, privateKeyPem, uid })),
    nowMs: overrides.nowMs || (() => Date.now()),
  };
}

function safeLog(event, details = {}) {
  // Never log raw passwords, OTPs, private keys, tokens, cookies, auth headers, or full emails/userIds.
  const sanitized = {};
  for (const [k, v] of Object.entries(details)) {
    if (/password|token|otp|secret|key|authEmail|authorization|cookie|credential|jwt|bearer|email/i.test(k)) continue;
    sanitized[k] = typeof v === 'string' ? v.replace(/([?&](?:key|token|secret)=)[^&\s]+/gi, '$1[REDACTED]') : v;
  }
  console.log(JSON.stringify({ event, ...sanitized }));
}

export function createWorkerHandler(overrides = {}) {
  return {
    async fetch(request, env) {
      if (!isAllowedHttps(request)) {
        return errorResponse('HTTPS_REQUIRED', 'HTTPS is strictly required.', 400);
      }

      const url = new URL(request.url);
      const path = url.pathname.replace(/\/+$/, '') || '/';
      const method = request.method.toUpperCase();

      if (method === 'GET' && path === '/health') {
        return jsonResponse({
          status: 'ok',
          service: 'medstaff-hrms-auth-worker',
          otpDeliveryMode: env.OTP_DELIVERY_MODE || 'NOT_CONFIGURED',
          firebaseProject: env.FIREBASE_PROJECT_ID || 'NOT_CONFIGURED',
        });
      }

      // Check required configuration before handling auth routes
      const hasInjected = Boolean(overrides.accountService && overrides.d1Store);
      if (
        !hasInjected &&
        (!env.DB ||
          !env.FIREBASE_PROJECT_ID ||
          !env.FIREBASE_DATABASE_ID ||
          !env.FIREBASE_SERVICE_ACCOUNT_EMAIL ||
          !env.FIREBASE_PRIVATE_KEY ||
          !env.FIREBASE_WEB_API_KEY)
      ) {
        return errorResponse(
          'BACKEND_NOT_CONFIGURED',
          'Auth Worker secrets or D1 binding are not fully configured.',
          503,
        );
      }

      const deps = buildDeps(env, overrides);
      const nowMs = deps.nowMs();
      const clientIp = getClientIp(request);

      try {
        // ---------------------------------------------------------------------
        // 1. POST /v1/auth/login
        // ---------------------------------------------------------------------
        if (method === 'POST' && path === '/v1/auth/login') {
          const parsed = await readJsonBody(request);
          if (parsed.error) return errorResponse('INVALID_INPUT', parsed.error, 400);
          const rawUserId = parsed.data.userId;
          const password = String(parsed.data.password ?? '');
          const deviceRef = String(parsed.data.deviceReference ?? '').slice(0, 64);

          if (!isValidUserIdFormat(rawUserId) || !password) {
            return errorResponse('INVALID_INPUT', 'Enter a valid User ID and password.', 400);
          }

          const userIdNorm = normalizeUserId(rawUserId);
          const cfg = await deps.accountService.loadSecurityConfig(nowMs);

          // Per-IP and per-user rate limit
          const ipLimit = await deps.d1Store.checkAndIncrementRateLimit({
            bucketKey: `login_ip:${clientIp}`,
            nowMs,
            windowSeconds: cfg.rateLimitWindowSeconds,
            maxRequests: cfg.rateLimitMaxRequests * 3,
          });
          const userLimit = await deps.d1Store.checkAndIncrementRateLimit({
            bucketKey: `login_user:${userIdNorm}`,
            nowMs,
            windowSeconds: cfg.rateLimitWindowSeconds,
            maxRequests: cfg.rateLimitMaxRequests,
          });
          if (!ipLimit.allowed || !userLimit.allowed) {
            const retryAfterSeconds = Math.max(ipLimit.retryAfterSeconds, userLimit.retryAfterSeconds);
            return errorResponse(
              'RATE_LIMITED',
              `Too many login requests. Please wait ${retryAfterSeconds}s before trying again.`,
              429,
              { retryAfterSeconds },
            );
          }

          // Account lockout check
          const lockout = await deps.d1Store.getLockout(userIdNorm, nowMs);
          if (lockout.locked) {
            return errorResponse(
              'ACCOUNT_LOCKED',
              'Too many failed attempts. Account temporarily locked.',
              429,
              { retryAfterSeconds: lockout.retryAfterSeconds },
            );
          }

          // Resolve User ID server-side (never trust client role/hospital/employee)
          const resolved = await deps.accountService.resolveAccountByUserId(userIdNorm);
          if (!resolved) {
            const fail = await deps.d1Store.recordFailedLogin({
              userIdNorm,
              nowMs,
              maxAttempts: cfg.maxFailedLoginAttempts,
              lockoutDurationMinutes: cfg.lockoutDurationMinutes,
            });
            safeLog('login_denied', { id: maskIdentifier(userIdNorm), reason: 'unknown_user' });
            if (fail.locked) {
              return errorResponse('ACCOUNT_LOCKED', 'Account temporarily locked due to repeated failed attempts.', 429, {
                retryAfterSeconds: fail.retryAfterSeconds,
              });
            }
            return errorResponse('INVALID_CREDENTIALS', 'Invalid User ID or password.', 401, {
              attemptsRemaining: fail.attemptsRemaining,
            });
          }

          // Verify password via Firebase Identity Toolkit REST API (zero hashing CPU in Worker)
          let verifiedAuth;
          try {
            verifiedAuth = await deps.identity.signInWithPassword(resolved.authEmail, password);
          } catch {
            const fail = await deps.d1Store.recordFailedLogin({
              userIdNorm,
              nowMs,
              maxAttempts: cfg.maxFailedLoginAttempts,
              lockoutDurationMinutes: cfg.lockoutDurationMinutes,
            });
            safeLog('login_denied', { id: maskIdentifier(userIdNorm), reason: 'bad_password' });
            if (fail.locked) {
              return errorResponse('ACCOUNT_LOCKED', 'Account temporarily locked due to repeated failed attempts.', 429, {
                retryAfterSeconds: fail.retryAfterSeconds,
              });
            }
            return errorResponse('INVALID_CREDENTIALS', 'Invalid User ID or password.', 401, {
              attemptsRemaining: fail.attemptsRemaining,
            });
          }

          // Authoritative eligibility check in Firestore
          const elig = await deps.accountService.evaluateEligibility(verifiedAuth.uid, nowMs);
          if (!elig.allowed) {
            safeLog('login_blocked', { id: maskIdentifier(userIdNorm), code: elig.code });
            return errorResponse(elig.code, elig.message, elig.status || 403);
          }
          if (elig.subscriptionBlocked) {
            const subCode = elig.subscriptionCode || 'SUBSCRIPTION_EXPIRED';
            safeLog('login_blocked', { id: maskIdentifier(userIdNorm), code: subCode });
            return errorResponse(
              subCode,
              'Hospital subscription is not active. Please contact platform administration.',
              403,
            );
          }

          await deps.d1Store.resetLockout(userIdNorm);

          // Ensure D1 pointer tracks uid <-> userIdNorm <-> authEmail (zero password)
          await deps.d1Store.upsertUserState({
            uid: verifiedAuth.uid,
            userIdNorm,
            authEmail: resolved.authEmail,
            mustChangePassword: elig.snapshot.mustChangePassword,
            nowMs,
          });

          const sessionTtlSeconds = cfg.sessionTimeoutMinutes * 60;
          const refreshTtlSeconds = cfg.refreshTokenTtlDays * 86400;
          const session = await deps.d1Store.createSession({
            uid: verifiedAuth.uid,
            role: elig.snapshot.role,
            hospitalId: elig.snapshot.hospitalId,
            employeeId: elig.snapshot.employeeId,
            userIdNorm,
            deviceRef,
            mustChangePassword: elig.snapshot.mustChangePassword,
            sessionTtlSeconds,
            refreshTtlSeconds,
            nowMs,
          });

          const customToken = await deps.mintCustomToken(verifiedAuth.uid);
          safeLog('login_success', { id: maskIdentifier(userIdNorm), role: elig.snapshot.role });

          return jsonResponse({
            uid: verifiedAuth.uid,
            customToken,
            sessionId: session.sessionId,
            refreshToken: session.refreshToken,
            userId: userIdNorm,
            displayName: elig.snapshot.displayName,
            role: elig.snapshot.role,
            hospitalId: elig.snapshot.hospitalId,
            hospitalName: elig.snapshot.hospitalName,
            employeeId: elig.snapshot.employeeId,
            accountStatus: elig.snapshot.accountStatus,
            mustChangePassword: elig.snapshot.mustChangePassword,
            expiresInSeconds: session.expiresInSeconds,
            refreshExpiresInSeconds: session.refreshExpiresInSeconds,
          });
        }

        // ---------------------------------------------------------------------
        // 2. POST /v1/auth/logout
        // ---------------------------------------------------------------------
        if (method === 'POST' && path === '/v1/auth/logout') {
          const parsed = await readJsonBody(request);
          if (parsed.error) return errorResponse('INVALID_INPUT', parsed.error, 400);
          const sessionId = String(parsed.data.sessionId || '').trim();
          const revokeAll = parsed.data.revokeAllDevices === true;
          const bearer = getBearerToken(request);

          let verifiedUid = null;
          if (bearer) {
            try {
              const claims = await deps.verifyIdToken(bearer);
              verifiedUid = claims.sub;
            } catch {
              verifiedUid = null;
            }
          }

          if (revokeAll && verifiedUid) {
            await deps.d1Store.revokeAllUserSessions(verifiedUid, 'USER_REVOKE_ALL', nowMs);
            await deps.identity.revokeRefreshTokens(verifiedUid).catch(() => {});
          } else if (sessionId) {
            const existing = await deps.d1Store.getSession(sessionId);
            if (existing && (!verifiedUid || existing.uid === verifiedUid)) {
              await deps.d1Store.revokeSession(sessionId, 'USER_LOGOUT', nowMs);
            }
          }
          return jsonResponse({ message: 'Signed out successfully.', sessionRevoked: true });
        }

        // ---------------------------------------------------------------------
        // 3. POST /v1/auth/refresh
        // ---------------------------------------------------------------------
        if (method === 'POST' && path === '/v1/auth/refresh') {
          const parsed = await readJsonBody(request);
          if (parsed.error) return errorResponse('INVALID_INPUT', parsed.error, 400);
          const refreshToken = String(parsed.data.refreshToken || '');
          const sessionId = String(parsed.data.sessionId || '');
          const deviceRef = String(parsed.data.deviceReference || '').slice(0, 64);

          if (!refreshToken) {
            return errorResponse('SESSION_EXPIRED', 'Refresh token is required.', 401);
          }
          const cfg = await deps.accountService.loadSecurityConfig(nowMs);
          const rotated = await deps.d1Store.rotateRefreshToken({
            sessionId,
            presentedRefreshToken: refreshToken,
            deviceRef,
            sessionTtlSeconds: cfg.sessionTimeoutMinutes * 60,
            refreshTtlSeconds: cfg.refreshTokenTtlDays * 86400,
            nowMs,
          });
          if (!rotated.ok) {
            return errorResponse(rotated.code, rotated.message, 401);
          }

          // Re-verify live eligibility before minting new custom token
          const elig = await deps.accountService.evaluateEligibility(rotated.session.uid, nowMs, rotated.session);
          if (!elig.allowed) {
            await deps.d1Store.revokeSession(rotated.session.session_id, elig.code, nowMs);
            return errorResponse(elig.code, elig.message, elig.status || 403);
          }
          if (elig.subscriptionBlocked) {
            const subCode = elig.subscriptionCode || 'SUBSCRIPTION_EXPIRED';
            await deps.d1Store.revokeSession(rotated.session.session_id, subCode, nowMs);
            return errorResponse(
              subCode,
              'Hospital subscription is not active. Please contact platform administration.',
              403,
            );
          }

          const customToken = await deps.mintCustomToken(rotated.session.uid);
          return jsonResponse({
            customToken,
            sessionId: rotated.session.session_id,
            refreshToken: rotated.refreshToken,
            expiresInSeconds: rotated.expiresInSeconds,
            refreshExpiresInSeconds: rotated.refreshExpiresInSeconds,
            mustChangePassword: elig.snapshot.mustChangePassword,
          });
        }

        // ---------------------------------------------------------------------
        // 4. GET /v1/auth/me?sessionId=...
        // ---------------------------------------------------------------------
        if (method === 'GET' && path === '/v1/auth/me') {
          const bearer = getBearerToken(request);
          if (!bearer) return errorResponse('REAUTH_REQUIRED', 'Authorization header required.', 401);
          let claims;
          try {
            claims = await deps.verifyIdToken(bearer);
          } catch {
            return errorResponse('SESSION_EXPIRED', 'Invalid or expired ID token.', 401);
          }

          const sessionId = url.searchParams.get('sessionId') || '';
          const sessionRow = sessionId ? await deps.d1Store.getSession(sessionId) : null;
          if (sessionRow && sessionRow.uid !== claims.sub) {
            return errorResponse('SESSION_REVOKED', 'Session does not belong to authenticated user.', 403);
          }

          const elig = await deps.accountService.evaluateEligibility(claims.sub, nowMs, sessionRow);
          if (!elig.allowed) {
            return errorResponse(elig.code, elig.message, elig.status || 403);
          }

          if (sessionRow && Number(sessionRow.revoked) !== 1) {
            await deps.d1Store.touchSessionValidated(sessionRow.session_id, nowMs);
          }
          const cfg = await deps.accountService.loadSecurityConfig(nowMs);
          const expiresInSeconds = sessionRow
            ? Math.max(0, Math.floor((Number(sessionRow.expires_at_ms) - nowMs) / 1000))
            : cfg.sessionTimeoutMinutes * 60;

          return jsonResponse({
            ...elig.snapshot,
            expiresInSeconds,
          });
        }

        // ---------------------------------------------------------------------
        // 5. POST /v1/auth/forgot-password (non-enumerating; OTP delivery NOT_CONFIGURED)
        // ---------------------------------------------------------------------
        if (method === 'POST' && path === '/v1/auth/forgot-password') {
          const parsed = await readJsonBody(request);
          if (parsed.error) return errorResponse('INVALID_INPUT', parsed.error, 400);
          const rawUserId = parsed.data.userId;
          if (!isValidUserIdFormat(rawUserId)) {
            return errorResponse('INVALID_INPUT', 'Enter a valid User ID.', 400);
          }

          const userIdNorm = normalizeUserId(rawUserId);
          const cfg = await deps.accountService.loadSecurityConfig(nowMs);
          const rl = await deps.d1Store.checkAndIncrementRateLimit({
            bucketKey: `forgot:${userIdNorm}`,
            nowMs,
            windowSeconds: cfg.rateLimitWindowSeconds,
            maxRequests: Math.min(5, cfg.rateLimitMaxRequests),
          });
          if (!rl.allowed) {
            return errorResponse('RATE_LIMITED', 'Too many recovery requests. Please wait before trying again.', 429);
          }

          const deliveryMode = String(env.OTP_DELIVERY_MODE || 'NOT_CONFIGURED').toUpperCase();
          if (deliveryMode === 'NOT_CONFIGURED') {
            // Honest Spark-Free behavior: do not pretend an OTP was delivered.
            return errorResponse(
              'BACKEND_UNAVAILABLE',
              'OTP delivery provider is NOT_CONFIGURED. Contact your Hospital Admin or Super Admin for a secure password reset.',
              503,
            );
          }

          // When a real provider is wired in the future, store hashed OTP only (never log rawOtp)
          const resolved = await deps.accountService.resolveAccountByUserId(userIdNorm);
          if (resolved) {
            const rawOtp = generateNumericOtp(6);
            await deps.d1Store.createResetOtp({
              userIdNorm,
              uid: resolved.uid,
              rawOtp,
              expiryMinutes: cfg.otpExpiryMinutes,
              maxAttempts: cfg.otpMaxAttempts,
              deliveryStatus: 'PENDING_DISPATCH',
              nowMs,
            });
          }
          return jsonResponse({ message: GENERIC_FORGOT_MSG, sessionRevoked: false });
        }

        // ---------------------------------------------------------------------
        // 6. POST /v1/auth/reset-password
        // ---------------------------------------------------------------------
        if (method === 'POST' && path === '/v1/auth/reset-password') {
          const parsed = await readJsonBody(request);
          if (parsed.error) return errorResponse('INVALID_INPUT', parsed.error, 400);
          const userIdNorm = normalizeUserId(parsed.data.userId);
          const code = String(parsed.data.verificationCode || '').trim();
          const newPassword = String(parsed.data.newPassword ?? '');
          const confirmPassword = String(parsed.data.confirmPassword ?? '');

          if (!isValidUserIdFormat(userIdNorm) || code.length < 4) {
            return errorResponse('OTP_INVALID_OR_EXPIRED', 'Enter a valid User ID and verification code.', 400);
          }
          const cfg = await deps.accountService.loadSecurityConfig(nowMs);
          const pwCheck = validatePasswordStrength(newPassword, confirmPassword, '', cfg.passwordMinLength);
          if (!pwCheck.valid) {
            return errorResponse('INVALID_INPUT', pwCheck.message, 400);
          }

          const verifiedOtp = await deps.d1Store.verifyAndConsumeResetOtp({ userIdNorm, rawCode: code, nowMs });
          if (!verifiedOtp.ok) {
            return errorResponse(verifiedOtp.code, verifiedOtp.message, 401, {
              attemptsRemaining: verifiedOtp.attemptsRemaining,
            });
          }

          await deps.identity.updateUser(verifiedOtp.uid, { password: newPassword });
          await deps.identity.revokeRefreshTokens(verifiedOtp.uid).catch(() => {});
          await deps.d1Store.setMustChangePassword(verifiedOtp.uid, false, nowMs);
          await deps.d1Store.revokeAllUserSessions(verifiedOtp.uid, 'PASSWORD_RESET', nowMs);

          return jsonResponse({
            message: 'Password reset completed. Please sign in with your new password.',
            sessionRevoked: true,
          });
        }

        // ---------------------------------------------------------------------
        // 7. POST /v1/auth/change-password
        // ---------------------------------------------------------------------
        if (method === 'POST' && path === '/v1/auth/change-password') {
          const bearer = getBearerToken(request);
          if (!bearer) return errorResponse('REAUTH_REQUIRED', 'Please sign in again before changing your password.', 401);
          let claims;
          try {
            claims = await deps.verifyIdToken(bearer);
          } catch {
            return errorResponse('REAUTH_REQUIRED', 'Session expired. Please sign in again.', 401);
          }

          const parsed = await readJsonBody(request);
          if (parsed.error) return errorResponse('INVALID_INPUT', parsed.error, 400);
          const currentPassword = String(parsed.data.currentPassword ?? '');
          const newPassword = String(parsed.data.newPassword ?? '');
          const confirmPassword = String(parsed.data.confirmPassword ?? '');

          if (!currentPassword) {
            return errorResponse('INVALID_INPUT', 'Current or temporary password is required.', 400);
          }
          const cfg = await deps.accountService.loadSecurityConfig(nowMs);
          const pwCheck = validatePasswordStrength(newPassword, confirmPassword, currentPassword, cfg.passwordMinLength);
          if (!pwCheck.valid) {
            return errorResponse('INVALID_INPUT', pwCheck.message, 400);
          }

          const userState = await deps.d1Store.getUserStateByUid(claims.sub);
          const userDoc = await deps.firestore.getDoc(`users/${claims.sub}`);
          const authEmail = userState?.auth_email || userDoc?.email;
          if (!authEmail) {
            return errorResponse('UNAUTHORIZED_ROLE', 'Account email binding not found.', 403);
          }

          // Re-authenticate current password via Firebase Identity Toolkit REST API
          try {
            await deps.identity.signInWithPassword(authEmail, currentPassword);
          } catch {
            return errorResponse('INVALID_CREDENTIALS', 'Current or temporary password is incorrect.', 401);
          }

          await deps.identity.updateUser(claims.sub, { password: newPassword });
          await deps.d1Store.setMustChangePassword(claims.sub, false, nowMs);
          await deps.d1Store.updateSessionMustChangePassword(claims.sub, false, nowMs);

          // Clear Firestore first-login flag where applicable
          const role = String(userDoc?.role || '').toUpperCase();
          const nowIso = new Date(nowMs);
          if (role === 'HOSPITAL_ADMIN' && userDoc?.hospitalId) {
            await deps.firestore
              .patchDoc(`hospitalAdminIndex/${userDoc.hospitalId}`, {
                mustChangePasswordOnFirstLogin: false,
                status: 'ACTIVE',
                updatedAt: nowIso,
              })
              .catch(() => {});
          } else if (role === 'HR_MANAGER' && userDoc?.hospitalId) {
            await deps.firestore
              .patchDoc(`hospitals/${userDoc.hospitalId}/hrAccounts/${claims.sub}`, {
                mustChangePasswordOnFirstLogin: false,
                status: 'ACTIVE',
                updatedAt: nowIso,
              })
              .catch(() => {});
          }

          return jsonResponse({
            message: 'Password updated successfully. Temporary password has been invalidated.',
            sessionRevoked: false,
          });
        }

        // ---------------------------------------------------------------------
        // Protected Provisioning Routes (Bearer ID token mandatory)
        // ---------------------------------------------------------------------
        const adminAccountMatch = path.match(/^\/v1\/admin\/hospitals\/([^/]+)\/admin-account$/);
        const adminStatusMatch = path.match(/^\/v1\/admin\/hospitals\/([^/]+)\/admin-status$/);
        const adminResetMatch = path.match(/^\/v1\/admin\/hospitals\/([^/]+)\/admin-reset$/);
        const hrCreateMatch = path.match(/^\/v1\/hospitals\/([^/]+)\/hr-accounts$/);
        const hrItemMatch = path.match(/^\/v1\/hospitals\/([^/]+)\/hr-accounts\/([^/]+)$/);
        const hrStatusMatch = path.match(/^\/v1\/hospitals\/([^/]+)\/hr-accounts\/([^/]+)\/status$/);
        const hrPermsMatch = path.match(/^\/v1\/hospitals\/([^/]+)\/hr-accounts\/([^/]+)\/permissions$/);
        const hrResetMatch = path.match(/^\/v1\/hospitals\/([^/]+)\/hr-accounts\/([^/]+)\/reset-password$/);
        const empCreateMatch = path.match(/^\/v1\/hospitals\/([^/]+)\/employees\/provision$/);
        const empActivateMatch = path.match(/^\/v1\/hospitals\/([^/]+)\/employees\/([^/]+)\/provision$/);

        const isProtectedProvisionRoute =
          adminAccountMatch ||
          adminStatusMatch ||
          adminResetMatch ||
          hrCreateMatch ||
          hrItemMatch ||
          hrStatusMatch ||
          hrPermsMatch ||
          hrResetMatch ||
          empCreateMatch ||
          empActivateMatch;

        if (isProtectedProvisionRoute) {
          const bearer = getBearerToken(request);
          if (!bearer) return errorResponse('REAUTH_REQUIRED', 'Authorization bearer token required.', 401);
          let claims;
          try {
            claims = await deps.verifyIdToken(bearer);
          } catch {
            return errorResponse('SESSION_EXPIRED', 'Invalid or expired ID token.', 401);
          }
          const callerUid = claims.sub;
          const parsed = await readJsonBody(request);
          if (parsed.error) return errorResponse('INVALID_INPUT', parsed.error, 400);

          if (method === 'POST' && adminAccountMatch) {
            const r = await deps.accountService.provisionHospitalAdmin({
              callerUid,
              hospitalId: adminAccountMatch[1],
              body: parsed.data,
              nowMs,
            });
            return jsonResponse(r.body, r.status);
          }
          if (method === 'PATCH' && adminStatusMatch) {
            const r = await deps.accountService.updateHospitalAdminStatus({
              callerUid,
              hospitalId: adminStatusMatch[1],
              body: parsed.data,
              nowMs,
            });
            return jsonResponse(r.body, r.status);
          }
          if (method === 'POST' && adminResetMatch) {
            const r = await deps.accountService.requestHospitalAdminReset({
              callerUid,
              hospitalId: adminResetMatch[1],
              body: parsed.data,
              nowMs,
            });
            return jsonResponse(r.body, r.status);
          }
          if (method === 'POST' && hrCreateMatch) {
            const r = await deps.accountService.createHrAccount({
              callerUid,
              hospitalId: hrCreateMatch[1],
              body: parsed.data,
              nowMs,
            });
            return jsonResponse(r.body, r.status);
          }
          if (method === 'PATCH' && hrItemMatch) {
            const r = await deps.accountService.updateHrAccount({
              callerUid,
              hospitalId: hrItemMatch[1],
              hrId: hrItemMatch[2],
              body: parsed.data,
              nowMs,
            });
            return jsonResponse(r.body, r.status);
          }
          if (method === 'PATCH' && hrStatusMatch) {
            const r = await deps.accountService.updateHrAccountStatus({
              callerUid,
              hospitalId: hrStatusMatch[1],
              hrId: hrStatusMatch[2],
              body: parsed.data,
              nowMs,
            });
            return jsonResponse(r.body, r.status);
          }
          if (method === 'PATCH' && hrPermsMatch) {
            const r = await deps.accountService.updateHrPermissions({
              callerUid,
              hospitalId: hrPermsMatch[1],
              hrId: hrPermsMatch[2],
              body: parsed.data,
              nowMs,
            });
            return jsonResponse(r.body, r.status);
          }
          if (method === 'POST' && hrResetMatch) {
            const r = await deps.accountService.requestHrPasswordReset({
              callerUid,
              hospitalId: hrResetMatch[1],
              hrId: hrResetMatch[2],
              nowMs,
            });
            return jsonResponse(r.body, r.status);
          }
          if (method === 'POST' && empCreateMatch) {
            const r = await deps.accountService.provisionEmployeeAccount({
              callerUid,
              hospitalId: empCreateMatch[1],
              employeeId: null,
              body: parsed.data,
              nowMs,
            });
            return jsonResponse(r.body, r.status);
          }
          if (method === 'POST' && empActivateMatch && isValidSafeId(empActivateMatch[2])) {
            const r = await deps.accountService.provisionEmployeeAccount({
              callerUid,
              hospitalId: empActivateMatch[1],
              employeeId: empActivateMatch[2],
              body: parsed.data,
              nowMs,
            });
            return jsonResponse(r.body, r.status);
          }
        }

        return errorResponse('NOT_FOUND', 'Route not found.', 404);
      } catch (err) {
        safeLog('worker_error', { path, method, error: String(err?.message || 'internal_error').slice(0, 200) });
        return errorResponse('BACKEND_UNAVAILABLE', 'Authentication service encountered an internal error.', 500);
      }
    },
  };
}

export default createWorkerHandler();
