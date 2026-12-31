package com.example.data.local

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.domain.usecase.AuthSecurityPolicy
import com.example.models.AuthAccountStatus
import com.example.models.AuthMethod
import com.example.models.UnifiedAuthSession
import com.example.models.UserRole
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.security.KeyStore
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

private val Context.unifiedAuthPrefsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "medstaff_unified_auth_session",
)

/**
 * Encrypts refresh tokens at rest using Android Keystore AES-256-GCM.
 * If Keystore is unavailable (e.g., local JVM unit tests), the token stays strictly
 * in volatile memory and is NEVER written in plaintext to disk.
 */
private object RefreshTokenKeystoreCipher {
    private const val KEYSTORE_PROVIDER = "AndroidKeyStore"
    private const val KEY_ALIAS = "medstaff_refresh_token_aes_key"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private const val TAG_LENGTH_BITS = 128

    private fun getOrCreateKey(): SecretKey? = runCatching {
        val ks = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
        (ks.getKey(KEY_ALIAS, null) as? SecretKey) ?: run {
            val spec = KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
            KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE_PROVIDER).apply {
                init(spec)
            }.generateKey()
        }
    }.getOrNull()

    fun encrypt(plaintext: String): String? {
        if (plaintext.isBlank()) return null
        val key = getOrCreateKey() ?: return null
        return runCatching {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, key)
            val iv = cipher.iv
            val ciphertext = cipher.doFinal(plaintext.toByteArray(Charsets.UTF_8))
            val combined = ByteArray(1 + iv.size + ciphertext.size)
            combined[0] = iv.size.toByte()
            System.arraycopy(iv, 0, combined, 1, iv.size)
            System.arraycopy(ciphertext, 0, combined, 1 + iv.size, ciphertext.size)
            Base64.encodeToString(combined, Base64.NO_WRAP)
        }.getOrNull()
    }

    fun decrypt(encoded: String?): String? {
        if (encoded.isNullOrBlank()) return null
        val key = getOrCreateKey() ?: return null
        return runCatching {
            val combined = Base64.decode(encoded, Base64.NO_WRAP)
            val ivLen = combined[0].toInt() and 0xFF
            val iv = combined.copyOfRange(1, 1 + ivLen)
            val ciphertext = combined.copyOfRange(1 + ivLen, combined.size)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_LENGTH_BITS, iv))
            String(cipher.doFinal(ciphertext), Charsets.UTF_8)
        }.getOrNull()
    }
}

/**
 * Stores ONLY non-secret session metadata, normalized Remember User ID, device reference,
 * Keystore-encrypted refresh token (or volatile in-memory if Keystore unavailable), and
 * lockout countdown state. Passwords and OTPs are NEVER stored here.
 */
class UnifiedAuthSessionStore(private val context: Context) {
    private val keyRememberUserId = booleanPreferencesKey("remember_user_id")
    private val keySavedUserId = stringPreferencesKey("saved_user_id")
    private val keyDeviceRef = stringPreferencesKey("device_reference")

    private val keySessionId = stringPreferencesKey("session_id")
    private val keyUid = stringPreferencesKey("uid")
    private val keyNormUserId = stringPreferencesKey("normalized_user_id")
    private val keyDisplayLabel = stringPreferencesKey("display_label")
    private val keyRole = stringPreferencesKey("role")
    private val keyHospitalId = stringPreferencesKey("hospital_id")
    private val keyHospitalName = stringPreferencesKey("hospital_name")
    private val keyEmployeeId = stringPreferencesKey("employee_id")
    private val keyAuthMethod = stringPreferencesKey("auth_method")
    private val keyMustChangePw = booleanPreferencesKey("must_change_password")
    private val keyAccountStatus = stringPreferencesKey("account_status")
    private val keyIssuedAt = longPreferencesKey("issued_at_ms")
    private val keyExpiresAt = longPreferencesKey("expires_at_ms")
    private val keyRefreshExpiresAt = longPreferencesKey("refresh_expires_at_ms")
    private val keyLastValidated = longPreferencesKey("last_validated_ms")
    private val keyRevoked = booleanPreferencesKey("revoked")
    private val keyEncryptedRefreshToken = stringPreferencesKey("enc_refresh_token")

