package com.veylco.chatmate.desktop.data

import com.veylco.chatmate.desktop.config.DesktopConfig
import com.veylco.chatmate.desktop.security.DesktopCryptoManager
import com.veylco.chatmate.desktop.security.DesktopMediaStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.awt.Image
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import java.util.Base64
import java.util.UUID
import javax.imageio.ImageIO

data class PartnerPresence(
    val online: Boolean = false,
    val lastSeen: Long = 0L,
    val typing: Boolean = false,
    val publicKeyBase64: String? = null
)

class DesktopChatRepository(
    val cryptoManager: DesktopCryptoManager,
    val database: EncryptedDatabase,
    val mediaStore: DesktopMediaStore,
    private val firebase: FirebaseRestClient = FirebaseRestClient(),
    private val supabase: SupabaseRestClient = SupabaseRestClient(),
    private val onIncomingMessageAlert: () -> Unit = {}
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var pollJob: Job? = null

    private var session: FirebaseAuthSession? = loadSavedSession()

    private val _currentUid = MutableStateFlow(session?.uid)
    val currentUid: StateFlow<String?> = _currentUid.asStateFlow()

    private val _partnerPresence = MutableStateFlow(PartnerPresence())
    val partnerPresence: StateFlow<PartnerPresence> = _partnerPresence.asStateFlow()

    private val _isOnline = MutableStateFlow(true)
    val isOnline: StateFlow<Boolean> = _isOnline.asStateFlow()

    private val _messagesVersion = MutableStateFlow(0L)
    val messagesVersion: StateFlow<Long> = _messagesVersion.asStateFlow()

    private var cachedPartnerPubKey: String? = cryptoManager.readProtectedSecret("partner_pubkey")
    private val myPubKey: String = cryptoManager.exportPublicKeyBase64()

    fun isLoggedIn(): Boolean = !_currentUid.value.isNullOrBlank()

    suspend fun signIn(email: String, password: String): Result<String> {
        val result = firebase.signInWithEmailPassword(email, password)
        if (result.isFailure) return Result.failure(result.exceptionOrNull()!!)
        val s = result.getOrThrow()
        if (!DesktopConfig.isAllowedUser(s.uid)) {
            return Result.failure(IllegalStateException("This account is not authorized for ChatMate."))
        }
        session = s
        saveSession(s)
        _currentUid.value = s.uid
        publishProfile()
        startPolling()
        return Result.success(s.uid)
    }

    fun signOut() {
        stopPolling()
        session = null
        cryptoManager.deleteProtectedSecret("auth_session")
        _currentUid.value = null
        mediaStore.clearDecryptedCache()
    }

    fun startPolling() {
        if (pollJob?.isActive == true) return
        val uid = _currentUid.value ?: return
        pollJob = scope.launch {
            publishProfile()
            while (isActive && _currentUid.value == uid) {
                runCatching {
                    refreshPartnerPresence()
                    pullRelayMessages(uid)
                    pullEvents(uid)
                    expireAndRetryPending()
                    _isOnline.value = true
                }.onFailure {
                    _isOnline.value = false
                }
                delay(DesktopConfig.POLL_INTERVAL_MS)
            }
        }
    }

    fun stopPolling() {
        pollJob?.cancel()
        pollJob = null
    }

    fun notifyMessagesChanged() {
        _messagesVersion.value = _messagesVersion.value + 1L
    }

    /** Loads exactly `limit` rows newest-first and decrypts ONLY those rows. */
    fun loadPageNewestFirst(limit: Int, offset: Int): List<ChatMessage> {
        val myUid = _currentUid.value.orEmpty()
        return database.getPageNewestFirst(limit, offset).map { decryptRow(it, myUid) }
    }

    fun totalMessageCount(): Int = database.count()

    private fun decryptRow(row: StoredMessageRow, myUid: String): ChatMessage {
        if (row.isDeleted) {
            return ChatMessage(
                id = row.id,
                senderUid = row.senderUid,
                isMine = row.senderUid == myUid,
                timestamp = row.timestamp,
                status = MessageStatus.DELETED,
                uploadProgress = 0f,
                isDeleted = true,
                type = MessageType.from(row.type),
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
        val payload = runCatching {
            MessagePayload.fromJsonString(cryptoManager.decryptLocal(row.encryptedPayload, row.id))
        }.getOrElse { MessagePayload(MessageType.from(row.type)) }

        return ChatMessage(
            id = row.id,
            senderUid = row.senderUid,
            isMine = row.senderUid == myUid,
            timestamp = row.timestamp,
            status = runCatching { MessageStatus.valueOf(row.status) }.getOrDefault(MessageStatus.PENDING),
            uploadProgress = row.uploadProgress,
            isDeleted = false,
            type = payload.type,
            text = payload.text,
            fileName = payload.fileName,
            mimeType = payload.mimeType,
            sizeBytes = payload.sizeBytes,
            durationMs = payload.durationMs,
            mediaObjectPath = payload.mediaObjectPath ?: row.mediaObjectPath,
            mediaKeyBase64 = payload.mediaKeyBase64,
            thumbnailBase64 = payload.thumbnailBase64,
            hasLocalEncryptedMedia = mediaStore.hasEncryptedMedia(row.id)
        )
    }

    fun getSafetyCode(): String? {
        val partnerKey = _partnerPresence.value.publicKeyBase64 ?: cachedPartnerPubKey ?: return null
        return cryptoManager.computeSafetyCode(myPubKey, partnerKey)
    }

    fun setTyping(typing: Boolean) {
        val uid = _currentUid.value ?: return
        scope.launch {
            val token = validIdToken() ?: return@launch
            firebase.setDocument(
                collection = "users",
                docId = uid,
                data = mapOf("online" to true, "typing" to typing, "lastSeen" to System.currentTimeMillis()),
                idToken = token,
                merge = true
            )
        }
    }

    suspend fun sendTextMessage(text: String) {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return
        val myUid = _currentUid.value ?: return
        val now = System.currentTimeMillis()
        val id = UUID.randomUUID().toString()
        val payload = MessagePayload(type = MessageType.TEXT, text = trimmed)
        val row = StoredMessageRow(
            id = id,
            senderUid = myUid,
            type = MessageType.TEXT.name,
            timestamp = now,
            status = MessageStatus.PENDING.name,
            uploadProgress = 0f,
            isDeleted = false,
            expiresAt = now + DesktopConfig.RELAY_EXPIRY_MILLIS,
            mediaObjectPath = null,
            encryptedPayload = cryptoManager.encryptLocal(payload.toJsonString(), id)
        )
        database.insertIgnore(row)
        notifyMessagesChanged()
        scope.launch { attemptSend(row, payload) }
    }

    suspend fun sendFileOrMedia(file: File, forcedType: MessageType? = null): Result<Unit> = runCatching {
        val myUid = _currentUid.value ?: error("Not logged in.")
        require(file.exists() && file.isFile) { "File not found." }
        val bytes = file.readBytes()
        require(bytes.size <= DesktopConfig.MAX_MEDIA_BYTES) { "File exceeds the 25 MB limit." }
        val mime = runCatching { Files.probeContentType(file.toPath()) }.getOrNull()
            ?: guessMime(file.extension)
        val type = forcedType ?: when {
            mime.startsWith("image/") -> MessageType.PHOTO
            mime.startsWith("video/") -> MessageType.VIDEO
            mime.startsWith("audio/") -> MessageType.VOICE
            else -> MessageType.FILE
        }
        sendMediaBytes(type, bytes, file.name, mime, 0L)
    }

    suspend fun sendMediaBytes(
        type: MessageType,
        bytes: ByteArray,
        fileName: String,
        mimeType: String,
        durationMs: Long
    ) {
        val myUid = _currentUid.value ?: return
        val now = System.currentTimeMillis()
        val id = UUID.randomUUID().toString()
        val mediaKey = cryptoManager.generateMediaKeyBase64()
        val objectPath = "$myUid/$id.enc"
        mediaStore.saveEncryptedMedia(id, bytes, mediaKey)
        val thumb = if (type == MessageType.PHOTO) createThumb(bytes) else null
        val payload = MessagePayload(
            type = type,
            fileName = fileName,
            mimeType = mimeType,
            sizeBytes = bytes.size.toLong(),
            durationMs = durationMs,
            mediaObjectPath = objectPath,
            mediaKeyBase64 = mediaKey,
            thumbnailBase64 = thumb
        )
        val row = StoredMessageRow(
            id = id,
            senderUid = myUid,
            type = type.name,
            timestamp = now,
            status = MessageStatus.PENDING.name,
            uploadProgress = 0f,
            isDeleted = false,
            expiresAt = now + DesktopConfig.RELAY_EXPIRY_MILLIS,
            mediaObjectPath = objectPath,
            encryptedPayload = cryptoManager.encryptLocal(payload.toJsonString(), id)
        )
        database.insertIgnore(row)
        notifyMessagesChanged()
        scope.launch { attemptSend(row, payload) }
    }

    suspend fun retryMessage(messageId: String) {
        val row = database.getById(messageId) ?: return
        if (row.isDeleted) return
        val payload = runCatching {
            MessagePayload.fromJsonString(cryptoManager.decryptLocal(row.encryptedPayload, row.id))
        }.getOrNull() ?: return
        database.updateStatus(messageId, MessageStatus.PENDING.name, 0f)
        notifyMessagesChanged()
        attemptSend(row, payload)
    }

    suspend fun deleteForBoth(messageId: String) {
        val myUid = _currentUid.value ?: return
        val row = database.getById(messageId) ?: return
        if (row.senderUid != myUid) return
        val empty = cryptoManager.encryptLocal(MessagePayload(MessageType.TEXT).toJsonString(), messageId)
        database.markDeleted(messageId, empty)
        mediaStore.deleteEncryptedMedia(messageId)
        notifyMessagesChanged()

        val token = validIdToken() ?: return
        val partnerUid = DesktopConfig.partnerUidFor(myUid) ?: return
        firebase.deleteDocument("relay", messageId, token)
        row.mediaObjectPath?.let { supabase.deleteObject(it, token) }

        val eventId = UUID.randomUUID().toString()
        val now = System.currentTimeMillis()
        firebase.setDocument(
            collection = "events",
            docId = eventId,
            data = mapOf(
                "id" to eventId,
                "senderUid" to myUid,
                "recipientUid" to partnerUid,
                "messageId" to messageId,
                "eventType" to "DELETE",
                "mediaObjectPath" to (row.mediaObjectPath ?: ""),
                "createdAt" to now,
                "expiresAt" to (now + DesktopConfig.RELAY_EXPIRY_MILLIS)
            ),
            idToken = token
        )
    }

    suspend fun markIncomingSeen() {
        val myUid = _currentUid.value ?: return
        val partnerUid = DesktopConfig.partnerUidFor(myUid) ?: return
        val ids = database.getUnseenIncomingIds(myUid)
        if (ids.isEmpty()) return
        database.markAllIncomingSeen(myUid)
        notifyMessagesChanged()
        val token = validIdToken() ?: return
        val now = System.currentTimeMillis()
        for (msgId in ids) {
            val eventId = UUID.randomUUID().toString()
            firebase.setDocument(
                collection = "events",
                docId = eventId,
                data = mapOf(
                    "id" to eventId,
                    "senderUid" to myUid,
                    "recipientUid" to partnerUid,
                    "messageId" to msgId,
                    "eventType" to "SEEN",
                    "createdAt" to now,
                    "expiresAt" to (now + DesktopConfig.RELAY_EXPIRY_MILLIS)
                ),
                idToken = token
            )
        }
    }

    private suspend fun publishProfile() {
        val uid = _currentUid.value ?: return
        val token = validIdToken() ?: return
        firebase.setDocument(
            collection = "users",
            docId = uid,
            data = mapOf(
                "publicKey" to myPubKey,
                "online" to true,
                "typing" to false,
                "lastSeen" to System.currentTimeMillis(),
                "updatedAt" to System.currentTimeMillis()
            ),
            idToken = token,
            merge = true
        )
    }

    private suspend fun refreshPartnerPresence() {
        val myUid = _currentUid.value ?: return
        val partnerUid = DesktopConfig.partnerUidFor(myUid) ?: return
        val token = validIdToken() ?: return
        val doc = firebase.getDocument("users", partnerUid, token).getOrNull() ?: return
        val pubKey = doc.fields["publicKey"] as? String
        if (!pubKey.isNullOrBlank()) {
            cachedPartnerPubKey = pubKey
            cryptoManager.saveProtectedSecret("partner_pubkey", pubKey)
        }
        _partnerPresence.value = PartnerPresence(
            online = (doc.fields["online"] as? Boolean) ?: false,
            lastSeen = (doc.fields["lastSeen"] as? Long) ?: 0L,
            typing = (doc.fields["typing"] as? Boolean) ?: false,
            publicKeyBase64 = pubKey ?: cachedPartnerPubKey
        )
    }

    private suspend fun attemptSend(row: StoredMessageRow, payload: MessagePayload) {
        val partnerUid = DesktopConfig.partnerUidFor(row.senderUid) ?: return
        val token = validIdToken() ?: return
        val partnerPubKey = _partnerPresence.value.publicKeyBase64 ?: cachedPartnerPubKey ?: return

        if (payload.mediaObjectPath != null) {
            val bytes = mediaStore.readEncryptedBytes(row.id) ?: run {
                database.updateStatus(row.id, MessageStatus.FAILED.name, 0f)
                notifyMessagesChanged()
                return
            }
            database.updateStatus(row.id, MessageStatus.UPLOADING.name, 0.3f)
            notifyMessagesChanged()
            val up = supabase.uploadEncryptedObject(payload.mediaObjectPath, bytes, token)
            if (up.isFailure) {
                database.updateStatus(row.id, MessageStatus.PENDING.name, 0f)
                notifyMessagesChanged()
                return
            }
        }

        val ciphertext = cryptoManager.encryptForPartner(
            payload.toJsonString().toByteArray(Charsets.UTF_8),
            partnerPubKey,
            row.id.toByteArray(Charsets.UTF_8)
        )
        val ok = firebase.setDocument(
            collection = "relay",
            docId = row.id,
            data = mapOf(
                "id" to row.id,
                "senderUid" to row.senderUid,
                "recipientUid" to partnerUid,
                "type" to payload.type.name,
                "ciphertext" to ciphertext,
                "mediaObjectPath" to (payload.mediaObjectPath ?: ""),
                "createdAt" to row.timestamp,
                "expiresAt" to row.expiresAt
            ),
            idToken = token
        ).isSuccess

        if (ok) {
            database.updateStatus(row.id, MessageStatus.SENT.name, 1f)
            supabase.notifyNewMessage(token, partnerUid)
        } else {
            database.updateStatus(row.id, MessageStatus.PENDING.name, 0f)
        }
        notifyMessagesChanged()
    }

    private suspend fun pullRelayMessages(myUid: String) {
        val token = validIdToken() ?: return
        val docs = firebase.queryByField("relay", "recipientUid", myUid, token).getOrNull() ?: return
        var anyNew = false
        for (doc in docs) {
            val senderUid = doc.fields["senderUid"] as? String ?: continue
            val ciphertext = doc.fields["ciphertext"] as? String ?: continue
            val createdAt = (doc.fields["createdAt"] as? Long) ?: System.currentTimeMillis()
            val expiresAt = (doc.fields["expiresAt"] as? Long) ?: (createdAt + DesktopConfig.RELAY_EXPIRY_MILLIS)
            val mediaPath = (doc.fields["mediaObjectPath"] as? String)?.takeIf { it.isNotBlank() }

            if (database.getById(doc.id) != null) {
                firebase.deleteDocument("relay", doc.id, token)
                continue
            }

            val payload = runCatching {
                val plain = cryptoManager.decryptFromPartner(ciphertext, doc.id.toByteArray(Charsets.UTF_8))
                MessagePayload.fromJsonString(String(plain, Charsets.UTF_8))
            }.getOrNull() ?: continue

            if (mediaPath != null) {
                val dl = supabase.downloadEncryptedObject(mediaPath, token)
                if (dl.isSuccess) {
                    mediaStore.saveCiphertextBytes(doc.id, dl.getOrThrow())
                    supabase.deleteObject(mediaPath, token)
                } else {
                    continue
                }
            }

            database.insertIgnore(
                StoredMessageRow(
                    id = doc.id,
                    senderUid = senderUid,
                    type = payload.type.name,
                    timestamp = createdAt,
                    status = MessageStatus.DELIVERED.name,
                    uploadProgress = 1f,
                    isDeleted = false,
                    expiresAt = expiresAt,
                    mediaObjectPath = mediaPath,
                    encryptedPayload = cryptoManager.encryptLocal(payload.toJsonString(), doc.id)
                )
            )
            firebase.deleteDocument("relay", doc.id, token)

            val eventId = UUID.randomUUID().toString()
            val now = System.currentTimeMillis()
            firebase.setDocument(
                collection = "events",
                docId = eventId,
                data = mapOf(
                    "id" to eventId,
                    "senderUid" to myUid,
                    "recipientUid" to senderUid,
                    "messageId" to doc.id,
                    "eventType" to "DELIVERED",
                    "createdAt" to now,
                    "expiresAt" to (now + DesktopConfig.RELAY_EXPIRY_MILLIS)
                ),
                idToken = token
            )
            anyNew = true
            onIncomingMessageAlert()
        }
        if (anyNew) notifyMessagesChanged()
    }

    private suspend fun pullEvents(myUid: String) {
        val token = validIdToken() ?: return
        val docs = firebase.queryByField("events", "recipientUid", myUid, token).getOrNull() ?: return
        var changed = false
        for (doc in docs) {
            val msgId = doc.fields["messageId"] as? String ?: continue
            val eventType = doc.fields["eventType"] as? String ?: continue
            when (eventType) {
                "DELIVERED" -> database.updateStatusIfNotDeleted(msgId, MessageStatus.DELIVERED.name)
                "SEEN" -> database.updateStatusIfNotDeleted(msgId, MessageStatus.SEEN.name)
                "DELETE" -> {
                    val empty = cryptoManager.encryptLocal(MessagePayload(MessageType.TEXT).toJsonString(), msgId)
                    database.markDeleted(msgId, empty)
                    mediaStore.deleteEncryptedMedia(msgId)
                }
            }
            firebase.deleteDocument("events", doc.id, token)
            changed = true
        }
        if (changed) notifyMessagesChanged()
    }

    private suspend fun expireAndRetryPending() {
        val now = System.currentTimeMillis()
        database.markExpiredAsFailed(now)
        val uid = _currentUid.value ?: return
        for (row in database.getPendingOutgoing(uid, now)) {
            val payload = runCatching {
                MessagePayload.fromJsonString(cryptoManager.decryptLocal(row.encryptedPayload, row.id))
            }.getOrNull() ?: continue
            attemptSend(row, payload)
        }
    }

    private suspend fun validIdToken(): String? {
        val s = session ?: return null
        if (System.currentTimeMillis() < s.expiresAtMs) return s.idToken
        val refreshed = firebase.refreshSession(s.refreshToken, s.email).getOrNull() ?: return null
        session = refreshed
        saveSession(refreshed)
        return refreshed.idToken
    }

    private fun saveSession(s: FirebaseAuthSession) {
        val json = JSONObject()
            .put("uid", s.uid)
            .put("email", s.email)
            .put("idToken", s.idToken)
            .put("refreshToken", s.refreshToken)
            .put("expiresAtMs", s.expiresAtMs)
            .toString()
        cryptoManager.saveProtectedSecret("auth_session", json)
    }

    private fun loadSavedSession(): FirebaseAuthSession? {
        val raw = cryptoManager.readProtectedSecret("auth_session") ?: return null
        return runCatching {
            val obj = JSONObject(raw)
            val uid = obj.getString("uid")
            if (!DesktopConfig.isAllowedUser(uid)) return null
            FirebaseAuthSession(
                uid = uid,
                email = obj.optString("email", ""),
                idToken = obj.getString("idToken"),
                refreshToken = obj.getString("refreshToken"),
                expiresAtMs = obj.optLong("expiresAtMs", 0L)
            )
        }.getOrNull()
    }

    private fun createThumb(bytes: ByteArray): String? = runCatching {
        val img = ImageIO.read(ByteArrayInputStream(bytes)) ?: return@runCatching null
        val scale = 120.0 / maxOf(img.width, img.height).coerceAtLeast(1)
        val w = (img.width * scale).toInt().coerceAtLeast(1)
        val h = (img.height * scale).toInt().coerceAtLeast(1)
        val scaled = img.getScaledInstance(w, h, Image.SCALE_SMOOTH)
        val outImg = BufferedImage(w, h, BufferedImage.TYPE_INT_RGB)
        val g = outImg.createGraphics()
        g.drawImage(scaled, 0, 0, null)
        g.dispose()
        val baos = ByteArrayOutputStream()
        ImageIO.write(outImg, "jpg", baos)
        Base64.getEncoder().encodeToString(baos.toByteArray())
    }.getOrNull()

    private fun guessMime(ext: String): String = when (ext.lowercase()) {
        "jpg", "jpeg" -> "image/jpeg"
        "png" -> "image/png"
        "gif" -> "image/gif"
        "webp" -> "image/webp"
        "mp4" -> "video/mp4"
        "ogg" -> "audio/ogg"
        "m4a" -> "audio/mp4"
        "wav" -> "audio/wav"
        "pdf" -> "application/pdf"
        else -> "application/octet-stream"
    }
}
