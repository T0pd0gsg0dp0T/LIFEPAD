package com.lifepad.app.util

import android.content.Context
import android.util.Log
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Snapshots deleted entities to disk before the actual DB delete runs.
 * Acts as a recovery safety net — if a user (or a bug) deletes the wrong
 * thing, the JSON snapshot stays in filesDir/trash/ and can be recovered
 * via the full backup or by hand.
 *
 * Old snapshots are pruned after [RETENTION_DAYS] so the folder doesn't
 * grow without bound.
 */
@Singleton
class TrashStore @Inject constructor(
    @ApplicationContext context: Context
) {
    private val dir: File = File(context.filesDir, DIR_NAME).also { it.mkdirs() }

    fun snapshot(type: String, id: Long, json: String) {
        if (json.isBlank()) return
        val stamp = stampFormat.format(Date())
        val fileName = "${type}_${id}_$stamp.json"
        val target = File(dir, fileName)
        try {
            target.writeText(json)
        } catch (e: Exception) {
            Log.w(TAG, "Failed to write trash snapshot $fileName: ${e.message}")
        }
        pruneOld()
    }

    private fun pruneOld() {
        try {
            val cutoff = System.currentTimeMillis() - RETENTION_DAYS * 24L * 60 * 60 * 1000
            dir.listFiles()?.forEach { f ->
                if (f.lastModified() < cutoff) f.delete()
            }
        } catch (_: Exception) {
            // best-effort
        }
    }

    companion object {
        private const val TAG = "TrashStore"
        private const val DIR_NAME = "trash"
        private const val RETENTION_DAYS = 30
        private val stampFormat = SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.US)
    }
}
