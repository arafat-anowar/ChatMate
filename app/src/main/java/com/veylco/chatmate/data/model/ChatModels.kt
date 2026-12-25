package com.veylco.chatmate.data.model

import org.json.JSONObject

enum class MessageType {
    TEXT, PHOTO, VIDEO, FILE, VOICE;

    companion object {
        fun from(value: String?): MessageType =
            entries.firstOrNull { it.name.equals(value, ignoreCase = true) } ?: TEXT
    }
}

enum class MessageStatus {
    PENDING,
    UPLOADING,
    SENT,
    DELIVERED,
    SEEN,
    FAILED,
    DELETED
}

/**
 * Cross-platform quoted reply reference (matches Web JSON key "rt").
 */
data class ReplyReference(
    val id: String,
    val senderUid: String,
    val senderName: String,
    val preview: String,
    val type: MessageType
) {
    fun toJsonObject(): JSONObject = JSONObject().apply {
        put("id", id)
        put("senderUid", senderUid)
        put("senderName", senderName)
        put("preview", preview)
        put("type", type.name)
    }

    companion object {
        fun fromJsonObject(obj: JSONObject?): ReplyReference? {
            obj ?: return null
            val id = obj.optString("id").takeIf { it.isNotBlank() } ?: return null
            return ReplyReference(
                id = id,
                senderUid = obj.optString("senderUid"),
                senderName = obj.optString("senderName").ifBlank { "Partner" },
                preview = obj.optString("preview"),
                type = MessageType.from(obj.optString("type", "TEXT"))
            )
        }
    }
}

/**
 * Plaintext structure serialized inside the Tink Hybrid-encrypted relay envelope AND
 * inside the local Tink AEAD-encrypted Room payload column.
 */
data class MessagePayload(
    val type: MessageType,
    val text: String = "",
    val fileName: String? = null,
    val mimeType: String? = null,
    val sizeBytes: Long = 0L,
    val durationMs: Long = 0L,
    val mediaObjectPath: String? = null,
    val mediaKeyBase64: String? = null,
    val thumbnailBase64: String? = null,
    val replyTo: ReplyReference? = null
) {
    fun toJsonString(): String = JSONObject().apply {
        put("t", type.name)
        if (text.isNotEmpty()) put("body", text)
        fileName?.let { put("fn", it) }
        mimeType?.let { put("mt", it) }
        if (sizeBytes > 0L) put("sz", sizeBytes)
        if (durationMs > 0L) put("dur", durationMs)
        mediaObjectPath?.let { put("mp", it) }
        mediaKeyBase64?.let { put("mk", it) }
        thumbnailBase64?.let { put("th", it) }
        replyTo?.let { put("rt", it.toJsonObject()) }
    }.toString()

    companion object {
        fun fromJsonString(json: String): MessagePayload {
            val obj = JSONObject(json)
            return MessagePayload(
                type = MessageType.from(obj.optString("t", "TEXT")),
                text = obj.optString("body", ""),
                fileName = obj.optString("fn").takeIf { it.isNotBlank() },
                mimeType = obj.optString("mt").takeIf { it.isNotBlank() },
                sizeBytes = obj.optLong("sz", 0L),
                durationMs = obj.optLong("dur", 0L),
                mediaObjectPath = obj.optString("mp").takeIf { it.isNotBlank() },
                mediaKeyBase64 = obj.optString("mk").takeIf { it.isNotBlank() },
                thumbnailBase64 = obj.optString("th").takeIf { it.isNotBlank() },
                replyTo = ReplyReference.fromJsonObject(obj.optJSONObject("rt"))
            )
        }
    }
}

/**
 * Decrypted UI representation of a single message.
 * Only created on demand for the currently paged messages (30 at a time).
 */
data class ChatMessage(
    val id: String,
    val senderUid: String,
    val isMine: Boolean,
    val timestamp: Long,
    val status: MessageStatus,
    val uploadProgress: Float,
    val isDeleted: Boolean,
    val type: MessageType,
    val text: String,
    val fileName: String?,
    val mimeType: String?,
    val sizeBytes: Long,
    val durationMs: Long,
    val mediaObjectPath: String?,
    val mediaKeyBase64: String?,
    val thumbnailBase64: String?,
    val hasLocalEncryptedMedia: Boolean,
    val replyTo: ReplyReference? = null
)
