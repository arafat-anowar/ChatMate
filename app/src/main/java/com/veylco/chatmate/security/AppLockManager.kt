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

    fun onAppBackgrounded(isLoggedIn: Boolean) {
        if (!isLoggedIn) return
        if (suppressNextLock.getAndSet(false)) {
            return
        }
        if (!securityPreferences.current.isAnyLockEnabled) {
            mediaStore.clearDecryptedCache()
            return
        }
        lock()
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
