package com.veylco.chatmate.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.util.Base64
import android.util.Log
import android.util.LruCache
import androidx.exifinterface.media.ExifInterface
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.PagingData
import androidx.paging.map
import com.veylco.chatmate.config.AppConfig
import com.veylco.chatmate.data.local.MessageDao
import com.veylco.chatmate.data.local.MessageEntity
import com.veylco.chatmate.data.model.ChatMessage
import com.veylco.chatmate.data.model.MessagePayload
import com.veylco.chatmate.data.model.MessageStatus
import com.veylco.chatmate.data.model.MessageType
import com.veylco.chatmate.data.model.ReplyReference
import com.veylco.chatmate.data.remote.CloudflareChatClient
import com.veylco.chatmate.data.remote.PushNotificationClient
import com.veylco.chatmate.data.remote.SupabaseStorageClient
import com.veylco.chatmate.media.PreparedMedia
import com.veylco.chatmate.security.CryptoManager
import com.veylco.chatmate.security.EcdhBridgeCrypto
import com.veylco.chatmate.security.EncryptedMediaStore
import com.veylco.chatmate.security.HistoryCrypto
import com.veylco.chatmate.service.NotificationHelper
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.EmailAuthProvider
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.SetOptions
import com.google.firebase.firestore.firestore
import com.google.firebase.messaging.messaging
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import java.io.File
import java.util.UUID

data class PartnerPresence(
    val online: Boolean = false,
    val lastSeen: Long = 0L,
    val typing: Boolean = false,
    val publicKeyBase64: String? = null,
    val webEcdhPublicKeyBase64: String? = null,
    val webDevices: List<Pair<String, String>> = emptyList(),
    val displayName: String? = null,
    val photoBase64: String? = null
)

data class MyProfile(
    val uid: String = "",
    val email: String = "",
    val displayName: String = "",
    val photoBase64: String? = null
)

enum class SyncCheckState { OK, WARN, ERROR }

data class SyncCheckItem(
    val label: String,
    val state: SyncCheckState,
    val detail: String
)

data class SyncDiagnostics(
    val checkedAt: Long,
    val items: List<SyncCheckItem>
)

