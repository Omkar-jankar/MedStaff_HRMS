// Parameterized Cloudflare D1 runtime auth state repository.
// Stores ONLY SHA-256 hashes of opaque refresh tokens & OTPs, session revocation flags,
// lockout counters, rate-limit buckets, and minimal auth user pointers.
// ZERO passwords or HRMS business data are stored in D1.

import {
  generateId,
  generateOpaqueToken,
  sha256Hex,
  timingSafeEqualHex,
} from './constants.mjs';

export class D1AuthStore {
  constructor(db) {
    this.db = db;
  }

  // ---------------------------------------------------------------------------
  // Sliding/fixed-window rate limiting (per-IP & per-user)
  // ---------------------------------------------------------------------------
  async checkAndIncrementRateLimit({ bucketKey, nowMs, windowSeconds, maxRequests }) {
    const windowMs = Math.max(10, Number(windowSeconds) || 60) * 1000;
    const limit = Math.max(3, Number(maxRequests) || 10);

    const existing = await this.db
      .prepare('SELECT window_start_ms, request_count FROM auth_rate_limits WHERE bucket_key = ?')
      .bind(bucketKey)
      .first();

    if (!existing || nowMs - Number(existing.window_start_ms) >= windowMs) {
      await this.db
        .prepare(
          `INSERT INTO auth_rate_limits (bucket_key, window_start_ms, request_count, updated_at_ms)
           VALUES (?, ?, 1, ?)
           ON CONFLICT(bucket_key) DO UPDATE SET
             window_start_ms = excluded.window_start_ms,
             request_count = 1,
             updated_at_ms = excluded.updated_at_ms`,
        )
        .bind(bucketKey, nowMs, nowMs)
        .run();
      return { allowed: true, retryAfterSeconds: 0, remaining: limit - 1 };
    }

    const nextCount = Number(existing.request_count) + 1;
    if (nextCount > limit) {
      const remainingMs = Number(existing.window_start_ms) + windowMs - nowMs;
      return {
        allowed: false,
        retryAfterSeconds: Math.max(1, Math.ceil(remainingMs / 1000)),
        remaining: 0,
      };
    }

    await this.db
      .prepare('UPDATE auth_rate_limits SET request_count = ?, updated_at_ms = ? WHERE bucket_key = ?')
      .bind(nextCount, nowMs, bucketKey)
      .run();

    return { allowed: true, retryAfterSeconds: 0, remaining: limit - nextCount };
  }

  // ---------------------------------------------------------------------------
  // Account lockout (brute-force protection)
  // ---------------------------------------------------------------------------
  async getLockout(userIdNorm, nowMs) {
    const row = await this.db
      .prepare('SELECT failed_count, locked_until_ms FROM auth_lockouts WHERE user_id_norm = ?')
      .bind(userIdNorm)
      .first();
    if (!row) return { locked: false, failedCount: 0, retryAfterSeconds: 0 };
    const lockedUntil = Number(row.locked_until_ms) || 0;
    if (lockedUntil > nowMs) {
      return {
        locked: true,
        failedCount: Number(row.failed_count) || 0,
        retryAfterSeconds: Math.max(1, Math.ceil((lockedUntil - nowMs) / 1000)),
      };
    }
    return { locked: false, failedCount: Number(row.failed_count) || 0, retryAfterSeconds: 0 };
  }

  async recordFailedLogin({ userIdNorm, nowMs, maxAttempts, lockoutDurationMinutes }) {
    const existing = await this.db
      .prepare('SELECT failed_count, locked_until_ms FROM auth_lockouts WHERE user_id_norm = ?')
      .bind(userIdNorm)
      .first();

    const prevLockedUntil = Number(existing?.locked_until_ms) || 0;
    const baseCount = prevLockedUntil > 0 && prevLockedUntil <= nowMs ? 0 : Number(existing?.failed_count) || 0;
    const nextCount = baseCount + 1;
    const max = Math.max(3, Number(maxAttempts) || 5);
    const lockMs = Math.max(1, Number(lockoutDurationMinutes) || 15) * 60 * 1000;
    const lockedUntilMs = nextCount >= max ? nowMs + lockMs : 0;

    await this.db
      .prepare(
        `INSERT INTO auth_lockouts (user_id_norm, failed_count, locked_until_ms, last_failed_at_ms, updated_at_ms)
         VALUES (?, ?, ?, ?, ?)
         ON CONFLICT(user_id_norm) DO UPDATE SET
           failed_count = excluded.failed_count,
           locked_until_ms = excluded.locked_until_ms,
           last_failed_at_ms = excluded.last_failed_at_ms,
           updated_at_ms = excluded.updated_at_ms`,
      )
      .bind(userIdNorm, nextCount, lockedUntilMs, nowMs, nowMs)
      .run();

    return {
      locked: lockedUntilMs > nowMs,
      attemptsRemaining: Math.max(0, max - nextCount),
      retryAfterSeconds: lockedUntilMs > nowMs ? Math.ceil((lockedUntilMs - nowMs) / 1000) : 0,
    };
  }

