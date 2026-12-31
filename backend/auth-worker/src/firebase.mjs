// Zero-dependency Firebase Identity Toolkit & Named Firestore v1 REST clients
// compatible with Cloudflare Workers Free & Firebase Spark Free (no Blaze / no Admin SDK).

import { createGoogleOAuthAssertion } from './crypto.mjs';

const IDENTITY_TOOLKIT_BASE = 'https://identitytoolkit.googleapis.com/v1';
const OAUTH_TOKEN_URL = 'https://oauth2.googleapis.com/token';

const accessTokenCache = new Map();

export function clearAccessTokenCacheForTests() {
  accessTokenCache.clear();
}

export async function getGoogleAccessToken({
  serviceAccountEmail,
  privateKeyPem,
  fetchImpl = fetch,
}) {
  const cacheKey = String(serviceAccountEmail ?? '');
  const nowSec = Math.floor(Date.now() / 1000);
  const cached = accessTokenCache.get(cacheKey);
  if (cached && cached.expiresAtSec > nowSec + 60) {
    return cached.token;
  }

  const assertion = await createGoogleOAuthAssertion({
    serviceAccountEmail,
    privateKeyPem,
    nowSec,
  });

  const body = new URLSearchParams({
    grant_type: 'urn:ietf:params:oauth:grant-type:jwt-bearer',
    assertion,
  });

  const res = await fetchImpl(OAUTH_TOKEN_URL, {
    method: 'POST',
    headers: { 'content-type': 'application/x-www-form-urlencoded' },
    body: body.toString(),
  });
  if (!res.ok) {
    throw new Error(`Google OAuth2 token exchange failed (HTTP ${res.status}).`);
  }
  const json = await res.json();
  if (!json.access_token) {
    throw new Error('Google OAuth2 response omitted access_token.');
  }
  const expiresIn = Math.max(120, Number(json.expires_in) || 3600);
  accessTokenCache.set(cacheKey, {
    token: json.access_token,
    expiresAtSec: nowSec + expiresIn,
  });
  return json.access_token;
}

// -----------------------------------------------------------------------------
// Firestore v1 REST Value Codec
// -----------------------------------------------------------------------------
export function toFirestoreValue(value) {
  if (value === null || value === undefined) return { nullValue: null };
  if (value instanceof Date) return { timestampValue: value.toISOString() };
  if (typeof value === 'boolean') return { booleanValue: value };
  if (typeof value === 'number') {
    if (Number.isInteger(value)) return { integerValue: String(value) };
    return { doubleValue: value };
  }
  if (typeof value === 'string') return { stringValue: value };
  if (Array.isArray(value)) {
    return { arrayValue: { values: value.map(toFirestoreValue) } };
  }
  if (typeof value === 'object') {
    if (value.__serverTimestamp === true) {
      return { timestampValue: new Date().toISOString() };
    }
    const fields = {};
    for (const [k, v] of Object.entries(value)) {
      fields[k] = toFirestoreValue(v);
    }
    return { mapValue: { fields } };
  }
  return { stringValue: String(value) };
}

export function fromFirestoreValue(val) {
  if (!val || typeof val !== 'object') return null;
  if ('nullValue' in val) return null;
  if ('booleanValue' in val) return val.booleanValue;
  if ('integerValue' in val) return Number(val.integerValue);
  if ('doubleValue' in val) return Number(val.doubleValue);
  if ('stringValue' in val) return val.stringValue;
  if ('timestampValue' in val) return new Date(val.timestampValue).getTime();
  if ('arrayValue' in val) {
    const arr = Array.isArray(val.arrayValue?.values) ? val.arrayValue.values : [];
    return arr.map(fromFirestoreValue);
  }
  if ('mapValue' in val) {
    const fields = val.mapValue?.fields || {};
    const out = {};
    for (const [k, v] of Object.entries(fields)) {
      out[k] = fromFirestoreValue(v);
    }
    return out;
  }
  return null;
}

export function decodeFirestoreDocument(doc) {
  if (!doc?.fields) return null;
  const out = {};
  for (const [k, v] of Object.entries(doc.fields)) {
    out[k] = fromFirestoreValue(v);
  }
  if (typeof doc.name === 'string') {
    const parts = doc.name.split('/');
    out.__id = parts[parts.length - 1];
    out.__name = doc.name;
  }
  return out;
}

function encodeFields(obj) {
  const fields = {};
  for (const [k, v] of Object.entries(obj || {})) {
    fields[k] = toFirestoreValue(v);
  }
  return fields;
}

