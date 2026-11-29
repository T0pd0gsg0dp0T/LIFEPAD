package com.lifepad.app.util

import android.icu.text.SimpleDateFormat
import android.text.format.DateFormat as AndroidDateFormat
import java.util.Date
import java.util.Locale

/**
 * Centralized date/time formatting utilities that respect the user's locale
 * and avoid mixed-language date issues.
 * Uses ICU4J (android.icu) which is bundled with Android and provides better
 * locale support than java.text.
 */
object DateFormatUtil {

    /** Formats a timestamp as a full date and time (e.g., "Jan 15, 2024 at 2:30 PM") */
    fun formatDateTime(timestamp: Long): String {
        val formatter = getDateTimeFormatter()
        return formatter.format(Date(timestamp))
    }

    /** Formats a timestamp as a date only (e.g., "Jan 15, 2024") */
    fun formatDate(timestamp: Long): String {
        val formatter = getDateFormatter()
        return formatter.format(Date(timestamp))
    }

    /** Formats a timestamp as a time only (e.g., "2:30 PM") */
    fun formatTime(timestamp: Long): String {
        val formatter = getTimeFormatter()
        return formatter.format(Date(timestamp))
    }

    /** Formats a timestamp for reminders (date + time, e.g., "Jan 15, 2024 at 2:30 PM") */
    fun formatReminderDateTime(timestamp: Long): String {
        val dateFormatter = getDateFormatter()
        val timeFormatter = getTimeFormatter()
        val date = Date(timestamp)
        return "${dateFormatter.format(date)} at ${timeFormatter.format(date)}"
    }

    /** Formats a timestamp as a short date (e.g., "1/15/24" or "15/1/24" depending on locale) */
    fun formatShortDate(timestamp: Long): String {
        val formatter = getShortDateFormatter()
        return formatter.format(Date(timestamp))
    }

    /** Formats a timestamp as month and day (e.g., "Jan 15") */
    fun formatMonthDay(timestamp: Long): String {
        val formatter = getMonthDayFormatter()
        return formatter.format(Date(timestamp))
    }

    /** Formats a timestamp as month and year (e.g., "Jan 2024") */
    fun formatMonthYear(timestamp: Long): String {
        val formatter = getMonthYearFormatter()
        return formatter.format(Date(timestamp))
    }

    private fun getDateTimeFormatter(): SimpleDateFormat {
        val pattern = AndroidDateFormat.getBestDateTimePattern(Locale.getDefault(), "yMMMdjm")
        return SimpleDateFormat(pattern, Locale.getDefault())
    }

    private fun getDateFormatter(): SimpleDateFormat {
        val pattern = AndroidDateFormat.getBestDateTimePattern(Locale.getDefault(), "yMMMd")
        return SimpleDateFormat(pattern, Locale.getDefault())
    }

    private fun getTimeFormatter(): SimpleDateFormat {
        val pattern = AndroidDateFormat.getBestDateTimePattern(Locale.getDefault(), "jm")
        return SimpleDateFormat(pattern, Locale.getDefault())
    }

    private fun getShortDateFormatter(): SimpleDateFormat {
        val pattern = AndroidDateFormat.getBestDateTimePattern(Locale.getDefault(), "yMd")
        return SimpleDateFormat(pattern, Locale.getDefault())
    }

    private fun getMonthDayFormatter(): SimpleDateFormat {
        val pattern = AndroidDateFormat.getBestDateTimePattern(Locale.getDefault(), "MMMd")
        return SimpleDateFormat(pattern, Locale.getDefault())
    }

    private fun getMonthYearFormatter(): SimpleDateFormat {
        val pattern = AndroidDateFormat.getBestDateTimePattern(Locale.getDefault(), "yMMM")
        return SimpleDateFormat(pattern, Locale.getDefault())
    }
}