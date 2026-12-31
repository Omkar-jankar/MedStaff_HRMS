# MedStaff HRMS — Auth Worker (Cloudflare Workers Free + D1 Free)

Zero-dependency HTTPS authentication & account-provisioning backend designed for a **₹0/month** budget:
- **Cloudflare Workers Free** (HTTPS API, Web Crypto RS256 custom tokens)
- **Cloudflare D1 Free** (runtime state only: sessions, hashed refresh tokens, lockouts, rate limits, hashed reset OTPs, minimal `uid <-> user_id_norm` pointer)
- **Firebase Spark Free** (Identity Toolkit REST API for password verification/management + named Firestore DB as the single source of truth for users, roles, hospitals, subscriptions, HR permissions, and employees)

No HRMS business data or plaintext passwords are stored in D1. No Blaze plan or paid service is required.

## Status
- **Code & local automated tests**: Ready in this folder.
- **Deployment**: **NOT deployed yet.**
- **Android `AUTH_BACKEND_BASE_URL`**: Intentionally kept as `NOT_CONFIGURED`.
- **OTP delivery (`OTP_DELIVERY_MODE`)**: Intentionally `NOT_CONFIGURED` (`POST /v1/auth/forgot-password` returns honest `503` instead of pretending delivery succeeded).

## API Routes
### Auth (`/v1/auth/*`)
- `GET /health`
- `POST /v1/auth/login`
- `POST /v1/auth/logout`
- `POST /v1/auth/refresh`
- `GET /v1/auth/me?sessionId=...`
- `POST /v1/auth/forgot-password`
- `POST /v1/auth/reset-password`
- `POST /v1/auth/change-password`

### Hospital Admin Provisioning (Super Admin Bearer ID token)
- `POST /v1/admin/hospitals/{hospitalId}/admin-account`
- `PATCH /v1/admin/hospitals/{hospitalId}/admin-status`
- `POST /v1/admin/hospitals/{hospitalId}/admin-reset`

### HR Manager Provisioning (Target Hospital Admin Bearer ID token)
- `POST /v1/hospitals/{hospitalId}/hr-accounts` (writes doc ID = `authUid`, field `authUid = authUid`, all 63 permissions defaulting to `false`)
- `PATCH /v1/hospitals/{hospitalId}/hr-accounts/{hrId}`
- `PATCH /v1/hospitals/{hospitalId}/hr-accounts/{hrId}/status`
- `PATCH /v1/hospitals/{hospitalId}/hr-accounts/{hrId}/permissions`
- `POST /v1/hospitals/{hospitalId}/hr-accounts/{hrId}/reset-password`

### Employee Provisioning (Hospital Admin or HR with `employeeProfileMgmt`)
- `POST /v1/hospitals/{hospitalId}/employees/provision`
- `POST /v1/hospitals/{hospitalId}/employees/{employeeId}/provision` (activates existing `PENDING_BACKEND` record)

> **No public Super Admin bootstrap endpoint exists.** Use `scripts/bootstrap-super-admin.mjs` once from a trusted operator terminal.

## Manual Deployment Checklist (When Approved)
1. Authenticate Wrangler with a Cloudflare Free account:
   ```bash
   npx wrangler login
   ```
2. Create the D1 Free database and paste the returned `database_id` into `wrangler.toml`:
   ```bash
   npx wrangler d1 create medstaff-auth-state
   npx wrangler d1 execute medstaff-auth-state --remote --file=migrations/0001_auth_runtime_state.sql
   ```
3. Configure Worker secrets (never commit these values):
   ```bash
   npx wrangler secret put FIREBASE_SERVICE_ACCOUNT_EMAIL
   npx wrangler secret put FIREBASE_PRIVATE_KEY
   npx wrangler secret put FIREBASE_WEB_API_KEY
   ```
   (Ensure the service account has `roles/firebaseauth.admin` and `roles/datastore.user` scoped strictly to project `gen-lang-client-0733329842`.)
4. Deploy Worker:
   ```bash
   npx wrangler deploy
   ```
5. Bootstrap Super Admin **once** from a trusted environment (e.g., Google Cloud Shell):
   ```bash
   BOOTSTRAP_CONFIRM=YES \
   FIREBASE_PROJECT_ID=gen-lang-client-0733329842 \
   FIREBASE_DATABASE_ID=ai-studio-android-medstaff-c1fce70a-8d53-4d75-a73d-6c4ab59f393a \
   FIREBASE_SERVICE_ACCOUNT_EMAIL=... \
   FIREBASE_PRIVATE_KEY="$(cat service-account-private-key.pem)" \
   FIREBASE_WEB_API_KEY=... \
   SUPER_ADMIN_USER_ID=omkarjankar1010@gmail.com \
   SUPER_ADMIN_EMAIL=omkarjankar1010@gmail.com \
   node scripts/bootstrap-super-admin.mjs
   ```
   The script does **not** write to D1 automatically. Copy the printed `INSERT INTO auth_user_state` SQL statement and execute it manually in **Cloudflare Dashboard → D1 → `medstaff-auth-state` → Console**:
   - `user_id_norm` **MUST be UPPERCASE** (e.g., `'OMKARJANKAR1010@GMAIL.COM'`), matching `normalizeUserId()` lookup.
   - `auth_email` **MUST be lowercase** (e.g., `'omkarjankar1010@gmail.com'`), matching Firebase Authentication.
   - Storing lowercase in `user_id_norm` will cause login lookups to fail with `401`.
6. Set `AUTH_BACKEND_BASE_URL` in the Android AI Studio Secrets panel to the deployed `https://...workers.dev` URL and test real login on an Android device.

## Local Tests
```bash
node --test tests/auth-worker.test.mjs
```
Tests run against real `node:sqlite` loaded with `migrations/0001_auth_runtime_state.sql` and real Web Crypto RS256 signing/verification, with **mocked** Firebase Auth & Firestore REST responses.