class ChatRepository(
    private val context: Context,
    private val messageDao: MessageDao,
    private val cryptoManager: CryptoManager,
    val mediaStore: EncryptedMediaStore,
    private val storageClient: SupabaseStorageClient = SupabaseStorageClient(),
    private val pushClient: PushNotificationClient = PushNotificationClient(),
    private val cfChatClient: CloudflareChatClient = CloudflareChatClient()
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val prefs = context.getSharedPreferences("chatmate_meta", Context.MODE_PRIVATE)
    private val ecdhBridge = EcdhBridgeCrypto(context, cryptoManager)
    val historyCrypto = HistoryCrypto(context, cryptoManager)

    private val _historySyncEnabled = MutableStateFlow(historyCrypto.hasKey())
    val historySyncEnabled: StateFlow<Boolean> = _historySyncEnabled.asStateFlow()

    val isFirebaseInitialized: Boolean
        get() = runCatching { FirebaseApp.getApps(context).isNotEmpty() }.getOrDefault(false)

    private val auth: FirebaseAuth?
        get() = if (isFirebaseInitialized) Firebase.auth else null

    private val firestore: FirebaseFirestore?
        get() = if (isFirebaseInitialized) Firebase.firestore else null

    private val _currentUid = MutableStateFlow(
        auth?.currentUser?.uid?.takeIf { AppConfig.isAllowedUser(it) }
    )
    val currentUid: StateFlow<String?> = _currentUid.asStateFlow()

    private val _partnerPresence = MutableStateFlow(PartnerPresence())
    val partnerPresence: StateFlow<PartnerPresence> = _partnerPresence.asStateFlow()

    private val _myProfile = MutableStateFlow(loadCachedMyProfile())
    val myProfile: StateFlow<MyProfile> = _myProfile.asStateFlow()

    private val _isOnline = MutableStateFlow(checkNetworkConnected())
    val isOnline: StateFlow<Boolean> = _isOnline.asStateFlow()

    private val _lastSendError = MutableStateFlow<String?>(null)
    val lastSendError: StateFlow<String?> = _lastSendError.asStateFlow()

    val quotaTracker = FirestoreQuotaTracker(context)
    val quotaSnapshot: StateFlow<QuotaSnapshot> = quotaTracker.snapshot

    private var lastOnlineWriteAtMs: Long = 0L
    private var lastOnlineWritten: Boolean? = null
    private var lastTypingWriteAtMs: Long = 0L
    private var lastTypingWritten: Boolean = false
    private var cachedOwnWebDevices: List<Pair<String, String>> = emptyList()
    private var partnerDocLoadedOnce: Boolean = false

    fun clearLastSendError() {
        _lastSendError.value = null
    }

    /** Clears stale/excess Web browser keys from own user doc so messages only fan out to active devices. */
    suspend fun cleanOldWebDevices(): Result<Int> = runCatching {
        val uid = _currentUid.value ?: error("Not signed in.")
        val db = firestore ?: error("Firebase is not initialized.")
        val snap = db.collection("users").document(uid).get().await()
        val oldCount = (snap.get("webDevices") as? Map<*, *>)?.size ?: 0
        db.collection("users").document(uid)
            .update(
                mapOf(
                    "webDevices" to emptyMap<String, Any>(),
                    "webEcdhPublicKey" to "",
                    "updatedAt" to System.currentTimeMillis()
                )
            )
            .await()
        oldCount
    }

    private suspend fun autoPruneOwnWebDevices(uid: String) {
        val db = firestore ?: return
        runCatching {
            val snap = db.collection("users").document(uid).get().await()
            val raw = snap.get("webDevices") as? Map<*, *> ?: return
            val cutoff = System.currentTimeMillis() - 7L * 24L * 60L * 60L * 1000L
            val kept = raw.entries.mapNotNull { (k, v) ->
                val id = k as? String ?: return@mapNotNull null
                val info = v as? Map<*, *> ?: return@mapNotNull null
                val pub = (info["pubKey"] as? String)?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                val upd = (info["updatedAt"] as? Number)?.toLong() ?: 0L
                if (upd > 0L && upd < cutoff) return@mapNotNull null
                Triple(id, pub, upd)
            }.sortedByDescending { it.third }.take(2)

            if (kept.size < raw.size) {
                val cleanMap = kept.associate { (id, pub, upd) ->
                    id to mapOf("pubKey" to pub, "updatedAt" to upd)
                }
                db.collection("users").document(uid)
                    .update(mapOf("webDevices" to cleanMap, "updatedAt" to System.currentTimeMillis()))
                    .await()
            }
        }
    }

    suspend fun runSyncDiagnostics(): SyncDiagnostics {
        val items = mutableListOf<SyncCheckItem>()
        val now = System.currentTimeMillis()
        val cutoff = now - 7L * 24L * 60L * 60L * 1000L

        val connected = checkNetworkConnected()
        _isOnline.value = connected
        items += SyncCheckItem(
            label = "Internet",
            state = if (connected) SyncCheckState.OK else SyncCheckState.ERROR,
            detail = if (connected) "Connected" else "Offline"
        )

        val uid = _currentUid.value
        val db = firestore
        val signedIn = !uid.isNullOrBlank() && auth?.currentUser != null && db != null
        items += SyncCheckItem(
            label = "Firebase Auth",
            state = if (signedIn) SyncCheckState.OK else SyncCheckState.ERROR,
            detail = if (signedIn) "Signed in & authorized" else "Not connected"
        )

        if (signedIn && uid != null && db != null) {
            val partnerUid = AppConfig.partnerUidFor(uid)
            if (partnerUid != null) {
                runCatching {
                    val selfSnap = db.collection("users").document(uid).get().await()
                    val partnerSnap = db.collection("users").document(partnerUid).get().await()

                    val pPub = partnerSnap.getString("publicKey")?.takeIf { it.isNotBlank() }
                    val pEcdh = partnerSnap.getString("ecdhPublicKey")?.takeIf { it.isNotBlank() }
                    items += SyncCheckItem(
                        label = "Partner Android Key",
                        state = when {
                            pPub != null && pEcdh != null -> SyncCheckState.OK
                            pPub != null || pEcdh != null -> SyncCheckState.WARN
                            else -> SyncCheckState.ERROR
                        },
                        detail = when {
                            pPub != null && pEcdh != null -> "Ready (Android + Web bridge)"
                            pPub != null -> "Android Tink ready"
                            pEcdh != null -> "ECDH bridge only"
                            else -> "Missing — ask partner to open app"
                        }
                    )

                    val pWebRaw = partnerSnap.get("webDevices") as? Map<*, *>
                    val pWebCount = pWebRaw?.values?.count { entry ->
                        val info = entry as? Map<*, *> ?: return@count false
                        val pub = info["pubKey"] as? String
                        val upd = (info["updatedAt"] as? Number)?.toLong() ?: 0L
                        !pub.isNullOrBlank() && (upd == 0L || upd >= cutoff)
                    } ?: 0
                    val hasLegacyWeb = !partnerSnap.getString("webEcdhPublicKey").isNullOrBlank()
                    items += SyncCheckItem(
                        label = "Partner Web Browsers",
                        state = if (pWebCount > 0 || hasLegacyWeb) SyncCheckState.OK else SyncCheckState.WARN,
                        detail = when {
                            pWebCount > 0 -> "$pWebCount active device(s)"
                            hasLegacyWeb -> "1 legacy browser"
                            else -> "None yet"
                        }
                    )

                    val sWebRaw = selfSnap.get("webDevices") as? Map<*, *>
                    val sWebCount = sWebRaw?.values?.count { entry ->
                        val info = entry as? Map<*, *> ?: return@count false
                        val pub = info["pubKey"] as? String
                        val upd = (info["updatedAt"] as? Number)?.toLong() ?: 0L
                        !pub.isNullOrBlank() && (upd == 0L || upd >= cutoff)
                    } ?: 0
                    val sEcdh = !selfSnap.getString("ecdhPublicKey").isNullOrBlank()
                    items += SyncCheckItem(
                        label = "Self-Sync Devices",
                        state = if (sEcdh && sWebCount > 0) SyncCheckState.OK else SyncCheckState.WARN,
                        detail = "${if (sEcdh) "Android OK" else "Android missing"} · $sWebCount Web"
                    )
                }.onFailure { err ->
                    items += SyncCheckItem(
                        label = "Firestore Users",
                        state = SyncCheckState.ERROR,
                        detail = err.message ?: "Read failed"
                    )
                }
            }

            runCatching {
                db.collection("appConfig").document("update").get().await()
                items += SyncCheckItem(
                    label = "Firestore Rules (appConfig)",
                    state = SyncCheckState.OK,
                    detail = "Readable (rules updated)"
                )
            }.onFailure { err ->
                val msg = err.message ?: "Read denied"
                items += SyncCheckItem(
                    label = "Firestore Rules (appConfig)",
                    state = SyncCheckState.WARN,
                    detail = if (msg.contains("PERMISSION_DENIED", ignoreCase = true)) {
                        "PERMISSION_DENIED — publish updated rules"
                    } else msg
                )
            }

            val pendingCount = runCatching {
                messageDao.getPendingOutgoing(uid, now).size
            }.getOrDefault(0)
            items += SyncCheckItem(
                label = "Pending Queue",
                state = if (pendingCount == 0) SyncCheckState.OK else SyncCheckState.WARN,
                detail = if (pendingCount == 0) "All messages sent" else "$pendingCount message(s) pending"
            )
        }

        items += SyncCheckItem(
            label = when {
                AppConfig.isR2Configured -> "Media Storage (Cloudflare R2)"
                AppConfig.isSupabaseConfigured -> "Media Storage (Supabase)"
                else -> "Media Storage (Cloudflare R2)"
            },
            state = if (AppConfig.isMediaStorageConfigured) SyncCheckState.OK else SyncCheckState.WARN,
            detail = when {
                AppConfig.isR2Configured -> "Cloudflare R2 (10 GB Free · E2EE)"
                AppConfig.isSupabaseConfigured -> "Supabase Storage (fallback)"
                else -> "Not configured — add R2_WORKER_URL or Supabase"
            }
        )
        items += SyncCheckItem(
            label = "Push Edge Function",
            state = if (AppConfig.supabasePushFunctionUrl.isNotBlank()) SyncCheckState.OK else SyncCheckState.WARN,
            detail = if (AppConfig.supabasePushFunctionUrl.isNotBlank()) "URL configured" else "Not configured"
        )

        val err = _lastSendError.value
        if (!err.isNullOrBlank()) {
            items += SyncCheckItem(
                label = "Last Send Error",
                state = SyncCheckState.ERROR,
                detail = err
            )
        }

        val q = quotaTracker.snapshot.value
        items += SyncCheckItem(
            label = "Cloud History Sync",
            state = if (historyCrypto.hasKey()) SyncCheckState.OK else SyncCheckState.WARN,
            detail = if (historyCrypto.hasKey()) "Active (Option B · E2EE)" else "Off — enable in Settings → Backup"
        )
        items += SyncCheckItem(
            label = "Cloudflare D1 Chat Sync",
            state = if (cfRelayActive || cfD1Active) SyncCheckState.OK else SyncCheckState.WARN,
            detail = when {
                cfRelayActive -> "WhatsApp Relay Mode (E2EE · 0 cloud history)"
                cfD1Active -> "Active (5M reads · 100K writes/day FREE)"
                else -> "Using Firestore fallback (deploy updated worker.js)"
            }
        )
        items += SyncCheckItem(
            label = if (q.isWarning) "Firestore Quota WARNING (≥70%)" else "Firestore Quota (Today)",
            state = if (q.isWarning) SyncCheckState.ERROR else SyncCheckState.OK,
            detail = q.summaryLine
        )

        return SyncDiagnostics(checkedAt = now, items = items)
    }

    private var cfSyncJob: kotlinx.coroutines.Job? = null
    @Volatile private var cfD1Active: Boolean = false
    @Volatile private var cfRelayActive: Boolean = false
    @Volatile private var cfLastPresenceBeatMs: Long = 0L
    @Volatile private var cfLastDevicesFetchMs: Long = 0L
    @Volatile private var cachedCfSelfDevices: List<com.veylco.chatmate.data.remote.CfDeviceInfo> = emptyList()
    @Volatile private var cachedCfPartnerDevices: List<com.veylco.chatmate.data.remote.CfDeviceInfo> = emptyList()

    fun isRelayModeActive(): Boolean = cfRelayActive

    private fun startCloudflareSyncLoop(myUid: String) {
        cfSyncJob?.cancel()
        cfSyncJob = scope.launch {
            val relayReady = cfChatClient.isRelayModeReady(force = true)
            val d1Ready = relayReady || cfChatClient.isD1Ready(force = false)
            cfRelayActive = relayReady
            cfD1Active = d1Ready
            if (!d1Ready) return@launch

            // Stop Firestore listeners so we consume 0 Firestore reads/writes!
            historyListener?.remove(); historyListener = null
            if (relayReady) {
                relayListener?.remove(); relayListener = null
                eventsListener?.remove(); eventsListener = null
                partnerListener?.remove(); partnerListener = null
            }

            // Register this phone's public ECDH key in D1 devices table (WhatsApp-style — no passphrase!)
            if (relayReady) {
                val initToken = runCatching { auth?.currentUser?.getIdToken(false)?.await()?.token }.getOrNull()
                if (initToken != null) {
                    cfChatClient.registerDevice("android", "android", ecdhBridge.publicKeySpkiBase64, initToken)
                    cfChatClient.getDevices(initToken).onSuccess { (selfDevs, partnerDevs) ->
                        cachedCfSelfDevices = selfDevs
                        cachedCfPartnerDevices = partnerDevs
                        cfLastDevicesFetchMs = System.currentTimeMillis()
                    }
                }
            }

            val partnerUid = AppConfig.partnerUidFor(myUid)
            while (true) {
                runCatching {
                    val token = auth?.currentUser?.getIdToken(false)?.await()?.token ?: return@runCatching
                    val now = System.currentTimeMillis()

                    if (cfRelayActive) {
                        // Refresh linked device public keys every 30s (1 tiny read)
                        if (now - cfLastDevicesFetchMs >= 30_000L) {
                            cfLastDevicesFetchMs = now
                            cfChatClient.getDevices(token).onSuccess { (selfDevs, partnerDevs) ->
                                cachedCfSelfDevices = selfDevs
                                cachedCfPartnerDevices = partnerDevs
                            }
                        }

                        // 1. Pull ephemeral E2EE relay envelopes & IMMEDIATELY delete from D1 after saving locally!
                        val envs = cfChatClient.pullRelayEnvelopes("android", token).getOrNull().orEmpty()
                        if (envs.isNotEmpty()) {
                            val ackIds = mutableListOf<String>()
                            val deliveredBySender = mutableMapOf<String, MutableList<String>>()
                            for (env in envs) {
                                ackIds.add(env.id)
                                val payload = runCatching {
                                    MessagePayload.fromJsonString(
                                        ecdhBridge.decrypt(env.ciphertext, env.senderPubKey, env.logicalId)
                                    )
                                }.getOrNull() ?: continue
                                val entity = MessageEntity(
                                    id = env.logicalId,
                                    senderUid = env.senderUid,
                                    type = payload.type.name,
                                    timestamp = env.createdAt.takeIf { it > 0L } ?: now,
                                    status = if (env.isSelfSync || env.senderUid == myUid) MessageStatus.SENT.name else MessageStatus.DELIVERED.name,
                                    uploadProgress = 1f,
                                    isDeleted = false,
                                    expiresAt = env.expiresAt.takeIf { it > 0L } ?: (now + AppConfig.RELAY_EXPIRY_MILLIS),
                                    mediaObjectPath = payload.mediaObjectPath ?: env.mediaObjectPath.takeIf { it.isNotBlank() },
                                    encryptedPayload = cryptoManager.encryptLocal(payload.toJsonString(), env.logicalId)
                                )
                                messageDao.insertIgnore(entity)
                                if (!env.isSelfSync && env.senderUid != myUid) {
                                    deliveredBySender.getOrPut(env.senderUid) { mutableListOf() }.add(env.logicalId)
                                    NotificationHelper.showContentlessMessageNotification(context)
                                    _partnerPresence.value = _partnerPresence.value.copy(typing = false)
                                }
                            }
                            if (ackIds.isNotEmpty()) {
                                cfChatClient.ackRelayEnvelopes(ackIds, token)
                            }
                            // Send batched DELIVERED ack back to sender's Android + linked Web devices
                            if (deliveredBySender.isNotEmpty() && partnerUid != null) {
                                val evList = mutableListOf<org.json.JSONObject>()
                                val targets = cachedCfPartnerDevices.ifEmpty {
                                    listOf(com.veylco.chatmate.data.remote.CfDeviceInfo("android", "android", "", now))
                                }
                                deliveredBySender.values.forEach { msgIds ->
                                    targets.forEach { dev ->
                                        evList.add(
                                            org.json.JSONObject().apply {
                                                put("id", UUID.randomUUID().toString())
                                                put("recipientUid", partnerUid)
                                                put("targetDeviceId", dev.deviceId)
                                                put("eventType", "DELIVERED")
                                                put("messageIds", org.json.JSONArray(msgIds))
                                                put("isSelfSync", false)
                                            }
                                        )
                                    }
                                }
                                if (evList.isNotEmpty()) cfChatClient.sendRelayEvents(evList, token)
                            }
                        }

                        // 2. Pull ephemeral DELIVERED / SEEN / DELETE events & IMMEDIATELY delete from D1!
                        val events = cfChatClient.pullRelayEvents("android", token).getOrNull().orEmpty()
                        if (events.isNotEmpty()) {
                            val ackEvIds = mutableListOf<String>()
                            for (ev in events) {
                                ackEvIds.add(ev.id)
                                ev.messageIds.forEach { mid ->
                                    when (ev.eventType) {
                                        "DELIVERED" -> messageDao.markDeliveredIfNotSeenOrDeleted(mid)
                                        "SEEN" -> messageDao.updateStatusIfNotDeleted(mid, MessageStatus.SEEN.name)
                                        "DELETE" -> {
                                            val empty = cryptoManager.encryptLocal(MessagePayload(MessageType.TEXT).toJsonString(), mid)
                                            messageDao.markDeleted(mid, empty)
                                            mediaStore.deleteEncryptedMedia(mid)
                                        }
                                    }
                                }
                            }
                            if (ackEvIds.isNotEmpty()) cfChatClient.ackRelayEvents(ackEvIds, token)
                        }
                    } else if (historyCrypto.hasKey()) {
                        // Legacy D1 history mode (fallback if Worker hasn't been redeployed with relay endpoints yet)
                        val since = prefs.getLong(KEY_CF_LAST_SYNC, 0L)
                        val rows = cfChatClient.syncMessages(since, token, 500).getOrNull().orEmpty()
                        if (rows.isNotEmpty()) {
                            var maxUpd = since
                            val toInsert = ArrayList<MessageEntity>(rows.size)
                            val deliveredIds = mutableListOf<String>()
                            for (row in rows) {
                                if (row.updatedAt > maxUpd) maxUpd = row.updatedAt
                                if (row.isDeleted) {
                                    val empty = cryptoManager.encryptLocal(MessagePayload(MessageType.TEXT).toJsonString(), row.id)
                                    messageDao.markDeleted(row.id, empty)
                                    continue
                                }
                                if (row.senderUid == myUid) {
                                    when (row.status) {
                                        "SEEN" -> messageDao.updateStatusIfNotDeleted(row.id, MessageStatus.SEEN.name)
                                        "DELIVERED" -> messageDao.markDeliveredIfNotSeenOrDeleted(row.id)
                                    }
                                } else if (row.status == "SENT") {
                                    deliveredIds.add(row.id)
                                }
                                val payload = runCatching {
                                    MessagePayload.fromJsonString(historyCrypto.decrypt(row.ciphertext, row.id))
                                }.getOrNull() ?: continue
                                toInsert.add(
                                    MessageEntity(
                                        id = row.id,
                                        senderUid = row.senderUid,
                                        type = payload.type.name,
                                        timestamp = row.createdAt,
                                        status = when {
                                            row.status == "SEEN" -> MessageStatus.SEEN.name
                                            row.status == "DELIVERED" -> MessageStatus.DELIVERED.name
                                            row.senderUid == myUid -> MessageStatus.SENT.name
                                            else -> MessageStatus.DELIVERED.name
                                        },
                                        uploadProgress = 1f,
                                        isDeleted = false,
                                        expiresAt = row.createdAt + AppConfig.RELAY_EXPIRY_MILLIS,
                                        mediaObjectPath = payload.mediaObjectPath,
                                        encryptedPayload = cryptoManager.encryptLocal(payload.toJsonString(), row.id)
                                    )
                                )
                            }
                            if (toInsert.isNotEmpty()) messageDao.insertAllIgnore(toInsert)
                            if (deliveredIds.isNotEmpty()) cfChatClient.updateStatus(deliveredIds, "DELIVERED", token)
                            if (maxUpd > since) prefs.edit().putLong(KEY_CF_LAST_SYNC, maxUpd).apply()
                        }
                    }

                    // 3. Presence: mostly GET (1 read), POST heartbeat at most once per 45s
                    val p = if (now - cfLastPresenceBeatMs >= 45_000L) {
                        cfLastPresenceBeatMs = now
                        cfChatClient.updatePresence(online = true, typing = null, idToken = token).getOrNull()
                    } else {
                        cfChatClient.getPresence(token).getOrNull()
                    }
                    if (p != null) {
                        _partnerPresence.value = _partnerPresence.value.copy(
                            online = p.online,
                            lastSeen = if (p.lastSeen > 0L) p.lastSeen else _partnerPresence.value.lastSeen,
                            typing = p.typing,
                            displayName = p.displayName ?: _partnerPresence.value.displayName,
                            photoBase64 = p.photoBase64 ?: _partnerPresence.value.photoBase64
                        )
                    }
                }
                kotlinx.coroutines.delay(if (cfRelayActive) 2500L else 3500L)
            }
        }
    }

    private fun stopListenersInternalCf() {
        cfSyncJob?.cancel()
        cfSyncJob = null
    }

    private var relayListener: ListenerRegistration? = null
    private var eventsListener: ListenerRegistration? = null
    private var partnerListener: ListenerRegistration? = null
    private var historyListener: ListenerRegistration? = null
    private val inFlightRelayIds = java.util.Collections.synchronizedSet(mutableSetOf<String>())
    private val inFlightEventIds = java.util.Collections.synchronizedSet(mutableSetOf<String>())
    private val processedEventIds = java.util.Collections.synchronizedSet(mutableSetOf<String>())
    private val decryptedPayloadCache = LruCache<String, Pair<Int, MessagePayload>>(250)

    fun clearDecryptedMemoryCache() {
        decryptedPayloadCache.evictAll()
    }

    fun refreshNetworkState() {
        _isOnline.value = checkNetworkConnected()
    }

    fun isLoggedIn(): Boolean = !_currentUid.value.isNullOrBlank()

    suspend fun signIn(email: String, password: String): Result<String> {
        val firebaseAuth = auth
            ?: return Result.failure(
                IllegalStateException("Firebase is not configured yet. Add app/google-services.json first.")
            )
        return runCatching {
            firebaseAuth.signInWithEmailAndPassword(email.trim(), password).await()
            val uid = firebaseAuth.currentUser?.uid ?: error("Authentication returned no user ID.")
            if (!AppConfig.isAllowedUser(uid)) {
                firebaseAuth.signOut()
                if (!AppConfig.isUidAllowlistConfigured) {
                    error("Configure ALLOWED_UID_A and ALLOWED_UID_B in local.properties first.")
                } else {
                    error("This account is not authorized for ChatMate.")
                }
            }
            _currentUid.value = uid
            publishDeviceProfileAndStartSync()
            uid
        }
    }

    fun signOut() {
        stopListeners()
        setPresence(online = false, typing = false)
        auth?.signOut()
        _currentUid.value = null
        _partnerPresence.value = PartnerPresence()
        _myProfile.value = MyProfile()
        _lastSendError.value = null
        clearDecryptedMemoryCache()
        mediaStore.clearDecryptedCache()
        prefs.edit()
            .remove(KEY_MY_NAME)
            .remove(KEY_MY_PHOTO)
            .remove(KEY_PARTNER_PUBKEY)
            .apply()
    }

    private fun loadCachedMyProfile(): MyProfile {
        val user = auth?.currentUser
        val uid = user?.uid.orEmpty()
        val fallbackName = when (uid) {
            AppConfig.allowedUidA -> AppConfig.userNameA
            AppConfig.allowedUidB -> AppConfig.userNameB
            else -> ""
        }
        return MyProfile(
            uid = uid,
            email = user?.email.orEmpty(),
            displayName = prefs.getString(KEY_MY_NAME, fallbackName).orEmpty().ifBlank { fallbackName },
            photoBase64 = prefs.getString(KEY_MY_PHOTO, null)?.takeIf { it.isNotBlank() }
        )
    }

    suspend fun updateMyDisplayName(newName: String): Result<Unit> = runCatching {
        val trimmed = newName.trim()
        require(trimmed.isNotEmpty() && trimmed.length <= 40) {
            "Name must be between 1 and 40 characters."
        }
        val uid = _currentUid.value ?: error("Not signed in.")
        prefs.edit().putString(KEY_MY_NAME, trimmed).apply()
        _myProfile.value = _myProfile.value.copy(displayName = trimmed)
        val db = firestore ?: error("Firebase is not initialized.")
        db.collection("users").document(uid)
            .set(mapOf("displayName" to trimmed, "updatedAt" to System.currentTimeMillis()), SetOptions.merge())
            .await()
    }

    suspend fun updateMyProfilePhotoBytes(jpegBytes: ByteArray): Result<Unit> = runCatching {
        val uid = _currentUid.value ?: error("Not signed in.")
        val base64 = Base64.encodeToString(jpegBytes, Base64.NO_WRAP)

        prefs.edit().putString(KEY_MY_PHOTO, base64).apply()
        _myProfile.value = _myProfile.value.copy(photoBase64 = base64)
        val db = firestore ?: error("Firebase is not initialized.")
        db.collection("users").document(uid)
            .set(mapOf("photoBase64" to base64, "updatedAt" to System.currentTimeMillis()), SetOptions.merge())
            .await()
    }

    suspend fun updateMyProfilePhoto(uri: Uri): Result<Unit> = runCatching {
        val uid = _currentUid.value ?: error("Not signed in.")
        val raw = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            ?: error("Could not read selected image.")

        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(raw, 0, raw.size, bounds)
        var sample = 1
        while (bounds.outWidth / sample > 1024 || bounds.outHeight / sample > 1024) {
            sample *= 2
        }
        val decodedRaw = BitmapFactory.decodeByteArray(
            raw,
            0,
            raw.size,
            BitmapFactory.Options().apply { inSampleSize = sample }
        ) ?: error("Invalid image file.")

        val decoded = applyExifOrientation(decodedRaw, raw)
        val size = minOf(decoded.width, decoded.height)
        val x = (decoded.width - size) / 2
        val y = (decoded.height - size) / 2
        val square = Bitmap.createBitmap(decoded, x, y, size, size)
        val scaled = Bitmap.createScaledBitmap(square, 256, 256, true)
        val out = ByteArrayOutputStream()
        scaled.compress(Bitmap.CompressFormat.JPEG, 78, out)
        val base64 = Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)

        prefs.edit().putString(KEY_MY_PHOTO, base64).apply()
        _myProfile.value = _myProfile.value.copy(photoBase64 = base64)
        val db = firestore ?: error("Firebase is not initialized.")
        db.collection("users").document(uid)
            .set(mapOf("photoBase64" to base64, "updatedAt" to System.currentTimeMillis()), SetOptions.merge())
            .await()
    }

    private fun applyExifOrientation(bitmap: Bitmap, rawBytes: ByteArray): Bitmap {
        val orientation = runCatching {
            ByteArrayInputStream(rawBytes).use { stream ->
                ExifInterface(stream).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL
                )
            }
        }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)

        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                matrix.postRotate(90f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                matrix.postRotate(270f)
                matrix.postScale(-1f, 1f)
            }
            else -> return bitmap
        }
        return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
    }

    suspend fun removeMyProfilePhoto(): Result<Unit> = runCatching {
        val uid = _currentUid.value ?: error("Not signed in.")
        prefs.edit().remove(KEY_MY_PHOTO).apply()
        _myProfile.value = _myProfile.value.copy(photoBase64 = null)
        val db = firestore ?: error("Firebase is not initialized.")
        db.collection("users").document(uid)
            .set(mapOf("photoBase64" to "", "updatedAt" to System.currentTimeMillis()), SetOptions.merge())
            .await()
    }

    suspend fun changeEmail(currentPassword: String, newEmail: String): Result<String> = runCatching {
        val trimmedEmail = newEmail.trim()
        require(trimmedEmail.contains("@") && trimmedEmail.contains(".")) {
            "Enter a valid email address."
        }
        require(currentPassword.isNotBlank()) { "Enter your current password." }
        val user = auth?.currentUser ?: error("Not signed in.")
        val currentEmail = user.email ?: error("Current account has no email.")
        val credential = EmailAuthProvider.getCredential(currentEmail, currentPassword)
        user.reauthenticate(credential).await()
        user.verifyBeforeUpdateEmail(trimmedEmail).await()
        _myProfile.value = _myProfile.value.copy(email = user.email.orEmpty())
        "Verification email sent to $trimmedEmail. Open it to finish changing your email."
    }

    suspend fun changePassword(currentPassword: String, newPassword: String): Result<String> = runCatching {
        require(currentPassword.isNotBlank()) { "Enter your current password." }
        require(newPassword.length >= 6) { "New password must be at least 6 characters." }
        val user = auth?.currentUser ?: error("Not signed in.")
        val currentEmail = user.email ?: error("Current account has no email.")
        val credential = EmailAuthProvider.getCredential(currentEmail, currentPassword)
        user.reauthenticate(credential).await()
        user.updatePassword(newPassword).await()
        "Password updated successfully."
    }

    suspend fun publishDeviceProfileAndStartSync() {
        val uid = _currentUid.value ?: return
        if (!AppConfig.isAllowedUser(uid)) {
            signOut()
            return
        }
        val db = firestore ?: return
        // Verify account has not been disabled/revoked server-side
        val revoked = runCatching {
            auth?.currentUser?.getIdToken(true)?.await()
        }.exceptionOrNull() is com.google.firebase.auth.FirebaseAuthInvalidUserException
        if (revoked) {
            signOut()
            return
        }
        _myProfile.value = loadCachedMyProfile()
        val myPubKey = cryptoManager.exportPublicKeyBase64()
        prefs.edit().putString(KEY_MY_PUBKEY, myPubKey).apply()

        val token = runCatching { Firebase.messaging.token.await() }.getOrNull()
        val data = buildMap<String, Any> {
            put("publicKey", myPubKey)
            put("ecdhPublicKey", ecdhBridge.publicKeySpkiBase64)
            put("online", true)
            put("lastSeen", System.currentTimeMillis())
            put("typing", false)
            put("updatedAt", System.currentTimeMillis())
            if (_myProfile.value.displayName.isNotBlank()) {
                put("displayName", _myProfile.value.displayName)
            }
            if (!token.isNullOrBlank()) put("fcmToken", token)
        }
        runCatching { db.collection("users").document(uid).set(data, SetOptions.merge()).await() }
        autoPruneOwnWebDevices(uid)
        // Fetch own profile fields from Firestore (in case user updated name/photo on reinstall)
        runCatching {
            val snap = db.collection("users").document(uid).get().await()
            quotaTracker.recordReads(1)
            val remoteName = snap.getString("displayName")?.takeIf { it.isNotBlank() }
            val remotePhoto = snap.getString("photoBase64")?.takeIf { it.isNotBlank() }
            if (remoteName != null) prefs.edit().putString(KEY_MY_NAME, remoteName).apply()
            if (remotePhoto != null) prefs.edit().putString(KEY_MY_PHOTO, remotePhoto).apply()
            cachedOwnWebDevices = extractActiveWebDevices(snap.get("webDevices") as? Map<*, *>)
            _myProfile.value = loadCachedMyProfile()
        }
        startListeners(uid)
        expireAndRetryPending()
    }

    suspend fun updateFcmToken(token: String) {
        val uid = _currentUid.value ?: return
        val db = firestore ?: return
        runCatching {
            db.collection("users").document(uid)
                .set(mapOf("fcmToken" to token, "updatedAt" to System.currentTimeMillis()), SetOptions.merge())
                .await()
        }.onFailure {
            Log.w(TAG, "Failed to update FCM token: ${it.javaClass.simpleName}")
        }
    }

    /** Refreshes the device FCM token into Firestore whenever the app comes online/foreground. */
    fun syncFcmTokenIfNeeded() {
        if (!isLoggedIn()) return
        scope.launch {
            val token = runCatching { Firebase.messaging.token.await() }.getOrNull()
            if (!token.isNullOrBlank()) {
                updateFcmToken(token)
            } else {
                Log.w(TAG, "FCM token unavailable")
            }
        }
    }

    private var typingExpiryJob: kotlinx.coroutines.Job? = null

    /**
     * Updates online/lastSeen strictly on foreground/background changes and at most once per minute.
     */
    fun setPresence(online: Boolean, typing: Boolean = false) {
        val uid = _currentUid.value ?: return
        val now = System.currentTimeMillis()
        val stateChanged = lastOnlineWritten != online
        val cooledDown = (now - lastOnlineWriteAtMs) >= ONLINE_THROTTLE_MS
        if (cfD1Active) {
            if (stateChanged || cooledDown || typing != lastTypingWritten) {
                lastOnlineWritten = online
                lastOnlineWriteAtMs = now
                lastTypingWritten = online && typing
                cfLastPresenceBeatMs = now
                scope.launch {
                    val token = runCatching { auth?.currentUser?.getIdToken(false)?.await()?.token }.getOrNull() ?: return@launch
                    cfChatClient.updatePresence(online = online, typing = if (online) typing else false, idToken = token)
                }
            }
            return
        }
        val db = firestore ?: return
        if (stateChanged || cooledDown) {
            lastOnlineWritten = online
            lastOnlineWriteAtMs = now
            val updates = mapOf(
                "online" to online,
                "lastSeen" to now,
                "typing" to (if (online) typing else false),
                "typingAt" to (if (online && typing) now else 0L),
                "updatedAt" to now
            )
            scope.launch {
                runCatching {
                    db.collection("users").document(uid).set(updates, SetOptions.merge()).await()
                    quotaTracker.recordWrites(1)
                }
            }
        } else if (typing != lastTypingWritten) {
            setTyping(typing)
        }
    }

    /**
     * Updates ONLY typing/typingAt fields on users/{uid}, throttled to at most once per 3 seconds.
     */
    fun setTyping(typing: Boolean) {
        val uid = _currentUid.value ?: return
        val now = System.currentTimeMillis()
        if (typing && lastTypingWritten && (now - lastTypingWriteAtMs) < TYPING_THROTTLE_MS) {
            return
        }
        if (!typing && !lastTypingWritten) {
            return
        }
        if (cfD1Active) {
            lastTypingWritten = typing
            lastTypingWriteAtMs = now
            scope.launch {
                val token = runCatching { auth?.currentUser?.getIdToken(false)?.await()?.token }.getOrNull() ?: return@launch
                cfChatClient.updatePresence(online = null, typing = typing, idToken = token)
            }
            return
        }
        val db = firestore ?: return
        lastTypingWritten = typing
        lastTypingWriteAtMs = now
        val updates = mapOf(
            "typing" to typing,
            "typingAt" to (if (typing) now else 0L)
        )
        scope.launch {
            runCatching {
                db.collection("users").document(uid).set(updates, SetOptions.merge()).await()
                quotaTracker.recordWrites(1)
            }
        }
    }

    /**
     * Paging 3 stream that loads ONLY 30 rows at a time from SQLCipher Room and decrypts
     * each row strictly as it is paged in. Never decrypts older unread rows in memory.
     */
    fun pagedMessages(): Flow<PagingData<ChatMessage>> {
        val myUid = _currentUid.value.orEmpty()
        return Pager(
            config = PagingConfig(
                pageSize = AppConfig.CHAT_PAGE_SIZE,
                initialLoadSize = AppConfig.CHAT_PAGE_SIZE,
                prefetchDistance = 5,
                enablePlaceholders = false
            ),
            pagingSourceFactory = { messageDao.pagingSourceNewestFirst() }
        ).flow.map { pagingData ->
            pagingData.map { entity -> decryptRowOnDemand(entity, myUid) }
        }
    }

    private fun decryptRowOnDemand(entity: MessageEntity, myUid: String): ChatMessage {
        if (entity.isDeleted) {
            return ChatMessage(
                id = entity.id,
                senderUid = entity.senderUid,
                isMine = entity.senderUid == myUid,
                timestamp = entity.timestamp,
                status = MessageStatus.DELETED,
                uploadProgress = 0f,
                isDeleted = true,
                type = MessageType.from(entity.type),
                text = "",
                fileName = null,
                mimeType = null,
                sizeBytes = 0L,
                durationMs = 0L,
                mediaObjectPath = null,
                mediaKeyBase64 = null,
                thumbnailBase64 = null,
                hasLocalEncryptedMedia = false
            )
        }

        val cipherHash = entity.encryptedPayload.contentHashCode()
        val cached = decryptedPayloadCache.get(entity.id)
        val payload = if (cached != null && cached.first == cipherHash) {
            cached.second
        } else {
            runCatching {
                val json = cryptoManager.decryptLocal(entity.encryptedPayload, entity.id)
                MessagePayload.fromJsonString(json)
            }.getOrElse {
                MessagePayload(type = MessageType.from(entity.type), text = "")
            }.also {
                decryptedPayloadCache.put(entity.id, cipherHash to it)
            }
        }

        return ChatMessage(
            id = entity.id,
            senderUid = entity.senderUid,
            isMine = entity.senderUid == myUid,
            timestamp = entity.timestamp,
            status = runCatching { MessageStatus.valueOf(entity.status) }.getOrDefault(MessageStatus.PENDING),
            uploadProgress = entity.uploadProgress,
            isDeleted = false,
            type = payload.type,
            text = payload.text,
            fileName = payload.fileName,
            mimeType = payload.mimeType,
            sizeBytes = payload.sizeBytes,
            durationMs = payload.durationMs,
            mediaObjectPath = payload.mediaObjectPath ?: entity.mediaObjectPath,
            mediaKeyBase64 = payload.mediaKeyBase64,
            thumbnailBase64 = payload.thumbnailBase64,
            hasLocalEncryptedMedia = mediaStore.hasEncryptedMedia(entity.id),
            replyTo = payload.replyTo
        )
    }

    fun getSafetyCode(): String? {
        val myKey = prefs.getString(KEY_MY_PUBKEY, null) ?: runCatching {
            cryptoManager.exportPublicKeyBase64().also {
                prefs.edit().putString(KEY_MY_PUBKEY, it).apply()
            }
        }.getOrNull() ?: return null
        val partnerKey = _partnerPresence.value.publicKeyBase64
            ?: prefs.getString(KEY_PARTNER_PUBKEY, null)
            ?: return null
        return cryptoManager.computeSafetyCode(myKey, partnerKey)
    }

    suspend fun sendTextMessage(text: String, replyTo: ReplyReference? = null): Result<Unit> {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return Result.success(Unit)
        val myUid = _currentUid.value ?: return Result.failure(IllegalStateException("Not logged in"))
        val now = System.currentTimeMillis()
        val id = UUID.randomUUID().toString()
        val payload = MessagePayload(type = MessageType.TEXT, text = trimmed, replyTo = replyTo)
        val entity = MessageEntity(
            id = id,
            senderUid = myUid,
            type = MessageType.TEXT.name,
            timestamp = now,
            status = MessageStatus.PENDING.name,
            uploadProgress = 0f,
            isDeleted = false,
            expiresAt = now + AppConfig.RELAY_EXPIRY_MILLIS,
            encryptedPayload = cryptoManager.encryptLocal(payload.toJsonString(), id)
        )
        messageDao.insertIgnore(entity)
        scope.launch { attemptRelaySend(entity, payload) }
        return Result.success(Unit)
    }

    suspend fun sendMediaMessage(
        type: MessageType,
        media: PreparedMedia,
        replyTo: ReplyReference? = null
    ): Result<Unit> {
        val myUid = _currentUid.value ?: return Result.failure(IllegalStateException("Not logged in"))
        val now = System.currentTimeMillis()
        val id = UUID.randomUUID().toString()
        val mediaKey = cryptoManager.generateMediaKeyBase64()
        val objectPath = "$myUid/$id.enc"

        // Encrypt & save permanently to app-private filesDir/media/ first (offline-safe).
        mediaStore.saveEncryptedMedia(id, media.bytes, mediaKey)

        val payload = MessagePayload(
            type = type,
            fileName = media.fileName,
            mimeType = media.mimeType,
            sizeBytes = media.bytes.size.toLong(),
            durationMs = media.durationMs,
            mediaObjectPath = objectPath,
            mediaKeyBase64 = mediaKey,
            thumbnailBase64 = media.thumbnailBase64,
            replyTo = replyTo
        )
        val entity = MessageEntity(
            id = id,
            senderUid = myUid,
            type = type.name,
            timestamp = now,
            status = MessageStatus.PENDING.name,
            uploadProgress = 0f,
            isDeleted = false,
            expiresAt = now + AppConfig.RELAY_EXPIRY_MILLIS,
            mediaObjectPath = objectPath,
            encryptedPayload = cryptoManager.encryptLocal(payload.toJsonString(), id)
        )
        messageDao.insertIgnore(entity)
        scope.launch { attemptRelaySend(entity, payload) }
        return Result.success(Unit)
    }

    /** Retry a single pending or failed message. */
    suspend fun retryMessage(messageId: String) {
        val entity = messageDao.getById(messageId) ?: return
        if (entity.isDeleted) return
        val payload = runCatching {
            MessagePayload.fromJsonString(cryptoManager.decryptLocal(entity.encryptedPayload, entity.id))
        }.getOrNull() ?: return
        messageDao.updateStatus(messageId, MessageStatus.PENDING.name, 0f)
        attemptRelaySend(entity, payload)
    }

    /** Delete my own message for both users, including local and cloud encrypted files. */
    suspend fun deleteForBoth(messageId: String) {
        val myUid = _currentUid.value ?: return
        val entity = messageDao.getById(messageId) ?: return
        if (entity.senderUid != myUid) return

        val emptyCipher = cryptoManager.encryptLocal(MessagePayload(MessageType.TEXT).toJsonString(), messageId)
        messageDao.markDeleted(messageId, emptyCipher)
        mediaStore.deleteEncryptedMedia(messageId)

        val db = firestore ?: return
        val partnerUid = AppConfig.partnerUidFor(myUid) ?: return
        val idToken = runCatching { auth?.currentUser?.getIdToken(false)?.await()?.token }.getOrNull()

        // Best-effort cleanup of any undelivered relay doc & Supabase object.
        runCatching { db.collection("relay").document(messageId).delete().await() }
        if (entity.mediaObjectPath != null && idToken != null) {
            storageClient.deleteObject(entity.mediaObjectPath, idToken)
        }

        if (cfRelayActive && idToken != null) {
            val evs = mutableListOf<org.json.JSONObject>()
            val partnerTargets = cachedCfPartnerDevices.ifEmpty {
                listOf(com.veylco.chatmate.data.remote.CfDeviceInfo("android", "android", "", System.currentTimeMillis()))
            }
            partnerTargets.forEach { dev ->
                evs.add(
                    org.json.JSONObject().apply {
                        put("id", UUID.randomUUID().toString())
                        put("recipientUid", partnerUid)
                        put("targetDeviceId", dev.deviceId)
                        put("eventType", "DELETE")
                        put("messageIds", org.json.JSONArray(listOf(messageId)))
                        put("isSelfSync", false)
                    }
                )
            }
            cachedCfSelfDevices.filter { it.platform == "web" }.forEach { dev ->
                evs.add(
                    org.json.JSONObject().apply {
                        put("id", UUID.randomUUID().toString())
                        put("recipientUid", myUid)
                        put("targetDeviceId", dev.deviceId)
                        put("eventType", "DELETE")
                        put("messageIds", org.json.JSONArray(listOf(messageId)))
                        put("isSelfSync", true)
                    }
                )
            }
            if (evs.isNotEmpty() && cfChatClient.sendRelayEvents(evs, idToken).isSuccess) {
                return
            }
        }
        if (cfD1Active && !cfRelayActive && idToken != null) {
            if (cfChatClient.deleteMessage(messageId, idToken).isSuccess) {
                return
            }
        }
        // Send DELETE event so the receiver removes their local encrypted copy as well.
        val eventId = UUID.randomUUID().toString()
        val now = System.currentTimeMillis()
        val eventData = hashMapOf(
            "id" to eventId,
            "senderUid" to myUid,
            "recipientUid" to partnerUid,
            "messageId" to messageId,
            "eventType" to "DELETE",
            "mediaObjectPath" to (entity.mediaObjectPath ?: ""),
            "createdAt" to now,
            "expiresAt" to (now + AppConfig.RELAY_EXPIRY_MILLIS)
        )
        runCatching { db.collection("events").document(eventId).set(eventData).await() }
        fanOutSelfSyncEventToOwnWebDevices(myUid, messageId, "DELETE")

        if (historyCrypto.hasKey()) {
            runCatching {
                val delCt = historyCrypto.encrypt("{}", messageId)
                db.collection("history").document(messageId).set(
                    mapOf(
                        "id" to messageId,
                        "senderUid" to myUid,
                        "type" to "TEXT",
                        "createdAt" to entity.timestamp,
                        "updatedAt" to now,
                        "isDeleted" to true,
                        "ciphertext" to delCt
                    )
                ).await()
                quotaTracker.recordWrites(1)
            }
        }
    }

    /** Mark incoming delivered messages as SEEN in ONE batched Firestore write per open. */
    suspend fun markIncomingSeen() {
        val myUid = _currentUid.value ?: return
        val partnerUid = AppConfig.partnerUidFor(myUid) ?: return
        val db = firestore ?: return
        val ids = messageDao.getUnseenIncomingIds(myUid)
        if (ids.isEmpty()) return
        messageDao.markAllIncomingSeen(myUid)
        if (cfRelayActive) {
            val token = runCatching { auth?.currentUser?.getIdToken(false)?.await()?.token }.getOrNull()
            if (token != null) {
                val targets = cachedCfPartnerDevices.ifEmpty {
                    listOf(com.veylco.chatmate.data.remote.CfDeviceInfo("android", "android", "", System.currentTimeMillis()))
                }
                val evs = targets.map { dev ->
                    org.json.JSONObject().apply {
                        put("id", UUID.randomUUID().toString())
                        put("recipientUid", partnerUid)
                        put("targetDeviceId", dev.deviceId)
                        put("eventType", "SEEN")
                        put("messageIds", org.json.JSONArray(ids.take(200)))
                        put("isSelfSync", false)
                    }
                }
                cfChatClient.sendRelayEvents(evs, token)
                return
            }
        }
        if (cfD1Active) {
            val token = runCatching { auth?.currentUser?.getIdToken(false)?.await()?.token }.getOrNull()
            if (token != null) {
                cfChatClient.updateStatus(ids, "SEEN", token)
                return
            }
        }
        val now = System.currentTimeMillis()
        // Batch all unseen message IDs into a single event document (1 write per open!)
        ids.chunked(200).forEach { chunk ->
            val eventId = UUID.randomUUID().toString()
            val eventData = mapOf(
                "id" to eventId,
                "senderUid" to myUid,
                "recipientUid" to partnerUid,
                "messageId" to chunk.first(),
                "messageIds" to chunk,
                "eventType" to "SEEN",
                "createdAt" to now,
                "expiresAt" to (now + AppConfig.RELAY_EXPIRY_MILLIS)
            )
            runCatching {
                db.collection("events").document(eventId).set(eventData).await()
                quotaTracker.recordWrites(1)
            }
        }
    }

    /** Loads non-deleted media (Photos, Videos, Voice, Files) newest-first straight from SQLCipher Room. */
    suspend fun loadGalleryMediaMessages(): List<ChatMessage> = kotlinx.coroutines.withContext(Dispatchers.IO) {
        val myUid = _currentUid.value.orEmpty()
        messageDao.getMediaMessagesNewestFirst().map { decryptRowOnDemand(it, myUid) }
    }

    /** Loads recent text messages (up to 500) to extract clickable https:// links without lag. */
    suspend fun loadGalleryLinkMessages(): List<ChatMessage> = kotlinx.coroutines.withContext(Dispatchers.IO) {
        val myUid = _currentUid.value.orEmpty()
        messageDao.getRecentTextMessages(500).map { decryptRowOnDemand(it, myUid) }
    }

    /** Decrypt an encrypted media file strictly on demand into temporary cacheDir/decrypted/. */
    fun decryptMediaForViewing(message: ChatMessage): File? {
        val key = message.mediaKeyBase64 ?: return null
        return runCatching {
            mediaStore.decryptToTempCache(message.id, key, message.mimeType)
        }.getOrNull()
    }

    suspend fun expireAndRetryPending() {
        val now = System.currentTimeMillis()
        messageDao.markExpiredAsFailed(now)
        val myUid = _currentUid.value ?: return
        val pending = messageDao.getPendingOutgoing(myUid, now)
        pending.forEach { entity ->
            val payload = runCatching {
                MessagePayload.fromJsonString(cryptoManager.decryptLocal(entity.encryptedPayload, entity.id))
            }.getOrNull() ?: return@forEach
            attemptRelaySend(entity, payload)
        }
    }

    suspend fun syncOnceIfAuthenticated(showNotification: Boolean = true) {
        val uid = auth?.currentUser?.uid ?: return
        if (!AppConfig.isAllowedUser(uid)) return
        _currentUid.value = uid
        val db = firestore ?: return
        val relayDocs = runCatching {
            db.collection("relay")
                .whereEqualTo("recipientUid", uid)
                .get()
                .await()
        }.getOrNull()
        relayDocs?.documents?.forEach { doc ->
            handleIncomingRelayDoc(uid, doc.id, doc.data ?: return@forEach, showNotification)
        }
    }

    fun startListeners(myUid: String) {
        stopListeners()
        val db = firestore ?: return
        val partnerUid = AppConfig.partnerUidFor(myUid)

        if (partnerUid != null) {
            partnerListener = db.collection("users").document(partnerUid)
                .addSnapshotListener { snap, _ ->
                    if (snap != null && snap.exists()) {
                        val pubKey = snap.getString("publicKey")
                        if (!pubKey.isNullOrBlank()) {
                            prefs.edit().putString(KEY_PARTNER_PUBKEY, pubKey).apply()
                        }
                        val rawTyping = snap.getBoolean("typing") ?: false
                        val typingAt = snap.getLong("typingAt") ?: 0L
                        val now = System.currentTimeMillis()
                        val isFreshTyping = rawTyping && (typingAt == 0L || (now - typingAt) < 9_000L)

                        typingExpiryJob?.cancel()
                        if (isFreshTyping) {
                            typingExpiryJob = scope.launch {
                                kotlinx.coroutines.delay(8_000L)
                                _partnerPresence.value = _partnerPresence.value.copy(typing = false)
                            }
                        }

                        partnerDocLoadedOnce = true
                        quotaTracker.recordReads(1)
                        _partnerPresence.value = PartnerPresence(
                            online = snap.getBoolean("online") ?: false,
                            lastSeen = snap.getLong("lastSeen") ?: 0L,
                            typing = isFreshTyping,
                            publicKeyBase64 = pubKey ?: prefs.getString(KEY_PARTNER_PUBKEY, null),
                            webEcdhPublicKeyBase64 = snap.getString("webEcdhPublicKey")?.takeIf { it.isNotBlank() },
                            webDevices = extractActiveWebDevices(snap.get("webDevices") as? Map<*, *>),
                            displayName = snap.getString("displayName")?.takeIf { it.isNotBlank() },
                            photoBase64 = snap.getString("photoBase64")?.takeIf { it.isNotBlank() }
                        )
                    }
                }
        }

        relayListener = db.collection("relay")
            .whereEqualTo("recipientUid", myUid)
            .addSnapshotListener { snap, _ ->
                val added = snap?.documentChanges?.filter {
                    it.type == com.google.firebase.firestore.DocumentChange.Type.ADDED
                }.orEmpty()
                if (added.isNotEmpty()) quotaTracker.recordReads(added.size)
                added.forEach { change ->
                    val doc = change.document
                    val data = doc.data
                    scope.launch { handleIncomingRelayDoc(myUid, doc.id, data) }
                }
            }

        eventsListener = db.collection("events")
            .whereEqualTo("recipientUid", myUid)
            .addSnapshotListener { snap, _ ->
                val added = snap?.documentChanges?.filter {
                    it.type == com.google.firebase.firestore.DocumentChange.Type.ADDED
                }.orEmpty()
                if (added.isNotEmpty()) quotaTracker.recordReads(added.size)
                added.forEach { change ->
                    val doc = change.document
                    val data = doc.data
                    scope.launch { handleIncomingEventDoc(doc.id, data) }
                }
            }
        startHistoryListener(myUid)
        startCloudflareSyncLoop(myUid)
    }

    suspend fun enableHistorySync(passphrase: String): Result<Int> = runCatching {
        val myUid = _currentUid.value ?: error("Not signed in.")
        val partnerUid = AppConfig.partnerUidFor(myUid) ?: error("Partner UID not configured.")
        val derived = historyCrypto.deriveKeyBytesOnly(passphrase, myUid, partnerUid)
        val useCf = cfD1Active || cfChatClient.isD1Ready(force = false)
        if (useCf) {
            val token = auth?.currentUser?.getIdToken(false)?.await()?.token
                ?: error("Auth token unavailable.")
            val existingCt = cfChatClient.getMeta(HistoryCrypto.CANARY_ID, token).getOrThrow()
            if (!existingCt.isNullOrBlank()) {
                val plain = runCatching {
                    historyCrypto.decrypt(existingCt, HistoryCrypto.CANARY_ID, derived)
                }.getOrNull()
                require(plain == HistoryCrypto.CANARY_TEXT) {
                    "Wrong Sync Passphrase — does not match existing cloud history."
                }
            } else {
                val ct = historyCrypto.encrypt(HistoryCrypto.CANARY_TEXT, HistoryCrypto.CANARY_ID, derived)
                cfChatClient.putMeta(HistoryCrypto.CANARY_ID, ct, token).getOrThrow()
            }
            cfD1Active = true
            historyCrypto.persistDerivedKey(derived)
            historyCrypto.resetLastSyncMs()
            prefs.edit().putLong(KEY_CF_LAST_SYNC, 0L).apply()
            _historySyncEnabled.value = true
            startCloudflareSyncLoop(myUid)
            return@runCatching 0
        }
        val db = firestore ?: error("Firebase is not initialized.")
        val metaRef = db.collection("history").document(HistoryCrypto.CANARY_ID)
        val metaSnap = metaRef.get().await()
        quotaTracker.recordReads(1)
        if (metaSnap.exists()) {
            val ct = metaSnap.getString("ciphertext").orEmpty()
            val plain = runCatching {
                historyCrypto.decrypt(ct, HistoryCrypto.CANARY_ID, derived)
            }.getOrNull()
            require(plain == HistoryCrypto.CANARY_TEXT) {
                "Wrong Sync Passphrase — does not match existing cloud history."
            }
        } else {
            val ct = historyCrypto.encrypt(HistoryCrypto.CANARY_TEXT, HistoryCrypto.CANARY_ID, derived)
            val now = System.currentTimeMillis()
            metaRef.set(
                mapOf(
                    "id" to HistoryCrypto.CANARY_ID,
                    "senderUid" to myUid,
                    "type" to "META",
                    "createdAt" to now,
                    "updatedAt" to now,
                    "isDeleted" to false,
                    "ciphertext" to ct
                )
            ).await()
            quotaTracker.recordWrites(1)
        }
        historyCrypto.persistDerivedKey(derived)
        historyCrypto.resetLastSyncMs()
        _historySyncEnabled.value = true
        startHistoryListener(myUid)
        0
    }

    fun disableHistorySync() {
        historyListener?.remove()
        historyListener = null
        historyCrypto.clearKey()
        _historySyncEnabled.value = false
    }

    suspend fun uploadLocalHistoryToCloud(onProgress: (done: Int, total: Int) -> Unit): Result<Int> = runCatching {
        require(historyCrypto.hasKey()) { "Enable Cloud History Sync passphrase first." }
        val all = messageDao.getAllOrdered().filter { !it.isDeleted }
        val total = all.size
        var uploaded = 0
        val chunkSize = 400
        if (cfD1Active) {
            val token = auth?.currentUser?.getIdToken(false)?.await()?.token
                ?: error("Auth token unavailable.")
            for (start in 0 until total step chunkSize) {
                val end = minOf(start + chunkSize, total)
                val items = ArrayList<org.json.JSONObject>(end - start)
                for (i in start until end) {
                    val entity = all[i]
                    val payload = runCatching {
                        MessagePayload.fromJsonString(cryptoManager.decryptLocal(entity.encryptedPayload, entity.id))
                    }.getOrNull() ?: continue
                    val ct = historyCrypto.encrypt(payload.toJsonString(), entity.id)
                    items.add(
                        org.json.JSONObject().apply {
                            put("id", entity.id)
                            put("senderUid", entity.senderUid)
                            put("type", entity.type)
                            put("createdAt", entity.timestamp)
                            put("ciphertext", ct)
                        }
                    )
                }
                if (items.isNotEmpty()) {
                    cfChatClient.sendBatch(items, token).getOrThrow()
                }
                uploaded = end
                onProgress(uploaded, total)
            }
            return@runCatching uploaded
        }
        val db = firestore ?: error("Firebase is not initialized.")
        for (start in 0 until total step chunkSize) {
            val end = minOf(start + chunkSize, total)
            val batch = db.batch()
            val now = System.currentTimeMillis()
            for (i in start until end) {
                val entity = all[i]
                val payload = runCatching {
                    MessagePayload.fromJsonString(cryptoManager.decryptLocal(entity.encryptedPayload, entity.id))
                }.getOrNull() ?: continue
                // Omit large inline thumbnails from Firestore history to stay ~700B-1KB/msg (10-13 lakh free!)
                val leanPayload = payload.copy(thumbnailBase64 = null, mediaKeyBase64 = null, mediaObjectPath = null)
                val ct = historyCrypto.encrypt(leanPayload.toJsonString(), entity.id)
                val ref = db.collection("history").document(entity.id)
                batch.set(
                    ref,
                    mapOf(
                        "id" to entity.id,
                        "senderUid" to entity.senderUid,
                        "type" to entity.type,
                        "createdAt" to entity.timestamp,
                        "updatedAt" to now,
                        "isDeleted" to false,
                        "ciphertext" to ct
                    )
                )
            }
            batch.commit().await()
            quotaTracker.recordWrites(end - start)
            uploaded = end
            onProgress(uploaded, total)
        }
        uploaded
    }

    /**
     * Approves a WhatsApp-style QR code scanned from ChatMate Web.
     * Encrypts the local history sync key with the PC's ephemeral ECDH public key
     * so not even the Cloudflare Worker can read messages or passphrases.
     */
    suspend fun approveQrLink(qrPayload: String): Result<Unit> = kotlinx.coroutines.withContext(Dispatchers.IO) {
        runCatching {
            require(AppConfig.isR2Configured) {
                "R2_WORKER_URL is not configured in local.properties."
            }
            val cleaned = qrPayload.trim()
            require(cleaned.startsWith("chatmate-link://")) {
                "Not a valid ChatMate Web QR code."
            }
            val bodyPart = cleaned.removePrefix("chatmate-link://")
            val sepIdx = bodyPart.indexOf('|')
            require(sepIdx > 0) { "Invalid QR code payload." }
            val sessionId = bodyPart.substring(0, sepIdx).trim()
            val pcPubKey = java.net.URLDecoder.decode(bodyPart.substring(sepIdx + 1).trim(), "UTF-8")
            require(sessionId.matches(Regex("^[0-9a-f]{32}$"))) { "Invalid QR session ID." }
            require(pcPubKey.length >= 40) { "Invalid QR public key." }

            val idToken = auth?.currentUser?.getIdToken(false)?.await()?.token
                ?: error("Not signed in — please sign in on your phone first.")

            val historyKeyB64 = historyCrypto.exportKeyBase64()
            val encHistoryKey = if (!historyKeyB64.isNullOrBlank()) {
                ecdhBridge.encrypt(historyKeyB64, pcPubKey, sessionId)
            } else {
                ""
            }

            val jsonBody = org.json.JSONObject().apply {
                put("sessionId", sessionId)
                put("androidEcdhPubKey", ecdhBridge.publicKeySpkiBase64)
                put("encryptedHistoryKey", encHistoryKey)
            }.toString()

            val mediaType = okhttp3.MediaType.Companion.run { "application/json; charset=utf-8".toMediaType() }
            val reqBody = okhttp3.RequestBody.Companion.run { jsonBody.toRequestBody(mediaType) }
            val request = okhttp3.Request.Builder()
                .url("${AppConfig.r2WorkerUrl}/link/approve")
                .addHeader("Authorization", "Bearer $idToken")
                .post(reqBody)
                .build()

            okhttp3.OkHttpClient().newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) {
                    val err = resp.body.string().take(200)
                    error("Could not link device (HTTP ${resp.code}): $err")
                }
            }

            // WhatsApp-style one-time local chat history push to newly linked PC (deleted from R2 right after PC downloads!)
            scope.launch {
                runCatching {
                    val recent = messageDao.getAllOrdered().filter { !it.isDeleted }.takeLast(500)
                    if (recent.isEmpty()) return@runCatching
                    val arr = org.json.JSONArray()
                    for (e in recent) {
                        val p = runCatching {
                            MessagePayload.fromJsonString(cryptoManager.decryptLocal(e.encryptedPayload, e.id))
                        }.getOrNull() ?: continue
                        arr.put(
                            org.json.JSONObject().apply {
                                put("id", e.id)
                                put("s", e.senderUid)
                                put("ts", e.timestamp)
                                put("t", p.type.name)
                                if (p.text.isNotEmpty()) put("body", p.text)
                                p.fileName?.let { put("fn", it) }
                                p.mimeType?.let { put("mt", it) }
                                if (p.sizeBytes > 0L) put("sz", p.sizeBytes)
                                if (p.durationMs > 0L) put("dur", p.durationMs)
                                p.replyTo?.let { put("rt", it.toJsonObject()) }
                            }
                        )
                    }
                    if (arr.length() == 0) return@runCatching
                    val encJson = ecdhBridge.encrypt(arr.toString(), pcPubKey, sessionId)
                    val syncReq = okhttp3.Request.Builder()
                        .url("${AppConfig.r2WorkerUrl}/link/sync/$sessionId")
                        .addHeader("Authorization", "Bearer $idToken")
                        .put(encJson.toByteArray(Charsets.UTF_8).let { bytes ->
                            val octType = okhttp3.MediaType.Companion.run { "application/octet-stream".toMediaType() }
                            okhttp3.RequestBody.Companion.run { bytes.toRequestBody(octType) }
                        })
                        .build()
                    okhttp3.OkHttpClient().newCall(syncReq).execute().close()
                }
            }
            Unit
        }
    }

    suspend fun isCloudflareD1Ready(): Boolean {
        if (cfD1Active) return true
        val ready = cfChatClient.isD1Ready(force = false)
        if (ready) cfD1Active = true
        return ready
    }

    suspend fun hasCloudHistoryCanary(): Boolean {
        if (cfD1Active || cfChatClient.isD1Ready(force = false)) {
            val token = runCatching { auth?.currentUser?.getIdToken(false)?.await()?.token }.getOrNull()
            if (token != null) {
                val res = cfChatClient.getMeta(HistoryCrypto.CANARY_ID, token)
                if (res.isSuccess) return !res.getOrNull().isNullOrBlank()
            }
        }
        val db = firestore ?: return false
        return runCatching {
            val snap = db.collection("history").document(HistoryCrypto.CANARY_ID).get().await()
            quotaTracker.recordReads(1)
            snap.exists()
        }.getOrDefault(false)
    }

    suspend fun archiveHistoryToR2(onProgress: (String) -> Unit): Result<Pair<Int, Long>> = runCatching {
        val myUid = _currentUid.value ?: error("Not signed in.")
        val partnerUid = AppConfig.partnerUidFor(myUid) ?: error("Partner UID not configured.")
        val db = firestore ?: error("Firebase is not initialized.")
        require(historyCrypto.hasKey()) { "Enable Cloud History Sync passphrase first." }
        require(AppConfig.isR2Configured) { "Cloudflare R2 is not configured (add R2_WORKER_URL to local.properties)." }

        val allowed = setOf(myUid, partnerUid)
        val items = messageDao.getAllOrdered().filter { !it.isDeleted && it.senderUid in allowed }
        require(items.isNotEmpty()) { "No messages to archive." }

        onProgress("Compressing ${items.size} messages…")
        val arr = org.json.JSONArray()
        for (entity in items) {
            val payload = runCatching {
                MessagePayload.fromJsonString(cryptoManager.decryptLocal(entity.encryptedPayload, entity.id))
            }.getOrNull() ?: continue
            val obj = org.json.JSONObject().apply {
                put("id", entity.id)
                put("s", entity.senderUid)
                put("ts", entity.timestamp)
                put("t", payload.type.name)
                if (payload.text.isNotEmpty()) put("body", payload.text)
                payload.fileName?.let { put("fn", it) }
                payload.mimeType?.let { put("mt", it) }
                if (payload.sizeBytes > 0L) put("sz", payload.sizeBytes)
                if (payload.durationMs > 0L) put("dur", payload.durationMs)
                payload.replyTo?.let { put("rt", it.toJsonObject()) }
            }
            arr.put(obj)
        }
        val count = arr.length()
        require(count > 0) { "No readable messages to archive." }

        val archiveId = "${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(6)}"
        val objectPath = "$myUid/archive_$archiveId.enc"
        val encBytes = historyCrypto.encryptArchiveBytes(arr.toString(), archiveId)
        require(encBytes.size <= 24 * 1024 * 1024) { "Archive exceeds 24 MB single-file limit." }

        val token = auth?.currentUser?.getIdToken(false)?.await()?.token
            ?: error("Auth token unavailable. Sign in again.")

        val mbText = String.format(java.util.Locale.US, "%.2f", encBytes.size / (1024.0 * 1024.0))
        onProgress("Uploading $mbText MB to R2…")
        storageClient.uploadEncryptedObject(objectPath, encBytes, token) { frac ->
            onProgress("Uploading to R2… ${(frac * 100).toInt()}%")
        }.getOrThrow()

        onProgress("Updating encrypted archive pointer…")
        val useCf = cfD1Active || cfChatClient.isD1Ready(force = false)
        val existingCt = if (useCf) {
            cfChatClient.getMeta(HistoryCrypto.ARCHIVE_ID, token).getOrNull().orEmpty()
        } else {
            val existingSnap = db.collection("history").document(HistoryCrypto.ARCHIVE_ID).get().await()
            quotaTracker.recordReads(1)
            if (existingSnap.exists()) existingSnap.getString("ciphertext").orEmpty() else ""
        }
        val archives = org.json.JSONArray()
        if (existingCt.isNotBlank()) {
            runCatching {
                val oldJson = org.json.JSONObject(historyCrypto.decrypt(existingCt, HistoryCrypto.ARCHIVE_ID))
                val oldArr = oldJson.optJSONArray("archives")
                if (oldArr != null) {
                    for (i in 0 until oldArr.length()) archives.put(oldArr.getJSONObject(i))
                }
            }
        }
        val now = System.currentTimeMillis()
        archives.put(
            org.json.JSONObject().apply {
                put("archiveId", archiveId)
                put("objectPath", objectPath)
                put("count", count)
                put("createdAt", now)
            }
        )
        val trimmed = org.json.JSONArray()
        val startIdx = maxOf(0, archives.length() - 50)
        for (i in startIdx until archives.length()) trimmed.put(archives.getJSONObject(i))

        val ptrCt = historyCrypto.encrypt(
            org.json.JSONObject().put("archives", trimmed).toString(),
            HistoryCrypto.ARCHIVE_ID
        )
        if (useCf) {
            cfChatClient.putMeta(HistoryCrypto.ARCHIVE_ID, ptrCt, token).getOrThrow()
        } else {
            db.collection("history").document(HistoryCrypto.ARCHIVE_ID).set(
                mapOf(
                    "id" to HistoryCrypto.ARCHIVE_ID,
                    "senderUid" to myUid,
                    "type" to "ARCHIVE",
                    "createdAt" to now,
                    "updatedAt" to now,
                    "isDeleted" to false,
                    "ciphertext" to ptrCt
                )
            ).await()
            quotaTracker.recordWrites(1)
        }
        count to encBytes.size.toLong()
    }

    suspend fun restoreHistoryFromR2(
        allowMissing: Boolean = false,
        onProgress: (String) -> Unit
    ): Result<Int> = runCatching {
        val myUid = _currentUid.value ?: error("Not signed in.")
        require(historyCrypto.hasKey()) { "Enable Cloud History Sync passphrase first." }
        if (!AppConfig.isR2Configured) {
            if (allowMissing) return@runCatching 0
            error("Cloudflare R2 is not configured (add R2_WORKER_URL to local.properties).")
        }

        val token = auth?.currentUser?.getIdToken(false)?.await()?.token
            ?: error("Auth token unavailable. Sign in again.")

        onProgress("Reading archive index…")
        val useCf = cfD1Active || cfChatClient.isD1Ready(force = false)
        val ct = if (useCf) {
            cfChatClient.getMeta(HistoryCrypto.ARCHIVE_ID, token).getOrNull().orEmpty()
        } else {
            val db = firestore ?: error("Firebase is not initialized.")
            val archSnap = db.collection("history").document(HistoryCrypto.ARCHIVE_ID).get().await()
            quotaTracker.recordReads(1)
            if (archSnap.exists()) archSnap.getString("ciphertext").orEmpty() else ""
        }
        if (ct.isBlank()) {
            if (allowMissing) return@runCatching 0
            error("No R2 history archive found yet.")
        }
        val meta = org.json.JSONObject(historyCrypto.decrypt(ct, HistoryCrypto.ARCHIVE_ID))
        val archives = meta.optJSONArray("archives")
        if (archives == null || archives.length() == 0) {
            if (allowMissing) return@runCatching 0
            error("R2 history archive list is empty.")
        }

        var totalRestored = 0
        for (idx in 0 until archives.length()) {
            val entry = archives.getJSONObject(idx)
            val archiveId = entry.optString("archiveId")
            val objectPath = entry.optString("objectPath")
            if (archiveId.isBlank() || objectPath.isBlank()) continue

            onProgress("Downloading archive ${idx + 1}/${archives.length()} from R2…")
            val encBytes = storageClient.downloadEncryptedObject(objectPath, token).getOrThrow()
            onProgress("Decrypting archive ${idx + 1}/${archives.length()}…")
            val jsonText = historyCrypto.decryptArchiveBytes(encBytes, archiveId)
            val rows = org.json.JSONArray(jsonText)
            val batch = ArrayList<MessageEntity>(2000)
            for (i in 0 until rows.length()) {
                val r = rows.getJSONObject(i)
                val id = r.optString("id")
                val s = r.optString("s")
                val ts = r.optLong("ts", 0L)
                if (id.isBlank() || s.isBlank() || ts <= 0L) continue
                val payload = MessagePayload(
                    type = MessageType.from(r.optString("t", "TEXT")),
                    text = r.optString("body", ""),
                    fileName = r.optString("fn").takeIf { it.isNotBlank() },
                    mimeType = r.optString("mt").takeIf { it.isNotBlank() },
                    sizeBytes = r.optLong("sz", 0L),
                    durationMs = r.optLong("dur", 0L),
                    replyTo = ReplyReference.fromJsonObject(r.optJSONObject("rt"))
                )
                batch.add(
                    MessageEntity(
                        id = id,
                        senderUid = s,
                        type = payload.type.name,
                        timestamp = ts,
                        status = if (s == myUid) MessageStatus.SENT.name else MessageStatus.SEEN.name,
                        uploadProgress = 1f,
                        isDeleted = false,
                        expiresAt = ts + AppConfig.RELAY_EXPIRY_MILLIS,
                        mediaObjectPath = null,
                        encryptedPayload = cryptoManager.encryptLocal(payload.toJsonString(), id)
                    )
                )
                if (batch.size >= 2000) {
                    messageDao.insertAllIgnore(batch)
                    totalRestored += batch.size
                    batch.clear()
                }
            }
            if (batch.isNotEmpty()) {
                messageDao.insertAllIgnore(batch)
                totalRestored += batch.size
            }
        }
        totalRestored
    }

    private fun startHistoryListener(myUid: String) {
        historyListener?.remove()
        historyListener = null
        if (!historyCrypto.hasKey()) return
        val db = firestore ?: return
        val lastSync = historyCrypto.getLastSyncMs()
        val query = if (lastSync > 0L) {
            db.collection("history")
                .whereGreaterThan("updatedAt", lastSync)
                .orderBy("updatedAt", com.google.firebase.firestore.Query.Direction.ASCENDING)
                .limit(300)
        } else {
            // Hard safety cap: never pull 17,000+ old docs on fresh link/install; older history comes from R2 Archive (1 read)!
            db.collection("history")
                .orderBy("updatedAt", com.google.firebase.firestore.Query.Direction.DESCENDING)
                .limit(200)
        }
        historyListener = query.addSnapshotListener { snap, _ ->
            val changes = snap?.documentChanges?.filter {
                it.type == com.google.firebase.firestore.DocumentChange.Type.ADDED ||
                    it.type == com.google.firebase.firestore.DocumentChange.Type.MODIFIED
            }.orEmpty()
            if (changes.isEmpty()) return@addSnapshotListener
            quotaTracker.recordReads(changes.size)
            scope.launch {
                var maxUpdated = lastSync
                val toInsert = ArrayList<MessageEntity>(changes.size)
                for (ch in changes) {
                    val doc = ch.document
                    val docId = doc.id
                    if (docId == HistoryCrypto.CANARY_ID || docId == HistoryCrypto.ARCHIVE_ID) continue
                    val updatedAt = doc.getLong("updatedAt") ?: doc.getLong("createdAt") ?: 0L
                    if (updatedAt > maxUpdated) maxUpdated = updatedAt
                    val isDeleted = doc.getBoolean("isDeleted") ?: false
                    if (isDeleted) {
                        val empty = cryptoManager.encryptLocal(MessagePayload(MessageType.TEXT).toJsonString(), docId)
                        messageDao.markDeleted(docId, empty)
                        continue
                    }
                    val ct = doc.getString("ciphertext").orEmpty()
                    if (ct.isBlank()) continue
                    val payload = runCatching {
                        MessagePayload.fromJsonString(historyCrypto.decrypt(ct, docId))
                    }.getOrNull() ?: continue
                    val senderUid = doc.getString("senderUid").orEmpty()
                    val createdAt = doc.getLong("createdAt") ?: updatedAt.takeIf { it > 0L } ?: System.currentTimeMillis()
                    toInsert.add(
                        MessageEntity(
                            id = docId,
                            senderUid = senderUid,
                            type = payload.type.name,
                            timestamp = createdAt,
                            status = if (senderUid == myUid) MessageStatus.SENT.name else MessageStatus.SEEN.name,
                            uploadProgress = 1f,
                            isDeleted = false,
                            expiresAt = createdAt + AppConfig.RELAY_EXPIRY_MILLIS,
                            mediaObjectPath = null,
                            encryptedPayload = cryptoManager.encryptLocal(payload.toJsonString(), docId)
                        )
                    )
                }
                if (toInsert.isNotEmpty()) {
                    messageDao.insertAllIgnore(toInsert)
                }
                if (maxUpdated > lastSync) {
                    historyCrypto.setLastSyncMs(maxUpdated)
                }
            }
        }
    }

    fun stopListeners() {
        relayListener?.remove()
        relayListener = null
        eventsListener?.remove()
        eventsListener = null
        partnerListener?.remove()
        partnerListener = null
        historyListener?.remove()
        historyListener = null
        stopListenersInternalCf()
    }

    private suspend fun attemptRelaySend(entity: MessageEntity, payload: MessagePayload) {
        val db = firestore ?: run {
            _lastSendError.value = "Firebase is not initialized."
            Log.e(TAG, "attemptRelaySend aborted: firestore is null")
            return
        }
        val myUid = entity.senderUid
        val partnerUid = AppConfig.partnerUidFor(myUid) ?: run {
            _lastSendError.value = "Partner UID is not configured."
            Log.e(TAG, "attemptRelaySend aborted: partnerUid is null")
            return
        }
        if (!checkNetworkConnected()) {
            _isOnline.value = false
            _lastSendError.value = "No internet connection — message stays pending."
            Log.w(TAG, "attemptRelaySend aborted: offline")
            return
        }
        _isOnline.value = true

        // WhatsApp-style Ephemeral E2EE Relay on Cloudflare D1 (NO passphrase needed, deleted on delivery!)
        if (cfRelayActive) {
            val token = runCatching { auth?.currentUser?.getIdToken(false)?.await()?.token }.getOrNull()
            if (token == null) {
                _lastSendError.value = "Auth token unavailable. Please sign in again."
                return
            }
            if (payload.mediaObjectPath != null) {
                messageDao.updateStatus(entity.id, MessageStatus.UPLOADING.name, 0.05f)
                val encryptedBytes = mediaStore.readEncryptedBytes(entity.id) ?: run {
                    messageDao.updateStatus(entity.id, MessageStatus.FAILED.name, 0f)
                    _lastSendError.value = "Encrypted media file missing locally."
                    return
                }
                val uploadResult = storageClient.uploadEncryptedObject(
                    objectPath = payload.mediaObjectPath,
                    encryptedBytes = encryptedBytes,
                    firebaseIdToken = token,
                    onProgress = { progress ->
                        scope.launch { messageDao.updateStatus(entity.id, MessageStatus.UPLOADING.name, progress) }
                    }
                )
                if (uploadResult.isFailure) {
                    val errMsg = uploadResult.exceptionOrNull()?.message ?: "Media upload failed."
                    _lastSendError.value = "Media upload failed: $errMsg"
                    messageDao.updateStatus(entity.id, MessageStatus.PENDING.name, 0f)
                    return
                }
            }
            // Refresh device list if empty
            if (cachedCfPartnerDevices.isEmpty()) {
                cfChatClient.getDevices(token).onSuccess { (selfDevs, partnerDevs) ->
                    cachedCfSelfDevices = selfDevs
                    cachedCfPartnerDevices = partnerDevs
                    cfLastDevicesFetchMs = System.currentTimeMillis()
                }
            }
            val partnerTargets = cachedCfPartnerDevices
            val ownWebTargets = cachedCfSelfDevices.filter { it.platform == "web" }
            if (partnerTargets.isEmpty() && ownWebTargets.isEmpty()) {
                _lastSendError.value = "Waiting for partner to open ChatMate once (auto-registers encryption key)."
                return
            }
            val plainJson = payload.toJsonString()
            val envelopes = mutableListOf<org.json.JSONObject>()
            for (dev in partnerTargets) {
                val ct = ecdhBridge.encrypt(plainJson, dev.pubKey, entity.id)
                envelopes.add(
                    org.json.JSONObject().apply {
                        put("id", "${entity.id}_p_${dev.deviceId}")
                        put("logicalId", entity.id)
                        put("recipientUid", partnerUid)
                        put("targetDeviceId", dev.deviceId)
                        put("isSelfSync", false)
                        put("type", payload.type.name)
                        put("senderPubKey", ecdhBridge.publicKeySpkiBase64)
                        put("ciphertext", ct)
                        put("mediaObjectPath", payload.mediaObjectPath ?: "")
                        put("createdAt", entity.timestamp)
                        put("expiresAt", entity.expiresAt)
                    }
                )
            }
            for (dev in ownWebTargets) {
                val ct = ecdhBridge.encrypt(plainJson, dev.pubKey, entity.id)
                envelopes.add(
                    org.json.JSONObject().apply {
                        put("id", "${entity.id}_s_${dev.deviceId}")
                        put("logicalId", entity.id)
                        put("recipientUid", myUid)
                        put("targetDeviceId", dev.deviceId)
                        put("isSelfSync", true)
                        put("type", payload.type.name)
                        put("senderPubKey", ecdhBridge.publicKeySpkiBase64)
                        put("ciphertext", ct)
                        put("mediaObjectPath", payload.mediaObjectPath ?: "")
                        put("createdAt", entity.timestamp)
                        put("expiresAt", entity.expiresAt)
                    }
                )
            }
            val sendRes = cfChatClient.sendRelayEnvelopes(envelopes, token)
            if (sendRes.isSuccess) {
                _lastSendError.value = null
                messageDao.updateStatus(entity.id, MessageStatus.SENT.name, 1f)
                pushClient.notifyNewMessage(token, partnerUid).onFailure { err ->
                    Log.w(TAG, err.message ?: "Push trigger failed")
                }
            } else {
                val errMsg = sendRes.exceptionOrNull()?.message ?: "Relay send failed"
                _lastSendError.value = "Relay send failed: $errMsg"
            }
            return
        }

        // Legacy Cloudflare D1 history path (only if Worker hasn't deployed relay endpoints yet)
        if (cfD1Active) {
            if (!historyCrypto.hasKey()) {
                _lastSendError.value = "Sync Passphrase required — enter it in the popup or Settings → Backup to send via Cloudflare D1."
                return
            }
            val token = runCatching { auth?.currentUser?.getIdToken(false)?.await()?.token }.getOrNull()
            if (token == null) {
                _lastSendError.value = "Auth token unavailable. Please sign in again."
                return
            }
            if (payload.mediaObjectPath != null) {
                messageDao.updateStatus(entity.id, MessageStatus.UPLOADING.name, 0.05f)
                val encryptedBytes = mediaStore.readEncryptedBytes(entity.id) ?: run {
                    messageDao.updateStatus(entity.id, MessageStatus.FAILED.name, 0f)
                    _lastSendError.value = "Encrypted media file missing locally."
                    return
                }
                val uploadResult = storageClient.uploadEncryptedObject(
                    objectPath = payload.mediaObjectPath,
                    encryptedBytes = encryptedBytes,
                    firebaseIdToken = token,
                    onProgress = { progress ->
                        scope.launch {
                            messageDao.updateStatus(entity.id, MessageStatus.UPLOADING.name, progress)
                        }
                    }
                )
                if (uploadResult.isFailure) {
                    val errMsg = uploadResult.exceptionOrNull()?.message ?: "Media upload failed."
                    _lastSendError.value = "Media upload failed: $errMsg"
                    messageDao.updateStatus(entity.id, MessageStatus.PENDING.name, 0f)
                    return
                }
            }
            val cfSend = runCatching {
                val ct = historyCrypto.encrypt(payload.toJsonString(), entity.id)
                cfChatClient.sendMessage(entity.id, myUid, payload.type.name, entity.timestamp, ct, token).getOrThrow()
            }
            if (cfSend.isSuccess) {
                _lastSendError.value = null
                messageDao.updateStatus(entity.id, MessageStatus.SENT.name, 1f)
                pushClient.notifyNewMessage(token, partnerUid).onFailure { err ->
                    Log.w(TAG, err.message ?: "Push trigger failed")
                }
            } else {
                val errMsg = cfSend.exceptionOrNull()?.message ?: "Unknown error"
                Log.e(TAG, "Cloudflare D1 send failed: $errMsg")
                _lastSendError.value = "Cloudflare D1 send failed: $errMsg"
            }
            return
        }

        // Use cached partner presence from our live listener (0 extra Firestore .get() reads per message!)
        val cachedPartner = _partnerPresence.value
        val partnerSnap = if (!partnerDocLoadedOnce || (cachedPartner.publicKeyBase64.isNullOrBlank() && cachedPartner.webDevices.isEmpty() && cachedPartner.webEcdhPublicKeyBase64.isNullOrBlank())) {
            runCatching {
                db.collection("users").document(partnerUid).get().await().also {
                    quotaTracker.recordReads(1)
                    partnerDocLoadedOnce = true
                }
            }.onFailure { err ->
                Log.w(TAG, "Failed to fetch partner doc: ${err.message}")
            }.getOrNull()
        } else null

        val partnerPubKey = partnerSnap?.getString("publicKey")?.takeIf { it.isNotBlank() }?.also {
            prefs.edit().putString(KEY_PARTNER_PUBKEY, it).apply()
        }
            ?: cachedPartner.publicKeyBase64
            ?: prefs.getString(KEY_PARTNER_PUBKEY, null)

        // Only require Firebase ID token upfront when uploading media to Supabase Storage.
        var idToken: String? = null
        if (payload.mediaObjectPath != null) {
            idToken = runCatching {
                auth?.currentUser?.getIdToken(false)?.await()?.token
            }.onFailure { err ->
                Log.e(TAG, "getIdToken failed for media upload: ${err.message}")
            }.getOrNull()
            if (idToken == null) {
                _lastSendError.value = "Auth token unavailable for media upload. Check login."
                return
            }

            messageDao.updateStatus(entity.id, MessageStatus.UPLOADING.name, 0.05f)
            val encryptedBytes = mediaStore.readEncryptedBytes(entity.id) ?: run {
                messageDao.updateStatus(entity.id, MessageStatus.FAILED.name, 0f)
                _lastSendError.value = "Encrypted media file missing locally."
                return
            }
            val uploadResult = storageClient.uploadEncryptedObject(
                objectPath = payload.mediaObjectPath,
                encryptedBytes = encryptedBytes,
                firebaseIdToken = idToken,
                onProgress = { progress ->
                    scope.launch {
                        messageDao.updateStatus(entity.id, MessageStatus.UPLOADING.name, progress)
                    }
                }
            )
            if (uploadResult.isFailure) {
                val errMsg = uploadResult.exceptionOrNull()?.message ?: "Media upload failed."
                Log.e(TAG, "Media upload failed: $errMsg")
                _lastSendError.value = "Media upload failed: $errMsg"
                messageDao.updateStatus(entity.id, MessageStatus.PENDING.name, 0f)
                return
            }
        }

        var anySaved = false
        var lastError: String? = null

        // 2a. Hybrid-encrypt payload envelope using partner's Android Tink public keyset.
        if (!partnerPubKey.isNullOrBlank()) {
            val androidSend = runCatching {
                val ciphertext = cryptoManager.encryptForPartner(
                    plaintext = payload.toJsonString().toByteArray(Charsets.UTF_8),
                    partnerPublicKeyBase64 = partnerPubKey,
                    associatedData = entity.id.toByteArray(Charsets.UTF_8)
                )
                val relayDoc = hashMapOf(
                    "id" to entity.id,
                    "senderUid" to myUid,
                    "recipientUid" to partnerUid,
                    "type" to payload.type.name,
                    "ciphertext" to ciphertext,
                    "mediaObjectPath" to (payload.mediaObjectPath ?: ""),
                    "createdAt" to entity.timestamp,
                    "expiresAt" to entity.expiresAt
                )
                db.collection("relay").document(entity.id).set(relayDoc).await()
                quotaTracker.recordWrites(1)
            }
            if (androidSend.isSuccess) {
                anySaved = true
            } else {
                lastError = androidSend.exceptionOrNull()?.message ?: "Android relay write failed."
                Log.e(TAG, "Android relay send failed: $lastError")
            }
        } else {
            Log.w(TAG, "Partner Android publicKey missing; trying Web mirror.")
        }

        // 2b. Mirror an ECDH-encrypted copy to active partner Web browsers (uses cached devices — 0 extra reads!)
        val targets = cachedPartner.webDevices.ifEmpty {
            extractActiveWebDevices(partnerSnap?.get("webDevices") as? Map<*, *>)
        }

        if (targets.isNotEmpty()) {
            targets.forEach { (devId, pubKey) ->
                val webSend = runCatching {
                    val webCipher = ecdhBridge.encrypt(
                        plaintextJson = payload.toJsonString(),
                        peerPublicKeySpkiBase64 = pubKey,
                        messageId = entity.id
                    )
                    val webRelayDoc = hashMapOf(
                        "id" to entity.id,
                        "senderUid" to myUid,
                        "recipientUid" to partnerUid,
                        "type" to payload.type.name,
                        "encVersion" to "ecdh-v1",
                        "targetPlatform" to "web",
                        "targetDeviceId" to devId,
                        "senderEcdhPublicKey" to ecdhBridge.publicKeySpkiBase64,
                        "ciphertext" to webCipher,
                        "mediaObjectPath" to (payload.mediaObjectPath ?: ""),
                        "createdAt" to entity.timestamp,
                        "expiresAt" to entity.expiresAt
                    )
                    db.collection("relay").document("${entity.id}_w_$devId").set(webRelayDoc).await()
                    quotaTracker.recordWrites(1)
                }
                if (webSend.isSuccess) {
                    anySaved = true
                } else {
                    lastError = webSend.exceptionOrNull()?.message ?: "Web relay write failed."
                    Log.e(TAG, "Web relay send failed ($devId): $lastError")
                }
            }
        } else {
            val fallbackWebKey = cachedPartner.webEcdhPublicKeyBase64
                ?: partnerSnap?.getString("webEcdhPublicKey")?.takeIf { it.isNotBlank() }
            if (fallbackWebKey != null) {
                val webSend = runCatching {
                    val webCipher = ecdhBridge.encrypt(
                        plaintextJson = payload.toJsonString(),
                        peerPublicKeySpkiBase64 = fallbackWebKey,
                        messageId = entity.id
                    )
                    val webRelayDoc = hashMapOf(
                        "id" to entity.id,
                        "senderUid" to myUid,
                        "recipientUid" to partnerUid,
                        "type" to payload.type.name,
                        "encVersion" to "ecdh-v1",
                        "targetPlatform" to "web",
                        "senderEcdhPublicKey" to ecdhBridge.publicKeySpkiBase64,
                        "ciphertext" to webCipher,
                        "mediaObjectPath" to (payload.mediaObjectPath ?: ""),
                        "createdAt" to entity.timestamp,
                        "expiresAt" to entity.expiresAt
                    )
                    db.collection("relay").document("${entity.id}_w").set(webRelayDoc).await()
                }
                if (webSend.isSuccess) {
                    anySaved = true
                } else {
                    lastError = webSend.exceptionOrNull()?.message ?: "Web fallback relay write failed."
                    Log.e(TAG, "Web fallback relay send failed: $lastError")
                }
            }
        }

        if (!anySaved) {
            messageDao.updateStatus(entity.id, MessageStatus.PENDING.name, 0f)
            _lastSendError.value = lastError ?: "Partner has no encryption key yet — ask partner to open ChatMate."
            return
        }

        _lastSendError.value = null
        messageDao.updateStatus(entity.id, MessageStatus.SENT.name, 1f)

        // Option B: write 1 lean E2EE copy to permanent `history/{id}` so all devices stay synced forever
        if (historyCrypto.hasKey()) {
            runCatching {
                val leanPayload = payload.copy(thumbnailBase64 = null, mediaKeyBase64 = null, mediaObjectPath = null)
                val ct = historyCrypto.encrypt(leanPayload.toJsonString(), entity.id)
                db.collection("history").document(entity.id).set(
                    mapOf(
                        "id" to entity.id,
                        "senderUid" to myUid,
                        "type" to payload.type.name,
                        "createdAt" to entity.timestamp,
                        "updatedAt" to System.currentTimeMillis(),
                        "isDeleted" to false,
                        "ciphertext" to ct
                    )
                ).await()
                quotaTracker.recordWrites(1)
            }.onFailure { err ->
                Log.w(TAG, "History write failed: ${err.message}")
            }
        }

        // 2c. Only fan out relay self-sync copies when Option B Cloud History is NOT enabled
        // (when Cloud History IS enabled, `history/{id}` already syncs ALL devices in 1 write!)
        if (!historyCrypto.hasKey()) {
            runCatching {
                val ownTargets = cachedOwnWebDevices
                ownTargets.forEach { (devId, pubKey) ->
                    runCatching {
                        val selfCipher = ecdhBridge.encrypt(
                            plaintextJson = payload.toJsonString(),
                            peerPublicKeySpkiBase64 = pubKey,
                            messageId = entity.id
                        )
                        val selfRelayDoc = hashMapOf(
                            "id" to entity.id,
                            "senderUid" to myUid,
                            "recipientUid" to myUid,
                            "type" to payload.type.name,
                            "encVersion" to "ecdh-v1",
                            "isSelfSync" to true,
                            "targetPlatform" to "web",
                            "targetDeviceId" to devId,
                            "senderEcdhPublicKey" to ecdhBridge.publicKeySpkiBase64,
                            "ciphertext" to selfCipher,
                            "mediaObjectPath" to (payload.mediaObjectPath ?: ""),
                            "createdAt" to entity.timestamp,
                            "expiresAt" to entity.expiresAt
                        )
                        db.collection("relay").document("${entity.id}_self_w_$devId").set(selfRelayDoc).await()
                        quotaTracker.recordWrites(1)
                    }
                }
            }
        }

        // 3. Trigger contentless high-priority FCM push via Supabase Edge Function (best-effort).
        val pushToken = idToken ?: runCatching {
            auth?.currentUser?.getIdToken(false)?.await()?.token
        }.getOrNull()
        if (pushToken != null) {
            pushClient.notifyNewMessage(pushToken, partnerUid).onFailure { err ->
                Log.w(TAG, err.message ?: "Push trigger failed")
            }
        }
    }

    private suspend fun handleIncomingRelayDoc(
        myUid: String,
        docId: String,
        data: Map<String, Any>,
        showNotification: Boolean = true
    ) {
        val db = firestore ?: return
        val targetPlatform = data["targetPlatform"] as? String
        // Leave Web-targeted relay docs for the partner's browser to receive and delete.
        if (targetPlatform == "web") return

        val senderUid = data["senderUid"] as? String ?: return
        val ciphertext = data["ciphertext"] as? String ?: return
        val logicalId = (data["id"] as? String)?.takeIf { it.isNotBlank() } ?: docId
        val isSelfSync = (data["isSelfSync"] as? Boolean == true) || senderUid == myUid
        val encVersion = data["encVersion"] as? String
        val senderEcdhPub = data["senderEcdhPublicKey"] as? String
        val createdAt = (data["createdAt"] as? Number)?.toLong() ?: System.currentTimeMillis()
        val expiresAt = (data["expiresAt"] as? Number)?.toLong()
            ?: (createdAt + AppConfig.RELAY_EXPIRY_MILLIS)
        val mediaObjectPath = (data["mediaObjectPath"] as? String)?.takeIf { it.isNotBlank() }

        if (!inFlightRelayIds.add(docId)) return
        try {
            // Already saved locally? Clean up relay doc and skip.
            if (messageDao.getById(logicalId) != null) {
                runCatching { db.collection("relay").document(docId).delete().await() }
                return
            }

            val payload = runCatching {
                val plainJson = if (encVersion == "ecdh-v1" && !senderEcdhPub.isNullOrBlank()) {
                    ecdhBridge.decrypt(ciphertext, senderEcdhPub, logicalId)
                } else {
                    String(
                        cryptoManager.decryptFromPartner(ciphertext, logicalId.toByteArray(Charsets.UTF_8)),
                        Charsets.UTF_8
                    )
                }
                MessagePayload.fromJsonString(plainJson)
            }.getOrNull() ?: return

            val idToken = runCatching {
                auth?.currentUser?.getIdToken(false)?.await()?.token
            }.getOrNull()

            // Download encrypted media bytes permanently into app-private filesDir/media/.
            if (mediaObjectPath != null && idToken != null) {
                val download = storageClient.downloadEncryptedObject(mediaObjectPath, idToken)
                if (download.isSuccess) {
                    mediaStore.saveCiphertextBytes(logicalId, download.getOrThrow())
                    // Keep encrypted blobs in 10 GB free Cloudflare R2 for multi-device sync;
                    // only auto-delete temporary Supabase objects after partner receives them.
                    if (!isSelfSync && !AppConfig.isR2Configured) {
                        storageClient.deleteObject(mediaObjectPath, idToken)
                    }
                } else if (!isSelfSync) {
                    // Retry on next sync; leave relay doc intact until download succeeds.
                    return
                }
            }

            val entity = MessageEntity(
                id = logicalId,
                senderUid = senderUid,
                type = payload.type.name,
                timestamp = createdAt,
                status = if (isSelfSync) MessageStatus.SENT.name else MessageStatus.DELIVERED.name,
                uploadProgress = 1f,
                isDeleted = false,
                expiresAt = expiresAt,
                mediaObjectPath = mediaObjectPath,
                encryptedPayload = cryptoManager.encryptLocal(payload.toJsonString(), logicalId)
            )
            messageDao.insertIgnore(entity)

            // Immediately clear typing indicator when a real message arrives (saves typing:false write/read!)
            if (!isSelfSync) {
                typingExpiryJob?.cancel()
                _partnerPresence.value = _partnerPresence.value.copy(typing = false)
            }

            // Acknowledge receipt and delete temporary relay document from Firestore.
            runCatching {
                db.collection("relay").document(docId).delete().await()
                quotaTracker.recordDeletes(1)
            }

            if (!isSelfSync) {
                val eventId = UUID.randomUUID().toString()
                val now = System.currentTimeMillis()
                runCatching {
                    db.collection("events").document(eventId).set(
                        mapOf(
                            "id" to eventId,
                            "senderUid" to myUid,
                            "recipientUid" to senderUid,
                            "messageId" to logicalId,
                            "eventType" to "DELIVERED",
                            "createdAt" to now,
                            "expiresAt" to (now + AppConfig.RELAY_EXPIRY_MILLIS)
                        )
                    ).await()
                    quotaTracker.recordWrites(1)
                }

                // Always show contentless "New message" notification, even while chat screen is open.
                if (showNotification) {
                    NotificationHelper.showContentlessMessageNotification(context)
                }
            }
        } finally {
            inFlightRelayIds.remove(docId)
        }
    }

    private suspend fun handleIncomingEventDoc(eventId: String, data: Map<String, Any>) {
        val db = firestore ?: return
        val myUid = _currentUid.value ?: return
        // Leave Web-targeted self-sync events for our browsers to apply and delete.
        if (data["targetPlatform"] as? String == "web") return
        if (processedEventIds.contains(eventId) || !inFlightEventIds.add(eventId)) return

        try {
            val eventType = data["eventType"] as? String ?: return
            val isSelfSyncEvent = data["isSelfSync"] as? Boolean == true
            val batchedIds = (data["messageIds"] as? List<*>)
                ?.mapNotNull { it as? String }
                ?.filter { it.isNotBlank() }
                .orEmpty()
            val singleId = (data["messageId"] as? String)?.takeIf { it.isNotBlank() }
            val targetIds = if (batchedIds.isNotEmpty()) batchedIds else listOfNotNull(singleId)
            if (targetIds.isEmpty()) return

            targetIds.forEach { messageId ->
                when (eventType) {
                    "DELIVERED" -> messageDao.markDeliveredIfNotSeenOrDeleted(messageId)
                    "SEEN" -> messageDao.updateStatusIfNotDeleted(messageId, MessageStatus.SEEN.name)
                    "DELETE" -> {
                        val empty = cryptoManager.encryptLocal(MessagePayload(MessageType.TEXT).toJsonString(), messageId)
                        messageDao.markDeleted(messageId, empty)
                        mediaStore.deleteEncryptedMedia(messageId)
                    }
                }
            }

            // Only fan out DELETE events when Option B is off (avoid massive DELIVERED/SEEN write+read amplification!)
            if (!isSelfSyncEvent && eventType == "DELETE" && !historyCrypto.hasKey()) {
                targetIds.forEach { messageId ->
                    fanOutSelfSyncEventToOwnWebDevices(myUid, messageId, eventType)
                }
            }

            processedEventIds.add(eventId)
            runCatching {
                db.collection("events").document(eventId).delete().await()
                quotaTracker.recordDeletes(1)
            }
        } finally {
            inFlightEventIds.remove(eventId)
        }
    }

    private suspend fun fanOutSelfSyncEventToOwnWebDevices(
        myUid: String,
        messageId: String,
        eventType: String
    ) {
        val db = firestore ?: return
        val ownWebIds = cachedOwnWebDevices.map { it.first }
        if (ownWebIds.isEmpty()) return
        val now = System.currentTimeMillis()
        ownWebIds.forEach { devId ->
            runCatching {
                val selfEventId = UUID.randomUUID().toString()
                db.collection("events").document(selfEventId).set(
                    mapOf(
                        "id" to selfEventId,
                        "senderUid" to myUid,
                        "recipientUid" to myUid,
                        "messageId" to messageId,
                        "eventType" to eventType,
                        "isSelfSync" to true,
                        "targetPlatform" to "web",
                        "targetDeviceId" to devId,
                        "mediaObjectPath" to "",
                        "createdAt" to now,
                        "expiresAt" to (now + AppConfig.RELAY_EXPIRY_MILLIS)
                    )
                ).await()
                quotaTracker.recordWrites(1)
            }
        }
    }

    private fun extractActiveWebDevices(raw: Map<*, *>?): List<Pair<String, String>> {
        if (raw == null) return emptyList()
        val cutoff = System.currentTimeMillis() - 7L * 24L * 60L * 60L * 1000L
        return raw.entries.mapNotNull { (devIdAny, infoAny) ->
            val devId = devIdAny as? String ?: return@mapNotNull null
            val info = infoAny as? Map<*, *> ?: return@mapNotNull null
            val pub = (info["pubKey"] as? String)?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val updatedAt = (info["updatedAt"] as? Number)?.toLong() ?: 0L
            if (updatedAt > 0L && updatedAt < cutoff) return@mapNotNull null
            Triple(devId, pub, updatedAt)
        }.sortedByDescending { it.third }.take(2).map { it.first to it.second }
    }

    private fun checkNetworkConnected(): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    companion object {
        private const val TAG = "ChatMatePush"
        private const val KEY_MY_PUBKEY = "my_pubkey_b64"
        private const val KEY_PARTNER_PUBKEY = "partner_pubkey_b64"
        private const val KEY_MY_NAME = "my_display_name"
        private const val KEY_MY_PHOTO = "my_photo_b64"
        private const val KEY_CF_LAST_SYNC = "cf_d1_last_sync_ms"
        private const val TYPING_THROTTLE_MS = 8_000L
        private const val ONLINE_THROTTLE_MS = 300_000L // 5 min
    }
}
