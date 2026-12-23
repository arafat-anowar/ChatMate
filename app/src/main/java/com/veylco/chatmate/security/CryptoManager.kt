package com.veylco.chatmate.security

import android.content.Context
import android.util.Base64
import com.google.crypto.tink.Aead
import com.google.crypto.tink.BinaryKeysetReader
import com.google.crypto.tink.BinaryKeysetWriter
import com.google.crypto.tink.HybridDecrypt
import com.google.crypto.tink.HybridEncrypt
import com.google.crypto.tink.KeyTemplates
import com.google.crypto.tink.KeysetHandle
import com.google.crypto.tink.aead.AeadConfig
import com.google.crypto.tink.hybrid.HybridConfig
import com.google.crypto.tink.integration.android.AndroidKeysetManager
import com.google.crypto.tink.subtle.AesGcmJce
import java.io.ByteArrayOutputStream
import java.security.MessageDigest
import java.security.SecureRandom

/**
 * End-to-end encryption using Google Tink backed by Android Keystore.
 *
 * - Asymmetric identity keypair (ECIES P-256) never leaves the device's Android Keystore.
 * - Outgoing messages are Hybrid-encrypted to the partner's public keyset.
 * - Local DB payloads are additionally AEAD-sealed with a device-local Tink key so rows
 *   stay encrypted at rest and are decrypted strictly on demand as Paging 3 loads them.
 * - Media files are encrypted with a fresh random 256-bit AES-GCM key per file before upload
 *   and remain encrypted inside app-private filesDir.
 */
class CryptoManager(context: Context) {

    private val appContext = context.applicationContext
    private val secureRandom = SecureRandom()

    private val hybridKeysetHandle: KeysetHandle
    private val localAeadKeysetHandle: KeysetHandle
    private val localAead: Aead
    private val hybridDecrypt: HybridDecrypt

    init {
        AeadConfig.register()
        HybridConfig.register()

        hybridKeysetHandle = AndroidKeysetManager.Builder()
            .withSharedPref(appContext, HYBRID_KEYSET_NAME, PREF_FILE_NAME)
            .withKeyTemplate(KeyTemplates.get("ECIES_P256_HKDF_HMAC_SHA256_AES128_GCM"))
            .withMasterKeyUri(HYBRID_MASTER_KEY_URI)
            .build()
            .keysetHandle

        localAeadKeysetHandle = AndroidKeysetManager.Builder()
            .withSharedPref(appContext, LOCAL_AEAD_KEYSET_NAME, PREF_FILE_NAME)
            .withKeyTemplate(KeyTemplates.get("AES256_GCM"))
            .withMasterKeyUri(LOCAL_AEAD_MASTER_KEY_URI)
            .build()
            .keysetHandle

        hybridDecrypt = hybridKeysetHandle.getPrimitive(HybridDecrypt::class.java)
        localAead = localAeadKeysetHandle.getPrimitive(Aead::class.java)
    }

    /** Export this device's public keyset (safe to publish in Firestore users/{uid}). */
    fun exportPublicKeyBase64(): String {
        val publicHandle = hybridKeysetHandle.publicKeysetHandle
        val out = ByteArrayOutputStream()
        // Public keysets contain no secret key material; serialize in binary via Tink writer.
        com.google.crypto.tink.CleartextKeysetHandle.write(
            publicHandle,
            BinaryKeysetWriter.withOutputStream(out)
        )
        return Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
    }

    /** Encrypt a message envelope for the partner using their exported public keyset. */
    fun encryptForPartner(
        plaintext: ByteArray,
        partnerPublicKeyBase64: String,
        associatedData: ByteArray
    ): String {
        val partnerHandle = parsePublicKeyset(partnerPublicKeyBase64)
        val encryptor = partnerHandle.getPrimitive(HybridEncrypt::class.java)
        val ciphertext = encryptor.encrypt(plaintext, associatedData)
        return Base64.encodeToString(ciphertext, Base64.NO_WRAP)
    }

    /** Decrypt an incoming message envelope using this device's private key in Keystore. */
    fun decryptFromPartner(
        ciphertextBase64: String,
        associatedData: ByteArray
    ): ByteArray {
        val ciphertext = Base64.decode(ciphertextBase64, Base64.NO_WRAP)
        return hybridDecrypt.decrypt(ciphertext, associatedData)
    }

    /** Encrypt a message payload for local SQLCipher Room storage (decrypted only when paged in). */
    fun encryptLocal(plaintext: String, associatedData: String): ByteArray {
        return localAead.encrypt(
            plaintext.toByteArray(Charsets.UTF_8),
            associatedData.toByteArray(Charsets.UTF_8)
        )
    }

