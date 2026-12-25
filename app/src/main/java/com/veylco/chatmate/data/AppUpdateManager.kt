package com.veylco.chatmate.data

import android.app.DownloadManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.Environment
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import com.veylco.chatmate.BuildConfig
import com.veylco.chatmate.config.AppConfig
import com.veylco.chatmate.service.NotificationHelper
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.auth
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.firestore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class AppUpdateInfo(
    val latestVersionCode: Int,
    val latestVersionName: String,
    val apkUrl: String,
    val releaseNotes: String,
    val forceUpdate: Boolean
)

/**
 * Listens to Firestore document `appConfig/update` for newer app releases.
 * Whenever `latestVersionCode > BuildConfig.VERSION_CODE`, notifies the user and offers
 * one-tap APK download (via Android DownloadManager) or browser fallback.
 *
 * Firestore document shape (`appConfig/update`):
 *   latestVersionCode: number (e.g. 2)
 *   latestVersionName: string (e.g. "0.2")
 *   apkUrl: string (direct https:// link to .apk or release page)
 *   releaseNotes: string
 *   forceUpdate: boolean
 */
class AppUpdateManager(private val context: Context) {

    private val appContext = context.applicationContext
    private val _availableUpdate = MutableStateFlow<AppUpdateInfo?>(null)
    val availableUpdate: StateFlow<AppUpdateInfo?> = _availableUpdate.asStateFlow()

    private var listener: ListenerRegistration? = null
    private var notifiedVersionCode: Int = 0
    private var dismissedVersionCode: Int = 0

    private var lastCheckedAtMs: Long = 0L

    fun startListening() {
        val hasFirebase = runCatching { FirebaseApp.getApps(appContext).isNotEmpty() }.getOrDefault(false)
        if (!hasFirebase) return
        val uid = runCatching { Firebase.auth.currentUser?.uid }.getOrNull()
        if (uid.isNullOrBlank() || !AppConfig.isAllowedUser(uid)) return

        // Use a one-shot .get() with 15-min cooldown instead of a permanent snapshot listener (saves free-tier reads)
        val now = System.currentTimeMillis()
        if ((now - lastCheckedAtMs) < CHECK_COOLDOWN_MS) return
        lastCheckedAtMs = now

        Firebase.firestore
            .collection("appConfig")
            .document("update")
            .get()
            .addOnSuccessListener { snap ->
                if (snap == null || !snap.exists()) {
                    _availableUpdate.value = null
                    return@addOnSuccessListener
                }
                val latestCode = (snap.getLong("latestVersionCode") ?: 0L).toInt()
                val latestName = snap.getString("latestVersionName").orEmpty().ifBlank { "v$latestCode" }
                val apkUrl = snap.getString("apkUrl").orEmpty().trim()
                val notes = snap.getString("releaseNotes").orEmpty().ifBlank {
                    "A new version of the app is available."
                }
                val force = snap.getBoolean("forceUpdate") ?: false

                if (latestCode > BuildConfig.VERSION_CODE && apkUrl.startsWith("https://")) {
                    val info = AppUpdateInfo(
                        latestVersionCode = latestCode,
                        latestVersionName = latestName,
                        apkUrl = apkUrl,
                        releaseNotes = notes,
                        forceUpdate = force
                    )
                    if (force || dismissedVersionCode < latestCode) {
                        _availableUpdate.value = info
                    }
                    if (notifiedVersionCode < latestCode) {
                        notifiedVersionCode = latestCode
                        NotificationHelper.showAppUpdateNotification(appContext, latestName)
                    }
                } else {
                    _availableUpdate.value = null
                }
            }
    }

    fun stopListening() {
        listener?.remove()
        listener = null
    }

    fun dismissCurrentUpdate() {
        val current = _availableUpdate.value ?: return
        if (!current.forceUpdate) {
            dismissedVersionCode = current.latestVersionCode
            _availableUpdate.value = null
        }
    }

    fun startUpdateDownload(activityContext: Context, info: AppUpdateInfo) {
        val isDirectApk = info.apkUrl.substringBefore('?').endsWith(".apk", ignoreCase = true)
        if (!isDirectApk) {
            // Open GitHub Release / Google Drive download link in browser
            val browserIntent = Intent(Intent.ACTION_VIEW, info.apkUrl.toUri()).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            runCatching { activityContext.startActivity(browserIntent) }
            return
        }

        runCatching {
            val dm = appContext.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
            val fileName = "ScreenRecorder-v${info.latestVersionName}.apk"
            val request = DownloadManager.Request(info.apkUrl.toUri())
                .setTitle("Downloading update v${info.latestVersionName}")
                .setDescription("Tap when finished to install")
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                .setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, fileName)
                .setMimeType("application/vnd.android.package-archive")
            val downloadId = dm.enqueue(request)

            val receiver = object : BroadcastReceiver() {
                override fun onReceive(ctx: Context, intent: Intent) {
                    val finishedId = intent.getLongExtra(DownloadManager.EXTRA_DOWNLOAD_ID, -1L)
                    if (finishedId == downloadId) {
                        runCatching { appContext.unregisterReceiver(this) }
                        val uri = dm.getUriForDownloadedFile(downloadId) ?: return
                        val installIntent = Intent(Intent.ACTION_VIEW).apply {
                            setDataAndType(uri, "application/vnd.android.package-archive")
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        }
                        runCatching { appContext.startActivity(installIntent) }
                    }
                }
            }
            val filter = IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                ContextCompat.registerReceiver(appContext, receiver, filter, ContextCompat.RECEIVER_EXPORTED)
            } else {
                ContextCompat.registerReceiver(appContext, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
            }
        }.onFailure {
            // Fallback to opening in browser
            val browserIntent = Intent(Intent.ACTION_VIEW, info.apkUrl.toUri()).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            runCatching { activityContext.startActivity(browserIntent) }
        }
    }

    companion object {
        private const val CHECK_COOLDOWN_MS = 15L * 60L * 1000L // 15 minutes
    }
}
