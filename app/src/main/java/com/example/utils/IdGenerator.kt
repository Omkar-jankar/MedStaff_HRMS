package com.example.utils

import java.util.UUID

object IdGenerator {
    private val SAFE_ID_REGEX = Regex("^[a-zA-Z0-9_\\-]{1,128}$")

    fun newOperationId(prefix: String = "op"): String {
        val cleanPrefix = prefix.lowercase().replace(Regex("[^a-z0-9]"), "").ifEmpty { "op" }
        val suffix = UUID.randomUUID().toString().replace("-", "")
        return "${cleanPrefix}_$suffix".take(128)
    }

    fun buildIdempotencyKey(
        hospitalId: String,
        collection: String,
        documentId: String,
        operationType: String,
        clientOperationId: String,
    ): String {
        val parts = listOf(hospitalId, collection, documentId, operationType, clientOperationId)
            .map { it.trim().replace(Regex("[^a-zA-Z0-9_\\-]"), "_") }
        return parts.joinToString("__").take(128)
    }

    fun isSafeFirestoreId(value: String): Boolean = SAFE_ID_REGEX.matches(value)
}
