package com.veylco.chatmate.data.remote

import com.veylco.chatmate.config.AppConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject

/**
 * Calls the Supabase Edge Function (send-push) which verifies the sender's Firebase ID token,
 * enforces the two-UID allowlist, and dispatches a contentless high-priority FCM HTTP v1 push.
 */
class PushNotificationClient(
    private val httpClient: OkHttpClient = SupabaseStorageClient.defaultHttpClient()
) {
    suspend fun notifyNewMessage(
        firebaseIdToken: String,
        recipientUid: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            if (!AppConfig.isPushFunctionConfigured) return@runCatching
            // Never include message text, media info, or sender name in the push request.
            val payload = JSONObject()
                .put("recipientUid", recipientUid)
                .put("event", "new_message")
                .toString()

            val request = Request.Builder()
                .url(AppConfig.supabasePushFunctionUrl)
                .addHeader("Authorization", "Bearer $firebaseIdToken")
                .addHeader("apikey", AppConfig.supabaseAnonKey)
                .addHeader("Content-Type", "application/json")
                .post(payload.toRequestBody("application/json; charset=utf-8".toMediaType()))
                .build()

            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    error("Push trigger failed (HTTP ${response.code}).")
                }
            }
        }
    }
}
