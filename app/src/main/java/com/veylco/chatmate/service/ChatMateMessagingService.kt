package com.veylco.chatmate.service

import com.veylco.chatmate.ChatMateApp
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Handles data-only, high-priority FCM pushes.
 * Never reads or logs any message text; always shows the contentless "New message" notification,
 * including when the app and chat screen are open in the foreground.
 */
class ChatMateMessagingService : FirebaseMessagingService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onMessageReceived(message: RemoteMessage) {
        super.onMessageReceived(message)
        val eventType = message.data["event"].orEmpty()
        if (eventType == "app_update") {
            val ver = message.data["versionName"].orEmpty().ifBlank { "latest" }
            NotificationHelper.showAppUpdateNotification(applicationContext, ver)
            return
        }
        // Always show contentless notification, even in foreground.
        NotificationHelper.showContentlessMessageNotification(applicationContext)

        // Opportunistically pull waiting encrypted messages from the Cloudflare D1 relay
        // without posting a duplicate notification (onMessageReceived already posted one).
        val app = applicationContext as? ChatMateApp ?: return
        serviceScope.launch {
            runCatching { app.repository.syncOnceIfAuthenticated(showNotification = false) }
        }
    }

    override fun onNewToken(token: String) {
        super.onNewToken(token)
        val app = applicationContext as? ChatMateApp ?: return
        serviceScope.launch {
            runCatching { app.repository.updateFcmToken(token) }
        }
    }
}
