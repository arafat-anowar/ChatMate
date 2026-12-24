package com.veylco.chatmate.desktop.security

import com.veylco.chatmate.desktop.config.DesktopConfig
import java.io.File

/**
 * Stores permanently encrypted media under %LOCALAPPDATA%\ChatMate\media\{id}.enc.
 * Decrypted temporary copies live strictly under temp_decrypted\ and are wiped on lock/exit.
 */
class DesktopMediaStore(
    private val cryptoManager: DesktopCryptoManager,
    baseDir: File = DesktopConfig.appDataDir
) {
    private val encryptedDir = File(baseDir, "media").apply { mkdirs() }
    private val decryptedCacheDir = File(baseDir, "temp_decrypted").apply { mkdirs() }

    fun encryptedFileFor(messageId: String): File = File(encryptedDir, "$messageId.enc")

    fun hasEncryptedMedia(messageId: String): Boolean {
        val f = encryptedFileFor(messageId)
        return f.exists() && f.length() > 0L
    }

    fun saveEncryptedMedia(messageId: String, plainBytes: ByteArray, mediaKeyBase64: String): File {
        val cipher = cryptoManager.encryptMediaBytes(plainBytes, mediaKeyBase64, messageId)
        return encryptedFileFor(messageId).apply { writeBytes(cipher) }
    }

    fun saveCiphertextBytes(messageId: String, cipherBytes: ByteArray): File =
        encryptedFileFor(messageId).apply { writeBytes(cipherBytes) }

    fun readEncryptedBytes(messageId: String): ByteArray? {
        val f = encryptedFileFor(messageId)
        return if (f.exists()) f.readBytes() else null
    }

    fun decryptToTempFile(messageId: String, mediaKeyBase64: String, fileName: String?, mimeType: String?): File? {
        val enc = encryptedFileFor(messageId)
        if (!enc.exists()) return null
        val ext = fileName?.substringAfterLast('.', "")?.takeIf { it.isNotBlank() && it.length <= 6 }
            ?: extensionForMime(mimeType)
        decryptedCacheDir.mkdirs()
        val temp = File(decryptedCacheDir, "$messageId.$ext")
        if (temp.exists() && temp.length() > 0L) return temp
        val plain = cryptoManager.decryptMediaBytes(enc.readBytes(), mediaKeyBase64, messageId)
        temp.writeBytes(plain)
        return temp
    }

    fun decryptToBytes(messageId: String, mediaKeyBase64: String): ByteArray? {
        val enc = encryptedFileFor(messageId)
        if (!enc.exists()) return null
        return runCatching {
            cryptoManager.decryptMediaBytes(enc.readBytes(), mediaKeyBase64, messageId)
        }.getOrNull()
    }

    fun deleteEncryptedMedia(messageId: String) {
        runCatching { encryptedFileFor(messageId).delete() }
        runCatching {
            decryptedCacheDir.listFiles()?.forEach { f ->
                if (f.name.startsWith("$messageId.")) f.delete()
            }
        }
    }

    fun clearDecryptedCache() {
        runCatching {
            decryptedCacheDir.listFiles()?.forEach { it.deleteRecursively() }
        }
    }

    private fun extensionForMime(mime: String?): String = when (mime?.lowercase()) {
        "image/jpeg" -> "jpg"
        "image/png" -> "png"
        "image/gif" -> "gif"
        "image/webp" -> "webp"
        "video/mp4" -> "mp4"
        "audio/ogg" -> "ogg"
        "audio/mp4" -> "m4a"
        "audio/wav" -> "wav"
        "application/pdf" -> "pdf"
        else -> "bin"
    }
}
