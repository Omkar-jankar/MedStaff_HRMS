-- Phase 32: MedStaff HRMS Auth Runtime State (Cloudflare D1 Free)
-- Stores ONLY ephemeral authentication runtime state, SHA-256 hashes of
-- opaque refresh tokens & OTPs, rate-limit counters, and lockout state.
-- NEVER stores plaintext passwords, password hashes, raw OTPs, raw refresh tokens,
-- or duplicated HRMS business data (Firestore remains the single source of truth).

CREATE TABLE IF NOT EXISTS auth_sessions (
    session_id TEXT PRIMARY KEY,
    uid TEXT NOT NULL,
    role TEXT NOT NULL,
    hospital_id TEXT,
    employee_id TEXT,
    user_id_norm TEXT NOT NULL,
    device_ref TEXT NOT NULL DEFAULT '',
    refresh_token_hash TEXT NOT NULL,
    previous_refresh_token_hash TEXT,
    must_change_password INTEGER NOT NULL DEFAULT 0,
    issued_at_ms INTEGER NOT NULL,
    expires_at_ms INTEGER NOT NULL,
    refresh_expires_at_ms INTEGER NOT NULL,
    revoked INTEGER NOT NULL DEFAULT 0,
    revoked_reason TEXT,
    last_validated_at_ms INTEGER NOT NULL,
    updated_at_ms INTEGER NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_auth_sessions_uid ON auth_sessions(uid);
CREATE INDEX IF NOT EXISTS idx_auth_sessions_refresh_hash ON auth_sessions(refresh_token_hash);
CREATE INDEX IF NOT EXISTS idx_auth_sessions_prev_refresh_hash ON auth_sessions(previous_refresh_token_hash);
CREATE INDEX IF NOT EXISTS idx_auth_sessions_refresh_expiry ON auth_sessions(refresh_expires_at_ms);

CREATE TABLE IF NOT EXISTS auth_lockouts (
    user_id_norm TEXT PRIMARY KEY,
    failed_count INTEGER NOT NULL DEFAULT 0,
    locked_until_ms INTEGER NOT NULL DEFAULT 0,
    last_failed_at_ms INTEGER NOT NULL DEFAULT 0,
    updated_at_ms INTEGER NOT NULL
);

CREATE TABLE IF NOT EXISTS auth_rate_limits (
    bucket_key TEXT PRIMARY KEY,
    window_start_ms INTEGER NOT NULL,
    request_count INTEGER NOT NULL DEFAULT 0,
    updated_at_ms INTEGER NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_auth_rate_limits_window ON auth_rate_limits(window_start_ms);

CREATE TABLE IF NOT EXISTS password_reset_otps (
    otp_id TEXT PRIMARY KEY,
    user_id_norm TEXT NOT NULL,
    uid TEXT NOT NULL,
    otp_hash TEXT NOT NULL,
    attempts INTEGER NOT NULL DEFAULT 0,
    max_attempts INTEGER NOT NULL DEFAULT 5,
    expires_at_ms INTEGER NOT NULL,
    used INTEGER NOT NULL DEFAULT 0,
    delivery_status TEXT NOT NULL DEFAULT 'NOT_CONFIGURED',
    created_at_ms INTEGER NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_password_reset_otps_user_used ON password_reset_otps(user_id_norm, used);
CREATE INDEX IF NOT EXISTS idx_password_reset_otps_expiry ON password_reset_otps(expires_at_ms);

-- Minimal auth runtime pointer for accounts whose Firestore schema forbids
-- adding extra auth-only fields (e.g., /users/{uid} mustChangePassword flag
-- and normalized-userId -> Firebase Auth email resolution). Zero passwords stored.
CREATE TABLE IF NOT EXISTS auth_user_state (
    uid TEXT PRIMARY KEY,
    user_id_norm TEXT NOT NULL UNIQUE,
    auth_email TEXT NOT NULL,
    must_change_password INTEGER NOT NULL DEFAULT 0,
    updated_at_ms INTEGER NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_auth_user_state_norm ON auth_user_state(user_id_norm);
