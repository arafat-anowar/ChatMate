package com.veylco.chatmate.desktop.security

import com.google.crypto.tink.Aead
import com.google.crypto.tink.BinaryKeysetReader
import com.google.crypto.tink.BinaryKeysetWriter
import com.google.crypto.tink.CleartextKeysetHandle
import com.google.crypto.tink.HybridDecrypt
import com.google.crypto.tink.HybridEncrypt
import com.google.crypto.tink.KeyTemplates
import com.google.crypto.tink.KeysetHandle
import com.google.crypto.tink.aead.AeadConfig
import com.google.crypto.tink.hybrid.HybridConfig
import com.google.crypto.tink.subtle.AesGcmJce
import com.veylco.chatmate.desktop.config.DesktopConfig
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64

/**
 * End-to-end encryption using Google Tink 1.24.0 (identical wire format to Android):
 * - ECIES P-256 Hybrid keypair for partner messages
 * - AES-256-GCM local AEAD sealing for DB payloads
 * - Fresh per-file AES-256-GCM key for every media attachment
 * - Keysets and SQLCipher passphrase are sealed on disk using Windows DPAPI.
 */
class DesktopCryptoManager(
    private val keyDir: File = File(DesktopConfig.appDataDir, "keys").apply { mkdirs() }
) {
    private val secureRandom = SecureRandom()
    private val hybridKeysetHandle: KeysetHandle
    private val localAeadKeysetHandle: KeysetHandle
    private val hybridDecrypt: HybridDecrypt
    private val localAead: Aead

    init {
        AeadConfig.register()
        HybridConfig.register()

        hybridKeysetHandle = loadOrCreateKeyset(
            file = File(keyDir, "hybrid.dpapi"),
            templateName = "ECIES_P256_HKDF_HMAC_SHA256_AES128_GCM"
        )
        localAeadKeysetHandle = loadOrCreateKeyset(
            file = File(keyDir, "local_aead.dpapi"),
            templateName = "AES256_GCM"
        )

        hybridDecrypt = hybridKeysetHandle.getPrimitive(HybridDecrypt::class.java)
        localAead = localAeadKeysetHandle.getPrimitive(Aead::class.java)
    }

    private fun loadOrCreateKeyset(file: File, templateName: String): KeysetHandle {
        if (file.exists() && file.length() > 0L) {
            val raw = DpapiHelper.unprotect(file.readBytes())
            return CleartextKeysetHandle.read(BinaryKeysetReader.withBytes(raw))
        }
        val handle = KeysetHandle.generateNew(KeyTemplates.get(templateName))
        val out = ByteArrayOutputStream()
        CleartextKeysetHandle.write(handle, BinaryKeysetWriter.withOutputStream(out))
        file.writeBytes(DpapiHelper.protect(out.toByteArray()))
        return handle
    }

    fun exportPublicKeyBase64(): String {
        val out = ByteArrayOutputStream()
        CleartextKeysetHandle.write(
            hybridKeysetHandle.publicKeysetHandle,
            BinaryKeysetWriter.withOutputStream(out)
        )
        return Base64.getEncoder().encodeToString(out.toByteArray())
    }

    fun encryptForPartner(plaintext: ByteArray, partnerPublicKeyBase64: String, aad: ByteArray): String {
        val bytes = Base64.getDecoder().decode(partnerPublicKeyBase64)
        val partnerHandle = CleartextKeysetHandle.read(BinaryKeysetReader.withBytes(bytes))
        val encryptor = partnerHandle.getPrimitive(HybridEncrypt::class.java)
        return Base64.getEncoder().encodeToString(encryptor.encrypt(plaintext, aad))
    }

    fun decryptFromPartner(ciphertextBase64: String, aad: ByteArray): ByteArray {
        val ciphertext = Base64.getDecoder().decode(ciphertextBase64)
        return hybridDecrypt.decrypt(ciphertext, aad)
    }

    fun encryptLocal(plaintext: String, aad: String): ByteArray =
        localAead.encrypt(plaintext.toByteArray(Charsets.UTF_8), aad.toByteArray(Charsets.UTF_8))

    fun decryptLocal(ciphertext: ByteArray, aad: String): String =
        String(localAead.decrypt(ciphertext, aad.toByteArray(Charsets.UTF_8)), Charsets.UTF_8)

    fun getOrCreateDatabasePassphraseHex(): String {
        val file = File(keyDir, "sqlcipher_key.dpapi")
        val rawKey = if (file.exists() && file.length() > 0L) {
            DpapiHelper.unprotect(file.readBytes())
        } else {
            ByteArray(32).also { secureRandom.nextBytes(it) }.also {
                file.writeBytes(DpapiHelper.protect(it))
            }
        }
        return rawKey.joinToString("") { "%02x".format(it) }
    }

    fun saveProtectedSecret(name: String, value: String) {
        val file = File(keyDir, "$name.dpapi")
        file.writeBytes(DpapiHelper.protect(value.toByteArray(Charsets.UTF_8)))
    }

    fun readProtectedSecret(name: String): String? {
        val file = File(keyDir, "$name.dpapi")
        if (!file.exists()) return null
        return runCatching {
            String(DpapiHelper.unprotect(file.readBytes()), Charsets.UTF_8)
        }.getOrNull()
    }

    fun deleteProtectedSecret(name: String) {
        runCatching { File(keyDir, "$name.dpapi").delete() }
    }

    fun generateMediaKeyBase64(): String {
        val key = ByteArray(32).also { secureRandom.nextBytes(it) }
        return Base64.getEncoder().encodeToString(key)
    }

    fun encryptMediaBytes(plainBytes: ByteArray, mediaKeyBase64: String, aad: String): ByteArray {
        val keyBytes = Base64.getDecoder().decode(mediaKeyBase64)
        return AesGcmJce(keyBytes).encrypt(plainBytes, aad.toByteArray(Charsets.UTF_8))
    }

    fun decryptMediaBytes(encryptedBytes: ByteArray, mediaKeyBase64: String, aad: String): ByteArray {
        val keyBytes = Base64.getDecoder().decode(mediaKeyBase64)
        return AesGcmJce(keyBytes).decrypt(encryptedBytes, aad.toByteArray(Charsets.UTF_8))
    }

    /** Exact same 60-digit symmetric safety code algorithm as Android. */
    fun computeSafetyCode(myPublicKeyBase64: String, partnerPublicKeyBase64: String): String {
        val pair = listOf(myPublicKeyBase64.trim(), partnerPublicKeyBase64.trim()).sorted()
        val digest = MessageDigest.getInstance("SHA-256")
        digest.update("chatmate-safety-v1".toByteArray(Charsets.UTF_8))
        digest.update(pair[0].toByteArray(Charsets.UTF_8))
        digest.update(0.toByte())
        digest.update(pair[1].toByteArray(Charsets.UTF_8))
        val hash = digest.digest()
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
}
