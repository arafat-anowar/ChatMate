package com.veylco.chatmate.desktop.data

import com.veylco.chatmate.desktop.config.DesktopConfig
import com.veylco.chatmate.desktop.security.DesktopCryptoManager
import com.veylco.chatmate.desktop.security.DesktopMediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.awt.Image
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.Base64
import javax.imageio.ImageIO

data class DesktopImportResult(
    val totalInFile: Int,
    val mediaEncryptedCount: Int
)

/**
 * Imports a converted Instagram backup folder (messages.json + media/) into the
 * desktop SQLCipher v4 database with per-file AES-256-GCM encrypted media.
 */
class DesktopInstagramImporter(
    private val database: EncryptedDatabase,
    private val cryptoManager: DesktopCryptoManager,
    private val mediaStore: DesktopMediaStore
) {
    suspend fun importFromFolder(
        folder: File,
        onProgress: (done: Int, total: Int) -> Unit
    ): Result<DesktopImportResult> = withContext(Dispatchers.IO) {
        runCatching {
            val manifest = File(folder, "messages.json")
            require(manifest.exists()) { "messages.json not found in selected folder." }
            val mediaDir = File(folder, "media")
            val arr = JSONArray(manifest.readText(Charsets.UTF_8))
            val total = arr.length()
            val batch = ArrayList<StoredMessageRow>(BATCH_SIZE)
            var mediaCount = 0

            for (i in 0 until total) {
                val obj = arr.getJSONObject(i)
                val id = obj.getString("id")
                val senderUid = obj.getString("senderUid")
                val type = MessageType.from(obj.optString("type", "TEXT"))
                val timestamp = obj.getLong("timestamp")
                val text = obj.optString("text", "")
                val fileName = obj.optString("fileName").takeIf { it.isNotBlank() }
                val mimeType = obj.optString("mimeType").takeIf { it.isNotBlank() }
                var sizeBytes = obj.optLong("sizeBytes", 0L)
                val durationMs = obj.optLong("durationMs", 0L)
                val mediaFileName = obj.optString("mediaFile").takeIf { it.isNotBlank() }

                var mediaKey: String? = null
                var thumbB64: String? = null

                if (mediaFileName != null && mediaDir.exists()) {
                    val src = File(mediaDir, mediaFileName)
                    if (src.exists() && src.isFile) {
                        val existing = database.getById(id)
                        if (existing == null || !mediaStore.hasEncryptedMedia(id)) {
                            val bytes = src.readBytes()
                            sizeBytes = bytes.size.toLong()
                            mediaKey = cryptoManager.generateMediaKeyBase64()
                            mediaStore.saveEncryptedMedia(id, bytes, mediaKey)
                            mediaCount++
                            if (type == MessageType.PHOTO) {
                                thumbB64 = createThumbnailBase64(bytes)
                            }
                        } else {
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
                    thumbnailBase64 = thumbB64
                )

                batch.add(
                    StoredMessageRow(
                        id = id,
                        senderUid = senderUid,
                        type = type.name,
                        timestamp = timestamp,
                        status = MessageStatus.SEEN.name,
                        uploadProgress = 1f,
                        isDeleted = false,
                        expiresAt = timestamp + DesktopConfig.RELAY_EXPIRY_MILLIS,
                        mediaObjectPath = null,
                        encryptedPayload = cryptoManager.encryptLocal(payload.toJsonString(), id)
                    )
                )

                if (batch.size >= BATCH_SIZE) {
                    database.insertAllIgnore(batch)
                    batch.clear()
                    onProgress(i + 1, total)
                }
            }

            if (batch.isNotEmpty()) {
                database.insertAllIgnore(batch)
                batch.clear()
            }
            onProgress(total, total)
            DesktopImportResult(total, mediaCount)
        }
    }

    private fun createThumbnailBase64(bytes: ByteArray): String? = runCatching {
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

    companion object {
        private const val BATCH_SIZE = 500
    }
}
