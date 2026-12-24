package com.veylco.chatmate.security

import android.content.Context
import android.util.Base64
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

data class SecuritySettings(
    val fingerprintEnabled: Boolean = true,
    val pinEnabled: Boolean = false,
    val hasPinSet: Boolean = false,
    val pinLength: Int = 4,
    val lastBackupAtMillis: Long = 0L,
    val lastBackupSizeBytes: Long = 0L,
    val lastBackupMessageCount: Int = 0
) {
    val isAnyLockEnabled: Boolean
        get() = fingerprintEnabled || (pinEnabled && hasPinSet)
}

/**
 * Stores app security toggles (fingerprint ON/OFF, custom PIN lock) and backup metadata.
 * The PIN itself is NEVER stored in plaintext: it is hashed with PBKDF2-HMAC-SHA256 + CSPRNG salt
 * and sealed using the device-local Keystore-backed Tink AEAD key.
 */
class SecurityPreferences(
    context: Context,
    private val cryptoManager: CryptoManager
) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val secureRandom = SecureRandom()

    private val _settings = MutableStateFlow(loadSettings())
    val settings: StateFlow<SecuritySettings> = _settings.asStateFlow()

    val current: SecuritySettings
        get() = _settings.value

    private fun loadSettings(): SecuritySettings {
        val hasPin = !prefs.getString(KEY_PIN_HASH_SEALED, null).isNullOrBlank() &&
            !prefs.getString(KEY_PIN_SALT_B64, null).isNullOrBlank()
        return SecuritySettings(
            fingerprintEnabled = prefs.getBoolean(KEY_FINGERPRINT_ENABLED, true),
            pinEnabled = prefs.getBoolean(KEY_PIN_ENABLED, false) && hasPin,
            hasPinSet = hasPin,
            pinLength = prefs.getInt(KEY_PIN_LENGTH, 4).let { if (it == 6) 6 else 4 },
            lastBackupAtMillis = prefs.getLong(KEY_LAST_BACKUP_AT, 0L),
            lastBackupSizeBytes = prefs.getLong(KEY_LAST_BACKUP_SIZE, 0L),
            lastBackupMessageCount = prefs.getInt(KEY_LAST_BACKUP_COUNT, 0)
        )
    }

    fun setFingerprintEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_FINGERPRINT_ENABLED, enabled).apply()
        _settings.value = loadSettings()
    }

    fun setPinEnabled(enabled: Boolean) {
        val canEnable = enabled && current.hasPinSet
        prefs.edit().putBoolean(KEY_PIN_ENABLED, canEnable).apply()
        _settings.value = loadSettings()
    }

    fun saveNewPin(pin: String) {
        require(pin.all { it.isDigit() } && (pin.length == 4 || pin.length == 6)) {
            "PIN must be 4 or 6 digits."
        }
        val salt = ByteArray(16).also { secureRandom.nextBytes(it) }
        val hash = derivePinHash(pin, salt)
        val hashB64 = Base64.encodeToString(hash, Base64.NO_WRAP)
        val sealedHash = cryptoManager.encryptLocal(hashB64, PIN_AAD)
        prefs.edit()
            .putString(KEY_PIN_SALT_B64, Base64.encodeToString(salt, Base64.NO_WRAP))
            .putString(KEY_PIN_HASH_SEALED, Base64.encodeToString(sealedHash, Base64.NO_WRAP))
            .putInt(KEY_PIN_LENGTH, pin.length)
            .putBoolean(KEY_PIN_ENABLED, true)
            .apply()
        _settings.value = loadSettings()
    }

    fun verifyPin(pin: String): Boolean {
        val saltB64 = prefs.getString(KEY_PIN_SALT_B64, null) ?: return false
        val sealedHashB64 = prefs.getString(KEY_PIN_HASH_SEALED, null) ?: return false
        return runCatching {
            val salt = Base64.decode(saltB64, Base64.NO_WRAP)
            val sealedHash = Base64.decode(sealedHashB64, Base64.NO_WRAP)
            val expectedB64 = cryptoManager.decryptLocal(sealedHash, PIN_AAD)
            val expected = Base64.decode(expectedB64, Base64.NO_WRAP)
            val actual = derivePinHash(pin, salt)
            MessageDigest.isEqual(expected, actual)
        }.getOrDefault(false)
    }

    fun clearPin() {
        prefs.edit()
            .remove(KEY_PIN_SALT_B64)
            .remove(KEY_PIN_HASH_SEALED)
            .putBoolean(KEY_PIN_ENABLED, false)
            .apply()
        _settings.value = loadSettings()
    }

    fun recordBackupMetadata(sizeBytes: Long, messageCount: Int) {
        prefs.edit()
            .putLong(KEY_LAST_BACKUP_AT, System.currentTimeMillis())
            .putLong(KEY_LAST_BACKUP_SIZE, sizeBytes)
            .putInt(KEY_LAST_BACKUP_COUNT, messageCount)
            .apply()
        _settings.value = loadSettings()
    }

    private fun derivePinHash(pin: String, salt: ByteArray): ByteArray {
        val spec = PBEKeySpec(pin.toCharArray(), salt, PIN_ITERATIONS, 256)
        return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
    }

    companion object {
        private const val PREFS_NAME = "chatmate_security_prefs"
        private const val KEY_FINGERPRINT_ENABLED = "fingerprint_enabled"
        private const val KEY_PIN_ENABLED = "pin_enabled"
        private const val KEY_PIN_SALT_B64 = "pin_salt_b64"
        private const val KEY_PIN_HASH_SEALED = "pin_hash_sealed"
        private const val KEY_PIN_LENGTH = "pin_length"
        private const val KEY_LAST_BACKUP_AT = "last_backup_at"
        private const val KEY_LAST_BACKUP_SIZE = "last_backup_size"
        private const val KEY_LAST_BACKUP_COUNT = "last_backup_count"
        private const val PIN_AAD = "chatmate-app-pin-v1"
        private const val PIN_ITERATIONS = 100_000
    }
}
