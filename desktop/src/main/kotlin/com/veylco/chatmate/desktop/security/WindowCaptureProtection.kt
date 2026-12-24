package com.veylco.chatmate.desktop.security

import com.sun.jna.Native
import com.sun.jna.platform.win32.WinDef.HWND
import com.sun.jna.win32.StdCallLibrary
import com.sun.jna.win32.W32APIOptions
import java.awt.Window

/**
 * Applies Windows native screen-capture protection (WDA_EXCLUDEFROMCAPTURE)
 * equivalent to Android's FLAG_SECURE so screenshots and screen-shares show black.
 */
object WindowCaptureProtection {

    private const val WDA_EXCLUDEFROMCAPTURE = 0x00000011

    private interface User32Ext : StdCallLibrary {
        fun SetWindowDisplayAffinity(hwnd: HWND, affinity: Int): Boolean

        companion object {
            val INSTANCE: User32Ext = Native.load(
                "user32",
                User32Ext::class.java,
                W32APIOptions.DEFAULT_OPTIONS
            )
        }
    }

    fun protectWindow(window: Window): Boolean {
        val isWindows = System.getProperty("os.name").orEmpty().lowercase().contains("win")
        if (!isWindows) return false
        return runCatching {
            val hwnd = HWND(Native.getComponentPointer(window))
            User32Ext.INSTANCE.SetWindowDisplayAffinity(hwnd, WDA_EXCLUDEFROMCAPTURE)
        }.getOrDefault(false)
    }
}