    /** Decrypt a local Room row payload on demand. */
    fun decryptLocal(ciphertext: ByteArray, associatedData: String): String {
        val plain = localAead.decrypt(ciphertext, associatedData.toByteArray(Charsets.UTF_8))
        return String(plain, Charsets.UTF_8)
    }

    /** Obtain or generate a 32-byte SQLCipher passphrase sealed by the local Keystore AEAD key. */
    fun getOrCreateDatabasePassphrase(): ByteArray {
        val prefs = appContext.getSharedPreferences(PREF_FILE_NAME, Context.MODE_PRIVATE)
        val existing = prefs.getString(DB_PASSPHRASE_KEY, null)
        if (!existing.isNullOrBlank()) {
            val wrapped = Base64.decode(existing, Base64.NO_WRAP)
            return localAead.decrypt(wrapped, DB_PASSPHRASE_AAD)
        }
        val fresh = ByteArray(32).also { secureRandom.nextBytes(it) }
        val wrapped = localAead.encrypt(fresh, DB_PASSPHRASE_AAD)
        prefs.edit()
            .putString(DB_PASSPHRASE_KEY, Base64.encodeToString(wrapped, Base64.NO_WRAP))
            .apply()
        return fresh
    }

    /** Generate a fresh 256-bit key for encrypting a single media attachment. */
    fun generateMediaKeyBase64(): String {
        val key = ByteArray(32).also { secureRandom.nextBytes(it) }
        return Base64.encodeToString(key, Base64.NO_WRAP)
    }

    /** Encrypt media bytes with a per-file AES-256-GCM key. */
    fun encryptMediaBytes(plainBytes: ByteArray, mediaKeyBase64: String, aad: String): ByteArray {
        val keyBytes = Base64.decode(mediaKeyBase64, Base64.NO_WRAP)
        val cipher = AesGcmJce(keyBytes)
        return cipher.encrypt(plainBytes, aad.toByteArray(Charsets.UTF_8))
    }

    /** Decrypt media bytes with the per-file AES-256-GCM key. */
    fun decryptMediaBytes(encryptedBytes: ByteArray, mediaKeyBase64: String, aad: String): ByteArray {
        val keyBytes = Base64.decode(mediaKeyBase64, Base64.NO_WRAP)
        val cipher = AesGcmJce(keyBytes)
        return cipher.decrypt(encryptedBytes, aad.toByteArray(Charsets.UTF_8))
    }

    /**
     * Compute a symmetric 60-digit safety code (12 groups of 5 digits) from both users'
     * public keys. Both devices sort the keys identically so they display the exact same code.
     */
    fun computeSafetyCode(myPublicKeyBase64: String, partnerPublicKeyBase64: String): String {
        val pair = listOf(myPublicKeyBase64.trim(), partnerPublicKeyBase64.trim()).sorted()
        val digest = MessageDigest.getInstance("SHA-256")
        digest.update("chatmate-safety-v1".toByteArray(Charsets.UTF_8))
        digest.update(pair[0].toByteArray(Charsets.UTF_8))
        digest.update(0.toByte())
        digest.update(pair[1].toByteArray(Charsets.UTF_8))
        val hash = digest.digest()

        // Expand into 12 deterministic 5-digit groups
        val groups = ArrayList<String>(12)
        for (i in 0 until 12) {
            val offset = (i * 2) % (hash.size - 1)
            val b0 = hash[offset].toInt() and 0xFF
            val b1 = hash[offset + 1].toInt() and 0xFF
            val b2 = hash[(i + 7) % hash.size].toInt() and 0xFF
            val value = ((b0 shl 16) or (b1 shl 8) or b2) % 100000
            groups.add(value.toString().padStart(5, '0'))
        }
        return groups.chunked(4).joinToString("\n") { it.joinToString("  ") }
    }

    private fun parsePublicKeyset(publicKeyBase64: String): KeysetHandle {
        val bytes = Base64.decode(publicKeyBase64, Base64.NO_WRAP)
        return com.google.crypto.tink.CleartextKeysetHandle.read(
            BinaryKeysetReader.withBytes(bytes)
        )
    }

    companion object {
        private const val PREF_FILE_NAME = "chatmate_secure_prefs"
        private const val HYBRID_KEYSET_NAME = "chatmate_hybrid_keyset"
        private const val LOCAL_AEAD_KEYSET_NAME = "chatmate_local_aead_keyset"
        private const val HYBRID_MASTER_KEY_URI = "android-keystore://chatmate_hybrid_master_key"
        private const val LOCAL_AEAD_MASTER_KEY_URI = "android-keystore://chatmate_local_aead_master_key"
        private const val DB_PASSPHRASE_KEY = "sqlcipher_passphrase_wrapped"
        private val DB_PASSPHRASE_AAD = "chatmate-db-passphrase-v1".toByteArray(Charsets.UTF_8)
    }
}