export class FirestoreRestClient {
  constructor({ projectId, databaseId, getAccessToken, fetchImpl = fetch }) {
    this.projectId = projectId;
    this.databaseId = databaseId;
    this.getAccessToken = getAccessToken;
    this.fetchImpl = fetchImpl;
    this.docRoot = `projects/${encodeURIComponent(projectId)}/databases/${encodeURIComponent(databaseId)}/documents`;
    this.baseUrl = `https://firestore.googleapis.com/v1/${this.docRoot}`;
  }

  async _headers() {
    const token = await this.getAccessToken();
    return {
      authorization: `Bearer ${token}`,
      'content-type': 'application/json; charset=utf-8',
    };
  }

  async getDoc(docPath) {
    const clean = String(docPath).replace(/^\/+/, '');
    const res = await this.fetchImpl(`${this.baseUrl}/${clean}`, {
      method: 'GET',
      headers: await this._headers(),
    });
    if (res.status === 404) return null;
    if (!res.ok) {
      throw new Error(`Firestore GET failed (${clean}): HTTP ${res.status}`);
    }
    return decodeFirestoreDocument(await res.json());
  }

  async setDoc(docPath, data) {
    const clean = String(docPath).replace(/^\/+/, '');
    const res = await this.fetchImpl(`${this.baseUrl}/${clean}`, {
      method: 'PATCH',
      headers: await this._headers(),
      body: JSON.stringify({ fields: encodeFields(data) }),
    });
    if (!res.ok) {
      throw new Error(`Firestore SET failed (${clean}): HTTP ${res.status}`);
    }
    return decodeFirestoreDocument(await res.json());
  }

  async createDocIfAbsent(docPath, data) {
    const clean = String(docPath).replace(/^\/+/, '');
    const res = await this.fetchImpl(
      `${this.baseUrl}/${clean}?currentDocument.exists=false`,
      {
        method: 'PATCH',
        headers: await this._headers(),
        body: JSON.stringify({ fields: encodeFields(data) }),
      },
    );
    if (res.status === 409 || res.status === 412) {
      const err = new Error('DOCUMENT_ALREADY_EXISTS');
      err.code = 'ALREADY_EXISTS';
      throw err;
    }
    if (!res.ok) {
      throw new Error(`Firestore CREATE failed (${clean}): HTTP ${res.status}`);
    }
    return decodeFirestoreDocument(await res.json());
  }

  async patchDoc(docPath, data) {
    const clean = String(docPath).replace(/^\/+/, '');
    const keys = Object.keys(data || {});
    if (keys.length === 0) return this.getDoc(clean);
    const params = new URLSearchParams();
    for (const k of keys) {
      params.append('updateMask.fieldPaths', k);
    }
    const res = await this.fetchImpl(`${this.baseUrl}/${clean}?${params.toString()}`, {
      method: 'PATCH',
      headers: await this._headers(),
      body: JSON.stringify({ fields: encodeFields(data) }),
    });
    if (!res.ok) {
      throw new Error(`Firestore PATCH failed (${clean}): HTTP ${res.status}`);
    }
    return decodeFirestoreDocument(await res.json());
  }

  async runQuery(parentCollectionPath, field, value, limit = 1) {
    const segments = String(parentCollectionPath).replace(/^\/+/, '').split('/');
    const collectionId = segments.pop();
    const parentSuffix = segments.length > 0 ? `/${segments.join('/')}` : '';
    const url = `https://firestore.googleapis.com/v1/${this.docRoot}${parentSuffix}:runQuery`;
    const body = {
      structuredQuery: {
        from: [{ collectionId }],
        where: {
          fieldFilter: {
            field: { fieldPath: field },
            op: 'EQUAL',
            value: toFirestoreValue(value),
          },
        },
        limit,
      },
    };
    const res = await this.fetchImpl(url, {
      method: 'POST',
      headers: await this._headers(),
      body: JSON.stringify(body),
    });
    if (!res.ok) {
      throw new Error(`Firestore query failed (${collectionId}): HTTP ${res.status}`);
    }
    const rows = await res.json();
    if (!Array.isArray(rows)) return [];
    return rows.filter((r) => r?.document).map((r) => decodeFirestoreDocument(r.document));
  }