  async resetLockout(userIdNorm) {
    await this.db
      .prepare('DELETE FROM auth_lockouts WHERE user_id_norm = ?')
      .bind(userIdNorm)
      .run();
  }

  // ---------------------------------------------------------------------------
  // Minimal auth user pointer (no passwords, no HRMS business data)
  // ---------------------------------------------------------------------------
  async upsertUserState({ uid, userIdNorm, authEmail, mustChangePassword, nowMs }) {
    await this.db
      .prepare(
        `INSERT INTO auth_user_state (uid, user_id_norm, auth_email, must_change_password, updated_at_ms)
         VALUES (?, ?, ?, ?, ?)
         ON CONFLICT(uid) DO UPDATE SET
           user_id_norm = excluded.user_id_norm,
           auth_email = excluded.auth_email,
           must_change_password = excluded.must_change_password,
           updated_at_ms = excluded.updated_at_ms`,
      )
      .bind(uid, userIdNorm, authEmail, mustChangePassword ? 1 : 0, nowMs)
      .run();
  }

  async getUserStateByUserIdNorm(userIdNorm) {
    return this.db
      .prepare('SELECT uid, user_id_norm, auth_email, must_change_password FROM auth_user_state WHERE user_id_norm = ?')
      .bind(userIdNorm)
      .first();
  }

  async getUserStateByUid(uid) {
    return this.db
      .prepare('SELECT uid, user_id_norm, auth_email, must_change_password FROM auth_user_state WHERE uid = ?')
      .bind(uid)
      .first();
  }

  async setMustChangePassword(uid, required, nowMs) {
    await this.db
      .prepare('UPDATE auth_user_state SET must_change_password = ?, updated_at_ms = ? WHERE uid = ?')
      .bind(required ? 1 : 0, nowMs, uid)
      .run();
  }

  // ---------------------------------------------------------------------------
  // Sessions & Refresh-Token Rotation + Replay Detection
  // ---------------------------------------------------------------------------
  async createSession({
    uid,
    role,
    hospitalId = null,
    employeeId = null,
    userIdNorm,
    deviceRef = '',
    mustChangePassword = false,
    sessionTtlSeconds = 1800,
    refreshTtlSeconds = 604800,
    nowMs = Date.now(),
  }) {
    const sessionId = generateId('sess');
    const refreshToken = generateOpaqueToken(32);
    const refreshHash = await sha256Hex(refreshToken);
    const expiresAtMs = nowMs + sessionTtlSeconds * 1000;
    const refreshExpiresAtMs = nowMs + refreshTtlSeconds * 1000;

    await this.db
      .prepare(
        `INSERT INTO auth_sessions (
           session_id, uid, role, hospital_id, employee_id, user_id_norm, device_ref,
           refresh_token_hash, previous_refresh_token_hash, must_change_password,
           issued_at_ms, expires_at_ms, refresh_expires_at_ms, revoked, revoked_reason,
           last_validated_at_ms, updated_at_ms
         ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, NULL, ?, ?, ?, ?, 0, NULL, ?, ?)`,
      )
      .bind(
        sessionId,
        uid,
        role,
        hospitalId,
        employeeId,
        userIdNorm,
        String(deviceRef).slice(0, 64),
        refreshHash,
        mustChangePassword ? 1 : 0,
        nowMs,
        expiresAtMs,
        refreshExpiresAtMs,
        nowMs,
        nowMs,
      )
      .run();

    return {
      sessionId,
      refreshToken,
      expiresInSeconds: sessionTtlSeconds,
      refreshExpiresInSeconds: refreshTtlSeconds,
    };
  }

