// Web Crypto RS256 utilities for Cloudflare Workers Free (<10 ms CPU).
// Caches the imported service-account CryptoKey and Google public JWKS in isolate memory.

import { base64UrlDecodeToBytes, base64UrlDecodeToString, base64UrlEncode } from './constants.mjs';

const IDENTITY_TOOLKIT_AUD =
  'https://identitytoolkit.googleapis.com/google.identity.identitytoolkit.v1.IdentityToolkit';
const GOOGLE_OAUTH_TOKEN_URL = 'https://oauth2.googleapis.com/token';
const FIREBASE_PUBLIC_JWKS_URL =
  'https://www.googleapis.com/service_accounts/v1/jwk/securetoken@system.gserviceaccount.com';

const importedKeyCache = new Map();
let jwksCache = { keysByKid: new Map(), expiresAtMs: 0 };

function pemToArrayBuffer(pem) {
  const normalized = String(pem ?? '')
    .replace(/\\n/g, '\n')
    .replace(/-----BEGIN [A-Z0-9 ]+-----/g, '')
    .replace(/-----END [A-Z0-9 ]+-----/g, '')
    .replace(/\s+/g, '');
  if (!normalized) {
    throw new Error('Missing PKCS#8 private key content.');
  }
  const binary = atob(normalized);
  const bytes = new Uint8Array(binary.length);
  for (let i = 0; i < binary.length; i++) {
    bytes[i] = binary.charCodeAt(i);
  }
  return bytes.buffer;
}

export async function importServiceAccountPrivateKey(pem) {
  const keyId = String(pem ?? '').slice(-48);
  const cached = importedKeyCache.get(keyId);
  if (cached) return cached;

  const keyBuffer = pemToArrayBuffer(pem);
  const cryptoKey = await crypto.subtle.importKey(
    'pkcs8',
    keyBuffer,
    {
      name: 'RSASSA-PKCS1-v1_5',
      hash: 'SHA-256',
    },
    false,
    ['sign'],
  );
  importedKeyCache.set(keyId, cryptoKey);
  return cryptoKey;
}

export async function signRs256Jwt(privateKeyPem, payload, extraHeader = {}) {
  const cryptoKey = await importServiceAccountPrivateKey(privateKeyPem);
  const header = { alg: 'RS256', typ: 'JWT', ...extraHeader };
  const unsigned = `${base64UrlEncode(JSON.stringify(header))}.${base64UrlEncode(JSON.stringify(payload))}`;
  const sigBuf = await crypto.subtle.sign(
    { name: 'RSASSA-PKCS1-v1_5' },
    cryptoKey,
    new TextEncoder().encode(unsigned),
  );
  return `${unsigned}.${base64UrlEncode(new Uint8Array(sigBuf))}`;
}

export async function createFirebaseCustomToken({
  serviceAccountEmail,
  privateKeyPem,
  uid,
  claims = null,
  nowSec = Math.floor(Date.now() / 1000),
}) {
  if (!serviceAccountEmail || !privateKeyPem || !uid) {
    throw new Error('Missing parameters for Firebase Custom Token signing.');
  }
  const payload = {
    iss: serviceAccountEmail,
    sub: serviceAccountEmail,
    aud: IDENTITY_TOOLKIT_AUD,
    iat: nowSec,
    exp: nowSec + 3600, // Firebase hard cap: 1 hour
    uid,
  };
  if (claims && typeof claims === 'object' && Object.keys(claims).length > 0) {
    const serialized = JSON.stringify(claims);
    if (serialized.length > 1000) {
      throw new Error('Custom token claims exceed Firebase 1000-byte limit.');
    }
    payload.claims = claims;
  }
  return signRs256Jwt(privateKeyPem, payload);
}

export async function createGoogleOAuthAssertion({
  serviceAccountEmail,
  privateKeyPem,
  scope = 'https://www.googleapis.com/auth/datastore https://www.googleapis.com/auth/identitytoolkit',
  nowSec = Math.floor(Date.now() / 1000),
}) {
  const payload = {
    iss: serviceAccountEmail,
    scope,
    aud: GOOGLE_OAUTH_TOKEN_URL,
    iat: nowSec,
    exp: nowSec + 3600,
  };
  return signRs256Jwt(privateKeyPem, payload);
}

