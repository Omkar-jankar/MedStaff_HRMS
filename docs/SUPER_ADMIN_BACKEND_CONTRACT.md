# Trusted Super Admin Authentication Backend Contract (No Blaze Required)

This document defines the HTTPS API contract expected by the Android client (`SuperAdminAuthBackendClient`) when `AUTH_BACKEND_BASE_URL` is configured via the AI Studio **Secrets** panel.

No Firebase Blaze plan or Cloud Functions deployment is enabled by this project. You can host this lightweight service on any free-tier HTTPS runtime (or use the provisioned **Google Sign-In via Credential Manager** flow immediately with `/superAdmins/{uid}`).

## Security Requirements (Server-Side)

1. **Password Hashing:** Use `Argon2id` (recommended) or `PBKDF2-HMAC-SHA256` (>= 600,000 iterations) with a unique 16-byte cryptographic random salt per account. Never store or log plain-text passwords.
2. **Single Super Admin Lock (Atomic Transaction):**
   - Execute bootstrap inside a Firestore transaction checking `/platformConfig/superAdminLock`.
   - If `initialized == true`, reject with `409 Conflict` (`BOOTSTRAP_ALREADY_LOCKED`).
   - Otherwise create `/superAdmins/{uid}` (`active: true`), `/users/{uid}` (`role: "SUPER_ADMIN"`), and `/platformConfig/superAdminLock` (`initialized: true`) atomically, plus a `BOOTSTRAP_LOCKED` entry in `/platformAuditLogs`.
   - Never expose public registration endpoints; require a one-time server environment token (`BOOTSTRAP_TOKEN`) stored strictly on the server.
3. **Rate Limiting & Account Lockout:**
   - Limit login requests per IP and per User ID.
   - Lock account for 15 minutes after 5 consecutive invalid attempts and write an `ACCOUNT_LOCKED` event to `/platformAuditLogs` + a `HIGH` alert to `/securityAlerts`.
4. **Secure Session Tokens:**
   - Return a short-lived signed Firebase Custom Token (or opaque session token) with `expiresInSeconds` (recommended `1800` = 30 minutes).
   - Never return password hashes, salts, or stack traces.

## Endpoints

### `GET /v1/auth/bootstrap-status`
Returns whether the single Super Admin account has been initialized and locked.
```json
{
  "initialized": true,
  "locked": true
}
```

### `POST /v1/auth/super-admin/login`
Request:
```json
{
  "userId": "entered-user-id",
  "password": "entered-password",
  "deviceInfo": "android"
}
```
Success (`200 OK`):
```json
{
  "uid": "firebase-uid",
  "customToken": "eyJ...",
  "sessionId": "sess_...",
  "displayName": "Platform Super Admin",
  "expiresInSeconds": 1800
}
```
Errors:
- `401 Unauthorized` `{ "code": "INVALID_CREDENTIALS", "attemptsRemaining": 4, "message": "Invalid User ID or password." }`
- `403 Forbidden` `{ "code": "ACCOUNT_INACTIVE", "message": "This Super Admin account is inactive." }`
- `429 Too Many Requests` `{ "code": "ACCOUNT_LOCKED", "retryAfterSeconds": 900, "message": "Account temporarily locked due to repeated failed attempts." }`

### `POST /v1/auth/super-admin/recovery-request`
Triggers an out-of-band secure recovery workflow (never reveals whether the User ID exists).
```json
{
  "userId": "entered-user-id"
}
```
Response (`202 Accepted`):
```json
{
  "accepted": true,
  "message": "If the account exists, recovery instructions have been dispatched to the verified recovery channel."
}
```

### `POST /v1/auth/super-admin/logout`
Header: `Authorization: Bearer <idToken>`
Revokes active session in `/superAdminSessions/{sessionId}` and records `LOGOUT` in `/platformAuditLogs`.

## One-Time Provisioning via Firebase Console (Google Sign-In Path)
To use the built-in Google Sign-In flow immediately without hosting a separate backend:
1. Sign in once with the intended Super Admin Google account inside the app to obtain its Firebase Auth `UID`.
2. In Firebase Console → Firestore database (`ai-studio-android-medstaff-c1fce70a-8d53-4d75-a73d-6c4ab59f393a`), create:
   - `/superAdmins/{UID}` with `{ uid: "<UID>", active: true, createdAt: <serverTimestamp> }`
   - `/platformConfig/superAdminLock` with `{ initialized: true, superAdminUid: "<UID>", bootstrapMethod: "SERVER_CONSOLE", lockedAt: <serverTimestamp> }`
   - `/users/{UID}` with `{ uid: "<UID>", email: "<email>", displayName: "<name>", role: "SUPER_ADMIN", preferredLanguage: "en", active: true, createdAt: <timestamp>, updatedAt: <timestamp> }`
