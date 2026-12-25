package com.veylco.chatmate.security

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Coordinates app lock state so that:
 * - Returning from background locks the app and wipes decrypted memory/cache.
 * - Opening ChatMate's own camera, gallery picker, file picker, or permission dialog
 *   does NOT trigger a re-lock when returning immediately to the activity.
 */
class AppLockManager(
    private val mediaStore: EncryptedMediaStore,
    private val securityPreferences: SecurityPreferences
) {
    private val _isLocked = MutableStateFlow(securityPreferences.current.isAnyLockEnabled)
    val isLocked: StateFlow<Boolean> = _isLocked.asStateFlow()

    private val _lockEpoch = MutableStateFlow(0L)
    val lockEpoch: StateFlow<Long> = _lockEpoch.asStateFlow()

    private val suppressNextLock = AtomicBoolean(false)

    /** Call immediately before launching camera, gallery/document picker, or permission dialog. */
    fun markLaunchingExternalFlow() {
        suppressNextLock.set(true)
    }

    /** Call when the external flow has returned and settled. */
    fun clearExternalFlowFlag() {
        suppressNextLock.set(false)
    }

    /**
     * Called when the app moves to background.
     * Per user preference: while the screen stays ON, stay unlocked until either
     * the screen turns OFF (ACTION_SCREEN_OFF) or the app process is closed & reopened.
     */
    fun onAppBackgrounded(isLoggedIn: Boolean, isScreenOn: Boolean = true) {
        if (!isLoggedIn) return
        if (suppressNextLock.getAndSet(false)) {
            return
        }
        if (!isScreenOn) {
            if (securityPreferences.current.isAnyLockEnabled) {
                lock()
            } else {
                mediaStore.clearDecryptedCache()
            }
        }
    }

    /** Called immediately on ACTION_SCREEN_OFF so next unlock always asks for PIN/biometric. */
    fun onScreenOff(isLoggedIn: Boolean) {
        if (!isLoggedIn) return
        if (securityPreferences.current.isAnyLockEnabled) {
            lock()
        } else {
            mediaStore.clearDecryptedCache()
        }
    }

    fun lockIfEnabled() {
        if (securityPreferences.current.isAnyLockEnabled) {
            lock()
        } else {
            unlock()
        }
    }

    fun lock() {
        _isLocked.value = true
        _lockEpoch.value = _lockEpoch.value + 1L
        mediaStore.clearDecryptedCache()
    }

    fun unlock() {
        _isLocked.value = false
    }
}
