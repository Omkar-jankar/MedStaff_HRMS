package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.models.AuthMethod
import com.example.models.SuperAdminSessionInfo
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.authPrefsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "medstaff_auth_session",
)

/**
 * Stores ONLY non-secret session metadata, Remember User ID (never passwords!),
 * and local lockout UI countdown metadata. Authoritative auth and rate limiting
 * live strictly on the trusted backend and Firebase Auth.
 */
class SuperAdminSessionStore(private val context: Context) {
    private val keyRememberUserId = booleanPreferencesKey("remember_user_id")
    private val keySavedUserId = stringPreferencesKey("saved_user_id")

    private val keySessionId = stringPreferencesKey("session_id")
    private val keySessionUid = stringPreferencesKey("session_uid")
    private val keySessionLabel = stringPreferencesKey("session_label")
    private val keyAuthMethod = stringPreferencesKey("session_auth_method")
    private val keyIssuedAt = longPreferencesKey("session_issued_at_ms")
    private val keyExpiresAt = longPreferencesKey("session_expires_at_ms")
    private val keyLastValidated = longPreferencesKey("session_last_validated_ms")

    private val keyFailedAttempts = intPreferencesKey("failed_login_attempts")
    private val keyLockedUntil = longPreferencesKey("login_locked_until_ms")

    private val store get() = context.applicationContext.authPrefsDataStore

    val rememberedUserId: Flow<Pair<Boolean, String>> = store.data.map { prefs ->
        val remember = prefs[keyRememberUserId] ?: false
        val userId = if (remember) prefs[keySavedUserId].orEmpty() else ""
        remember to userId
    }

    val activeSession: Flow<SuperAdminSessionInfo?> = store.data.map { prefs ->
        val sessionId = prefs[keySessionId] ?: return@map null
        val uid = prefs[keySessionUid] ?: return@map null
        if (sessionId.isBlank() || uid.isBlank()) return@map null
        SuperAdminSessionInfo(
            sessionId = sessionId,
            uid = uid,
            displayLabel = prefs[keySessionLabel].orEmpty(),
            authMethod = AuthMethod.fromRaw(prefs[keyAuthMethod]),
            issuedAtEpochMs = prefs[keyIssuedAt] ?: 0L,
            expiresAtEpochMs = prefs[keyExpiresAt] ?: 0L,
            lastValidatedAtEpochMs = prefs[keyLastValidated] ?: 0L,
        )
    }

    val lockoutState: Flow<Pair<Int, Long>> = store.data.map { prefs ->
        (prefs[keyFailedAttempts] ?: 0) to (prefs[keyLockedUntil] ?: 0L)
    }

    suspend fun saveRememberedUserId(remember: Boolean, userId: String) {
        store.edit { prefs ->
            prefs[keyRememberUserId] = remember
            if (remember) {
                prefs[keySavedUserId] = userId.trim()
            } else {
                prefs.remove(keySavedUserId)
            }
        }
    }

    suspend fun saveSession(session: SuperAdminSessionInfo) {
        store.edit { prefs ->
            prefs[keySessionId] = session.sessionId
            prefs[keySessionUid] = session.uid
            prefs[keySessionLabel] = session.displayLabel
            prefs[keyAuthMethod] = session.authMethod.name
            prefs[keyIssuedAt] = session.issuedAtEpochMs
            prefs[keyExpiresAt] = session.expiresAtEpochMs
            prefs[keyLastValidated] = session.lastValidatedAtEpochMs
            prefs[keyFailedAttempts] = 0
            prefs.remove(keyLockedUntil)
        }
    }

    suspend fun updateLastValidated(timestampMs: Long) {
        store.edit { prefs ->
            if (prefs[keySessionId] != null) {
                prefs[keyLastValidated] = timestampMs
            }
        }
    }

    suspend fun clearSession() {
        store.edit { prefs ->
            prefs.remove(keySessionId)
            prefs.remove(keySessionUid)
            prefs.remove(keySessionLabel)
            prefs.remove(keyAuthMethod)
            prefs.remove(keyIssuedAt)
            prefs.remove(keyExpiresAt)
            prefs.remove(keyLastValidated)
        }
    }

    suspend fun recordFailedAttempt(
        nowEpochMs: Long = System.currentTimeMillis(),
        maxAttempts: Int = DEFAULT_MAX_FAILED_ATTEMPTS,
        lockoutDurationMs: Long = DEFAULT_LOCKOUT_DURATION_MS,
    ): Pair<Int, Long> {
        var result = 0 to 0L
        store.edit { prefs ->
            val currentLockedUntil = prefs[keyLockedUntil] ?: 0L
            val currentAttempts = if (currentLockedUntil in 1..nowEpochMs) {
                0
            } else {
                prefs[keyFailedAttempts] ?: 0
            }
            val nextAttempts = currentAttempts + 1
            val nextLockedUntil = if (nextAttempts >= maxAttempts) {
                nowEpochMs + lockoutDurationMs
            } else {
                0L
            }
            prefs[keyFailedAttempts] = nextAttempts
            if (nextLockedUntil > 0L) {
                prefs[keyLockedUntil] = nextLockedUntil
            } else {
                prefs.remove(keyLockedUntil)
            }
            result = nextAttempts to nextLockedUntil
        }
        return result
    }

    suspend fun applyServerLockout(retryAfterSeconds: Long, nowEpochMs: Long = System.currentTimeMillis()) {
        val lockUntil = nowEpochMs + (retryAfterSeconds.coerceAtLeast(1L) * 1000L)
        store.edit { prefs ->
            prefs[keyFailedAttempts] = DEFAULT_MAX_FAILED_ATTEMPTS
            prefs[keyLockedUntil] = lockUntil
        }
    }

    suspend fun resetFailedAttempts() {
        store.edit { prefs ->
            prefs[keyFailedAttempts] = 0
            prefs.remove(keyLockedUntil)
        }
    }

    suspend fun currentSessionSnapshot(): SuperAdminSessionInfo? = activeSession.first()

    companion object {
        const val DEFAULT_SESSION_TTL_MS = 30L * 60L * 1000L // 30 minutes
        const val DEFAULT_MAX_FAILED_ATTEMPTS = 5
        const val DEFAULT_LOCKOUT_DURATION_MS = 15L * 60L * 1000L // 15 minutes
    }
}
