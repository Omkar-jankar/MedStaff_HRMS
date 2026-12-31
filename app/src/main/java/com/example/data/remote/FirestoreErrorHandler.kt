package com.example.data.remote

import android.util.Log
import com.example.BuildConfig
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import org.json.JSONObject

enum class OperationType(val value: String) {
    CREATE("create"),
    UPDATE("update"),
    DELETE("delete"),
    LIST("list"),
    GET("get"),
    WRITE("write"),
}

internal fun maskEmailForLog(raw: String?): String? {
    val clean = raw?.trim().orEmpty()
    if (clean.isEmpty()) return null
    val at = clean.indexOf('@')
    if (at <= 0) return "***"
    val local = clean.substring(0, at)
    val domain = clean.substring(at + 1)
    val visible = if (local.length <= 2) local.take(1) else local.take(2)
    return "$visible***@$domain"
}

fun handleFirestoreError(
    exception: Throwable,
    operationType: OperationType,
    path: String?,
): String {
    val causes = generateSequence(exception) { it.cause }
    val rootError = causes.firstOrNull { it is FirebaseFirestoreException }
        ?: causes.firstOrNull { it !is CancellationException }
        ?: exception

    val code = (rootError as? FirebaseFirestoreException)?.code?.name ?: "UNKNOWN"
    val safeMessage = (rootError.message ?: rootError.javaClass.simpleName).take(240)
    val errorInfoJson = JSONObject().apply {
        put("code", code)
        put("error", safeMessage)
        put("operationType", operationType.value)
        put("path", path)
        if (BuildConfig.DEBUG) {
            val currentUser = runCatching { FirebaseAuth.getInstance().currentUser }.getOrNull()
            put(
                "authInfo",
                JSONObject().apply {
                    put("signedIn", currentUser != null)
                    put("emailMasked", maskEmailForLog(currentUser?.email))
                    put("emailVerified", currentUser?.isEmailVerified)
                },
            )
        }
    }

    val jsonString = errorInfoJson.toString()
    if (BuildConfig.DEBUG) {
        Log.e("FirestoreError", "Firestore Error: $jsonString")
    } else {
        Log.e("FirestoreError", "Firestore $code on ${operationType.value}")
    }
    return jsonString
}