3. Security rules permanently block any client from modifying `/superAdmins` or `/platformConfig/superAdminLock`.

## Phase 3: Hospital Admin Provisioning Endpoints (Super Admin Bearer Token Required)

All endpoints below MUST verify `Authorization: Bearer <Firebase ID Token>`, confirm `/superAdmins/{uid}.active == true`, and enforce that the target hospital exists and has no duplicate initial admin.

### `POST /v1/admin/hospitals/{hospitalId}/admin-account`
Creates the single initial Hospital Admin credential securely (Argon2id/PBKDF2 or Firebase Admin Auth `createUser`), sets custom claims `{ role: "HOSPITAL_ADMIN", hospitalId, mustChangePassword: true }`, writes `/users/{adminUid}`, and records `HOSPITAL_ADMIN_CREATED` in audit logs. Never returns password hashes.
```json
{
  "fullName": "Dr. Anita Deshmukh",
  "mobile": "9876543210",
  "email": "admin@hospital.org",
  "userId": "HADM-8F4K2M-R7Q2",
  "temporaryPassword": "<generated-on-submit>",
  "forcePasswordChange": true
}
```
Response (`201 Created`):
```json
{
  "adminUid": "firebase-admin-uid",
  "status": "ACTIVE",
  "message": "Hospital Admin account created with mandatory first-login password change."
}
```

### `PATCH /v1/admin/hospitals/{hospitalId}/admin-status`
Activates or deactivates the Hospital Admin account and revokes refresh tokens when disabled or when a hospital is inactivated/suspended.
```json
{
  "adminUid": "firebase-admin-uid",
  "active": false,
  "reason": "HOSPITAL_SUSPENDED"
}
```

### `POST /v1/admin/hospitals/{hospitalId}/admin-reset`
Invalidates active sessions, sets `mustChangePassword: true`, and dispatches a secure password reset link/challenge (never exposes passwords).
```json
{
  "adminUid": "firebase-admin-uid",
  "email": "admin@hospital.org"
}
```

## Phase 4: Subscription Expiry Scheduler & Automated Notifications (`PENDING_BACKEND`)

Because MedStaff HRMS operates on the **Firebase Spark Free Plan** without Cloud Functions or Blaze billing:
- Firestore Security Rules already enforce server-authoritative expiry (`request.time < subscriptionExpiryAt`) on every protected tenant read/write immediately.
- Automated background expiry transitions and scheduled FCM expiry reminders require an external trusted backend/scheduler.
- Until configured via `AUTH_BACKEND_BASE_URL`, the Super Admin uses the manual **Refresh Expiry Status** action in the Subscription Console.

### Optional Backend Endpoints (`Authorization: Bearer <Super Admin ID Token>` or Cron Secret)
- `POST /v1/admin/subscriptions/sweep-expiry` — Scans active/trial subscriptions where `expiryAt <= serverTime`, transitions status to `EXPIRED`, updates `/hospitals/{hospitalId}.subscriptionStatus`, writes immutable entries to `/hospitals/{hospitalId}/subscriptionHistory` and `/platformAuditLogs`, and dispatches configurable warning notifications (e.g., 30/15/7/3/1 days).
- `POST /v1/admin/hospitals/{hospitalId}/subscriptions/{subscriptionId}/notify-expiry` — Sends an FCM/email reminder for upcoming expiry when a notification transport is configured.

---

## Phase 5: Unified Role-Based Authentication Backend Contract (`AUTH_BACKEND_BASE_URL`)

All four roles (**Super Admin**, **Hospital Admin**, **HR Manager**, **Employee**) share one TLS-only authentication backend contract. No passwords, OTPs, reset tokens, or raw refresh tokens may ever be stored in Firestore or Android plain preferences.

### Mandatory Server-Side Guarantees
1. **TLS Only:** Reject non-HTTPS requests. Android client strictly rejects empty, `NOT_CONFIGURED`, or `http://` URLs.
2. **Password Hashing:** `Argon2id` (recommended) or `PBKDF2-HMAC-SHA256` (>= 600,000 iterations) with unique per-account cryptographic salt.
3. **Case-Insensitive User ID Normalization:** Normalize User IDs (trim, remove whitespace, uppercase canonically) before lookup and uniqueness enforcement.
4. **Authoritative Account & Tenant Verification:** Never trust client-supplied `role` or `hospitalId`. Verify user `accountStatus`, `role`, `hospitalId`, `hospitalStatus`, Phase 4 `subscriptionStatus` (using server clock), and `employmentStatus` (for Employees).
5. **Configurable Lockout & Rate Limiting:** Read `/platformSettings/authSecurityConfig` (`maxFailedLoginAttempts`, `lockoutDurationMinutes`, `sessionTimeoutMinutes`, `refreshTokenTtlDays`, `rateLimitWindowSeconds`, `rateLimitMaxRequests`, `otpExpiryMinutes`, `otpMaxAttempts`, `passwordMinLength`, `googleSignInEnabled`).
6. **Non-Enumerating Recovery:** `POST /v1/auth/forgot-password` must ALWAYS return `202 Accepted` with the same generic message regardless of whether the User ID exists. Never return or log OTPs or reset tokens.
7. **Immutable Audit Logs:** Record `LOGIN_SUCCESS`, `LOGIN_FAILED`, `ACCOUNT_LOCKED`, `LOGOUT`, `SESSION_REVOKED`, `TOKEN_REFRESHED`, `PASSWORD_CHANGED`, `PASSWORD_RESET_COMPLETED`, `UNAUTHORIZED_ACCESS`, and `SUSPICIOUS_ACTIVITY_DETECTED` with `timestamp`, `actorUid`, `role`, `hospitalId`, `deviceReference`, and `sessionId`. Never log passwords, OTPs, or tokens.

