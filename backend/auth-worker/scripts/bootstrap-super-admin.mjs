#!/usr/bin/env node
// MedStaff HRMS — Protected One-Time CLI Super Admin Bootstrap Script
// NEVER exposed as a public HTTP endpoint. DO NOT run automatically.
//
// Required environment variables (pass via shell / CI secret store, never commit):
//   FIREBASE_PROJECT_ID
//   FIREBASE_DATABASE_ID
//   FIREBASE_SERVICE_ACCOUNT_EMAIL
//   FIREBASE_PRIVATE_KEY            (PEM string; \n escapes are normalized)
//   FIREBASE_WEB_API_KEY
//   SUPER_ADMIN_USER_ID
//   SUPER_ADMIN_EMAIL
// Optional:
//   SUPER_ADMIN_DISPLAY_NAME        (defaults to "Super Admin")
//   BOOTSTRAP_CONFIRM=YES           (required safety guard against accidental runs)

import { normalizeEmail, normalizeUserId } from '../src/constants.mjs';
import { bootstrapSuperAdminOnce } from '../src/account-service.mjs';
import {
  FirebaseIdentityClient,
  FirestoreRestClient,
  getGoogleAccessToken,
} from '../src/firebase.mjs';

const REQUIRED_ENV = [
  'FIREBASE_PROJECT_ID',
  'FIREBASE_DATABASE_ID',
  'FIREBASE_SERVICE_ACCOUNT_EMAIL',
  'FIREBASE_PRIVATE_KEY',
  'FIREBASE_WEB_API_KEY',
  'SUPER_ADMIN_USER_ID',
  'SUPER_ADMIN_EMAIL',
];

function requireEnv() {
  const missing = REQUIRED_ENV.filter((key) => {
    const val = (process.env[key] || '').trim();
    return !val || val === 'NOT_CONFIGURED';
  });
  if (missing.length > 0) {
    console.error(
      `[bootstrap] Missing required environment variables: ${missing.join(', ')}`,
    );
    process.exit(1);
  }
  if (process.env.BOOTSTRAP_CONFIRM !== 'YES') {
    console.error(
      '[bootstrap] Aborted: set BOOTSTRAP_CONFIRM=YES explicitly to run one-time Super Admin creation.',
    );
    process.exit(1);
  }
}

async function main() {
  requireEnv();

  const projectId = process.env.FIREBASE_PROJECT_ID.trim();
  const databaseId = process.env.FIREBASE_DATABASE_ID.trim();
  const serviceAccountEmail = process.env.FIREBASE_SERVICE_ACCOUNT_EMAIL.trim();
  const privateKeyPem = process.env.FIREBASE_PRIVATE_KEY.replace(/\\n/g, '\n');
  const webApiKey = process.env.FIREBASE_WEB_API_KEY.trim();
  const userId = process.env.SUPER_ADMIN_USER_ID.trim();
  const email = process.env.SUPER_ADMIN_EMAIL.trim();
  const displayName = (process.env.SUPER_ADMIN_DISPLAY_NAME || 'Super Admin').trim();

  const getAccessToken = () =>
    getGoogleAccessToken({ serviceAccountEmail, privateKeyPem });

  const firestore = new FirestoreRestClient({
    projectId,
    databaseId,
    getAccessToken,
  });
  const identity = new FirebaseIdentityClient({
    projectId,
    webApiKey,
    getAccessToken,
  });

  // Note: Worker's D1 auth_user_state pointer is also populated lazily on first login ONLY if
  // resolved; because Super Admin is not in adminUserIdIndex/globalUserIdIndex, after running
  // this script insert the returned uid/userId/email row into D1 via wrangler d1 execute:
  //   INSERT INTO auth_user_state (uid, user_id_norm, auth_email, must_change_password, updated_at_ms)
  //   VALUES ('<UID>', '<USER_ID>', '<EMAIL>', 1, <EPOCH_MS>);
  const result = await bootstrapSuperAdminOnce({
    firestore,
    identity,
    d1Store: null,
    userId,
    email,
    displayName,
  });

  const sqlEscape = (value) => String(value).replace(/'/g, "''");
  const d1UserIdNorm = normalizeUserId(result.userId);
  const d1AuthEmail = normalizeEmail(result.email);
  const nowEpochMs = Date.now();
  const d1InsertSql =
    `INSERT INTO auth_user_state (uid, user_id_norm, auth_email, must_change_password, updated_at_ms)\n` +
    `VALUES ('${sqlEscape(result.uid)}', '${sqlEscape(d1UserIdNorm)}', '${sqlEscape(d1AuthEmail)}', 1, ${nowEpochMs});`;

  console.log('=== SUPER ADMIN BOOTSTRAPPED SUCCESSFULLY ===');
  console.log(`UID:                 ${result.uid}`);
  console.log(`User ID (uppercase): ${d1UserIdNorm}`);
  console.log(`Email (lowercase):   ${d1AuthEmail}`);
  console.log(`Initial Password:    ${result.initialPassword}`);
  console.log(`Must Change On Login: ${result.mustChangePassword}`);
  console.log('');
  console.log('=== MANUAL CLOUDFLARE D1 CONSOLE SQL (NOT EXECUTED AUTOMATICALLY) ===');
  console.log(d1InsertSql);
  console.log('');
  console.log('SECURITY NOTICE:');
  console.log('1. Save the initial password immediately and clear your terminal history.');
  console.log('2. Execute the SQL above in Cloudflare D1 Console for medstaff-auth-state.');
  console.log('   (user_id_norm MUST be UPPERCASE; auth_email MUST be lowercase.)');
  console.log('3. Sign in on Android and complete the forced password change immediately.');
  console.log('4. This script is permanently locked by /platformConfig/superAdminLock.');
}

main().catch((err) => {
  const code = err?.code || err?.message || 'BOOTSTRAP_FAILED';
  // Print only the error code/message; never dump env or key material.
  console.error(`[bootstrap] Failed: ${code}`);
  process.exit(1);
});
