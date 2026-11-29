package com.lifepad.app.notification

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.lifepad.app.MainActivity
import com.lifepad.app.data.local.dao.ReminderDao
import com.lifepad.app.data.local.entity.ReminderEntity
import com.lifepad.app.journal.JournalTemplateReminders
import com.lifepad.app.navigation.Screen
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

@AndroidEntryPoint
class ReminderReceiver : BroadcastReceiver() {

    @Inject lateinit var reminderDao: ReminderDao
    @Inject lateinit var notificationHelper: NotificationHelper
    @Inject lateinit var reminderScheduler: ReminderScheduler

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ReminderScheduler.ACTION_FIRE) return
        val reminderId = intent.getLongExtra(ReminderScheduler.EXTRA_REMINDER_ID, -1L)
        if (reminderId == -1L) return

        val pending = goAsync()
        scope.launch {
            try {
                val reminder = reminderDao.getById(reminderId)
                if (reminder == null) {
                    Log.d(TAG, "Reminder $reminderId no longer exists")
                    return@launch
                }
                if (!reminder.isEnabled) {
                    Log.d(TAG, "Reminder $reminderId disabled")
                    return@launch
                }

                val tapIntent = Intent(context, MainActivity::class.java).apply {
                    putExtra(MainActivity.EXTRA_NAV_ROUTE, routeFor(reminder))
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                }
                val pi = PendingIntent.getActivity(
                    context,
                    reminder.id.toInt(),
                    tapIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                notificationHelper.showReminderNotification(
                    id = reminder.id.toInt(),
                    title = reminder.title,
                    message = reminder.message,
                    pendingIntent = pi
                )
                Log.d(TAG, "Fired notification for reminder $reminderId")

                if (reminder.repeatInterval > 0) {
                    var next = reminder.triggerTime + reminder.repeatInterval
                    val now = System.currentTimeMillis()
                    // Skip any missed occurrences so we don't fire a burst.
                    while (next <= now) next += reminder.repeatInterval
                    val updated = reminder.copy(
                        triggerTime = next,
                        updatedAt = System.currentTimeMillis()
                    )
                    reminderDao.update(updated)
                    reminderScheduler.schedule(updated)
                }
            } catch (t: Throwable) {
                Log.e(TAG, "Failed to fire reminder $reminderId", t)
            } finally {
                pending.finish()
            }
        }
    }

    private fun routeFor(reminder: ReminderEntity): String {
        return when (reminder.linkedItemType) {
            JournalTemplateReminders.ITEM_TYPE -> when (reminder.linkedItemId) {
                JournalTemplateReminders.CHECK_IN_ID ->
                    Screen.CheckInJournal.createRoute(fromReminder = true)
                JournalTemplateReminders.GRATITUDE_ID ->
                    Screen.GratitudeJournal.createRoute(fromReminder = true)
                JournalTemplateReminders.REFLECTION_ID ->
                    Screen.ReflectionJournal.createRoute(fromReminder = true)
                else -> Screen.Journal.route
            }
            "ENTRY" -> Screen.JournalEditor.createRoute(entryId = reminder.linkedItemId)
            "NOTE" -> Screen.NoteEditor.createRoute(noteId = reminder.linkedItemId)
            "TRANSACTION" -> Screen.TransactionEditor.createRoute(transactionId = reminder.linkedItemId)
            else -> Screen.Dashboard.route
        }
    }

    companion object {
        private const val TAG = "ReminderReceiver"
    }
}