  async commitWrites(writes) {
    const url = `https://firestore.googleapis.com/v1/${this.docRoot.replace(/\/documents$/, '')}/documents:commit`;
    const formatted = writes.map((w) => {
      const name = `${this.docRoot}/${String(w.path).replace(/^\/+/, '')}`;
      if (w.type === 'delete') return { delete: name };
      const writeObj = {
        update: { name, fields: encodeFields(w.data) },
      };
      if (w.updateMask && w.updateMask.length > 0) {
        writeObj.updateMask = { fieldPaths: w.updateMask };
      }
      if (w.exists === false) {
        writeObj.currentDocument = { exists: false };
      } else if (w.exists === true) {
        writeObj.currentDocument = { exists: true };
      }
      return writeObj;
    });

    const res = await this.fetchImpl(url, {
      method: 'POST',
      headers: await this._headers(),
      body: JSON.stringify({ writes: formatted }),
    });
    if (res.status === 409 || res.status === 412) {
      const err = new Error('PRECONDITION_FAILED');
      err.code = 'ALREADY_EXISTS';
      throw err;
    }
    if (!res.ok) {
      throw new Error(`Firestore commit failed: HTTP ${res.status}`);
    }
    return res.json();
  }
}

// -----------------------------------------------------------------------------
// Firebase Auth Identity Toolkit REST API Client (Spark Free — managed scrypt)
// -----------------------------------------------------------------------------
export class FirebaseIdentityClient {
  constructor({ projectId, webApiKey, getAccessToken, fetchImpl = fetch }) {
    this.projectId = projectId;
    this.webApiKey = webApiKey;
    this.getAccessToken = getAccessToken;
    this.fetchImpl = fetchImpl;
  }

  async _adminPost(endpoint, payload) {
    const token = await this.getAccessToken();
    const res = await this.fetchImpl(
      `${IDENTITY_TOOLKIT_BASE}/projects/${encodeURIComponent(this.projectId)}/${endpoint}`,
      {
        method: 'POST',
        headers: {
          authorization: `Bearer ${token}`,
          'content-type': 'application/json; charset=utf-8',
        },
        body: JSON.stringify(payload),
      },
    );
    const json = await res.json().catch(() => ({}));
    if (!res.ok) {
      const errMsg = json?.error?.message || `HTTP_${res.status}`;
      const err = new Error(errMsg);
      err.firebaseCode = errMsg;
      err.status = res.status;
      throw err;
    }
    return json;
  }

  async signInWithPassword(email, password) {
    if (!this.webApiKey) {
      throw new Error('FIREBASE_WEB_API_KEY is not configured.');
    }
    const res = await this.fetchImpl(
      `${IDENTITY_TOOLKIT_BASE}/accounts:signInWithPassword?key=${encodeURIComponent(this.webApiKey)}`,
      {
        method: 'POST',
        headers: { 'content-type': 'application/json; charset=utf-8' },
        body: JSON.stringify({
          email,
          password,
          returnSecureToken: true,
        }),
      },
    );
    const json = await res.json().catch(() => ({}));
    if (!res.ok) {
      const errMsg = String(json?.error?.message || 'INVALID_LOGIN_CREDENTIALS');
      const err = new Error(errMsg);
      err.firebaseCode = errMsg;
      err.status = res.status;
      throw err;
    }
    return {
      uid: json.localId,
      email: json.email,
      idToken: json.idToken,
    };
  }

  async createUser({ email, password, displayName, disabled = false }) {
    const json = await this._adminPost('accounts', {
      email,
      password,
      displayName,
      disabled,
      emailVerified: false,
    });
    return { uid: json.localId, email: json.email || email };
  }

  async updateUser(uid, updates) {
    const payload = { localId: uid };
    if (updates.email !== undefined) payload.email = updates.email;
    if (updates.password !== undefined) payload.password = updates.password;
    if (updates.displayName !== undefined) payload.displayName = updates.displayName;
    if (updates.disabled !== undefined) payload.disableUser = Boolean(updates.disabled);
    if (updates.validSince !== undefined) payload.validSince = String(updates.validSince);
    return this._adminPost('accounts:update', payload);
  }

  async deleteUser(uid) {
    return this._adminPost('accounts:delete', { localId: uid });
  }

  async lookupUserByUid(uid) {
    const json = await this._adminPost('accounts:lookup', { localId: [uid] });
    return Array.isArray(json.users) && json.users.length > 0 ? json.users[0] : null;
  }

  async lookupUserByEmail(email) {
    const json = await this._adminPost('accounts:lookup', { email: [email] });
    return Array.isArray(json.users) && json.users.length > 0 ? json.users[0] : null;
  }

  async revokeRefreshTokens(uid) {
    const validSince = Math.floor(Date.now() / 1000);
    return this.updateUser(uid, { validSince });
  }
}
