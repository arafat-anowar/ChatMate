package com.veylco.chatmate.security

import android.content.Context
import android.util.Base64
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.PrivateKey
import java.security.SecureRandom
import java.security.spec.ECGenParameterSpec
import java.security.spec.PKCS8EncodedKeySpec
import java.security.spec.X509EncodedKeySpec
import javax.crypto.Cipher
import javax.crypto.KeyAgreement
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Cross-platform E2EE bridge (Android JCA <-> Web Crypto API).
 * Scheme: ECDH P-256 + HKDF-SHA256 (salt = messageId, info = "chatmate-e2ee-v1") + AES-256-GCM (AAD = messageId).
 *
 * The PKCS#8 private key is sealed locally using the Android Keystore-backed CryptoManager AEAD key
 * and never leaves the device. Only the X.509/SPKI public key is published to Firestore.
 */
class EcdhBridgeCrypto(
    context: Context,
    private val cryptoManager: CryptoManager
) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val secureRandom = SecureRandom()

    private val privateKey: PrivateKey
    val publicKeySpkiBase64: String

    init {
        val savedPrivSealed = prefs.getString(KEY_PRIV_SEALED, null)
        val savedPub = prefs.getString(KEY_PUB_SPKI, null)
        if (!savedPrivSealed.isNullOrBlank() && !savedPub.isNullOrBlank()) {
            val loaded = runCatching {
                val privBytes = Base64.decode(
                    cryptoManager.decryptLocal(Base64.decode(savedPrivSealed, Base64.NO_WRAP), PRIV_AAD),
                    Base64.NO_WRAP
                )
                val kf = KeyFactory.getInstance("EC")
                kf.generatePrivate(PKCS8EncodedKeySpec(privBytes))
            }.getOrNull()
            if (loaded != null) {
                privateKey = loaded
                publicKeySpkiBase64 = savedPub
            } else {
                val pair = generateAndSave()
                privateKey = pair.first
                publicKeySpkiBase64 = pair.second
            }
        } else {
            val pair = generateAndSave()
            privateKey = pair.first
            publicKeySpkiBase64 = pair.second
        }
    }

    private fun generateAndSave(): Pair<PrivateKey, String> {
        val kpg = KeyPairGenerator.getInstance("EC")
        kpg.initialize(ECGenParameterSpec("secp256r1"), secureRandom)
        val keyPair = kpg.generateKeyPair()
        val privB64 = Base64.encodeToString(keyPair.private.encoded, Base64.NO_WRAP)
        val sealedPriv = cryptoManager.encryptLocal(privB64, PRIV_AAD)
        val pubSpkiB64 = Base64.encodeToString(keyPair.public.encoded, Base64.NO_WRAP)
        prefs.edit()
            .putString(KEY_PRIV_SEALED, Base64.encodeToString(sealedPriv, Base64.NO_WRAP))
            .putString(KEY_PUB_SPKI, pubSpkiB64)
            .apply()
        return keyPair.private to pubSpkiB64
    }

    fun encrypt(plaintextJson: String, peerPublicKeySpkiBase64: String, messageId: String): String {
        val aesKey = deriveSharedAesKey(peerPublicKeySpkiBase64, messageId)
        val iv = ByteArray(12).also { secureRandom.nextBytes(it) }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, aesKey, GCMParameterSpec(128, iv))
        cipher.updateAAD(messageId.toByteArray(Charsets.UTF_8))
        val ct = cipher.doFinal(plaintextJson.toByteArray(Charsets.UTF_8))
        val combined = ByteArray(iv.size + ct.size)
        System.arraycopy(iv, 0, combined, 0, iv.size)
        System.arraycopy(ct, 0, combined, iv.size, ct.size)
        return Base64.encodeToString(combined, Base64.NO_WRAP)
    }

    fun decrypt(ciphertextBase64: String, senderPublicKeySpkiBase64: String, messageId: String): String {
        val aesKey = deriveSharedAesKey(senderPublicKeySpkiBase64, messageId)
        val combined = Base64.decode(ciphertextBase64, Base64.NO_WRAP)
        require(combined.size > 12) { "Invalid ciphertext length." }
        val iv = combined.copyOfRange(0, 12)
        val ct = combined.copyOfRange(12, combined.size)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, aesKey, GCMParameterSpec(128, iv))
        cipher.updateAAD(messageId.toByteArray(Charsets.UTF_8))
        return String(cipher.doFinal(ct), Charsets.UTF_8)
    }

    private fun deriveSharedAesKey(peerPublicKeySpkiBase64: String, messageId: String): SecretKeySpec {
        val peerBytes = Base64.decode(peerPublicKeySpkiBase64, Base64.NO_WRAP)
        val peerPub = KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(peerBytes))
        val ka = KeyAgreement.getInstance("ECDH")
        ka.init(privateKey)
        ka.doPhase(peerPub, true)
        val sharedSecret = ka.generateSecret()

        // RFC 5869 HKDF-SHA256 (extract + single 32-byte expand block)
        val salt = messageId.toByteArray(Charsets.UTF_8)
        val extractMac = Mac.getInstance("HmacSHA256")
        extractMac.init(SecretKeySpec(salt, "HmacSHA256"))
        val prk = extractMac.doFinal(sharedSecret)

        val expandMac = Mac.getInstance("HmacSHA256")
        expandMac.init(SecretKeySpec(prk, "HmacSHA256"))
        expandMac.update(HKDF_INFO)
        expandMac.update(0x01.toByte())
        val okm = expandMac.doFinal().copyOfRange(0, 32)
        return SecretKeySpec(okm, "AES")
    }

    companion object {
        private const val PREFS_NAME = "chatmate_ecdh_bridge"
        private const val KEY_PRIV_SEALED = "priv_pkcs8_sealed"
        private const val KEY_PUB_SPKI = "pub_spki_b64"
        private const val PRIV_AAD = "chatmate-ecdh-priv-v1"
        private val HKDF_INFO = "chatmate-e2ee-v1".toByteArray(Charsets.UTF_8)
    }
}