async function fetchFirebaseJwks(fetchImpl = fetch) {
  const now = Date.now();
  if (jwksCache.expiresAtMs > now && jwksCache.keysByKid.size > 0) {
    return jwksCache.keysByKid;
  }
  const res = await fetchImpl(FIREBASE_PUBLIC_JWKS_URL, { method: 'GET' });
  if (!res.ok) {
    throw new Error(`Unable to fetch Firebase public keys (HTTP ${res.status}).`);
  }
  const body = await res.json();
  const keys = Array.isArray(body?.keys) ? body.keys : [];
  const map = new Map();
  for (const jwk of keys) {
    if (!jwk?.kid || jwk.kty !== 'RSA') continue;
    const imported = await crypto.subtle.importKey(
      'jwk',
      jwk,
      { name: 'RSASSA-PKCS1-v1_5', hash: 'SHA-256' },
      false,
      ['verify'],
    );
    map.set(jwk.kid, imported);
  }
  const cacheControl = res.headers.get('cache-control') || '';
  const maxAgeMatch = cacheControl.match(/max-age=(\d+)/i);
  const ttlMs = maxAgeMatch ? Math.max(300, Number(maxAgeMatch[1])) * 1000 : 3600 * 1000;
  jwksCache = { keysByKid: map, expiresAtMs: now + ttlMs };
  return map;
}

export async function verifyFirebaseIdToken({
  idToken,
  projectId,
  fetchImpl = fetch,
  customKeyResolver = null,
  nowSec = Math.floor(Date.now() / 1000),
}) {
  if (!idToken || typeof idToken !== 'string') {
    throw new Error('Missing bearer ID token.');
  }
  const parts = idToken.split('.');
  if (parts.length !== 3) {
    throw new Error('Malformed Firebase ID token.');
  }
  const [rawHeader, rawPayload, rawSig] = parts;
  let header;
  let payload;
  try {
    header = JSON.parse(base64UrlDecodeToString(rawHeader));
    payload = JSON.parse(base64UrlDecodeToString(rawPayload));
  } catch {
    throw new Error('Invalid Firebase ID token encoding.');
  }
  if (header.alg !== 'RS256' || !header.kid) {
    throw new Error('Unsupported Firebase ID token header.');
  }

  const expectedIssuer = `https://securetoken.google.com/${projectId}`;
  if (payload.iss !== expectedIssuer) throw new Error('Invalid token issuer.');
  if (payload.aud !== projectId) throw new Error('Invalid token audience.');
  if (!payload.sub || typeof payload.sub !== 'string' || payload.sub.length > 128) {
    throw new Error('Invalid token subject.');
  }
  if (typeof payload.exp !== 'number' || payload.exp <= nowSec) {
    throw new Error('Firebase ID token has expired.');
  }
  if (typeof payload.iat !== 'number' || payload.iat > nowSec + 300) {
    throw new Error('Firebase ID token issued in the future.');
  }

  const verifyKey = customKeyResolver
    ? await customKeyResolver(header.kid)
    : (await fetchFirebaseJwks(fetchImpl)).get(header.kid);
  if (!verifyKey) {
    throw new Error('Unknown Firebase ID token signing key.');
  }

  const signedData = new TextEncoder().encode(`${rawHeader}.${rawPayload}`);
  const signatureBytes = base64UrlDecodeToBytes(rawSig);
  const ok = await crypto.subtle.verify(
    { name: 'RSASSA-PKCS1-v1_5' },
    verifyKey,
    signatureBytes,
    signedData,
  );
  if (!ok) {
    throw new Error('Firebase ID token signature verification failed.');
  }
  return payload;
}

export function clearCryptoCachesForTests() {
  importedKeyCache.clear();
  jwksCache = { keysByKid: new Map(), expiresAtMs: 0 };
}
