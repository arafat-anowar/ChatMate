package com.veylco.chatmate.desktop.data

import com.veylco.chatmate.desktop.config.DesktopConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject

/**
 * Supabase Storage & send-push REST client authenticated via Firebase ID token
 * and the public sb_publishable_ apikey header.
 */
class SupabaseRestClient(
    private val httpClient: OkHttpClient = FirebaseRestClient.defaultHttpClient()
) {
    private val jsonMedia = "application/json; charset=utf-8".toMediaType()
    private val octetMedia = "application/octet-stream".toMediaType()

    suspend fun uploadEncryptedObject(
        objectPath: String,
        encryptedBytes: ByteArray,
        firebaseIdToken: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            require(DesktopConfig.isSupabaseConfigured) {
                "Supabase is not configured. Add SUPABASE_ANON_KEY to local.properties."
            }
            val url =
                "${DesktopConfig.supabaseUrl}/storage/v1/object/${DesktopConfig.supabaseMediaBucket}/$objectPath"
            val req = Request.Builder()
                .url(url)
                .addHeader("Authorization", "Bearer $firebaseIdToken")
                .addHeader("apikey", DesktopConfig.supabaseAnonKey)
                .addHeader("x-upsert", "true")
                .post(encryptedBytes.toRequestBody(octetMedia))
                .build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("Media upload failed (HTTP ${resp.code})")
            }
        }
    }

    suspend fun downloadEncryptedObject(
        objectPath: String,
        firebaseIdToken: String,
        expiresInSeconds: Int = 120
    ): Result<ByteArray> = withContext(Dispatchers.IO) {
        runCatching {
            require(DesktopConfig.isSupabaseConfigured) { "Supabase is not configured." }
            val signUrl =
                "${DesktopConfig.supabaseUrl}/storage/v1/object/sign/${DesktopConfig.supabaseMediaBucket}/$objectPath"
            val signBody = JSONObject().put("expiresIn", expiresInSeconds).toString()
            val signReq = Request.Builder()
                .url(signUrl)
                .addHeader("Authorization", "Bearer $firebaseIdToken")
                .addHeader("apikey", DesktopConfig.supabaseAnonKey)
                .post(signBody.toRequestBody(jsonMedia))
                .build()

            val signedPath = httpClient.newCall(signReq).execute().use { resp ->
                if (!resp.isSuccessful) error("Could not sign media URL (HTTP ${resp.code})")
                JSONObject(resp.body.string()).optString("signedURL")
                    .takeIf { it.isNotBlank() } ?: error("Missing signedURL")
            }

            val fullUrl = if (signedPath.startsWith("http")) signedPath
            else "${DesktopConfig.supabaseUrl}/storage/v1$signedPath"

            val dlReq = Request.Builder().url(fullUrl).get().build()
            httpClient.newCall(dlReq).execute().use { resp ->
                if (!resp.isSuccessful) error("Media download failed (HTTP ${resp.code})")
                resp.body.bytes()
            }
        }
    }

    suspend fun deleteObject(objectPath: String, firebaseIdToken: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                if (!DesktopConfig.isSupabaseConfigured) return@runCatching
                val url =
                    "${DesktopConfig.supabaseUrl}/storage/v1/object/${DesktopConfig.supabaseMediaBucket}/$objectPath"
                val req = Request.Builder()
                    .url(url)
                    .addHeader("Authorization", "Bearer $firebaseIdToken")
                    .addHeader("apikey", DesktopConfig.supabaseAnonKey)
                    .delete()
                    .build()
                httpClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful && resp.code != 404) {
                        error("Media delete failed (HTTP ${resp.code})")
                    }
                }
            }
        }

    suspend fun notifyNewMessage(firebaseIdToken: String, recipientUid: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                if (!DesktopConfig.isPushConfigured || DesktopConfig.supabaseAnonKey.isBlank()) {
                    return@runCatching
                }
                val body = JSONObject()
                    .put("recipientUid", recipientUid)
                    .put("event", "new_message")
                    .toString()
                val req = Request.Builder()
                    .url(DesktopConfig.supabasePushFunctionUrl)
                    .addHeader("Authorization", "Bearer $firebaseIdToken")
                    .addHeader("apikey", DesktopConfig.supabaseAnonKey)
                    .post(body.toRequestBody(jsonMedia))
                    .build()
                httpClient.newCall(req).execute().use { /* best effort */ }
            }
        }
}
