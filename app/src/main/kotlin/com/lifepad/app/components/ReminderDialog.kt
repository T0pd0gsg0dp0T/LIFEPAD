package com.lifepad.app.components

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.app.ActivityCompat
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.lifepad.app.util.DateFormatUtil
import java.util.Calendar
import java.util.Date

enum class RepeatOption(val label: String, val intervalMs: Long) {
    NONE("None", 0),
    DAILY("Daily", 86400000L),
    WEEKLY("Weekly", 604800000L),
    MONTHLY("Monthly", 2592000000L)
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ReminderDialog(
    onDismiss: () -> Unit,
    onConfirm: (title: String, message: String, triggerTime: Long, repeatInterval: Long) -> Unit,
    initialTitle: String = "",
    initialMessage: String = "",
    initialRepeatOption: RepeatOption = RepeatOption.NONE,
    initialTriggerTime: Long? = null
) {
    val context = LocalContext.current
    var notificationPermissionGranted by remember {
        mutableStateOf(
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                ContextCompat.checkSelfPermission(
                    context, Manifest.permission.POST_NOTIFICATIONS
                ) == PackageManager.PERMISSION_GRANTED
            } else true
        )
    }
    // Track whether user has been prompted for permission (to avoid showing "denied" before they answer)
    var permissionPrompted by remember { mutableStateOf(false) }
    var showPermissionRationale by remember { mutableStateOf(false) }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        notificationPermissionGranted = granted
        permissionPrompted = true
    }

    var title by remember { mutableStateOf(initialTitle) }
    var message by remember { mutableStateOf(initialMessage) }
    var selectedRepeat by remember { mutableStateOf(initialRepeatOption) }
    var showDatePicker by remember { mutableStateOf(false) }
    var showTimePicker by remember { mutableStateOf(false) }

    val cal = Calendar.getInstance().apply {
        if (initialTriggerTime != null) {
            timeInMillis = initialTriggerTime
        } else {
            add(Calendar.HOUR_OF_DAY, 1)
            set(Calendar.MINUTE, 0)
        }
    }
    var selectedDate by remember { mutableLongStateOf(cal.timeInMillis) }
    var selectedHour by remember { mutableIntStateOf(cal.get(Calendar.HOUR_OF_DAY)) }
    var selectedMinute by remember { mutableIntStateOf(cal.get(Calendar.MINUTE)) }

    val dateFormat = { ts: Long -> DateFormatUtil.formatDate(ts) }
    val timeFormat = { ts: Long -> DateFormatUtil.formatTime(ts) }

    fun buildTriggerTime(): Long {
        val c = Calendar.getInstance()
        c.timeInMillis = selectedDate
        c.set(Calendar.HOUR_OF_DAY, selectedHour)
        c.set(Calendar.MINUTE, selectedMinute)
        c.set(Calendar.SECOND, 0)
        c.set(Calendar.MILLISECOND, 0)
        return c.timeInMillis
    }

    fun requestNotificationPermissionIfNeeded(onPermissionResult: (Boolean) -> Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (!notificationPermissionGranted) {
                // Check if we should show rationale (user denied before but not "don't ask again")
                val shouldShowRationale = ActivityCompat.shouldShowRequestPermissionRationale(
                    context as Activity, Manifest.permission.POST_NOTIFICATIONS
                )
                if (shouldShowRationale) {
                    // Show rationale dialog first, then request
                    showPermissionRationale = true
                    return
                }
                // Request permission directly
                permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                // Note: callback will set permissionPrompted and notificationPermissionGranted
                // We'll handle the result in the next confirm click
                return
            }
        }
        // Permission already granted or not needed
        onPermissionResult(true)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("reminder_dialog"),
        title = { Text("Set Reminder") },
        text = {
            Column {
                if (permissionPrompted && !notificationPermissionGranted) {
                    Text(
                        text = "Notification permission denied. Reminders will be saved but won't show notifications.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(bottom = 8.dp)
                    )
                }
                if (showPermissionRationale) {
                    Text(
                        text = "Reminders need notification permission to alert you at the scheduled time.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(bottom = 8.dp)
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        TextButton(onClick = {
                            showPermissionRationale = false
                            permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        }) { Text("Grant Permission") }
                        TextButton(onClick = { showPermissionRationale = false }) { Text("Not Now") }
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                }
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Title") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedTextField(
                    value = message,
                    onValueChange = { message = it },
                    label = { Text("Message (optional)") },
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(12.dp))

                // Date/Time buttons
                TextButton(onClick = { showDatePicker = true }) {
                    Text("Date: ${dateFormat(selectedDate)}")
                }
                TextButton(onClick = { showTimePicker = true }) {
                    val c = Calendar.getInstance().apply {
                        set(Calendar.HOUR_OF_DAY, selectedHour)
                        set(Calendar.MINUTE, selectedMinute)
                    }
                    Text("Time: ${timeFormat(c.timeInMillis)}")
                }

                Spacer(modifier = Modifier.height(8.dp))
                Text("Repeat:")
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    RepeatOption.entries.forEach { option ->
                        FilterChip(
                            selected = selectedRepeat == option,
                            onClick = { selectedRepeat = option },
                            label = { Text(option.label) }
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    if (title.isNotBlank()) {
                        requestNotificationPermissionIfNeeded { permissionOk ->
                            if (permissionOk) {
                                onConfirm(title, message, buildTriggerTime(), selectedRepeat.intervalMs)
                            }
                        }
                    }
                },
                enabled = title.isNotBlank(),
                modifier = Modifier.testTag("reminder_confirm")
            ) {
                Text("Set Reminder")
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("reminder_cancel")
            ) {
                Text("Cancel")
            }
        }
    )

    if (showDatePicker) {
        val datePickerState = rememberDatePickerState(
            initialSelectedDateMillis = selectedDate
        )
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(onClick = {
                    datePickerState.selectedDateMillis?.let { selectedDate = it }
                    showDatePicker = false
                }) {
                    Text("OK")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }) {
                    Text("Cancel")
                }
            }
        ) {
            DatePicker(state = datePickerState)
        }
    }

    if (showTimePicker) {
        val timePickerState = rememberTimePickerState(
            initialHour = selectedHour,
            initialMinute = selectedMinute
        )
        AlertDialog(
            onDismissRequest = { showTimePicker = false },
            title = { Text("Select Time") },
            text = {
                TimePicker(state = timePickerState)
            },
            confirmButton = {
                TextButton(onClick = {
                    selectedHour = timePickerState.hour
                    selectedMinute = timePickerState.minute
                    showTimePicker = false
                }) {
                    Text("OK")
                }
            },
            dismissButton = {
                TextButton(onClick = { showTimePicker = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}
