package com.veylco.chatmate.security

import android.content.Context
import android.util.Base64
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

/**
 * Cross-platform Option B E2EE Cloud History encryption (Android JCA <-> Web Crypto API).
 * Scheme: PBKDF2-HMAC-SHA256 (100,000 iter, pair-sorted salt) -> AES-256-GCM (12B IV, AAD = docId).
 *
 * The derived 32-byte key is stored ONLY sealed locally with the Keystore-backed CryptoManager.
 * Firestore holds only ciphertexts inside `history/{messageId}` and the canary `history/_meta`.
 */
class HistoryCrypto(
    context: Context,
    private val cryptoManager: CryptoManager
) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val secureRandom = SecureRandom()

    fun hasKey(): Boolean = getKeyBytes() != null

    /** Exports the derived AES-256 sync key in Base64 solely for ECDH-encrypted QR device linking. */
    fun exportKeyBase64(): String? = getKeyBytes()?.let { Base64.encodeToString(it, Base64.NO_WRAP) }

    fun savePassphrase(passphrase: String, uidA: String, uidB: String): ByteArray {
        require(passphrase.length >= 6) { "Sync passphrase must be at least 6 characters." }
        val sorted = listOf(uidA.trim(), uidB.trim()).sorted().joinToString(":")
        val salt = "chatmate-history-v1:$sorted".toByteArray(Charsets.UTF_8)
        val spec = PBEKeySpec(passphrase.toCharArray(), salt, PBKDF2_ITERATIONS, 256)
        val keyBytes = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        val b64 = Base64.encodeToString(keyBytes, Base64.NO_WRAP)
        val sealed = cryptoManager.encryptLocal(b64, LOCAL_AAD)
        prefs.edit().putString(KEY_SEALED, Base64.encodeToString(sealed, Base64.NO_WRAP)).apply()
        return keyBytes
    }

    fun clearKey() {
        prefs.edit()
            .remove(KEY_SEALED)
            .remove(KEY_LAST_SYNC)
            .apply()
    }

    fun getLastSyncMs(): Long = prefs.getLong(KEY_LAST_SYNC, 0L)

    fun setLastSyncMs(ts: Long) {
        if (ts > getLastSyncMs()) {
            prefs.edit().putLong(KEY_LAST_SYNC, ts).apply()
        }
    }

    fun resetLastSyncMs() {
        prefs.edit().remove(KEY_LAST_SYNC).apply()
    }

    fun deriveKeyBytesOnly(passphrase: String, uidA: String, uidB: String): ByteArray {
        require(passphrase.length >= 6) { "Sync passphrase must be at least 6 characters." }
        val sorted = listOf(uidA.trim(), uidB.trim()).sorted().joinToString(":")
        val salt = "chatmate-history-v1:$sorted".toByteArray(Charsets.UTF_8)
        val spec = PBEKeySpec(passphrase.toCharArray(), salt, PBKDF2_ITERATIONS, 256)
        return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
    }

    fun persistDerivedKey(keyBytes: ByteArray) {
        val b64 = Base64.encodeToString(keyBytes, Base64.NO_WRAP)
        val sealed = cryptoManager.encryptLocal(b64, LOCAL_AAD)
        prefs.edit().putString(KEY_SEALED, Base64.encodeToString(sealed, Base64.NO_WRAP)).apply()
    }

    fun encrypt(plaintext: String, docId: String, overrideKey: ByteArray? = null): String {
        val keyBytes = overrideKey ?: getKeyBytes() ?: error("Cloud history sync key is not set.")
        val iv = ByteArray(12).also { secureRandom.nextBytes(it) }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(keyBytes, "AES"), GCMParameterSpec(128, iv))
        cipher.updateAAD(docId.toByteArray(Charsets.UTF_8))
        val ct = cipher.doFinal(plaintext.toByteArray(Charsets.UTF_8))
        val combined = ByteArray(iv.size + ct.size)
        System.arraycopy(iv, 0, combined, 0, iv.size)
        System.arraycopy(ct, 0, combined, iv.size, ct.size)
        return Base64.encodeToString(combined, Base64.NO_WRAP)
    }

    fun decrypt(ciphertextBase64: String, docId: String, overrideKey: ByteArray? = null): String {
        val keyBytes = overrideKey ?: getKeyBytes() ?: error("Cloud history sync key is not set.")
        val combined = Base64.decode(ciphertextBase64, Base64.NO_WRAP)
        require(combined.size > 12) { "Invalid history ciphertext." }
        val iv = combined.copyOfRange(0, 12)
        val ct = combined.copyOfRange(12, combined.size)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(keyBytes, "AES"), GCMParameterSpec(128, iv))
        cipher.updateAAD(docId.toByteArray(Charsets.UTF_8))
        return String(cipher.doFinal(ct), Charsets.UTF_8)
    }

    /** GZIP-compresses a UTF-8 JSON string and encrypts to raw binary [12B IV][AES-256-GCM CT] (AAD = archiveId). */
    fun encryptArchiveBytes(jsonText: String, archiveId: String, overrideKey: ByteArray? = null): ByteArray {
        val keyBytes = overrideKey ?: getKeyBytes() ?: error("Cloud history sync key is not set.")
        val gzOut = ByteArrayOutputStream()
        GZIPOutputStream(gzOut).use { it.write(jsonText.toByteArray(Charsets.UTF_8)) }
        val gzBytes = gzOut.toByteArray()

        val iv = ByteArray(12).also { secureRandom.nextBytes(it) }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(keyBytes, "AES"), GCMParameterSpec(128, iv))
        cipher.updateAAD(archiveId.toByteArray(Charsets.UTF_8))
        val ct = cipher.doFinal(gzBytes)
        return ByteArray(iv.size + ct.size).apply {
            System.arraycopy(iv, 0, this, 0, iv.size)
            System.arraycopy(ct, 0, this, iv.size, ct.size)
        }
    }

    /** Decrypts raw binary [12B IV][AES-256-GCM CT] (AAD = archiveId) and GZIP-decompresses to UTF-8 JSON string. */
    fun decryptArchiveBytes(encryptedBytes: ByteArray, archiveId: String, overrideKey: ByteArray? = null): String {
        val keyBytes = overrideKey ?: getKeyBytes() ?: error("Cloud history sync key is not set.")
        require(encryptedBytes.size > 12) { "Invalid archive blob." }
        val iv = encryptedBytes.copyOfRange(0, 12)
        val ct = encryptedBytes.copyOfRange(12, encryptedBytes.size)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(keyBytes, "AES"), GCMParameterSpec(128, iv))
        cipher.updateAAD(archiveId.toByteArray(Charsets.UTF_8))
        val gzBytes = cipher.doFinal(ct)
        return GZIPInputStream(ByteArrayInputStream(gzBytes)).use { it.readBytes().toString(Charsets.UTF_8) }
    }

    private fun getKeyBytes(): ByteArray? {
        val sealedB64 = prefs.getString(KEY_SEALED, null) ?: return null
        return runCatching {
            val raw = cryptoManager.decryptLocal(Base64.decode(sealedB64, Base64.NO_WRAP), LOCAL_AAD)
            Base64.decode(raw, Base64.NO_WRAP)
        }.getOrNull()
    }

    companion object {
        private const val PREFS_NAME = "chatmate_history_sync"
        private const val KEY_SEALED = "history_key_sealed"
        private const val KEY_LAST_SYNC = "history_last_sync_ms"
        private const val LOCAL_AAD = "chatmate-history-local-v1"
        private const val PBKDF2_ITERATIONS = 100_000
        const val CANARY_ID = "_meta"
        const val CANARY_TEXT = "CHATMATE_HISTORY_OK_V1"
        const val ARCHIVE_ID = "_archive"
    }
}