    private val keyFailedAttempts = intPreferencesKey("failed_login_attempts")
    private val keyLockedUntil = longPreferencesKey("login_locked_until_ms")

    @Volatile
    private var inMemoryRefreshToken: String? = null

    private val store get() = context.applicationContext.unifiedAuthPrefsDataStore

    val rememberedUserId: Flow<Pair<Boolean, String>> = store.data.map { prefs ->
        val remember = prefs[keyRememberUserId] ?: false
        val userId = if (remember) prefs[keySavedUserId].orEmpty() else ""
        remember to userId
    }

    val activeSession: Flow<UnifiedAuthSession?> = store.data.map { prefs ->
        val sessionId = prefs[keySessionId] ?: return@map null
        val uid = prefs[keyUid] ?: return@map null
        val roleRaw = prefs[keyRole] ?: return@map null
        if (sessionId.isBlank() || uid.isBlank()) return@map null
        val role = runCatching { UserRole.valueOf(roleRaw) }.getOrNull() ?: return@map null
        UnifiedAuthSession(
            sessionId = sessionId,
            uid = uid,
            normalizedUserId = prefs[keyNormUserId].orEmpty(),
            displayLabel = prefs[keyDisplayLabel].orEmpty(),
            role = role,
            hospitalId = prefs[keyHospitalId]?.takeIf { it.isNotBlank() },
            hospitalName = prefs[keyHospitalName]?.takeIf { it.isNotBlank() },
            employeeId = prefs[keyEmployeeId]?.takeIf { it.isNotBlank() },
            authMethod = AuthMethod.fromRaw(prefs[keyAuthMethod]),
            mustChangePassword = prefs[keyMustChangePw] ?: false,
            accountStatus = AuthAccountStatus.fromRaw(prefs[keyAccountStatus]),
            issuedAtEpochMs = prefs[keyIssuedAt] ?: 0L,
            expiresAtEpochMs = prefs[keyExpiresAt] ?: 0L,
            refreshExpiresAtEpochMs = prefs[keyRefreshExpiresAt] ?: 0L,
            lastValidatedAtEpochMs = prefs[keyLastValidated] ?: 0L,
            deviceReference = prefs[keyDeviceRef].orEmpty(),
            revoked = prefs[keyRevoked] ?: false,
        )
    }

    val lockoutState: Flow<Pair<Int, Long>> = store.data.map { prefs ->
        (prefs[keyFailedAttempts] ?: 0) to (prefs[keyLockedUntil] ?: 0L)
    }

    suspend fun getOrCreateDeviceReference(): String {
        val existing = store.data.first()[keyDeviceRef]
        if (!existing.isNullOrBlank()) return existing
        val generated = "dev_" + UUID.randomUUID().toString().replace("-", "").take(16)
        store.edit { it[keyDeviceRef] = generated }
        return generated
    }

    suspend fun saveRememberedUserId(remember: Boolean, userId: String) {
        store.edit { prefs ->
            prefs[keyRememberUserId] = remember
            if (remember) {
                prefs[keySavedUserId] = AuthSecurityPolicy.normalizeUserId(userId)
            } else {
                prefs.remove(keySavedUserId)
            }
        }
    }

