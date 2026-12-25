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
    val lastBackupMessageCount: Int = 0,
    val autoBackupEnabled: Boolean = false,
    val autoBackupFolderUri: String? = null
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
            lastBackupMessageCount = prefs.getInt(KEY_LAST_BACKUP_COUNT, 0),
            autoBackupEnabled = prefs.getBoolean(KEY_AUTO_BACKUP_ENABLED, false) &&
                !prefs.getString(KEY_AUTO_BACKUP_URI, null).isNullOrBlank() &&
                !prefs.getString(KEY_AUTO_BACKUP_PASS_SEALED, null).isNullOrBlank(),
            autoBackupFolderUri = prefs.getString(KEY_AUTO_BACKUP_URI, null)
        )
    }

    fun saveAutoBackupConfig(folderUri: String, password: String) {
        require(password.length >= 6) { "Backup password must be at least 6 characters." }
        val sealed = cryptoManager.encryptLocal(password, AUTO_BACKUP_AAD)
        prefs.edit()
            .putString(KEY_AUTO_BACKUP_URI, folderUri)
            .putString(KEY_AUTO_BACKUP_PASS_SEALED, Base64.encodeToString(sealed, Base64.NO_WRAP))
            .putBoolean(KEY_AUTO_BACKUP_ENABLED, true)
            .apply()
        _settings.value = loadSettings()
    }

    fun disableAutoBackup() {
        prefs.edit()
            .putBoolean(KEY_AUTO_BACKUP_ENABLED, false)
            .remove(KEY_AUTO_BACKUP_PASS_SEALED)
            .apply()
        _settings.value = loadSettings()
    }

    fun getAutoBackupCredentials(): Pair<String, String>? {
        if (!prefs.getBoolean(KEY_AUTO_BACKUP_ENABLED, false)) return null
        val uri = prefs.getString(KEY_AUTO_BACKUP_URI, null)?.takeIf { it.isNotBlank() } ?: return null
        val sealedB64 = prefs.getString(KEY_AUTO_BACKUP_PASS_SEALED, null)?.takeIf { it.isNotBlank() } ?: return null
        val pass = runCatching {
            cryptoManager.decryptLocal(Base64.decode(sealedB64, Base64.NO_WRAP), AUTO_BACKUP_AAD)
        }.getOrNull()?.takeIf { it.length >= 6 } ?: return null
        return uri to pass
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

    fun pinLockoutRemainingSeconds(): Long {
        val until = prefs.getLong(KEY_PIN_LOCK_UNTIL, 0L)
        val remaining = until - System.currentTimeMillis()
        return if (remaining > 0L) (remaining + 999L) / 1000L else 0L
    }

    fun verifyPin(pin: String): Boolean {
        if (pinLockoutRemainingSeconds() > 0L) return false
        val saltB64 = prefs.getString(KEY_PIN_SALT_B64, null) ?: return false
        val sealedHashB64 = prefs.getString(KEY_PIN_HASH_SEALED, null) ?: return false
        val matched = runCatching {
            val salt = Base64.decode(saltB64, Base64.NO_WRAP)
            val sealedHash = Base64.decode(sealedHashB64, Base64.NO_WRAP)
            val expectedB64 = cryptoManager.decryptLocal(sealedHash, PIN_AAD)
            val expected = Base64.decode(expectedB64, Base64.NO_WRAP)
            val actual = derivePinHash(pin, salt)
            MessageDigest.isEqual(expected, actual)
        }.getOrDefault(false)

        if (matched) {
            prefs.edit()
                .remove(KEY_PIN_FAILS)
                .remove(KEY_PIN_LOCK_UNTIL)
                .apply()
            return true
        }
        val fails = prefs.getInt(KEY_PIN_FAILS, 0) + 1
        val cooldownSec = when {
            fails >= 15 -> 300L
            fails >= 10 -> 120L
            fails >= 5 -> 30L
            else -> 0L
        }
        val edit = prefs.edit().putInt(KEY_PIN_FAILS, fails)
        if (cooldownSec > 0L) {
            edit.putLong(KEY_PIN_LOCK_UNTIL, System.currentTimeMillis() + cooldownSec * 1000L)
        }
        edit.apply()
        return false
    }

    fun clearPin() {
        prefs.edit()
            .remove(KEY_PIN_SALT_B64)
            .remove(KEY_PIN_HASH_SEALED)
            .remove(KEY_PIN_FAILS)
            .remove(KEY_PIN_LOCK_UNTIL)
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
        private const val KEY_PIN_FAILS = "pin_fail_count"
        private const val KEY_PIN_LOCK_UNTIL = "pin_lock_until_ms"
        private const val KEY_LAST_BACKUP_AT = "last_backup_at"
        private const val KEY_LAST_BACKUP_SIZE = "last_backup_size"
        private const val KEY_LAST_BACKUP_COUNT = "last_backup_count"
        private const val KEY_AUTO_BACKUP_ENABLED = "auto_backup_enabled"
        private const val KEY_AUTO_BACKUP_URI = "auto_backup_folder_uri"
        private const val KEY_AUTO_BACKUP_PASS_SEALED = "auto_backup_pass_sealed"
        private const val AUTO_BACKUP_AAD = "chatmate-auto-backup-v1"
        private const val PIN_AAD = "chatmate-app-pin-v1"
        private const val PIN_ITERATIONS = 100_000
    }
}
