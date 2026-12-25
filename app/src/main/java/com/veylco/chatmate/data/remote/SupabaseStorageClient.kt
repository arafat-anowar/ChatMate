package com.veylco.chatmate.data.remote

import com.veylco.chatmate.config.AppConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okio.BufferedSink
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * E2EE media storage client supporting Cloudflare R2 (preferred, via Firebase-verified Worker)
 * with automatic fallback to Supabase Storage REST when R2_WORKER_URL is not configured.
 */
class SupabaseStorageClient(
    private val httpClient: OkHttpClient = defaultHttpClient()
) {
    /** Upload already-encrypted bytes with real-time progress reporting (0f..1f). */
    suspend fun uploadEncryptedObject(
        objectPath: String,
        encryptedBytes: ByteArray,
        firebaseIdToken: String,
        onProgress: (Float) -> Unit
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val body = ProgressRequestBody(
                content = encryptedBytes,
                contentType = "application/octet-stream".toMediaType(),
                onProgress = onProgress
            )
            val request = if (AppConfig.isR2Configured) {
                val url = "${AppConfig.r2WorkerUrl}/object/${objectPath.trimStart('/')}"
                Request.Builder()
                    .url(url)
                    .addHeader("Authorization", "Bearer $firebaseIdToken")
                    .put(body)
                    .build()
            } else {
                require(AppConfig.isSupabaseConfigured) {
                    "Media storage is not configured. Add R2_WORKER_URL (or SUPABASE_URL & SUPABASE_ANON_KEY) to local.properties."
                }
                val url = "${AppConfig.supabaseUrl}/storage/v1/object/${AppConfig.supabaseMediaBucket}/$objectPath"
                Request.Builder()
                    .url(url)
                    .addHeader("Authorization", "Bearer $firebaseIdToken")
                    .addHeader("apikey", AppConfig.supabaseAnonKey)
                    .post(body)
                    .build()
            }

            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    val provider = if (AppConfig.isR2Configured) "R2" else "Supabase"
                    error("$provider media upload failed (HTTP ${response.code}).")
                }
            }
            onProgress(1f)
        }
    }

    /** Download encrypted media bytes from Cloudflare R2 Worker or via Supabase signed URL. */
    suspend fun downloadEncryptedObject(
        objectPath: String,
        firebaseIdToken: String,
        expiresInSeconds: Int = 120
    ): Result<ByteArray> = withContext(Dispatchers.IO) {
        runCatching {
            if (AppConfig.isR2Configured) {
                val url = "${AppConfig.r2WorkerUrl}/object/${objectPath.trimStart('/')}"
                val request = Request.Builder()
                    .url(url)
                    .addHeader("Authorization", "Bearer $firebaseIdToken")
                    .get()
                    .build()
                httpClient.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        error("R2 media download failed (HTTP ${response.code}).")
                    }
                    return@runCatching response.body.bytes()
                }
            }

            require(AppConfig.isSupabaseConfigured) { "Media storage is not configured." }
            val signUrl =
                "${AppConfig.supabaseUrl}/storage/v1/object/sign/${AppConfig.supabaseMediaBucket}/$objectPath"
            val payload = JSONObject().put("expiresIn", expiresInSeconds).toString()
            val signRequest = Request.Builder()
                .url(signUrl)
                .addHeader("Authorization", "Bearer $firebaseIdToken")
                .addHeader("apikey", AppConfig.supabaseAnonKey)
                .post(payload.toRequestBody(JSON_MEDIA_TYPE))
                .build()

            val signedPath = httpClient.newCall(signRequest).execute().use { response ->
                if (!response.isSuccessful) {
                    error("Could not sign media URL (HTTP ${response.code}).")
                }
                val json = JSONObject(response.body.string())
                json.optString("signedURL").takeIf { it.isNotBlank() }
                    ?: error("Missing signedURL in Supabase response.")
            }

            val fullSignedUrl = if (signedPath.startsWith("http")) {
                signedPath
            } else {
                "${AppConfig.supabaseUrl}/storage/v1$signedPath"
            }

            val downloadRequest = Request.Builder()
                .url(fullSignedUrl)
                .get()
                .build()

            httpClient.newCall(downloadRequest).execute().use { response ->
                if (!response.isSuccessful) {
                    error("Media download failed (HTTP ${response.code}).")
                }
                response.body.bytes()
            }
        }
    }

    /** Delete an encrypted object from Cloudflare R2 or Supabase Storage. */
    suspend fun deleteObject(
        objectPath: String,
        firebaseIdToken: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val request = if (AppConfig.isR2Configured) {
                val url = "${AppConfig.r2WorkerUrl}/object/${objectPath.trimStart('/')}"
                Request.Builder()
                    .url(url)
                    .addHeader("Authorization", "Bearer $firebaseIdToken")
                    .delete()
                    .build()
            } else {
                if (!AppConfig.isSupabaseConfigured) return@runCatching
                val url =
                    "${AppConfig.supabaseUrl}/storage/v1/object/${AppConfig.supabaseMediaBucket}/$objectPath"
                Request.Builder()
                    .url(url)
                    .addHeader("Authorization", "Bearer $firebaseIdToken")
                    .addHeader("apikey", AppConfig.supabaseAnonKey)
                    .delete()
                    .build()
            }
            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful && response.code != 404) {
                    val provider = if (AppConfig.isR2Configured) "R2" else "Supabase"
                    error("$provider media delete failed (HTTP ${response.code}).")
                }
            }
        }
    }

    private class ProgressRequestBody(
        private val content: ByteArray,
        private val contentType: okhttp3.MediaType,
        private val onProgress: (Float) -> Unit
    ) : RequestBody() {
        override fun contentType(): okhttp3.MediaType = contentType
        override fun contentLength(): Long = content.size.toLong()

        override fun writeTo(sink: BufferedSink) {
            val total = content.size.toLong().coerceAtLeast(1L)
            var uploaded = 0L
            val chunkSize = 16 * 1024
            var offset = 0
            while (offset < content.size) {
                val len = minOf(chunkSize, content.size - offset)
                sink.write(content, offset, len)
                uploaded += len
                offset += len
                onProgress((uploaded.toFloat() / total.toFloat()).coerceIn(0f, 0.99f))
            }
        }
    }

    companion object {
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

        fun defaultHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .writeTimeout(90, TimeUnit.SECONDS)
            .build()
    }
}
