package com.veylco.chatmate.desktop.config

import java.io.File

object DesktopConfig {
    val firebaseProjectId: String = DesktopBuildConfig.FIREBASE_PROJECT_ID
    val firebaseApiKey: String = DesktopBuildConfig.FIREBASE_API_KEY
    val supabaseUrl: String = DesktopBuildConfig.SUPABASE_URL.trimEnd('/')
    val supabaseAnonKey: String = DesktopBuildConfig.SUPABASE_ANON_KEY
    val supabaseMediaBucket: String = DesktopBuildConfig.SUPABASE_MEDIA_BUCKET.ifBlank { "chatmate-media" }
    val supabasePushFunctionUrl: String = DesktopBuildConfig.SUPABASE_PUSH_FUNCTION_URL
    val allowedUidA: String = DesktopBuildConfig.ALLOWED_UID_A
    val allowedUidB: String = DesktopBuildConfig.ALLOWED_UID_B
    val userNameA: String = DesktopBuildConfig.USER_NAME_A.ifBlank { "Partner" }
    val userNameB: String = DesktopBuildConfig.USER_NAME_B.ifBlank { "Partner" }

    const val MAX_MEDIA_BYTES: Long = 25L * 1024L * 1024L // 25 MB
    const val RELAY_EXPIRY_MILLIS: Long = 7L * 24L * 60L * 60L * 1000L // 7 days
    const val PAGE_SIZE: Int = 30
    const val POLL_INTERVAL_MS: Long = 3_000L
    const val INSTAGRAM_URL: String = "https://www.instagram.com"

    val appDataDir: File by lazy {
        val localAppData = System.getenv("LOCALAPPDATA")
        val base = if (!localAppData.isNullOrBlank()) {
            File(localAppData, "ChatMate")
        } else {
            File(System.getProperty("user.home"), ".chatmate")
        }
        base.apply { mkdirs() }
    }

    val allowedUids: Set<String>
        get() = buildSet {
            if (allowedUidA.isNotBlank()) add(allowedUidA)
            if (allowedUidB.isNotBlank()) add(allowedUidB)
        }

    val isFirebaseConfigured: Boolean
        get() = firebaseProjectId.isNotBlank() && firebaseApiKey.isNotBlank()

    val isSupabaseConfigured: Boolean
        get() = supabaseUrl.startsWith("https://") && supabaseAnonKey.isNotBlank()

    val isPushConfigured: Boolean
        get() = supabasePushFunctionUrl.startsWith("https://")

    val isUidAllowlistConfigured: Boolean
        get() = allowedUidA.isNotBlank() && allowedUidB.isNotBlank() && allowedUidA != allowedUidB

    fun isAllowedUser(uid: String?): Boolean {
        if (uid.isNullOrBlank()) return false
        return if (isUidAllowlistConfigured) uid in allowedUids else false
    }

    fun partnerUidFor(myUid: String): String? = when (myUid) {
        allowedUidA -> allowedUidB.takeIf { it.isNotBlank() }
        allowedUidB -> allowedUidA.takeIf { it.isNotBlank() }
        else -> null
    }

    fun partnerNameFor(myUid: String): String = when (myUid) {
        allowedUidA -> userNameB
        allowedUidB -> userNameA
        else -> "Partner"
    }
}