  async getSession(sessionId) {
    if (!sessionId) return null;
    return this.db
      .prepare('SELECT * FROM auth_sessions WHERE session_id = ?')
      .bind(sessionId)
      .first();
  }

  async rotateRefreshToken({
    sessionId,
    presentedRefreshToken,
    deviceRef = '',
    sessionTtlSeconds = 1800,
    refreshTtlSeconds = 604800,
    nowMs = Date.now(),
  }) {
    const presentedHash = await sha256Hex(presentedRefreshToken);
    let session = sessionId ? await this.getSession(sessionId) : null;

    if (!session) {
      session = await this.db
        .prepare(
          'SELECT * FROM auth_sessions WHERE refresh_token_hash = ? OR previous_refresh_token_hash = ?',
        )
        .bind(presentedHash, presentedHash)
        .first();
    }

    if (!session) {
      return { ok: false, code: 'SESSION_REVOKED', message: 'Invalid or unknown refresh session.' };
    }

    // Reuse / replay detection: presenting an already-rotated token revokes ALL user sessions.
    if (
      session.previous_refresh_token_hash &&
      timingSafeEqualHex(String(session.previous_refresh_token_hash), presentedHash)
    ) {
      await this.revokeAllUserSessions(session.uid, 'REFRESH_TOKEN_REPLAY_DETECTED', nowMs);
      return {
        ok: false,
        code: 'SESSION_REVOKED',
        message: 'Refresh token reuse detected. All sessions have been revoked for security.',
      };
    }

    if (Number(session.revoked) === 1) {
      return { ok: false, code: 'SESSION_REVOKED', message: 'This session has been revoked.' };
    }

    if (Number(session.refresh_expires_at_ms) <= nowMs) {
      await this.revokeSession(session.session_id, 'REFRESH_EXPIRED', nowMs);
      return { ok: false, code: 'SESSION_EXPIRED', message: 'Session expired. Please sign in again.' };
    }

    if (!timingSafeEqualHex(String(session.refresh_token_hash), presentedHash)) {
      // Mismatched token against active session -> revoke session defensively
      await this.revokeSession(session.session_id, 'INVALID_REFRESH_TOKEN', nowMs);
      return { ok: false, code: 'SESSION_REVOKED', message: 'Invalid refresh token.' };
    }

    if (
      session.device_ref &&
      deviceRef &&
      String(session.device_ref) !== String(deviceRef).slice(0, 64)
    ) {
      await this.revokeSession(session.session_id, 'DEVICE_MISMATCH', nowMs);
      return { ok: false, code: 'SESSION_REVOKED', message: 'Session device mismatch detected.' };
    }

    const newRefreshToken = generateOpaqueToken(32);
    const newHash = await sha256Hex(newRefreshToken);
    const newExpiresAtMs = nowMs + sessionTtlSeconds * 1000;
    const newRefreshExpiresAtMs = nowMs + refreshTtlSeconds * 1000;

    await this.db
      .prepare(
        `UPDATE auth_sessions SET
           previous_refresh_token_hash = refresh_token_hash,
           refresh_token_hash = ?,
           expires_at_ms = ?,
           refresh_expires_at_ms = ?,
           last_validated_at_ms = ?,
           updated_at_ms = ?
         WHERE session_id = ?`,
      )
      .bind(newHash, newExpiresAtMs, newRefreshExpiresAtMs, nowMs, nowMs, session.session_id)
      .run();

    return {
      ok: true,
      session,
      refreshToken: newRefreshToken,
      expiresInSeconds: sessionTtlSeconds,
      refreshExpiresInSeconds: refreshTtlSeconds,
    };
  }

  async touchSessionValidated(sessionId, nowMs) {
    await this.db
      .prepare('UPDATE auth_sessions SET last_validated_at_ms = ?, updated_at_ms = ? WHERE session_id = ?')
      .bind(nowMs, nowMs, sessionId)
      .run();
  }

  async updateSessionMustChangePassword(uid, required, nowMs) {
    await this.db
      .prepare('UPDATE auth_sessions SET must_change_password = ?, updated_at_ms = ? WHERE uid = ?')
      .bind(required ? 1 : 0, nowMs, uid)
      .run();
  }

  async revokeSession(sessionId, reason = 'USER_LOGOUT', nowMs = Date.now()) {
    await this.db
      .prepare(
        'UPDATE auth_sessions SET revoked = 1, revoked_reason = ?, updated_at_ms = ? WHERE session_id = ?',
      )
      .bind(String(reason).slice(0, 80), nowMs, sessionId)
      .run();
  }

