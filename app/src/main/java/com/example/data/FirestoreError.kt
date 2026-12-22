package com.example.data

import android.util.Log
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import org.json.JSONArray
import org.json.JSONObject

enum class OperationType(val value: String) {
    CREATE("create"),
    UPDATE("update"),
    DELETE("delete"),
    LIST("list"),
    GET("get"),
    WRITE("write"),
}

fun handleFirestoreError(exception: Throwable, operationType: OperationType, path: String?): String {
    val causes = generateSequence(exception) { it.cause }
    val rootError = causes.firstOrNull { it is FirebaseFirestoreException }
        ?: causes.firstOrNull { it !is CancellationException }
        ?: exception

    val currentUser = FirebaseAuth.getInstance().currentUser
    val providerInfoList = currentUser?.providerData?.map { provider ->
        JSONObject().apply {
            put("providerId", provider.providerId)
            put("email", provider.email)
        }
    } ?: emptyList()

    val authInfoJson = JSONObject().apply {
        put("userId", currentUser?.uid)
        put("email", currentUser?.email)
        put("emailVerified", currentUser?.isEmailVerified)
        put("tenantId", currentUser?.tenantId)
        put("providerInfo", JSONArray(providerInfoList))
    }

    val errorInfoJson = JSONObject().apply {
        put("error", rootError.message ?: rootError.toString())
        put("operationType", operationType.value)
        put("path", path)
        put("authInfo", authInfoJson)
    }

    val jsonString = errorInfoJson.toString()
    Log.e("FirestoreError", "Firestore Error: $jsonString")
    return jsonString
}

fun toArabicErrorMessage(error: Throwable, fallback: String): String {
    val msg = error.message.orEmpty()
    val fsError = generateSequence(error) { it.cause }
        .filterIsInstance<FirebaseFirestoreException>()
        .firstOrNull()

    return when {
        msg.isNotBlank() && msg.any { it in '\u0600'..'\u06FF' } -> msg
        fsError?.code == FirebaseFirestoreException.Code.PERMISSION_DENIED ->
            "ليس لديك صلاحية لتنفيذ هذه العملية."
        fsError?.code == FirebaseFirestoreException.Code.UNAVAILABLE ->
            "تعذر الاتصال بالخادم. تحقق من اتصال الإنترنت وحاول مرة أخرى."
        fsError?.code == FirebaseFirestoreException.Code.ABORTED ->
            "حدث تعارض مع عملية متزامنة لمشرف آخر. يرجى إعادة المحاولة."
        fsError?.code == FirebaseFirestoreException.Code.NOT_FOUND ->
            "السجل المطلوب غير موجود."
        else -> fallback
    }
}
