package com.veylco.chatmate.data.remote

import com.veylco.chatmate.config.AppConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

data class CfMessageRow(
    val id: String,
    val senderUid: String,
    val type: String,
    val createdAt: Long,
    val updatedAt: Long,
    val isDeleted: Boolean,
    val status: String,
    val ciphertext: String
)

data class CfDeviceInfo(
    val deviceId: String,
    val platform: String,
    val pubKey: String,
    val updatedAt: Long
)

data class CfRelayEnvelope(
    val id: String,
    val logicalId: String,
    val senderUid: String,
    val recipientUid: String,
    val targetDeviceId: String,
    val isSelfSync: Boolean,
    val type: String,
    val senderPubKey: String,
    val ciphertext: String,
    val mediaObjectPath: String,
    val createdAt: Long,
    val expiresAt: Long
)

data class CfRelayEvent(
    val id: String,
    val senderUid: String,
    val recipientUid: String,
    val targetDeviceId: String,
    val eventType: String,
    val messageIds: List<String>,
    val isSelfSync: Boolean,
    val createdAt: Long
)

data class CfPollResult(
    val envelopes: List<CfRelayEnvelope>,
    val events: List<CfRelayEvent>,
    val partner: CfPartnerPresence?,
    val selfDisplayName: String? = null,
    val selfPhotoBase64: String? = null
)

data class CfPartnerPresence(
    val online: Boolean,
    val lastSeen: Long,
    val typing: Boolean,
    val typingAt: Long,
    val displayName: String?,
    val photoBase64: String?
)

/**
 * Cloudflare D1 E2EE chat sync client (replaces Firestore reads/writes when CHAT_DB is bound on Worker).
 * Free Tier: 5M reads/day, 100K writes/day, 5 GB storage.
 */
