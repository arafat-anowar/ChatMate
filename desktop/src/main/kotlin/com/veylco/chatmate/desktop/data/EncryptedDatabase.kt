package com.veylco.chatmate.desktop.data

import com.veylco.chatmate.desktop.config.DesktopConfig
import com.veylco.chatmate.desktop.security.DesktopCryptoManager
import java.io.File
import java.sql.Connection
import java.sql.DriverManager
import java.util.Properties

/**
 * Full-file encrypted SQLite database powered by SQLCipher v4 via Willena sqlite-jdbc-crypt.
 * The 256-bit DB key is generated randomly on first launch and sealed using Windows DPAPI.
 * Message payloads inside each row are additionally Tink AEAD encrypted and decrypted only
 * as pages (30 messages at a time) are loaded.
 */
class EncryptedDatabase(
    private val cryptoManager: DesktopCryptoManager,
    private val dbFile: File = File(DesktopConfig.appDataDir, "chatmate_encrypted.db")
) {
    private val lock = Any()
    private val connection: Connection

    init {
        Class.forName("org.sqlite.JDBC")
        dbFile.parentFile?.mkdirs()
        val hexKey = cryptoManager.getOrCreateDatabasePassphraseHex()
        val normalizedPath = dbFile.absolutePath.replace('\\', '/')
        val url = "jdbc:sqlite:$normalizedPath?cipher=sqlcipher&legacy=4"
        val props = Properties().apply {
            setProperty("cipher", "sqlcipher")
            setProperty("legacy", "4")
            setProperty("key", hexKey)
        }
        connection = DriverManager.getConnection(url, props)
        initSchema()
    }

    private fun initSchema() = synchronized(lock) {
        connection.createStatement().use { stmt ->
            stmt.execute("PRAGMA journal_mode = WAL;")
            stmt.execute("PRAGMA synchronous = NORMAL;")
            stmt.execute(
                """
                CREATE TABLE IF NOT EXISTS messages (
                    id TEXT PRIMARY KEY,
                    sender_uid TEXT NOT NULL,
                    type TEXT NOT NULL,
                    timestamp INTEGER NOT NULL,
                    status TEXT NOT NULL,
                    upload_progress REAL NOT NULL DEFAULT 0.0,
                    is_deleted INTEGER NOT NULL DEFAULT 0,
                    expires_at INTEGER NOT NULL,
                    media_object_path TEXT,
                    encrypted_payload BLOB NOT NULL
                );
                """.trimIndent()
            )
            stmt.execute("CREATE INDEX IF NOT EXISTS idx_messages_timestamp ON messages(timestamp DESC, id DESC);")
            stmt.execute("CREATE INDEX IF NOT EXISTS idx_messages_status_ts ON messages(status, timestamp);")
            stmt.execute("CREATE INDEX IF NOT EXISTS idx_messages_sender_ts ON messages(sender_uid, timestamp);")
        }
    }

    fun getPageNewestFirst(limit: Int, offset: Int): List<StoredMessageRow> = synchronized(lock) {
        val sql = """
            SELECT id, sender_uid, type, timestamp, status, upload_progress, is_deleted, expires_at, media_object_path, encrypted_payload
            FROM messages
            ORDER BY timestamp DESC, id DESC
            LIMIT ? OFFSET ?
        """.trimIndent()
        connection.prepareStatement(sql).use { ps ->
            ps.setInt(1, limit)
            ps.setInt(2, offset)
            ps.executeQuery().use { rs ->
                val list = ArrayList<StoredMessageRow>(limit)
                while (rs.next()) {
                    list.add(readRow(rs))
                }
                list
            }
        }
    }

    fun getById(id: String): StoredMessageRow? = synchronized(lock) {
        val sql = """
            SELECT id, sender_uid, type, timestamp, status, upload_progress, is_deleted, expires_at, media_object_path, encrypted_payload
            FROM messages
            WHERE id = ?
            LIMIT 1
        """.trimIndent()
        connection.prepareStatement(sql).use { ps ->
            ps.setString(1, id)
            ps.executeQuery().use { rs ->
                if (rs.next()) readRow(rs) else null
            }
        }
    }

    fun insertIgnore(row: StoredMessageRow) = synchronized(lock) {
        insertAllIgnore(listOf(row))
    }

    fun insertAllIgnore(rows: List<StoredMessageRow>) = synchronized(lock) {
        if (rows.isEmpty()) return
        val sql = """
            INSERT OR IGNORE INTO messages
            (id, sender_uid, type, timestamp, status, upload_progress, is_deleted, expires_at, media_object_path, encrypted_payload)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
        """.trimIndent()
        val prevAutoCommit = connection.autoCommit
        connection.autoCommit = false
        try {
            connection.prepareStatement(sql).use { ps ->
                for (row in rows) {
                    ps.setString(1, row.id)
                    ps.setString(2, row.senderUid)
                    ps.setString(3, row.type)
                    ps.setLong(4, row.timestamp)
                    ps.setString(5, row.status)
                    ps.setFloat(6, row.uploadProgress)
                    ps.setInt(7, if (row.isDeleted) 1 else 0)
                    ps.setLong(8, row.expiresAt)
                    if (row.mediaObjectPath != null) ps.setString(9, row.mediaObjectPath)
                    else ps.setNull(9, java.sql.Types.VARCHAR)
                    ps.setBytes(10, row.encryptedPayload)
                    ps.addBatch()
                }
                ps.executeBatch()
            }
            connection.commit()
        } catch (e: Exception) {
            runCatching { connection.rollback() }
            throw e
        } finally {
            connection.autoCommit = prevAutoCommit
        }
    }

    fun updateStatus(id: String, status: String, progress: Float = 1f) = synchronized(lock) {
        connection.prepareStatement("UPDATE messages SET status = ?, upload_progress = ? WHERE id = ?").use { ps ->
            ps.setString(1, status)
            ps.setFloat(2, progress)
            ps.setString(3, id)
            ps.executeUpdate()
        }
    }

    fun updateStatusIfNotDeleted(id: String, status: String) = synchronized(lock) {
        connection.prepareStatement("UPDATE messages SET status = ? WHERE id = ? AND status != 'DELETED'").use { ps ->
            ps.setString(1, status)
            ps.setString(2, id)
            ps.executeUpdate()
        }
    }

    fun markExpiredAsFailed(now: Long) = synchronized(lock) {
        connection.prepareStatement(
            "UPDATE messages SET status = 'FAILED' WHERE status IN ('PENDING', 'UPLOADING') AND expires_at < ?"
        ).use { ps ->
            ps.setLong(1, now)
            ps.executeUpdate()
        }
    }

    fun getPendingOutgoing(myUid: String, now: Long): List<StoredMessageRow> = synchronized(lock) {
        val sql = """
            SELECT id, sender_uid, type, timestamp, status, upload_progress, is_deleted, expires_at, media_object_path, encrypted_payload
            FROM messages
            WHERE status IN ('PENDING', 'UPLOADING') AND sender_uid = ? AND expires_at >= ?
            ORDER BY timestamp ASC
        """.trimIndent()
        connection.prepareStatement(sql).use { ps ->
            ps.setString(1, myUid)
            ps.setLong(2, now)
            ps.executeQuery().use { rs ->
                val list = ArrayList<StoredMessageRow>()
                while (rs.next()) list.add(readRow(rs))
                list
            }
        }
    }

    fun getUnseenIncomingIds(myUid: String): List<String> = synchronized(lock) {
        connection.prepareStatement(
            "SELECT id FROM messages WHERE sender_uid != ? AND status = 'DELIVERED'"
        ).use { ps ->
            ps.setString(1, myUid)
            ps.executeQuery().use { rs ->
                val list = ArrayList<String>()
                while (rs.next()) list.add(rs.getString(1))
                list
            }
        }
    }

    fun markAllIncomingSeen(myUid: String) = synchronized(lock) {
        connection.prepareStatement(
            "UPDATE messages SET status = 'SEEN' WHERE sender_uid != ? AND status = 'DELIVERED'"
        ).use { ps ->
            ps.setString(1, myUid)
            ps.executeUpdate()
        }
    }

    fun markDeleted(id: String, emptyCiphertext: ByteArray) = synchronized(lock) {
        connection.prepareStatement(
            "UPDATE messages SET is_deleted = 1, status = 'DELETED', media_object_path = NULL, encrypted_payload = ? WHERE id = ?"
        ).use { ps ->
            ps.setBytes(1, emptyCiphertext)
            ps.setString(2, id)
            ps.executeUpdate()
        }
    }

    fun count(): Int = synchronized(lock) {
        connection.createStatement().use { stmt ->
            stmt.executeQuery("SELECT COUNT(*) FROM messages").use { rs ->
                if (rs.next()) rs.getInt(1) else 0
            }
        }
    }

    fun close() = synchronized(lock) {
        runCatching { connection.close() }
    }

    private fun readRow(rs: java.sql.ResultSet): StoredMessageRow = StoredMessageRow(
        id = rs.getString("id"),
        senderUid = rs.getString("sender_uid"),
        type = rs.getString("type"),
        timestamp = rs.getLong("timestamp"),
        status = rs.getString("status"),
        uploadProgress = rs.getFloat("upload_progress"),
        isDeleted = rs.getInt("is_deleted") != 0,
        expiresAt = rs.getLong("expires_at"),
        mediaObjectPath = rs.getString("media_object_path"),
        encryptedPayload = rs.getBytes("encrypted_payload")
    )
}
