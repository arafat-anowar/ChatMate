package com.veylco.chatmate.security

import android.content.Context
import android.webkit.MimeTypeMap
import java.io.File

/**
 * Manages encrypted media files in app-private filesDir (NOT cacheDir).
 * Decrypted temporary copies are placed strictly in cacheDir/decrypted/ and wiped on lock.
 */
class EncryptedMediaStore(
    context: Context,
    private val cryptoManager: CryptoManager
) {
    private val appContext = context.applicationContext
    private val encryptedDir = File(appContext.filesDir, "media").apply { mkdirs() }
    private val decryptedCacheDir = File(appContext.cacheDir, "decrypted").apply { mkdirs() }
    private val cameraCacheDir = File(appContext.cacheDir, "camera").apply { mkdirs() }

    fun encryptedFileFor(messageId: String): File = File(encryptedDir, "$messageId.enc")

    fun hasEncryptedMedia(messageId: String): Boolean {
        val f = encryptedFileFor(messageId)
        return f.exists() && f.length() > 0L
    }

    /** Encrypt plaintext bytes and persist permanently inside app-private filesDir/media/. */
    fun saveEncryptedMedia(
        messageId: String,
        plainBytes: ByteArray,
        mediaKeyBase64: String
    ): File {
        val encrypted = cryptoManager.encryptMediaBytes(plainBytes, mediaKeyBase64, messageId)
        val target = encryptedFileFor(messageId)
        target.writeBytes(encrypted)
        return target
    }

    /** Save already-encrypted ciphertext bytes received from Supabase Storage into filesDir/media/. */
    fun saveCiphertextBytes(messageId: String, encryptedBytes: ByteArray): File {
        val target = encryptedFileFor(messageId)
        target.writeBytes(encryptedBytes)
        return target
    }

    /** Read encrypted bytes from filesDir/media/ for uploading. */
    fun readEncryptedBytes(messageId: String): ByteArray? {
        val file = encryptedFileFor(messageId)
        return if (file.exists()) file.readBytes() else null
    }

    /**
     * Decrypt a media file into temporary cacheDir/decrypted/ strictly when in view or opened.
     * Returns the temporary File (or null if missing/corrupt).
     */
    fun decryptToTempCache(
        messageId: String,
        mediaKeyBase64: String,
        mimeType: String?
    ): File? {
        val encryptedFile = encryptedFileFor(messageId)
        if (!encryptedFile.exists()) return null

        val extension = mimeType?.let {
            MimeTypeMap.getSingleton().getExtensionFromMimeType(it)
        }?.takeIf { it.isNotBlank() } ?: "bin"

        decryptedCacheDir.mkdirs()
        val tempFile = File(decryptedCacheDir, "$messageId.$extension")
        if (tempFile.exists() && tempFile.length() > 0L) {
            return tempFile
        }

        val plainBytes = cryptoManager.decryptMediaBytes(
            encryptedFile.readBytes(),
            mediaKeyBase64,
            messageId
        )
        tempFile.writeBytes(plainBytes)
        return tempFile
    }

    /** Delete the permanently stored encrypted media file (e.g. delete for both users). */
    fun deleteEncryptedMedia(messageId: String) {
        runCatching { encryptedFileFor(messageId).delete() }
        runCatching {
            decryptedCacheDir.listFiles()?.forEach { file ->
                if (file.name.startsWith("$messageId.")) file.delete()
            }
        }
    }

    /** Create a temp file inside cacheDir/camera/ for the system camera intent. */
    fun createTempCameraFile(prefix: String, extension: String): File {
        cameraCacheDir.mkdirs()
        return File(cameraCacheDir, "${prefix}_${System.currentTimeMillis()}.$extension")
    }

    /** Clear all decrypted media and temporary camera captures. Called whenever the app locks. */
    fun clearDecryptedCache() {
        runCatching {
            decryptedCacheDir.listFiles()?.forEach { it.deleteRecursively() }
        }
        runCatching {
            cameraCacheDir.listFiles()?.forEach { it.deleteRecursively() }
        }
    }
}
