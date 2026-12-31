package com.example.utils

import java.security.SecureRandom
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Cryptographically strong, Firestore-safe identifier and temporary password generators.
 * Never logs or persists generated passwords.
 */
object HospitalIdGenerator {
    private val secureRandom = SecureRandom()
    private const val ALPHANUM = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789" // excludes ambiguous 0/O/1/I
    private const val UPPER = "ABCDEFGHJKLMNPQRSTUVWXYZ"
    private const val LOWER = "abcdefghjkmnpqrstuvwxyz"
    private const val DIGITS = "23456789"
    private const val SPECIAL = "@#\$%&*!?"
    private const val ALL_PWD = UPPER + LOWER + DIGITS + SPECIAL

    fun generateHospitalId(yearOverride: String? = null): String {
        val year = yearOverride ?: SimpleDateFormat("yyyy", Locale.US).format(Date())
        val code = randomChars(ALPHANUM, 6)
        return "HSP-$year-$code"
    }

    fun generateAdminUserId(hospitalId: String): String {
        val suffix = hospitalId
            .uppercase(Locale.US)
            .replace(Regex("[^A-Z0-9]"), "")
            .takeLast(6)
            .ifEmpty { randomChars(ALPHANUM, 6) }
        val nonce = randomChars(ALPHANUM, 4)
        return "HADM-$suffix-$nonce"
    }

    fun generateTemporaryPassword(length: Int = 14): String {
        val safeLen = length.coerceIn(12, 32)
        val chars = CharArray(safeLen)
        // Guarantee character class diversity
        chars[0] = UPPER[secureRandom.nextInt(UPPER.length)]
        chars[1] = LOWER[secureRandom.nextInt(LOWER.length)]
        chars[2] = DIGITS[secureRandom.nextInt(DIGITS.length)]
        chars[3] = SPECIAL[secureRandom.nextInt(SPECIAL.length)]
        for (i in 4 until safeLen) {
            chars[i] = ALL_PWD[secureRandom.nextInt(ALL_PWD.length)]
        }
        // Fisher-Yates shuffle with SecureRandom
        for (i in chars.lastIndex downTo 1) {
            val j = secureRandom.nextInt(i + 1)
            val tmp = chars[i]
            chars[i] = chars[j]
            chars[j] = tmp
        }
        return String(chars)
    }

    fun normalizeIndexKey(raw: String): String =
        raw.trim()
            .lowercase(Locale.US)
            .replace(Regex("[^a-z0-9]+"), "_")
            .trim('_')
            .take(120)

    fun todayIsoDate(): String = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

    private fun randomChars(alphabet: String, count: Int): String =
        buildString(count) {
            repeat(count) {
                append(alphabet[secureRandom.nextInt(alphabet.length)])
            }
        }
}
