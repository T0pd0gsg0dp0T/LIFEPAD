package com.lifepad.app.notification

import android.content.Context
import android.util.Log
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.lifepad.app.util.BackupManager
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject

/**
 * Periodic auto-backup. Runs daily so even if the user never opens the
 * "Backup" screen, there is always a recent zip in internal storage.
 */
@HiltWorker
class AutoBackupWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted workerParams: WorkerParameters,
    private val backupManager: BackupManager
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        return try {
            val result = backupManager.createAutoBackup()
            if (result.isSuccess) {
                Log.d(TAG, "Auto-backup wrote to ${result.getOrNull()?.absolutePath}")
                Result.success()
            } else {
                Log.w(TAG, "Auto-backup failed: ${result.exceptionOrNull()?.message}")
                Result.retry()
            }
        } catch (t: Throwable) {
            Log.e(TAG, "Auto-backup threw", t)
            Result.retry()
        }
    }

    companion object {
        const val WORK_NAME = "lifepad_auto_backup"
        private const val TAG = "AutoBackupWorker"
    }
}
