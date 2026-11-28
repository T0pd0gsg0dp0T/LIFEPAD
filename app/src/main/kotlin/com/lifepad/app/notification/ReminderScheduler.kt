package com.lifepad.app.notification

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import com.lifepad.app.data.local.entity.ReminderEntity
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Schedules reminders via [AlarmManager] so they fire at the exact wall-clock time
 * the user selected — including when the device is in doze. WorkManager (the
 * previous implementation) is best-effort and frequently delayed by hours, which
 * is why no reminder ever rang.
 */
@Singleton
class ReminderScheduler @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val alarmManager: AlarmManager =
        context.getSystemService(Context.ALARM_SERVICE) as AlarmManager

    fun schedule(reminder: ReminderEntity) {
        if (!reminder.isEnabled) return

        val triggerAt = reminder.triggerTime
        if (triggerAt <= System.currentTimeMillis() && reminder.repeatInterval <= 0) {
            // One-off in the past — nothing to do.
            return
        }

        val pi = buildPendingIntent(reminder.id)
        try {
            val canExact = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                alarmManager.canScheduleExactAlarms()
            } else true

            if (canExact) {
                // Use setExactAndAllowWhileIdle for exact alarms without full-screen intent.
                // The notification (high-priority, CATEGORY_ALARM) will alert the user.
                alarmManager.setExactAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    triggerAt,
                    pi
                )
            } else {
                // Fallback: ask for inexact alarm. User can grant Schedule Exact Alarm
                // later from settings to get on-time delivery.
                alarmManager.setAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    triggerAt,
                    pi
                )
            }
            Log.d(TAG, "Scheduled reminder ${reminder.id} for $triggerAt (exact=$canExact)")
        } catch (e: SecurityException) {
            // Lost SCHEDULE_EXACT_ALARM revocation race; fall back gracefully.
            Log.w(TAG, "Falling back to inexact alarm for reminder ${reminder.id}: ${e.message}")
            alarmManager.setAndAllowWhileIdle(
                AlarmManager.RTC_WAKEUP,
                triggerAt,
                pi
            )
        }
    }

    fun cancel(reminderId: Long) {
        alarmManager.cancel(buildPendingIntent(reminderId))
    }

    private fun buildPendingIntent(reminderId: Long): PendingIntent {
        val intent = Intent(context, ReminderReceiver::class.java).apply {
            action = ACTION_FIRE
            putExtra(EXTRA_REMINDER_ID, reminderId)
        }
        return PendingIntent.getBroadcast(
            context,
            reminderId.toInt(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    companion object {
        const val ACTION_FIRE = "com.lifepad.app.action.REMINDER_FIRE"
        const val EXTRA_REMINDER_ID = "reminder_id"
        private const val TAG = "ReminderScheduler"
    }
}
