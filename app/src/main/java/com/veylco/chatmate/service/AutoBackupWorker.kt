package com.veylco.chatmate.service

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.veylco.chatmate.ChatMateApp
import java.util.concurrent.TimeUnit

/**
 * WhatsApp-style daily background E2EE backup (.cmbak).
 * Writes into the user's persisted SAF folder (Google Drive / synced folder).
 * Backup password is sealed locally via Keystore-backed CryptoManager AEAD.
 */
class AutoBackupWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext as? ChatMateApp ?: return Result.success()
        val (treeUriStr, password) = app.securityPreferences.getAutoBackupCredentials()
            ?: return Result.success()

        return runCatching {
            val treeUri = Uri.parse(treeUriStr)
            val docId = DocumentsContract.getTreeDocumentId(treeUri)
            val parentDocUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
            val fileName = "chatmate-auto-backup.cmbak"

            // Remove previous auto-backup file in the same folder if present (single rolling backup, like WhatsApp)
            runCatching {
                val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, docId)
                app.contentResolver.query(
                    childrenUri,
                    arrayOf(
                        DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                        DocumentsContract.Document.COLUMN_DISPLAY_NAME
                    ),
                    null,
                    null,
                    null
                )?.use { cursor ->
                    while (cursor.moveToNext()) {
                        val name = cursor.getString(1)
                        if (name == fileName) {
                            val existingDoc = DocumentsContract.buildDocumentUriUsingTree(treeUri, cursor.getString(0))
                            DocumentsContract.deleteDocument(app.contentResolver, existingDoc)
                        }
                    }
                }
            }

            val targetUri = DocumentsContract.createDocument(
                app.contentResolver,
                parentDocUri,
                "application/octet-stream",
                fileName
            ) ?: return@runCatching Result.retry()

            val res = app.backupManager.exportEncryptedBackup(
                targetUri = targetUri,
                passphrase = password,
                includeMedia = false,
                onProgress = {}
            )
            if (res.isSuccess) Result.success() else Result.retry()
        }.getOrElse {
            Result.retry()
        }
    }

    companion object {
        private const val WORK_NAME = "chatmate_daily_auto_backup"

        fun schedule(context: Context) {
            val constraints = Constraints.Builder()
                .setRequiresBatteryNotLow(true)
                .build()
            val request = PeriodicWorkRequestBuilder<AutoBackupWorker>(24, TimeUnit.HOURS)
                .setConstraints(constraints)
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                request
            )
        }

        fun cancel(context: Context) {
            WorkManager.getInstance(context).cancelUniqueWork(WORK_NAME)
        }
    }
}
