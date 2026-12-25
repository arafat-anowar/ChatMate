package com.veylco.chatmate

import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.PowerManager
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import com.veylco.chatmate.data.AppUpdateManager
import com.veylco.chatmate.data.ChatRepository
import com.veylco.chatmate.data.local.ChatMateDatabase
import com.veylco.chatmate.security.AppLockManager
import com.veylco.chatmate.security.CryptoManager
import com.veylco.chatmate.security.EncryptedBackupManager
import com.veylco.chatmate.security.EncryptedMediaStore
import com.veylco.chatmate.security.SecurityPreferences
import com.veylco.chatmate.service.AutoBackupWorker
import com.veylco.chatmate.service.NotificationHelper
import com.veylco.chatmate.service.PendingMessageWorker

class ChatMateApp : Application(), DefaultLifecycleObserver {

    lateinit var cryptoManager: CryptoManager
        private set
    lateinit var mediaStore: EncryptedMediaStore
        private set
    lateinit var database: ChatMateDatabase
        private set
    lateinit var securityPreferences: SecurityPreferences
        private set
    lateinit var lockManager: AppLockManager
        private set
    lateinit var backupManager: EncryptedBackupManager
        private set
    lateinit var repository: ChatRepository
        private set
    lateinit var updateManager: AppUpdateManager
        private set

    override fun onCreate() {
        super<Application>.onCreate()
        cryptoManager = CryptoManager(this)
        mediaStore = EncryptedMediaStore(this, cryptoManager)
        database = ChatMateDatabase.getInstance(this, cryptoManager)
        securityPreferences = SecurityPreferences(this, cryptoManager)
        lockManager = AppLockManager(mediaStore, securityPreferences)
        backupManager = EncryptedBackupManager(
            context = this,
            messageDao = database.messageDao(),
            cryptoManager = cryptoManager,
            mediaStore = mediaStore,
            securityPreferences = securityPreferences
        )
        repository = ChatRepository(
            context = this,
            messageDao = database.messageDao(),
            cryptoManager = cryptoManager,
            mediaStore = mediaStore
        )

        NotificationHelper.ensureChannel(this)
        PendingMessageWorker.schedule(this)
        if (securityPreferences.current.autoBackupEnabled) {
            AutoBackupWorker.schedule(this)
        }
        updateManager = AppUpdateManager(this)
        ProcessLifecycleOwner.get().lifecycle.addObserver(this)

        // Lock immediately whenever the screen turns off; keep unlocked while screen stays on
        val screenOffFilter = IntentFilter(Intent.ACTION_SCREEN_OFF)
        registerReceiver(object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                if (intent?.action == Intent.ACTION_SCREEN_OFF) {
                    lockManager.onScreenOff(isLoggedIn = repository.isLoggedIn())
                }
            }
        }, screenOffFilter)
    }

    override fun onStop(owner: LifecycleOwner) {
        val powerManager = getSystemService(Context.POWER_SERVICE) as? PowerManager
        val isScreenOn = powerManager?.isInteractive ?: true
        lockManager.onAppBackgrounded(
            isLoggedIn = repository.isLoggedIn(),
            isScreenOn = isScreenOn
        )
        if (repository.isLoggedIn()) {
            repository.markAppForeground(false)
            repository.setPresence(online = false, typing = false)
        }
    }

    override fun onStart(owner: LifecycleOwner) {
        repository.refreshNetworkState()
        updateManager.startListening()
        if (repository.isLoggedIn()) {
            repository.markAppForeground(true)
            repository.setPresence(online = true, typing = false)
            repository.syncFcmTokenIfNeeded()
        }
    }
}
