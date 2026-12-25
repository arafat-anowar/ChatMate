package com.veylco.chatmate.config

import com.veylco.chatmate.BuildConfig

/**
 * Runtime configuration sourced strictly from gitignored local.properties / BuildConfig
 * and app/google-services.json. No real Firebase/Supabase IDs or secrets live in source control.
 */
object AppConfig {
    val r2WorkerUrl: String = BuildConfig.R2_WORKER_URL.trimEnd('/')
    val supabaseUrl: String = BuildConfig.SUPABASE_URL.trimEnd('/')
    val supabaseAnonKey: String = BuildConfig.SUPABASE_ANON_KEY
    val supabaseMediaBucket: String = BuildConfig.SUPABASE_MEDIA_BUCKET.ifBlank { "chatmate-media" }
    val supabasePushFunctionUrl: String = BuildConfig.SUPABASE_PUSH_FUNCTION_URL
    val allowedUidA: String = BuildConfig.ALLOWED_UID_A
    val allowedUidB: String = BuildConfig.ALLOWED_UID_B
    val userNameA: String = BuildConfig.USER_NAME_A.ifBlank { "Partner" }
    val userNameB: String = BuildConfig.USER_NAME_B.ifBlank { "Partner" }

    const val MAX_MEDIA_BYTES: Long = 25L * 1024L * 1024L // 25 MB
    const val RELAY_EXPIRY_MILLIS: Long = 7L * 24L * 60L * 60L * 1000L // 7 days
    const val CHAT_PAGE_SIZE: Int = 30
    const val INSTAGRAM_URL: String = "https://www.instagram.com"
    const val NOTIFICATION_CHANNEL_ID: String = "chatmate_messages"
    const val NOTIFICATION_ID_MESSAGE: Int = 1001

    val allowedUids: Set<String>
        get() = buildSet {
            if (allowedUidA.isNotBlank()) add(allowedUidA)
            if (allowedUidB.isNotBlank()) add(allowedUidB)
        }

    val isR2Configured: Boolean
        get() = r2WorkerUrl.startsWith("https://")

    val isSupabaseConfigured: Boolean
        get() = supabaseUrl.startsWith("https://") && supabaseAnonKey.isNotBlank()

    val isMediaStorageConfigured: Boolean
        get() = isR2Configured || isSupabaseConfigured

    val isPushFunctionConfigured: Boolean
        get() = supabasePushFunctionUrl.startsWith("https://")

    val isUidAllowlistConfigured: Boolean
        get() = allowedUidA.isNotBlank() && allowedUidB.isNotBlank() && allowedUidA != allowedUidB

    fun isAllowedUser(uid: String?): Boolean {
        if (uid.isNullOrBlank()) return false
        // If user has not yet filled ALLOWED_UID_A/B locally, allow login only after they configure them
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