  async revokeAllUserSessions(uid, reason = 'REVOKE_ALL', nowMs = Date.now()) {
    await this.db
      .prepare(
        'UPDATE auth_sessions SET revoked = 1, revoked_reason = ?, updated_at_ms = ? WHERE uid = ?',
      )
      .bind(String(reason).slice(0, 80), nowMs, uid)
      .run();
  }

  // ---------------------------------------------------------------------------
  // Password Reset OTPs (SHA-256 hashed, expiry + attempt cap + single-use)
  // ---------------------------------------------------------------------------
  async createResetOtp({
    userIdNorm,
    uid,
    rawOtp,
    expiryMinutes = 10,
    maxAttempts = 5,
    deliveryStatus = 'NOT_CONFIGURED',
    nowMs = Date.now(),
  }) {
    const otpId = generateId('otp');
    const otpHash = await sha256Hex(String(rawOtp).trim());
    const expiresAtMs = nowMs + Math.max(2, Number(expiryMinutes) || 10) * 60 * 1000;

    // Invalidate prior unused OTPs for this user
    await this.db
      .prepare('UPDATE password_reset_otps SET used = 1 WHERE user_id_norm = ? AND used = 0')
      .bind(userIdNorm)
      .run();

    await this.db
      .prepare(
        `INSERT INTO password_reset_otps (
           otp_id, user_id_norm, uid, otp_hash, attempts, max_attempts,
           expires_at_ms, used, delivery_status, created_at_ms
         ) VALUES (?, ?, ?, ?, 0, ?, ?, 0, ?, ?)`,
      )
      .bind(otpId, userIdNorm, uid, otpHash, Math.max(3, Number(maxAttempts) || 5), expiresAtMs, deliveryStatus, nowMs)
      .run();

    return { otpId, expiresAtMs };
  }

  async verifyAndConsumeResetOtp({ userIdNorm, rawCode, nowMs = Date.now() }) {
    const row = await this.db
      .prepare(
        `SELECT * FROM password_reset_otps
         WHERE user_id_norm = ? AND used = 0
         ORDER BY created_at_ms DESC LIMIT 1`,
      )
      .bind(userIdNorm)
      .first();

    if (!row) {
      return { ok: false, code: 'OTP_INVALID_OR_EXPIRED', message: 'Verification code is invalid or expired.' };
    }
    if (Number(row.expires_at_ms) <= nowMs) {
      await this.db
        .prepare('UPDATE password_reset_otps SET used = 1 WHERE otp_id = ?')
        .bind(row.otp_id)
        .run();
      return { ok: false, code: 'OTP_INVALID_OR_EXPIRED', message: 'Verification code has expired.' };
    }
    if (Number(row.attempts) >= Number(row.max_attempts)) {
      await this.db
        .prepare('UPDATE password_reset_otps SET used = 1 WHERE otp_id = ?')
        .bind(row.otp_id)
        .run();
      return { ok: false, code: 'OTP_ATTEMPTS_EXCEEDED', message: 'Maximum verification attempts exceeded.' };
    }

    const presentedHash = await sha256Hex(String(rawCode).trim());
    if (!timingSafeEqualHex(String(row.otp_hash), presentedHash)) {
      const nextAttempts = Number(row.attempts) + 1;
      const exhausted = nextAttempts >= Number(row.max_attempts);
      await this.db
        .prepare('UPDATE password_reset_otps SET attempts = ?, used = ? WHERE otp_id = ?')
        .bind(nextAttempts, exhausted ? 1 : 0, row.otp_id)
        .run();
      return {
        ok: false,
        code: exhausted ? 'OTP_ATTEMPTS_EXCEEDED' : 'OTP_INVALID_OR_EXPIRED',
        message: exhausted
          ? 'Maximum verification attempts exceeded. Request a new code.'
          : 'Invalid verification code.',
        attemptsRemaining: Math.max(0, Number(row.max_attempts) - nextAttempts),
      };
    }

    // Consume atomically (single use)
    await this.db
      .prepare('UPDATE password_reset_otps SET used = 1 WHERE otp_id = ?')
      .bind(row.otp_id)
      .run();

    return { ok: true, uid: row.uid, otpId: row.otp_id };
  }
}
