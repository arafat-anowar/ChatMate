package com.veylco.chatmate.service

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.veylco.chatmate.ChatMateApp
import java.util.concurrent.TimeUnit

/**
 * Periodically retries offline pending outgoing messages and marks undelivered items
 * older than 7 days as FAILED.
 */
class PendingMessageWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext as? ChatMateApp ?: return Result.success()
        runCatching {
            app.repository.expireAndRetryPending()
            app.repository.syncOnceIfAuthenticated()
        }
        return Result.success()
    }

    companion object {
        private const val WORK_NAME = "chatmate_pending_sync"

        fun schedule(context: Context) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
            val request = PeriodicWorkRequestBuilder<PendingMessageWorker>(15, TimeUnit.MINUTES)
                .setConstraints(constraints)
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                request
            )
        }
    }
}