### Required Endpoints

#### `POST /v1/auth/login`
Request:
```json
{
  "userId": "HADM-8F4K2M-R7Q2",
  "password": "<entered-password>",
  "deviceReference": "dev_9f8a...",
  "platform": "android"
}
```
Response (`200 OK`):
```json
{
  "uid": "firebase-uid",
  "customToken": "eyJ...",
  "sessionId": "sess_...",
  "refreshToken": "opaque-rotating-refresh-token",
  "userId": "HADM-8F4K2M-R7Q2",
  "displayName": "Dr. Anita Deshmukh",
  "role": "HOSPITAL_ADMIN",
  "hospitalId": "HOSP-2026-0001",
  "hospitalName": "City General Hospital",
  "employeeId": null,
  "accountStatus": "ACTIVE",
  "mustChangePassword": true,
  "expiresInSeconds": 1800,
  "refreshExpiresInSeconds": 604800
}
```
Error codes:
- `401` `INVALID_CREDENTIALS` (includes optional `attemptsRemaining`)
- `403` `ACCOUNT_INACTIVE` | `ACCOUNT_SUSPENDED` | `HOSPITAL_INACTIVE` | `HOSPITAL_SUSPENDED` | `SUBSCRIPTION_EXPIRED` | `SUBSCRIPTION_SUSPENDED` | `SUBSCRIPTION_PENDING` | `SUBSCRIPTION_CANCELLED` | `EMPLOYEE_INACTIVE`
- `429` `ACCOUNT_LOCKED` | `RATE_LIMITED` (includes `retryAfterSeconds`)

#### `POST /v1/auth/refresh`
Rotates the refresh token (invalidates the previous token and detects reuse).
Request: `{ "refreshToken": "...", "sessionId": "sess_...", "deviceReference": "dev_..." }`
Response (`200 OK`): `{ "customToken": "eyJ...", "sessionId": "sess_...", "refreshToken": "new-rotating-token", "expiresInSeconds": 1800, "refreshExpiresInSeconds": 604800, "mustChangePassword": false }`

#### `POST /v1/auth/logout`
Header: `Authorization: Bearer <idToken>`
Request: `{ "sessionId": "sess_...", "refreshToken": "...", "revokeAllDevices": false }`
Revokes active session(s) and refresh token(s).

#### `POST /v1/auth/forgot-password`
Request: `{ "userId": "HADM-8F4K2M-R7Q2", "deviceReference": "dev_..." }`
Response (`202 Accepted`): `{ "accepted": true, "message": "If an eligible account exists, verification instructions have been sent to the registered recovery channel." }`

#### `POST /v1/auth/reset-password`
Request: `{ "userId": "...", "verificationCode": "<otp-or-token>", "newPassword": "...", "confirmPassword": "...", "deviceReference": "dev_..." }`
Enforces OTP expiry and max attempt limits, updates password hash, revokes existing sessions, writes `PASSWORD_RESET_COMPLETED` audit event.

#### `POST /v1/auth/change-password`
Header: `Authorization: Bearer <idToken>`
Request: `{ "currentPassword": "...", "newPassword": "...", "confirmPassword": "...", "deviceReference": "dev_..." }`
Requires valid current/temporary password (re-authentication), rejects reuse of previous password, invalidates temporary password, clears `mustChangePassword`, writes `PASSWORD_CHANGED` audit event.

#### `GET /v1/auth/me?sessionId=<id>`
Header: `Authorization: Bearer <idToken>`
Returns trusted server account snapshot including `role`, `accountStatus`, `hospitalId`, `hospitalStatus`, `subscriptionStatus`, `subscriptionExpiryAtEpochMs`, `subscriptionCancelEffectiveAtEpochMs`, `employeeId`, `employmentStatus`, `mustChangePassword`, and `sessionRevoked`.

---

## Phase 6: Secure HR Account Provisioning & Management Contract

