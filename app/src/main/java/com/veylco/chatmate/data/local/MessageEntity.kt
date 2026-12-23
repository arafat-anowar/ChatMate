package com.veylco.chatmate.data.local

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "messages",
    indices = [
        Index(value = ["timestamp"]),
        Index(value = ["status", "timestamp"]),
        Index(value = ["sender_uid", "timestamp"])
    ]
)
data class MessageEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,

    @ColumnInfo(name = "sender_uid")
    val senderUid: String,

    @ColumnInfo(name = "type")
    val type: String,

    @ColumnInfo(name = "timestamp")
    val timestamp: Long,

    @ColumnInfo(name = "status")
    val status: String,

    @ColumnInfo(name = "upload_progress")
    val uploadProgress: Float = 0f,

    @ColumnInfo(name = "is_deleted")
    val isDeleted: Boolean = false,

    @ColumnInfo(name = "expires_at")
    val expiresAt: Long,

    @ColumnInfo(name = "media_object_path")
    val mediaObjectPath: String? = null,

    /**
     * Device-local Tink AEAD ciphertext of MessagePayload JSON.
     * Older rows remain encrypted and are only decrypted as Paging 3 loads them.
     */
    @ColumnInfo(name = "encrypted_payload", typeAffinity = ColumnInfo.BLOB)
    val encryptedPayload: ByteArray
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is MessageEntity) return false
        return id == other.id &&
            senderUid == other.senderUid &&
            type == other.type &&
            timestamp == other.timestamp &&
            status == other.status &&
            uploadProgress == other.uploadProgress &&
            isDeleted == other.isDeleted &&
            expiresAt == other.expiresAt &&
            mediaObjectPath == other.mediaObjectPath &&
            encryptedPayload.contentEquals(other.encryptedPayload)
    }

    override fun hashCode(): Int {
        var result = id.hashCode()
        result = 31 * result + senderUid.hashCode()
        result = 31 * result + type.hashCode()
        result = 31 * result + timestamp.hashCode()
        result = 31 * result + status.hashCode()
        result = 31 * result + uploadProgress.hashCode()
        result = 31 * result + isDeleted.hashCode()
        result = 31 * result + expiresAt.hashCode()
        result = 31 * result + (mediaObjectPath?.hashCode() ?: 0)
        result = 31 * result + encryptedPayload.contentHashCode()
        return result
    }
}