class CloudflareChatClient(
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()
) {
    private val jsonType = "application/json; charset=utf-8".toMediaType()
    @Volatile private var cachedD1Ready: Boolean? = null
    @Volatile private var cachedAtMs: Long = 0L

    suspend fun isRelayModeReady(force: Boolean = false): Boolean = withContext(Dispatchers.IO) {
        if (!AppConfig.isR2Configured) return@withContext false
        val now = System.currentTimeMillis()
        if (!force && cachedRelayReady != null && (now - cachedRelayAtMs) < 60_000L) {
            return@withContext cachedRelayReady == true
        }
        runCatching {
            val req = Request.Builder().url("${AppConfig.r2WorkerUrl}/health").get().build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@runCatching false
                val obj = JSONObject(resp.body.string())
                val ready = obj.optBoolean("relayMode", false)
                cachedRelayReady = ready
                cachedRelayAtMs = now
                ready
            }
        }.getOrDefault(false)
    }

    @Volatile private var cachedRelayReady: Boolean? = null
    @Volatile private var cachedRelayAtMs: Long = 0L

    suspend fun registerDevice(deviceId: String, platform: String, pubKey: String, idToken: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                val payload = JSONObject()
                    .put("deviceId", deviceId)
                    .put("platform", platform)
                    .put("pubKey", pubKey)
                    .toString()
                val req = Request.Builder()
                    .url("${AppConfig.r2WorkerUrl}/api/devices/register")
                    .addHeader("Authorization", "Bearer $idToken")
                    .post(payload.toRequestBody(jsonType))
                    .build()
                httpClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) error("CF device register HTTP ${resp.code}")
                }
            }
        }

    suspend fun getDevices(idToken: String): Result<Pair<List<CfDeviceInfo>, List<CfDeviceInfo>>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val req = Request.Builder()
                    .url("${AppConfig.r2WorkerUrl}/api/devices")
                    .addHeader("Authorization", "Bearer $idToken")
                    .get()
                    .build()
                httpClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) error("CF devices HTTP ${resp.code}")
                    val obj = JSONObject(resp.body.string())
                    parseDeviceList(obj.optJSONArray("self")) to parseDeviceList(obj.optJSONArray("partner"))
                }
            }
        }

    suspend fun unlinkDevice(deviceId: String, idToken: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                val req = Request.Builder()
                    .url("${AppConfig.r2WorkerUrl}/api/devices/$deviceId")
                    .addHeader("Authorization", "Bearer $idToken")
                    .delete()
                    .build()
                httpClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) error("CF unlink HTTP ${resp.code}")
                }
            }
        }

    suspend fun sendRelayEnvelopes(envelopes: List<JSONObject>, idToken: String): Result<Int> =
        withContext(Dispatchers.IO) {
            runCatching {
                if (envelopes.isEmpty()) return@runCatching 0
                val payload = JSONObject().put("envelopes", JSONArray(envelopes)).toString()
                val req = Request.Builder()
                    .url("${AppConfig.r2WorkerUrl}/api/relay/send")
                    .addHeader("Authorization", "Bearer $idToken")
                    .post(payload.toRequestBody(jsonType))
                    .build()
                httpClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) error("CF relay send HTTP ${resp.code}: ${resp.body.string().take(120)}")
                    JSONObject(resp.body.string()).optInt("queued", envelopes.size)
                }
            }
        }

    suspend fun pullRelayEnvelopes(deviceId: String, idToken: String): Result<List<CfRelayEnvelope>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val req = Request.Builder()
                    .url("${AppConfig.r2WorkerUrl}/api/relay/pull?deviceId=$deviceId")
                    .addHeader("Authorization", "Bearer $idToken")
                    .get()
                    .build()
                httpClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) error("CF relay pull HTTP ${resp.code}")
                    val arr = JSONObject(resp.body.string()).optJSONArray("envelopes") ?: JSONArray()
                    buildList(arr.length()) {
                        for (i in 0 until arr.length()) {
                            val r = arr.getJSONObject(i)
                            add(
                                CfRelayEnvelope(
                                    id = r.optString("id"),
                                    logicalId = r.optString("logicalId"),
                                    senderUid = r.optString("senderUid"),
                                    recipientUid = r.optString("recipientUid"),
                                    targetDeviceId = r.optString("targetDeviceId"),
                                    isSelfSync = r.optBoolean("isSelfSync", false),
                                    type = r.optString("type", "TEXT"),
                                    senderPubKey = r.optString("senderPubKey"),
                                    ciphertext = r.optString("ciphertext"),
                                    mediaObjectPath = r.optString("mediaObjectPath", ""),
                                    createdAt = r.optLong("createdAt", 0L),
                                    expiresAt = r.optLong("expiresAt", 0L)
                                )
                            )
                        }
                    }
                }
            }
        }

    suspend fun ackRelayEnvelopes(ids: List<String>, idToken: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                if (ids.isEmpty()) return@runCatching
                val payload = JSONObject().put("ids", JSONArray(ids)).toString()
                val req = Request.Builder()
                    .url("${AppConfig.r2WorkerUrl}/api/relay/ack")
                    .addHeader("Authorization", "Bearer $idToken")
                    .post(payload.toRequestBody(jsonType))
                    .build()
                httpClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) error("CF relay ack HTTP ${resp.code}")
                }
            }
        }

    suspend fun sendRelayEvents(events: List<JSONObject>, idToken: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                if (events.isEmpty()) return@runCatching
                val payload = JSONObject().put("events", JSONArray(events)).toString()
                val req = Request.Builder()
                    .url("${AppConfig.r2WorkerUrl}/api/events/send")
                    .addHeader("Authorization", "Bearer $idToken")
                    .post(payload.toRequestBody(jsonType))
                    .build()
                httpClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) error("CF events send HTTP ${resp.code}")
                }
            }
        }

    suspend fun pullRelayEvents(deviceId: String, idToken: String): Result<List<CfRelayEvent>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val req = Request.Builder()
                    .url("${AppConfig.r2WorkerUrl}/api/events/pull?deviceId=$deviceId")
                    .addHeader("Authorization", "Bearer $idToken")
                    .get()
                    .build()
                httpClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) error("CF events pull HTTP ${resp.code}")
                    val arr = JSONObject(resp.body.string()).optJSONArray("events") ?: JSONArray()
                    buildList(arr.length()) {
                        for (i in 0 until arr.length()) {
                            val r = arr.getJSONObject(i)
                            val idsArr = r.optJSONArray("messageIds") ?: JSONArray()
                            val msgIds = buildList(idsArr.length()) {
                                for (j in 0 until idsArr.length()) add(idsArr.optString(j))
                            }.filter { it.isNotBlank() }
                            add(
                                CfRelayEvent(
                                    id = r.optString("id"),
                                    senderUid = r.optString("senderUid"),
                                    recipientUid = r.optString("recipientUid"),
                                    targetDeviceId = r.optString("targetDeviceId"),
                                    eventType = r.optString("eventType"),
                                    messageIds = msgIds,
                                    isSelfSync = r.optBoolean("isSelfSync", false),
                                    createdAt = r.optLong("createdAt", 0L)
                                )
                            )
                        }
                    }
                }
            }
        }

    suspend fun pollAll(deviceId: String, idToken: String): Result<CfPollResult> =
        withContext(Dispatchers.IO) {
            runCatching {
                val req = Request.Builder()
                    .url("${AppConfig.r2WorkerUrl}/api/poll?deviceId=$deviceId")
                    .addHeader("Authorization", "Bearer $idToken")
                    .get()
                    .build()
                httpClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) error("CF poll HTTP ${resp.code}")
                    val obj = JSONObject(resp.body.string())
                    val envArr = obj.optJSONArray("envelopes") ?: JSONArray()
                    val envs = buildList(envArr.length()) {
                        for (i in 0 until envArr.length()) {
                            val r = envArr.getJSONObject(i)
                            add(
                                CfRelayEnvelope(
                                    id = r.optString("id"),
                                    logicalId = r.optString("logicalId"),
                                    senderUid = r.optString("senderUid"),
                                    recipientUid = r.optString("recipientUid"),
                                    targetDeviceId = r.optString("targetDeviceId"),
                                    isSelfSync = r.optBoolean("isSelfSync", false),
                                    type = r.optString("type", "TEXT"),
                                    senderPubKey = r.optString("senderPubKey"),
                                    ciphertext = r.optString("ciphertext"),
                                    mediaObjectPath = r.optString("mediaObjectPath", ""),
                                    createdAt = r.optLong("createdAt", 0L),
                                    expiresAt = r.optLong("expiresAt", 0L)
                                )
                            )
                        }
                    }
                    val evArr = obj.optJSONArray("events") ?: JSONArray()
                    val evs = buildList(evArr.length()) {
                        for (i in 0 until evArr.length()) {
                            val r = evArr.getJSONObject(i)
                            val idsArr = r.optJSONArray("messageIds") ?: JSONArray()
                            val msgIds = buildList(idsArr.length()) {
                                for (j in 0 until idsArr.length()) add(idsArr.optString(j))
                            }.filter { it.isNotBlank() }
                            add(
                                CfRelayEvent(
                                    id = r.optString("id"),
                                    senderUid = r.optString("senderUid"),
                                    recipientUid = r.optString("recipientUid"),
                                    targetDeviceId = r.optString("targetDeviceId"),
                                    eventType = r.optString("eventType"),
                                    messageIds = msgIds,
                                    isSelfSync = r.optBoolean("isSelfSync", false),
                                    createdAt = r.optLong("createdAt", 0L)
                                )
                            )
                        }
                    }
                    val selfObj = obj.optJSONObject("self")
                    CfPollResult(
                        envelopes = envs,
                        events = evs,
                        partner = parsePartnerPresence(obj.optJSONObject("partner")),
                        selfDisplayName = selfObj?.optString("displayName")?.takeIf { it.isNotBlank() },
                        selfPhotoBase64 = selfObj?.optString("photoBase64")?.takeIf { it.isNotBlank() }
                    )
                }
            }
        }

    suspend fun ackRelayEvents(ids: List<String>, idToken: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                if (ids.isEmpty()) return@runCatching
                val payload = JSONObject().put("ids", JSONArray(ids)).toString()
                val req = Request.Builder()
                    .url("${AppConfig.r2WorkerUrl}/api/events/ack")
                    .addHeader("Authorization", "Bearer $idToken")
                    .post(payload.toRequestBody(jsonType))
                    .build()
                httpClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) error("CF events ack HTTP ${resp.code}")
                }
            }
        }

    private fun parseDeviceList(arr: JSONArray?): List<CfDeviceInfo> {
        arr ?: return emptyList()
        return buildList(arr.length()) {
            for (i in 0 until arr.length()) {
                val r = arr.getJSONObject(i)
                val id = r.optString("deviceId")
                val pub = r.optString("pubKey")
                if (id.isNotBlank() && pub.isNotBlank()) {
                    add(
                        CfDeviceInfo(
                            deviceId = id,
                            platform = r.optString("platform", "web"),
                            pubKey = pub,
                            updatedAt = r.optLong("updatedAt", 0L)
                        )
                    )
                }
            }
        }
    }

    suspend fun isD1Ready(force: Boolean = false): Boolean = withContext(Dispatchers.IO) {
        if (!AppConfig.isR2Configured) return@withContext false
        val now = System.currentTimeMillis()
        if (!force && cachedD1Ready != null && (now - cachedAtMs) < 60_000L) {
            return@withContext cachedD1Ready == true
        }
        runCatching {
            val req = Request.Builder().url("${AppConfig.r2WorkerUrl}/health").get().build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@runCatching false
                val obj = JSONObject(resp.body.string())
                val ready = obj.optBoolean("d1Ready", false)
                cachedD1Ready = ready
                cachedAtMs = now
                ready
            }
        }.getOrDefault(false)
    }

    suspend fun getMeta(key: String, idToken: String): Result<String?> = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder()
                .url("${AppConfig.r2WorkerUrl}/api/messages/meta?key=$key")
                .addHeader("Authorization", "Bearer $idToken")
                .get()
                .build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("CF meta read HTTP ${resp.code}")
                val obj = JSONObject(resp.body.string())
                if (obj.optBoolean("exists", false)) obj.optString("value").takeIf { it.isNotBlank() } else null
            }
        }
    }

    suspend fun putMeta(key: String, value: String, idToken: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val payload = JSONObject().put("key", key).put("value", value).toString()
            val req = Request.Builder()
                .url("${AppConfig.r2WorkerUrl}/api/messages/meta")
                .addHeader("Authorization", "Bearer $idToken")
                .put(payload.toRequestBody(jsonType))
                .build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("CF meta write HTTP ${resp.code}")
            }
        }
    }

    suspend fun sendMessage(
        id: String,
        senderUid: String,
        type: String,
        createdAt: Long,
        ciphertext: String,
        idToken: String
    ): Result<Long> = withContext(Dispatchers.IO) {
        runCatching {
            val payload = JSONObject().apply {
                put("id", id)
                put("senderUid", senderUid)
                put("type", type)
                put("createdAt", createdAt)
                put("ciphertext", ciphertext)
            }.toString()
            val req = Request.Builder()
                .url("${AppConfig.r2WorkerUrl}/api/messages/send")
                .addHeader("Authorization", "Bearer $idToken")
                .post(payload.toRequestBody(jsonType))
                .build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("CF send HTTP ${resp.code}")
                JSONObject(resp.body.string()).optLong("updatedAt", System.currentTimeMillis())
            }
        }
    }

    suspend fun syncMessages(sinceMs: Long, idToken: String, limit: Int = 500): Result<List<CfMessageRow>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val req = Request.Builder()
                    .url("${AppConfig.r2WorkerUrl}/api/messages/sync?since=$sinceMs&limit=$limit")
                    .addHeader("Authorization", "Bearer $idToken")
                    .get()
                    .build()
                httpClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) error("CF sync HTTP ${resp.code}")
                    val obj = JSONObject(resp.body.string())
                    val arr = obj.optJSONArray("messages") ?: JSONArray()
                    buildList(arr.length()) {
                        for (i in 0 until arr.length()) {
                            val r = arr.getJSONObject(i)
                            add(
                                CfMessageRow(
                                    id = r.optString("id"),
                                    senderUid = r.optString("senderUid"),
                                    type = r.optString("type", "TEXT"),
                                    createdAt = r.optLong("createdAt", 0L),
                                    updatedAt = r.optLong("updatedAt", 0L),
                                    isDeleted = r.optBoolean("isDeleted", false),
                                    status = r.optString("status", "SENT"),
                                    ciphertext = r.optString("ciphertext", "")
                                )
                            )
                        }
                    }
                }
            }
        }

    suspend fun updateStatus(ids: List<String>, status: String, idToken: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                if (ids.isEmpty()) return@runCatching
                val payload = JSONObject()
                    .put("status", status)
                    .put("ids", JSONArray(ids))
                    .toString()
                val req = Request.Builder()
                    .url("${AppConfig.r2WorkerUrl}/api/messages/status")
                    .addHeader("Authorization", "Bearer $idToken")
                    .post(payload.toRequestBody(jsonType))
                    .build()
                httpClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) error("CF status HTTP ${resp.code}")
                }
            }
        }

    suspend fun deleteMessage(id: String, idToken: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val payload = JSONObject().put("id", id).toString()
            val req = Request.Builder()
                .url("${AppConfig.r2WorkerUrl}/api/messages/delete")
                .addHeader("Authorization", "Bearer $idToken")
                .post(payload.toRequestBody(jsonType))
                .build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("CF delete HTTP ${resp.code}")
            }
        }
    }

    suspend fun sendBatch(
        items: List<JSONObject>,
        idToken: String
    ): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            if (items.isEmpty()) return@runCatching 0
            val payload = JSONObject().put("messages", JSONArray(items)).toString()
            val req = Request.Builder()
                .url("${AppConfig.r2WorkerUrl}/api/messages/batch")
                .addHeader("Authorization", "Bearer $idToken")
                .post(payload.toRequestBody(jsonType))
                .build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("CF batch HTTP ${resp.code}")
                JSONObject(resp.body.string()).optInt("inserted", items.size)
            }
        }
    }

    suspend fun getPresence(idToken: String): Result<CfPartnerPresence?> = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder()
                .url("${AppConfig.r2WorkerUrl}/api/presence")
                .addHeader("Authorization", "Bearer $idToken")
                .get()
                .build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("CF presence read HTTP ${resp.code}")
                parsePartnerPresence(JSONObject(resp.body.string()).optJSONObject("partner"))
            }
        }
    }

    suspend fun updatePresence(
        online: Boolean?,
        typing: Boolean?,
        displayName: String? = null,
        photoBase64: String? = null,
        idToken: String
    ): Result<CfPartnerPresence?> = withContext(Dispatchers.IO) {
        runCatching {
            val payload = JSONObject().apply {
                online?.let { put("online", it) }
                typing?.let { put("typing", it) }
                displayName?.let { put("displayName", it) }
                photoBase64?.let { put("photoBase64", it) }
            }.toString()
            val req = Request.Builder()
                .url("${AppConfig.r2WorkerUrl}/api/presence")
                .addHeader("Authorization", "Bearer $idToken")
                .post(payload.toRequestBody(jsonType))
                .build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("CF presence HTTP ${resp.code}")
                parsePartnerPresence(JSONObject(resp.body.string()).optJSONObject("partner"))
            }
        }
    }

    suspend fun getAppUpdate(idToken: String): Result<JSONObject?> =
        withContext(Dispatchers.IO) {
            runCatching {
                val req = Request.Builder()
                    .url("${AppConfig.r2WorkerUrl}/api/app-update")
                    .addHeader("Authorization", "Bearer $idToken")
                    .get()
                    .build()
                httpClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) error("CF app-update HTTP ${resp.code}")
                    val obj = JSONObject(resp.body.string())
                    if (obj.isNull("update")) null else obj.optJSONObject("update")
                }
            }
        }

    suspend fun registerPushToken(fcmToken: String, idToken: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                val payload = JSONObject().put("fcmToken", fcmToken).toString()
                val req = Request.Builder()
                    .url("${AppConfig.r2WorkerUrl}/api/push/register")
                    .addHeader("Authorization", "Bearer $idToken")
                    .post(payload.toRequestBody(jsonType))
                    .build()
                httpClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) error("CF push register HTTP ${resp.code}")
                }
            }
        }

    private fun parsePartnerPresence(p: JSONObject?): CfPartnerPresence? {
        p ?: return null
        return CfPartnerPresence(
            online = p.optBoolean("online", false),
            lastSeen = p.optLong("lastSeen", 0L),
            typing = p.optBoolean("typing", false),
            typingAt = p.optLong("typingAt", 0L),
            displayName = p.optString("displayName").takeIf { it.isNotBlank() },
            photoBase64 = p.optString("photoBase64").takeIf { it.isNotBlank() }
        )
    }
}