Only an authenticated, active **Hospital Admin** of the target `{hospitalId}` may invoke these endpoints. The backend MUST verify caller role, matching `hospitalId`, active hospital status, active Phase 4 subscription, and global uniqueness across **all roles** (`SUPER_ADMIN`, `HOSPITAL_ADMIN`, `HR_MANAGER`, `EMPLOYEE`).

### Mandatory Backend Guarantees
1. **Caller Verification:** Reject `HR_MANAGER`, `EMPLOYEE`, and cross-hospital callers with `403 Forbidden`, logging `UNAUTHORIZED_HR_ACTION`.
2. **Atomic Global Uniqueness Indexes:** Atomically lock `globalUserIdIndex/{userIdKey}`, `globalMobileIndex/{mobileKey}` (normalized Indian `+91XXXXXXXXXX`), and `globalEmailIndex/{emailKey}` across all roles inside a transaction. Return `409 Conflict` with `{ "field": "userId" | "mobile" | "email", "message": "..." }` on collision.
3. **Secure Temporary Password Generation:** Generate temporary passwords exclusively on the backend using `SecureRandom` (CSPRNG). Hash with `Argon2id` or `PBKDF2-HMAC-SHA256`. Never store plaintext passwords in Firestore, logs, or audit records. Return `temporaryPassword` **once** in the `201 Created` response for one-time handoff.
4. **Forced First-Login Change:** Set `mustChangePasswordOnFirstLogin = true` and revoke temporary credentials upon successful password change.
5. **Immediate Deactivation Revocation:** Setting `active = false` MUST immediately revoke all active sessions and rotating refresh tokens for that HR user.
6. **Immutable Audit Logs:** Append `HR_ACCOUNT_CREATED`, `HR_ACCOUNT_EDITED`, `HR_ACCOUNT_ACTIVATED`, `HR_ACCOUNT_DEACTIVATED`, `HR_PERMISSIONS_CHANGED`, `HR_PASSWORD_RESET_REQUESTED`, and `UNAUTHORIZED_HR_ACTION` under `/hospitals/{hospitalId}/auditLogs`. Never record passwords, OTPs, or tokens.

### Endpoints

#### `POST /v1/hospitals/{hospitalId}/hr-accounts`
Header: `Authorization: Bearer <idToken>`
Request:
```json
{
  "hrUserId": "HR-AB12CD-9K3P",
  "fullName": "Priya Kulkarni",
  "mobileNormalized": "+919876543210",
  "emailLower": "priya.hr@hospital.org",
  "department": "Human Resources",
  "designation": "HR Executive",
  "joiningDateIso": "2026-12-25",
  "status": "ACTIVE",
  "permissions": {
    "employeeProfileMgmt": true,
    "employeeDocumentMgmt": false,
    "attendanceMgmt": true,
    "leaveMgmt": true,
    "otMgmt": false,
    "outdoorDutyMgmt": false,
    "shiftRosterMgmt": false,
    "payrollView": false,
    "payrollProcess": false,
    "reportsView": false,
    "announcementsMgmt": false
  },
  "forcePasswordChange": true
}
```
Response (`201 Created`):
```json
{
  "hrId": "hr_...",
  "authUid": "firebase-uid",
  "hrUserId": "HR-AB12CD-9K3P",
  "status": "ACTIVE",
  "temporaryPassword": "<returned-once-only>",
  "message": "HR account provisioned securely."
}
```

#### `PATCH /v1/hospitals/{hospitalId}/hr-accounts/{hrId}`
Updates profile details (`fullName`, `mobileNormalized`, `emailLower`, `department`, `designation`, `joiningDateIso`). Atomically checks uniqueness if mobile or email changes.

#### `PATCH /v1/hospitals/{hospitalId}/hr-accounts/{hrId}/status`
Request: `{ "active": false, "status": "INACTIVE", "reason": "...", "revokeActiveSessions": true }`
Immediately disables account and revokes active tokens/sessions when `active == false`.

#### `PATCH /v1/hospitals/{hospitalId}/hr-accounts/{hrId}/permissions`
Request: `{ "permissions": { ...11 boolean keys... } }`
Hospital Admin only; HR users cannot grant themselves additional permissions. Records full before/after diff in immutable audit logs.

#### `POST /v1/hospitals/{hospitalId}/hr-accounts/{hrId}/reset-password`
Request: `{ "emailLower": "priya.hr@hospital.org" }`
Triggers secure password reset via the trusted backend/email provider and sets `mustChangePasswordOnFirstLogin = true`.

> **Current Status:** `AUTH_BACKEND_BASE_URL` is `NOT_CONFIGURED`. When unconfigured, Android stores new HR records strictly as `PENDING_BACKEND` (`active = false`, `authUid = null`) with zero client-side passwords generated and zero login access enabled.
