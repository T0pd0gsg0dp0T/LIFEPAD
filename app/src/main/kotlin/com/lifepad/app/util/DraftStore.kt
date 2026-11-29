package com.lifepad.app.util

import android.content.Context
import android.util.Log
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Crash-proof draft persistence for editor and wizard state.
 *
 * Every keystroke calls [save] with the latest JSON snapshot. A short debounce
 * coalesces rapid changes; [flushAll] is called from ON_STOP so the latest
 * snapshot is on disk before the OS can kill the process. Atomic rename
 * guarantees we never read a half-written file on restart.
 */
@Singleton
class DraftStore @Inject constructor(
    @ApplicationContext context: Context
) {
    private val dir: File = File(context.filesDir, DIR_NAME).also { it.mkdirs() }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mutex = Mutex()

    // Latest unwritten content per key (kept until disk write succeeds).
    private val pending = ConcurrentHashMap<String, String>()

    // Per-key debounce job.
    private val jobs = ConcurrentHashMap<String, Job>()

    fun save(key: String, json: String) {
        pending[key] = json
        jobs[key]?.cancel()
        jobs[key] = scope.launch {
            delay(DEBOUNCE_MS)
            mutex.withLock { writeNow(key) }
        }
    }

    fun load(key: String): String? {
        val f = File(dir, fileNameFor(key))
        return try {
            if (f.exists() && f.length() > 0) f.readText() else null
        } catch (e: Exception) {
            Log.w(TAG, "Failed to load draft $key: ${e.message}")
            null
        }
    }

    fun clear(key: String) {
        pending.remove(key)
        jobs.remove(key)?.cancel()
        scope.launch {
            mutex.withLock {
                try {
                    File(dir, fileNameFor(key)).delete()
                    File(dir, fileNameFor(key) + TMP_SUFFIX).delete()
                } catch (_: Exception) {
                }
            }
        }
    }

    /**
     * Delete any draft files that haven't been touched in [olderThanMs].
     *
     * Drafts are normally cleared on a successful save, but a user can edit
     * many entries without saving (e.g., abandon mid-wizard) and leave files
     * behind. Called from app startup so the drafts dir never grows unbounded.
     */
    fun cleanupStaleDrafts(olderThanMs: Long = DEFAULT_STALE_MS) {
        scope.launch {
            mutex.withLock {
                val cutoff = System.currentTimeMillis() - olderThanMs
                try {
                    dir.listFiles()?.forEach { file ->
                        if (file.lastModified() < cutoff &&
                            !pending.containsKey(file.nameWithoutExtension)
                        ) {
                            file.delete()
                        }
                    }
                } catch (e: Exception) {
                    Log.w(TAG, "Stale-draft cleanup failed: ${e.message}")
                }
            }
        }
    }

    /**
     * Synchronously write every pending draft to disk. Call from ON_STOP so
     * the process can be safely killed afterward.
     */
    fun flushAll() {
        // Run on the calling thread but block until writes complete.
        // ON_STOP only gives us a brief window before the process can be killed.
        runBlocking {
            mutex.withLock {
                pending.keys.toList().forEach { key ->
                    writeNow(key)
                }
            }
        }
    }

    private fun writeNow(key: String) {
        val data = pending[key] ?: return
        val target = File(dir, fileNameFor(key))
        val tmp = File(dir, fileNameFor(key) + TMP_SUFFIX)
        try {
            tmp.writeText(data)
            if (!tmp.renameTo(target)) {
                // Fallback: copy and delete if rename fails (e.g. across mounts).
                target.writeText(data)
                tmp.delete()
            }
            pending.remove(key)
        } catch (e: Exception) {
            Log.w(TAG, "Failed to write draft $key: ${e.message}")
        }
    }

    private fun fileNameFor(key: String): String {
        // Replace path separators to keep us inside dir.
        return key.replace('/', '_').replace('\\', '_') + EXT
    }

    companion object {
        private const val TAG = "DraftStore"
        private const val DIR_NAME = "drafts"
        private const val EXT = ".json"
        private const val TMP_SUFFIX = ".tmp"
        private const val DEBOUNCE_MS = 200L
        private const val DEFAULT_STALE_MS = 30L * 24 * 60 * 60 * 1000  // 30 days

        // Key builders — kept here so editors and the lifecycle observer agree on names.
        fun keyNote(noteId: Long?): String = "note_${noteId ?: "new"}"
        fun keyJournalEditor(entryId: Long?): String = "journal_${entryId ?: "new"}"
        fun keyThought(entryId: Long?): String = "wizard_thought_${entryId ?: "new"}"
        fun keyExposure(entryId: Long?): String = "wizard_exposure_${entryId ?: "new"}"
        fun keySavoring(entryId: Long?): String = "wizard_savoring_${entryId ?: "new"}"
        fun keyCheckIn(entryId: Long?): String = "wizard_checkin_${entryId ?: "new"}"
        fun keyFood(entryId: Long?): String = "wizard_food_${entryId ?: "new"}"
        fun keyGratitude(entryId: Long?): String = "wizard_gratitude_${entryId ?: "new"}"
        fun keyReflection(entryId: Long?): String = "wizard_reflection_${entryId ?: "new"}"
        fun keyTransaction(transactionId: Long?): String = "transaction_${transactionId ?: "new"}"
    }
}
