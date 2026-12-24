package com.veylco.chatmate.desktop.security

import com.sun.jna.platform.win32.Crypt32Util

/**
 * Protects local cryptographic keys and session tokens using Windows DPAPI
 * (CryptProtectData / CryptUnprotectData), bound to the signed-in Windows user account.
 */
object DpapiHelper {

    private val isWindows: Boolean =
        System.getProperty("os.name").orEmpty().lowercase().contains("win")

    fun protect(plaintext: ByteArray): ByteArray {
        return if (isWindows) {
            Crypt32Util.cryptProtectData(plaintext, 0)
        } else {
            plaintext
        }
    }

    fun unprotect(protectedBytes: ByteArray): ByteArray {
        return if (isWindows) {
            Crypt32Util.cryptUnprotectData(protectedBytes)
        } else {
            protectedBytes
        }
    }
}
