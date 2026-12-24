package com.veylco.chatmate.security

import android.content.Context
import android.net.Uri
import android.util.Base64
import com.veylco.chatmate.data.local.MessageDao
import com.veylco.chatmate.data.local.MessageEntity
import com.veylco.chatmate.data.model.MessagePayload
import com.veylco.chatmate.data.model.MessageType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.security.SecureRandom
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

data class BackupResult(
    val messageCount: Int,
    val mediaCount: Int,
    val sizeBytes: Long
)

data class RestoreResult(
    val restoredMessages: Int,
    val restoredMedia: Int
)

/**
 * WhatsApp-style end-to-end encrypted backup (.cmbak) designed for Google Drive storage.
 *
 * File format:
 *   Line 1: "CMBAK1"
 *   Line 2: JSON header { v, alg, iter, saltB64, ivB64, msgCount, createdAt }
 *   Rest:   AES-256-GCM ciphertext (AAD = header bytes) of GZIP-compressed JSON backup payload.
 *
 * Key is derived solely from the user's backup passphrase via PBKDF2-HMAC-SHA256 (120,000 iters)
 * so backups can be safely stored on Google Drive and restored on a brand new phone without
 * depending on the original device's Android Keystore.
 */
class EncryptedBackupManager(
    private val context: Context,
    private val messageDao: MessageDao,
    private val cryptoManager: CryptoManager,
    private val mediaStore: EncryptedMediaStore,
    private val securityPreferences: SecurityPreferences
) {
    private val secureRandom = SecureRandom()

    suspend fun exportEncryptedBackup(
        targetUri: Uri,
        passphrase: String,
        includeMedia: Boolean,
        onProgress: (String) -> Unit
    ): Result<BackupResult> = withContext(Dispatchers.IO) {
        runCatching {
            require(passphrase.length >= 6) {
                "Backup password must be at least 6 characters."
            }

            onProgress("Reading encrypted messages…")
            val entities = messageDao.getAllOrdered()
            val messagesArray = JSONArray()
            var mediaCount = 0
            var totalMediaPlainBytes = 0L

            entities.forEachIndexed { idx, entity ->
                if (idx % 50 == 0) {
                    onProgress("Preparing ${idx + 1} / ${entities.size} messages…")
                }
                val payloadJson = if (entity.isDeleted) {
                    MessagePayload(MessageType.TEXT).toJsonString()
                } else {
                    runCatching {
                        cryptoManager.decryptLocal(entity.encryptedPayload, entity.id)
                    }.getOrDefault(MessagePayload(MessageType.from(entity.type)).toJsonString())
                }

                val item = JSONObject().apply {
                    put("id", entity.id)
                    put("senderUid", entity.senderUid)
                    put("type", entity.type)
                    put("timestamp", entity.timestamp)
                    put("status", entity.status)
                    put("isDeleted", entity.isDeleted)
                    put("expiresAt", entity.expiresAt)
                    put("payload", payloadJson)
                }

                if (includeMedia && !entity.isDeleted && totalMediaPlainBytes < MAX_BACKUP_MEDIA_BYTES) {
                    val payload = runCatching { MessagePayload.fromJsonString(payloadJson) }.getOrNull()
                    val mediaKey = payload?.mediaKeyBase64
                    if (mediaKey != null && mediaStore.hasEncryptedMedia(entity.id)) {
                        val encBytes = mediaStore.readEncryptedBytes(entity.id)
                        if (encBytes != null) {
                            val plainBytes = runCatching {
                                cryptoManager.decryptMediaBytes(encBytes, mediaKey, entity.id)
                            }.getOrNull()
                            if (plainBytes != null && totalMediaPlainBytes + plainBytes.size <= MAX_BACKUP_MEDIA_BYTES) {
                                item.put("mediaB64", Base64.encodeToString(plainBytes, Base64.NO_WRAP))
                                totalMediaPlainBytes += plainBytes.size
                                mediaCount++
                            }
                        }
                    }
                }
                messagesArray.put(item)
            }

            onProgress("Compressing & encrypting backup…")
            val rootPayload = JSONObject().apply {
                put("version", 1)
                put("createdAt", System.currentTimeMillis())
                put("messages", messagesArray)
            }.toString().toByteArray(Charsets.UTF_8)

            val compressed = ByteArrayOutputStream().use { bos ->
                GZIPOutputStream(bos).use { gzip -> gzip.write(rootPayload) }
                bos.toByteArray()
            }

            val salt = ByteArray(16).also { secureRandom.nextBytes(it) }
            val iv = ByteArray(12).also { secureRandom.nextBytes(it) }
            val key = deriveAesKey(passphrase, salt, BACKUP_ITERATIONS)

            val headerJson = JSONObject().apply {
                put("v", 1)
                put("alg", "AES-256-GCM")
                put("iter", BACKUP_ITERATIONS)
                put("saltB64", Base64.encodeToString(salt, Base64.NO_WRAP))
                put("ivB64", Base64.encodeToString(iv, Base64.NO_WRAP))
                put("msgCount", entities.size)
                put("createdAt", System.currentTimeMillis())
            }.toString().toByteArray(Charsets.UTF_8)

            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(128, iv))
            cipher.updateAAD(headerJson)
            val ciphertext = cipher.doFinal(compressed)

            val magicLine = "$MAGIC\n".toByteArray(Charsets.UTF_8)
            val headerLineSep = "\n".toByteArray(Charsets.UTF_8)
            val totalSize = (magicLine.size + headerJson.size + headerLineSep.size + ciphertext.size).toLong()

            onProgress("Saving encrypted file…")
            val outputStream = context.contentResolver.openOutputStream(targetUri)
                ?: error("Could not write to selected location.")
            outputStream.use { out ->
                out.write(magicLine)
                out.write(headerJson)
                out.write(headerLineSep)
                out.write(ciphertext)
                out.flush()
            }

            securityPreferences.recordBackupMetadata(totalSize, entities.size)
            BackupResult(
                messageCount = entities.size,
                mediaCount = mediaCount,
                sizeBytes = totalSize
            )
        }
    }

    suspend fun restoreEncryptedBackup(
        sourceUri: Uri,
        passphrase: String,
        onProgress: (String) -> Unit
    ): Result<RestoreResult> = withContext(Dispatchers.IO) {
        runCatching {
            require(passphrase.isNotBlank()) { "Enter your backup password." }

            onProgress("Reading encrypted backup…")
            val rawBytes = context.contentResolver.openInputStream(sourceUri)?.use { it.readBytes() }
                ?: error("Could not open backup file.")

            val firstNewline = rawBytes.indexOf('\n'.code.toByte())
            require(firstNewline > 0) { "Invalid backup file format." }
            val magic = String(rawBytes, 0, firstNewline, Charsets.UTF_8).trim()
            require(magic == MAGIC) { "This file is not a valid ChatMate encrypted backup." }

            val secondNewline = indexOfByte(rawBytes, '\n'.code.toByte(), firstNewline + 1)
            require(secondNewline > firstNewline) { "Corrupted backup header." }
            val headerBytes = rawBytes.copyOfRange(firstNewline + 1, secondNewline)
            val header = JSONObject(String(headerBytes, Charsets.UTF_8))

            val iterations = header.getInt("iter")
            val salt = Base64.decode(header.getString("saltB64"), Base64.NO_WRAP)
            val iv = Base64.decode(header.getString("ivB64"), Base64.NO_WRAP)
            val ciphertext = rawBytes.copyOfRange(secondNewline + 1, rawBytes.size)

            onProgress("Decrypting backup…")
            val key = deriveAesKey(passphrase, salt, iterations)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))
            cipher.updateAAD(headerBytes)
            val compressed = runCatching { cipher.doFinal(ciphertext) }.getOrElse {
                error("Wrong backup password or corrupted file.")
            }

            val jsonText = GZIPInputStream(ByteArrayInputStream(compressed)).use { gzip ->
                String(gzip.readBytes(), Charsets.UTF_8)
            }
            val root = JSONObject(jsonText)
            val messages = root.getJSONArray("messages")

            val entitiesToInsert = ArrayList<MessageEntity>(messages.length())
            var restoredMedia = 0

            for (i in 0 until messages.length()) {
                if (i % 50 == 0) {
                    onProgress("Restoring ${i + 1} / ${messages.length()} messages…")
                }
                val item = messages.getJSONObject(i)
                val id = item.getString("id")
                val payloadJson = item.getString("payload")
                val isDeleted = item.optBoolean("isDeleted", false)

                val mediaB64 = item.optString("mediaB64").takeIf { it.isNotBlank() }
                if (mediaB64 != null && !isDeleted && !mediaStore.hasEncryptedMedia(id)) {
                    val payload = runCatching { MessagePayload.fromJsonString(payloadJson) }.getOrNull()
                    val mediaKey = payload?.mediaKeyBase64
                    if (mediaKey != null) {
                        val plainBytes = Base64.decode(mediaB64, Base64.NO_WRAP)
                        mediaStore.saveEncryptedMedia(id, plainBytes, mediaKey)
                        restoredMedia++
                    }
                }

                entitiesToInsert.add(
                    MessageEntity(
                        id = id,
                        senderUid = item.getString("senderUid"),
                        type = item.getString("type"),
                        timestamp = item.getLong("timestamp"),
                        status = item.getString("status"),
                        uploadProgress = 1f,
                        isDeleted = isDeleted,
                        expiresAt = item.optLong("expiresAt", System.currentTimeMillis()),
                        encryptedPayload = cryptoManager.encryptLocal(payloadJson, id)
                    )
                )
            }

            messageDao.insertAllIgnore(entitiesToInsert)
            RestoreResult(
                restoredMessages = entitiesToInsert.size,
                restoredMedia = restoredMedia
            )
        }
    }

    private fun deriveAesKey(passphrase: String, salt: ByteArray, iterations: Int): SecretKeySpec {
        val spec = PBEKeySpec(passphrase.toCharArray(), salt, iterations, 256)
        val keyBytes = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        return SecretKeySpec(keyBytes, "AES")
    }

    private fun indexOfByte(data: ByteArray, target: Byte, startIndex: Int): Int {
        for (i in startIndex until data.size) {
            if (data[i] == target) return i
        }
        return -1
    }

    companion object {
        private const val MAGIC = "CMBAK1"
        private const val BACKUP_ITERATIONS = 120_000
        private const val MAX_BACKUP_MEDIA_BYTES = 45L * 1024L * 1024L // Safety cap for single-file archive
    }
}
