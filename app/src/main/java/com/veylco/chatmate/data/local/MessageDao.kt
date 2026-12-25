package com.veylco.chatmate.data.local

import androidx.paging.PagingSource
import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query

@Dao
interface MessageDao {

    /**
     * Reverse chronological paging source (newest first). Combined with LazyColumn(reverseLayout = true),
     * only the latest 30 rows are loaded and decrypted after unlock; scrolling up loads older batches.
     */
    @Query("SELECT * FROM messages ORDER BY timestamp DESC, id DESC")
    fun pagingSourceNewestFirst(): PagingSource<Int, MessageEntity>

    @Query("SELECT * FROM messages WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): MessageEntity?

    @Query("SELECT * FROM messages ORDER BY timestamp ASC, id ASC")
    suspend fun getAllOrdered(): List<MessageEntity>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIgnore(entity: MessageEntity): Long

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAllIgnore(entities: List<MessageEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: MessageEntity)

    @Query("UPDATE messages SET status = :status, upload_progress = :progress WHERE id = :id")
    suspend fun updateStatus(id: String, status: String, progress: Float = 1f)

    @Query("UPDATE messages SET status = :status WHERE id = :id AND status != 'DELETED'")
    suspend fun updateStatusIfNotDeleted(id: String, status: String)

    @Query("UPDATE messages SET status = 'DELIVERED' WHERE id = :id AND status NOT IN ('DELETED', 'SEEN')")
    suspend fun markDeliveredIfNotSeenOrDeleted(id: String)

    @Query("UPDATE messages SET status = 'FAILED' WHERE status IN ('PENDING', 'UPLOADING') AND expires_at < :now")
    suspend fun markExpiredAsFailed(now: Long)

    @Query("SELECT * FROM messages WHERE status IN ('PENDING', 'UPLOADING') AND sender_uid = :myUid AND expires_at >= :now ORDER BY timestamp ASC")
    suspend fun getPendingOutgoing(myUid: String, now: Long): List<MessageEntity>

    @Query("SELECT id FROM messages WHERE sender_uid != :myUid AND status = 'DELIVERED'")
    suspend fun getUnseenIncomingIds(myUid: String): List<String>

    @Query("UPDATE messages SET status = 'SEEN' WHERE sender_uid != :myUid AND status = 'DELIVERED'")
    suspend fun markAllIncomingSeen(myUid: String)

    @Query(
        "UPDATE messages SET is_deleted = 1, status = 'DELETED', media_object_path = NULL, " +
            "encrypted_payload = :emptyPayload WHERE id = :id"
    )
    suspend fun markDeleted(id: String, emptyPayload: ByteArray)

    @Query("SELECT * FROM messages WHERE is_deleted = 0 AND type IN ('PHOTO', 'VIDEO', 'VOICE', 'FILE') ORDER BY timestamp DESC")
    suspend fun getMediaMessagesNewestFirst(): List<MessageEntity>

    @Query("SELECT * FROM messages WHERE is_deleted = 0 AND type = 'TEXT' ORDER BY timestamp DESC LIMIT :limit")
    suspend fun getRecentTextMessages(limit: Int = 500): List<MessageEntity>

    @Query("SELECT COUNT(*) FROM messages")
    suspend fun count(): Int
}