    suspend fun saveSession(session: UnifiedAuthSession, refreshToken: String?) {
        inMemoryRefreshToken = refreshToken?.takeIf { it.isNotBlank() }
        val encrypted = refreshToken?.let { RefreshTokenKeystoreCipher.encrypt(it) }
        store.edit { prefs ->
            prefs[keySessionId] = session.sessionId
            prefs[keyUid] = session.uid
            prefs[keyNormUserId] = session.normalizedUserId
            prefs[keyDisplayLabel] = session.displayLabel
            prefs[keyRole] = session.role.name
            if (!session.hospitalId.isNullOrBlank()) prefs[keyHospitalId] = session.hospitalId else prefs.remove(keyHospitalId)
            if (!session.hospitalName.isNullOrBlank()) prefs[keyHospitalName] = session.hospitalName else prefs.remove(keyHospitalName)
            if (!session.employeeId.isNullOrBlank()) prefs[keyEmployeeId] = session.employeeId else prefs.remove(keyEmployeeId)
            prefs[keyAuthMethod] = session.authMethod.name
            prefs[keyMustChangePw] = session.mustChangePassword
            prefs[keyAccountStatus] = session.accountStatus.name
            prefs[keyIssuedAt] = session.issuedAtEpochMs
            prefs[keyExpiresAt] = session.expiresAtEpochMs
            prefs[keyRefreshExpiresAt] = session.refreshExpiresAtEpochMs
            prefs[keyLastValidated] = session.lastValidatedAtEpochMs
            prefs[keyRevoked] = session.revoked
            if (!encrypted.isNullOrBlank()) {
                prefs[keyEncryptedRefreshToken] = encrypted
            } else {
                prefs.remove(keyEncryptedRefreshToken)
            }
            prefs[keyFailedAttempts] = 0
            prefs.remove(keyLockedUntil)
        }
    }

    suspend fun readRefreshToken(): String? {
        inMemoryRefreshToken?.let { if (it.isNotBlank()) return it }
        val encrypted = store.data.first()[keyEncryptedRefreshToken]
        val decrypted = RefreshTokenKeystoreCipher.decrypt(encrypted)
        if (!decrypted.isNullOrBlank()) {
            inMemoryRefreshToken = decrypted
        }
        return decrypted
    }

    suspend fun updateSessionAfterPasswordChange() {
        store.edit { prefs ->
            prefs[keyMustChangePw] = false
            prefs[keyLastValidated] = System.currentTimeMillis()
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
        inMemoryRefreshToken = null
        store.edit { prefs ->
            prefs.remove(keySessionId)
            prefs.remove(keyUid)
            prefs.remove(keyNormUserId)
            prefs.remove(keyDisplayLabel)
            prefs.remove(keyRole)
            prefs.remove(keyHospitalId)
            prefs.remove(keyHospitalName)
            prefs.remove(keyEmployeeId)
            prefs.remove(keyAuthMethod)
            prefs.remove(keyMustChangePw)
            prefs.remove(keyAccountStatus)
            prefs.remove(keyIssuedAt)
            prefs.remove(keyExpiresAt)
            prefs.remove(keyRefreshExpiresAt)
            prefs.remove(keyLastValidated)
            prefs.remove(keyRevoked)
            prefs.remove(keyEncryptedRefreshToken)
        }
    }

    suspend fun recordFailedAttempt(
        nowEpochMs: Long = System.currentTimeMillis(),
        maxAttempts: Int = 5,
        lockoutDurationMs: Long = 15L * 60L * 1000L,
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
            val nextLockedUntil = if (nextAttempts >= maxAttempts.coerceIn(3, 20)) {
                nowEpochMs + lockoutDurationMs.coerceAtLeast(60_000L)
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

    suspend fun applyServerLockout(
        retryAfterSeconds: Long,
        maxAttempts: Int = 5,
        nowEpochMs: Long = System.currentTimeMillis(),
    ) {
        val lockUntil = nowEpochMs + (retryAfterSeconds.coerceAtLeast(1L) * 1000L)
        store.edit { prefs ->
            prefs[keyFailedAttempts] = maxAttempts.coerceIn(3, 20)
            prefs[keyLockedUntil] = lockUntil
        }
    }

    suspend fun resetFailedAttempts() {
        store.edit { prefs ->
            prefs[keyFailedAttempts] = 0
            prefs.remove(keyLockedUntil)
        }
    }
}
