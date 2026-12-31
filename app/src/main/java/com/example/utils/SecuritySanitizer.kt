package com.example.utils

object SecuritySanitizer {
    /**
     * Masks email addresses or User IDs before writing to audit trails or diagnostic logs.
     * Never logs passwords, tokens, or raw secrets.
     */
    fun maskIdentifier(raw: String?): String {
        val trimmed = raw?.trim().orEmpty()
        if (trimmed.isEmpty()) return "unknown"
        val atIndex = trimmed.indexOf('@')
        if (atIndex > 0) {
            val local = trimmed.substring(0, atIndex)
            val domain = trimmed.substring(atIndex)
            val visible = local.take(2)
            return "$visible***$domain".take(80)
        }
        if (trimmed.length <= 3) return "***"
        return "${trimmed.take(2)}***${trimmed.takeLast(1)}".take(80)
    }

    fun maskSessionId(sessionId: String?): String {
        val value = sessionId?.trim().orEmpty()
        if (value.length <= 8) return "****"
        return "${value.take(4)}…${value.takeLast(4)}"
    }
}
