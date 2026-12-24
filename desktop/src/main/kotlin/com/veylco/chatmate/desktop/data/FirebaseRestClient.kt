package com.veylco.chatmate.desktop.data

import com.veylco.chatmate.desktop.config.DesktopConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

data class FirebaseAuthSession(
    val uid: String,
    val email: String,
    val idToken: String,
    val refreshToken: String,
    val expiresAtMs: Long
)

data class FirestoreDoc(
    val id: String,
    val fields: Map<String, Any?>
)

/**
 * Pure REST client for Firebase Authentication and Cloud Firestore.
 * Avoids desktop SDK limitations and works reliably on Windows JVM.
 */
class FirebaseRestClient(
    private val httpClient: OkHttpClient = defaultHttpClient()
) {
    private val jsonMedia = "application/json; charset=utf-8".toMediaType()
    private val firestoreBase: String
        get() = "https://firestore.googleapis.com/v1/projects/${DesktopConfig.firebaseProjectId}/databases/(default)/documents"

    suspend fun signInWithEmailPassword(email: String, password: String): Result<FirebaseAuthSession> =
        withContext(Dispatchers.IO) {
            runCatching {
                require(DesktopConfig.isFirebaseConfigured) {
                    "Firebase config missing. Ensure app/google-services.json or local.properties is set."
                }
                val url =
                    "https://identitytoolkit.googleapis.com/v1/accounts:signInWithPassword?key=${DesktopConfig.firebaseApiKey}"
                val payload = JSONObject()
                    .put("email", email.trim())
                    .put("password", password)
                    .put("returnSecureToken", true)
                    .toString()

                val req = Request.Builder()
                    .url(url)
                    .post(payload.toRequestBody(jsonMedia))
                    .build()

                httpClient.newCall(req).execute().use { resp ->
                    val text = resp.body.string()
                    if (!resp.isSuccessful) {
                        val errMsg = runCatching {
                            JSONObject(text).getJSONObject("error").optString("message", "Login failed")
                        }.getOrDefault("Login failed (HTTP ${resp.code})")
                        error(friendlyAuthError(errMsg))
                    }
                    val obj = JSONObject(text)
                    val expiresIn = obj.optString("expiresIn", "3600").toLongOrNull() ?: 3600L
                    FirebaseAuthSession(
                        uid = obj.getString("localId"),
                        email = obj.optString("email", email.trim()),
                        idToken = obj.getString("idToken"),
                        refreshToken = obj.getString("refreshToken"),
                        expiresAtMs = System.currentTimeMillis() + (expiresIn - 60L) * 1000L
                    )
                }
            }
        }

    suspend fun refreshSession(refreshToken: String, knownEmail: String = ""): Result<FirebaseAuthSession> =
        withContext(Dispatchers.IO) {
            runCatching {
                require(DesktopConfig.isFirebaseConfigured) { "Firebase not configured." }
                val url = "https://securetoken.googleapis.com/v1/token?key=${DesktopConfig.firebaseApiKey}"
                val payload = "grant_type=refresh_token&refresh_token=$refreshToken"
                val req = Request.Builder()
                    .url(url)
                    .post(payload.toRequestBody("application/x-www-form-urlencoded".toMediaType()))
                    .build()
                httpClient.newCall(req).execute().use { resp ->
                    val text = resp.body.string()
                    if (!resp.isSuccessful) error("Session expired. Please log in again.")
                    val obj = JSONObject(text)
                    val expiresIn = obj.optString("expires_in", "3600").toLongOrNull() ?: 3600L
                    FirebaseAuthSession(
                        uid = obj.getString("user_id"),
                        email = knownEmail,
                        idToken = obj.getString("id_token"),
                        refreshToken = obj.getString("refresh_token"),
                        expiresAtMs = System.currentTimeMillis() + (expiresIn - 60L) * 1000L
                    )
                }
            }
        }

    suspend fun getDocument(collection: String, docId: String, idToken: String): Result<FirestoreDoc?> =
        withContext(Dispatchers.IO) {
            runCatching {
                val req = Request.Builder()
                    .url("$firestoreBase/$collection/$docId")
                    .addHeader("Authorization", "Bearer $idToken")
                    .get()
                    .build()
                httpClient.newCall(req).execute().use { resp ->
                    if (resp.code == 404) return@runCatching null
                    if (!resp.isSuccessful) error("Firestore GET failed (HTTP ${resp.code})")
                    parseDocument(JSONObject(resp.body.string()))
                }
            }
        }

    suspend fun setDocument(
        collection: String,
        docId: String,
        data: Map<String, Any?>,
        idToken: String,
        merge: Boolean = false
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val maskQuery = if (merge) {
                data.keys.joinToString("&", prefix = "?") { "updateMask.fieldPaths=$it" }
            } else ""
            val req = Request.Builder()
                .url("$firestoreBase/$collection/$docId$maskQuery")
                .addHeader("Authorization", "Bearer $idToken")
                .patch(encodeFields(data).toString().toRequestBody(jsonMedia))
                .build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("Firestore write failed (HTTP ${resp.code})")
            }
        }
    }

    suspend fun deleteDocument(collection: String, docId: String, idToken: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                val req = Request.Builder()
                    .url("$firestoreBase/$collection/$docId")
                    .addHeader("Authorization", "Bearer $idToken")
                    .delete()
                    .build()
                httpClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful && resp.code != 404) {
                        error("Firestore delete failed (HTTP ${resp.code})")
                    }
                }
            }
        }

    suspend fun queryByField(
        collection: String,
        fieldPath: String,
        equalsValue: String,
        idToken: String
    ): Result<List<FirestoreDoc>> = withContext(Dispatchers.IO) {
        runCatching {
            val queryUrl = "$firestoreBase:runQuery"
            val body = JSONObject().put(
                "structuredQuery",
                JSONObject()
                    .put("from", JSONArray().put(JSONObject().put("collectionId", collection)))
                    .put(
                        "where",
                        JSONObject().put(
                            "fieldFilter",
                            JSONObject()
                                .put("field", JSONObject().put("fieldPath", fieldPath))
                                .put("op", "EQUAL")
                                .put("value", JSONObject().put("stringValue", equalsValue))
                        )
                    )
            )
            val req = Request.Builder()
                .url(queryUrl)
                .addHeader("Authorization", "Bearer $idToken")
                .post(body.toString().toRequestBody(jsonMedia))
                .build()

            httpClient.newCall(req).execute().use { resp ->
                val text = resp.body.string()
                if (!resp.isSuccessful) error("Firestore query failed (HTTP ${resp.code})")
                val arr = JSONArray(text)
                val docs = ArrayList<FirestoreDoc>()
                for (i in 0 until arr.length()) {
                    val item = arr.getJSONObject(i)
                    if (item.has("document")) {
                        docs.add(parseDocument(item.getJSONObject("document")))
                    }
                }
                docs
            }
        }
    }

    private fun encodeFields(data: Map<String, Any?>): JSONObject {
        val fields = JSONObject()
        for ((k, v) in data) {
            val encoded = when (v) {
                null -> JSONObject().put("nullValue", JSONObject.NULL)
                is String -> JSONObject().put("stringValue", v)
                is Boolean -> JSONObject().put("booleanValue", v)
                is Int -> JSONObject().put("integerValue", v.toString())
                is Long -> JSONObject().put("integerValue", v.toString())
                is Double -> JSONObject().put("doubleValue", v)
                is Float -> JSONObject().put("doubleValue", v.toDouble())
                else -> JSONObject().put("stringValue", v.toString())
            }
            fields.put(k, encoded)
        }
        return JSONObject().put("fields", fields)
    }

    private fun parseDocument(obj: JSONObject): FirestoreDoc {
        val name = obj.optString("name", "")
        val docId = name.substringAfterLast('/')
        val map = HashMap<String, Any?>()
        val fields = obj.optJSONObject("fields")
        if (fields != null) {
            for (key in fields.keys()) {
                val f = fields.getJSONObject(key)
                map[key] = when {
                    f.has("stringValue") -> f.getString("stringValue")
                    f.has("integerValue") -> f.getString("integerValue").toLongOrNull() ?: 0L
                    f.has("doubleValue") -> f.getDouble("doubleValue")
                    f.has("booleanValue") -> f.getBoolean("booleanValue")
                    f.has("nullValue") -> null
                    else -> null
                }
            }
        }
        return FirestoreDoc(docId, map)
    }

    private fun friendlyAuthError(raw: String): String = when {
        raw.contains("INVALID_LOGIN_CREDENTIALS") ||
            raw.contains("INVALID_PASSWORD") ||
            raw.contains("EMAIL_NOT_FOUND") -> "Incorrect email or password."
        raw.contains("USER_DISABLED") -> "This account has been disabled."
        raw.contains("TOO_MANY_ATTEMPTS") -> "Too many attempts. Try again later."
        else -> raw
    }

    companion object {
        fun defaultHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .writeTimeout(90, TimeUnit.SECONDS)
            .build()
    }
}
