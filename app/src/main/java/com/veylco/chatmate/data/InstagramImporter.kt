package com.veylco.chatmate.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.util.Base64
import com.veylco.chatmate.config.AppConfig
import com.veylco.chatmate.data.local.MessageDao
import com.veylco.chatmate.data.local.MessageEntity
import com.veylco.chatmate.data.model.MessagePayload
import com.veylco.chatmate.data.model.MessageStatus
import com.veylco.chatmate.data.model.MessageType
import com.veylco.chatmate.security.CryptoManager
import com.veylco.chatmate.security.EncryptedMediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.io.ByteArrayOutputStream
import java.io.File

data class ImportResult(
    val totalInFile: Int,
    val importedCount: Int,
    val mediaEncryptedCount: Int
)

/**
 * One-time local encrypted importer for converted Instagram message bundles placed in
 * app-specific external files directory: getExternalFilesDir(null)/import/
 *
 * Encrypts every message payload with Tink AEAD into Room + SQLCipher and every media file
 * with a fresh random AES-256-GCM key into filesDir/media/{id}.enc, then wipes the temporary
 * unencrypted import folder.
 */
class InstagramImporter(
    private val context: Context,
    private val messageDao: MessageDao,
    private val cryptoManager: CryptoManager,
    private val mediaStore: EncryptedMediaStore
) {
    private val candidateDirs: List<File>
        get() = listOfNotNull(
            File(context.filesDir, "import"),
            context.getExternalFilesDir(null)?.let { File(it, "import") }
        )

    private fun resolveImportDir(): File? =
        candidateDirs.firstOrNull { dir ->
            val f = File(dir, "messages.json")
            f.exists() && f.length() > 0L
        }

    fun hasPendingBundle(): Boolean = resolveImportDir() != null

    suspend fun importPendingBundle(
        onProgress: (done: Int, total: Int) -> Unit
    ): Result<ImportResult> = withContext(Dispatchers.IO) {
        runCatching {
            val importDir = resolveImportDir() ?: error("No import bundle found.")
            val file = File(importDir, "messages.json")

            val mediaDir = File(importDir, "media")
            val jsonArray = JSONArray(file.readText(Charsets.UTF_8))
            val total = jsonArray.length()
            val batch = ArrayList<MessageEntity>(BATCH_SIZE)
            var mediaCount = 0

            for (i in 0 until total) {
                val obj = jsonArray.getJSONObject(i)
                val id = obj.getString("id")
                val senderUid = obj.getString("senderUid")
                val type = MessageType.from(obj.optString("type", "TEXT"))
                val timestamp = obj.getLong("timestamp")
                val text = obj.optString("text", "")
                val fileName = obj.optString("fileName").takeIf { it.isNotBlank() }
                val mimeType = obj.optString("mimeType").takeIf { it.isNotBlank() }
                var sizeBytes = obj.optLong("sizeBytes", 0L)
                var durationMs = obj.optLong("durationMs", 0L)
                val mediaFileName = obj.optString("mediaFile").takeIf { it.isNotBlank() }

                var mediaKey: String? = null
                var thumbnailB64: String? = null

                if (mediaFileName != null && mediaDir.exists()) {
                    val srcFile = File(mediaDir, mediaFileName)
                    if (srcFile.exists() && srcFile.isFile) {
                        val existing = messageDao.getById(id)
                        if (existing == null || !mediaStore.hasEncryptedMedia(id)) {
                            val bytes = srcFile.readBytes()
                            sizeBytes = bytes.size.toLong()
                            mediaKey = cryptoManager.generateMediaKeyBase64()
                            mediaStore.saveEncryptedMedia(id, bytes, mediaKey)
                            mediaCount++

                            when (type) {
                                MessageType.PHOTO -> {
                                    thumbnailB64 = createImageThumbnailBase64(bytes)
                                }
                                MessageType.VIDEO -> {
                                    val info = extractVideoMeta(srcFile)
                                    durationMs = info.first
                                    thumbnailB64 = info.second
                                }
                                MessageType.VOICE -> {
                                    durationMs = extractAudioDurationMs(srcFile)
                                }
                                else -> Unit
                            }
                        } else {
                            // Keep existing encrypted payload untouched on re-import.
                            continue
                        }
                    }
                }

                val payload = MessagePayload(
                    type = type,
                    text = text,
                    fileName = fileName,
                    mimeType = mimeType,
                    sizeBytes = sizeBytes,
                    durationMs = durationMs,
                    mediaKeyBase64 = mediaKey,
                    thumbnailBase64 = thumbnailB64
                )

                val entity = MessageEntity(
                    id = id,
                    senderUid = senderUid,
                    type = type.name,
                    timestamp = timestamp,
                    status = MessageStatus.SEEN.name,
                    uploadProgress = 1f,
                    isDeleted = false,
                    expiresAt = timestamp + AppConfig.RELAY_EXPIRY_MILLIS,
                    mediaObjectPath = null,
                    encryptedPayload = cryptoManager.encryptLocal(payload.toJsonString(), id)
                )
                batch.add(entity)

                if (batch.size >= BATCH_SIZE) {
                    messageDao.insertAllIgnore(batch)
                    batch.clear()
                    onProgress(i + 1, total)
                }
            }

            if (batch.isNotEmpty()) {
                messageDao.insertAllIgnore(batch)
                batch.clear()
            }
            onProgress(total, total)

            // Wipe the unencrypted temporary import bundle after successful encryption into Room/filesDir.
            runCatching { importDir.deleteRecursively() }

            ImportResult(
                totalInFile = total,
                importedCount = total,
                mediaEncryptedCount = mediaCount
            )
        }
    }

    private fun createImageThumbnailBase64(bytes: ByteArray): String? = runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null

        var sample = 1
        while (bounds.outWidth / sample > 240 || bounds.outHeight / sample > 240) {
            sample *= 2
        }
        val bmp = BitmapFactory.decodeByteArray(
            bytes,
            0,
            bytes.size,
            BitmapFactory.Options().apply { inSampleSize = sample }
        ) ?: return@runCatching null

        val scale = 120f / maxOf(bmp.width, bmp.height).coerceAtLeast(1)
        val w = (bmp.width * scale).toInt().coerceAtLeast(1)
        val h = (bmp.height * scale).toInt().coerceAtLeast(1)
        val thumb = Bitmap.createScaledBitmap(bmp, w, h, true)
        val out = ByteArrayOutputStream()
        thumb.compress(Bitmap.CompressFormat.JPEG, 55, out)
        Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
    }.getOrNull()

    private fun extractVideoMeta(file: File): Pair<Long, String?> {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(file.absolutePath)
            val dur = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull() ?: 0L
            val thumb = retriever.getFrameAtTime(0)?.let { frame ->
                val scale = 120f / maxOf(frame.width, frame.height).coerceAtLeast(1)
                val w = (frame.width * scale).toInt().coerceAtLeast(1)
                val h = (frame.height * scale).toInt().coerceAtLeast(1)
                val scaled = Bitmap.createScaledBitmap(frame, w, h, true)
                val out = ByteArrayOutputStream()
                scaled.compress(Bitmap.CompressFormat.JPEG, 55, out)
                Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
            }
            dur to thumb
        } catch (_: Exception) {
            0L to null
        } finally {
            runCatching { retriever.release() }
        }
    }

    private fun extractAudioDurationMs(file: File): Long {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(file.absolutePath)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull() ?: 0L
        } catch (_: Exception) {
            0L
        } finally {
            runCatching { retriever.release() }
        }
    }

    companion object {
        private const val BATCH_SIZE = 250
    }
}
