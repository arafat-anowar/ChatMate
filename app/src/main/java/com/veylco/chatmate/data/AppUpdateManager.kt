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
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.auth
import com.veylco.chatmate.BuildConfig
import com.veylco.chatmate.config.AppConfig
import com.veylco.chatmate.data.remote.CloudflareChatClient
import com.veylco.chatmate.service.NotificationHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

data class AppUpdateInfo(
    val latestVersionCode: Int,
    val latestVersionName: String,
    val apkUrl: String,
    val releaseNotes: String,
    val forceUpdate: Boolean
)

/**
 * Checks Cloudflare Worker/D1 (`GET /api/app-update`) for newer app releases — zero Firestore dependency!
 * Whenever `latestVersionCode > BuildConfig.VERSION_CODE`, notifies the user and offers
 * one-tap APK download (via Android DownloadManager) or browser fallback.
 */
class AppUpdateManager(private val context: Context) {

    private val appContext = context.applicationContext
    private val cfClient = CloudflareChatClient()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _availableUpdate = MutableStateFlow<AppUpdateInfo?>(null)
    val availableUpdate: StateFlow<AppUpdateInfo?> = _availableUpdate.asStateFlow()

    private var notifiedVersionCode: Int = 0
    private var dismissedVersionCode: Int = 0
    private var lastCheckedAtMs: Long = 0L

    fun startListening() {
        if (!AppConfig.isR2Configured) return
        val hasFirebase = runCatching { FirebaseApp.getApps(appContext).isNotEmpty() }.getOrDefault(false)
        if (!hasFirebase) return
        val user = runCatching { Firebase.auth.currentUser }.getOrNull() ?: return
        if (!AppConfig.isAllowedUser(user.uid)) return

        val now = System.currentTimeMillis()
        if ((now - lastCheckedAtMs) < CHECK_COOLDOWN_MS) return
        lastCheckedAtMs = now

        scope.launch {
            val idToken = runCatching { user.getIdToken(false).await()?.token }.getOrNull() ?: return@launch
            val obj = cfClient.getAppUpdate(idToken).getOrNull()
            if (obj == null) {
                _availableUpdate.value = null
                return@launch
            }
            val latestCode = obj.optInt("latestVersionCode", 0)
            val latestName = obj.optString("latestVersionName").ifBlank { "v$latestCode" }
            val apkUrl = obj.optString("apkUrl").trim()
            val notes = obj.optString("releaseNotes").ifBlank {
                "A new version of the app is available."
            }
            val force = obj.optBoolean("forceUpdate", false)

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

    fun stopListening() { /* one-shot Cloudflare check */ }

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
