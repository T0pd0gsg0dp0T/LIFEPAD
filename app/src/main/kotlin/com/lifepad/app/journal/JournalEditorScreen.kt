package com.lifepad.app.journal

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Preview
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.rememberAsyncImagePainter
import coil.request.ImageRequest
import com.lifepad.app.components.DraftRestoredSnackbarEffect
import com.lifepad.app.components.HashtagChip
import com.lifepad.app.components.InteractiveMarkdownText
import com.lifepad.app.components.MoodSelector
import com.lifepad.app.components.PlaceholderText
import com.lifepad.app.components.ReminderDialog
import com.lifepad.app.components.TimePickerDialog
import java.io.File
import java.text.SimpleDateFormat
import java.util.*
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun JournalEditorScreen(
    onNavigateBack: () -> Unit,
    onNoteClick: (Long) -> Unit = {},
    onHashtagClick: (String) -> Unit = {},
    viewModel: JournalEditorViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    var showDatePicker by remember { mutableStateOf(false) }
    var showTimePicker by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val mediaPermission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        Manifest.permission.READ_MEDIA_IMAGES
    } else {
        Manifest.permission.READ_EXTERNAL_STORAGE
    }
    var contentField by remember { mutableStateOf(TextFieldValue(uiState.content)) }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
        onResult = { uri ->
            if (uri != null) {
                viewModel.addAttachment(uri, contentField.selection.start)
            }
        }
    )
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (!granted) {
            scope.launch {
                snackbarHostState.showSnackbar("Photo permission denied. You can still pick a photo.")
            }
        }
        photoPickerLauncher.launch(
            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
        )
    }

    LaunchedEffect(uiState.content) {
        if (uiState.content != contentField.text) {
            contentField = contentField.copy(
                text = uiState.content,
                selection = TextRange(uiState.content.length)
            )
        }
    }

    LaunchedEffect(uiState.errorMessage) {
        uiState.errorMessage?.let { message ->
            val result = snackbarHostState.showSnackbar(
                message = message,
                actionLabel = "Dismiss"
            )
            if (result == SnackbarResult.ActionPerformed || result == SnackbarResult.Dismissed) {
                viewModel.clearError()
            }
        }
    }

    DraftRestoredSnackbarEffect(
        wasDraftRestored = uiState.wasDraftRestored,
        snackbarHostState = snackbarHostState,
        onDiscard = viewModel::discardDraft,
        onAcknowledge = viewModel::acknowledgeDraftRestored,
        message = "Restored unsaved changes from your last session"
    )

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = formatDate(uiState.entryDate) + " \u270E",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.clickable { showDatePicker = true }
                        )
                        Text(
                            text = SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date(uiState.entryDate)) + " \u270E",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.clickable { showTimePicker = true }
                        )
                        if (uiState.isSaving) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                CircularProgressIndicator(
                                    modifier = Modifier.height(12.dp).width(12.dp),
                                    strokeWidth = 2.dp
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Saving...", style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                },
                navigationIcon = {
                    IconButton(
                        onClick = onNavigateBack,
                        modifier = Modifier.testTag("nav_back")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    IconButton(onClick = {
                        val hasPermission = ContextCompat.checkSelfPermission(
                            context,
                            mediaPermission
                        ) == PackageManager.PERMISSION_GRANTED
                        if (hasPermission) {
                            photoPickerLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        } else {
                            permissionLauncher.launch(mediaPermission)
                        }
                    }) {
                        Icon(Icons.Default.AddPhotoAlternate, contentDescription = "Add photo")
                    }
                    IconButton(onClick = viewModel::togglePreviewMode) {
                        Icon(
                            imageVector = if (uiState.isPreviewMode) Icons.Outlined.Edit else Icons.Default.Preview,
                            contentDescription = if (uiState.isPreviewMode) "Edit" else "Preview"
                        )
                    }
                    if (uiState.entryId != null) {
                        IconButton(
                            onClick = viewModel::toggleReminderDialog,
                            modifier = Modifier.testTag("journal_reminder")
                        ) {
                            Icon(
                                imageVector = if (uiState.reminders.isNotEmpty())
                                    Icons.Default.NotificationsActive
                                else
                                    Icons.Outlined.Notifications,
                                contentDescription = "Set reminder"
                            )
                        }
                    }
                    if (uiState.entryId != null) {
                        IconButton(onClick = { showDeleteConfirm = true }) {
                            Icon(Icons.Default.Delete, contentDescription = "Delete")
                        }
                    }
                }
            )
        }
    ) { padding ->
        if (uiState.isLoading) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator()
            }
        } else {
            Box(modifier = Modifier.fillMaxSize()) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(padding)
                        .imePadding()
                        .testTag("screen_journal_editor")
                ) {
                    // Mood selector
                    MoodSelector(
                        selectedMood = uiState.mood,
                        onMoodSelected = viewModel::onMoodChange,
                        modifier = Modifier.padding(horizontal = 16.dp)
                    )

                    Spacer(modifier = Modifier.height(16.dp))
                    HorizontalDivider()
                    Spacer(modifier = Modifier.height(8.dp))

                    if (uiState.isPreviewMode) {
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp)
                                .verticalScroll(rememberScrollState())
                        ) {
                            if (uiState.content.isBlank()) {
                                Text(
                                    text = "No content",
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            } else {
                                InteractiveMarkdownText(
                                    content = uiState.content,
                                    onWikilinkClick = { target ->
                                        viewModel.openWikilink(target, onNoteClick)
                                    },
                                    onHashtagClick = onHashtagClick
                                )
                            }
                        }
                    } else {
                        // Content editor
                        OutlinedTextField(
                            value = contentField,
                            onValueChange = { newValue ->
                                contentField = newValue
                                if (newValue.text != uiState.content) {
                                    viewModel.onContentChange(newValue.text)
                                }
                            },
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp)
                                .testTag("journal_content_input"),
                            placeholder = { PlaceholderText("Write your thoughts. Use #hashtags and [[wikilinks]] to connect ideas.") },
                            colors = TextFieldDefaults.colors(
                                focusedContainerColor = Color.Transparent,
                                unfocusedContainerColor = Color.Transparent,
                                focusedIndicatorColor = Color.Transparent,
                                unfocusedIndicatorColor = Color.Transparent
                            )
                        )
                    }

                    // Attachments
                    if (uiState.attachments.isNotEmpty()) {
                        HorizontalDivider()
                        LazyRow(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(uiState.attachments) { attachment ->
                                Box {
                                    Image(
                                        painter = rememberAsyncImagePainter(
                                            ImageRequest.Builder(context)
                                                .data(File(attachment.filePath))
                                                .size(200)
                                                .build()
                                        ),
                                        contentDescription = null,
                                        modifier = Modifier.height(100.dp)
                                    )
                                    IconButton(
                                        onClick = { viewModel.removeAttachment(attachment) },
                                        modifier = Modifier.align(Alignment.TopEnd)
                                    ) {
                                        Icon(Icons.Default.Delete, contentDescription = "Remove attachment")
                                    }
                                }
                            }
                        }
                    }

                    // Hashtags
                    if (uiState.hashtags.isNotEmpty()) {
                        HorizontalDivider()
                        FlowRow(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            uiState.hashtags.forEach { hashtag ->
                                HashtagChip(name = hashtag.name)
                            }
                        }
                    }

                    if (uiState.linkedNotes.isNotEmpty()) {
                        HorizontalDivider()
                        FlowRow(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            uiState.linkedNotes.forEach { note ->
                                SuggestionAssistChip(
                                    label = "[[${note.title}]]",
                                    onClick = { onNoteClick(note.id) }
                                )
                            }
                        }
                    }
                }

                // Hashtag suggestions
                if (!uiState.isPreviewMode && uiState.showHashtagSuggestions) {
                    Surface(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .fillMaxWidth()
                            .padding(16.dp)
                            .heightIn(max = 200.dp),
                        shadowElevation = 8.dp,
                        shape = MaterialTheme.shapes.medium
                    ) {
                        Column {
                            uiState.hashtagSuggestions.forEach { hashtag ->
                                Text(
                                    text = "#${hashtag.name}",
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { viewModel.insertHashtag(hashtag) }
                                        .padding(12.dp)
                                )
                            }
                        }
                    }
                }

                if (!uiState.isPreviewMode && uiState.showWikilinkSuggestions) {
                    Surface(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .fillMaxWidth()
                            .padding(16.dp)
                            .heightIn(max = 200.dp),
                        shadowElevation = 8.dp,
                        shape = MaterialTheme.shapes.medium
                    ) {
                        Column {
                            uiState.wikilinkSuggestions.forEach { note ->
                                Text(
                                    text = note.title,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { viewModel.insertWikilink(note) }
                                        .padding(12.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        // Date picker dialog
        if (showDatePicker) {
            val datePickerState = rememberDatePickerState(
                initialSelectedDateMillis = uiState.entryDate
            )
            DatePickerDialog(
                onDismissRequest = { showDatePicker = false },
                confirmButton = {
                    TextButton(onClick = {
                        datePickerState.selectedDateMillis?.let { viewModel.onDateChange(it) }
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

        // Time picker dialog
        if (showTimePicker) {
            val cal = java.util.Calendar.getInstance()
            cal.timeInMillis = uiState.entryDate
            TimePickerDialog(
                initialHour = cal.get(java.util.Calendar.HOUR_OF_DAY),
                initialMinute = cal.get(java.util.Calendar.MINUTE),
                onConfirm = { hour, minute ->
                    viewModel.onTimeChange(hour, minute)
                    showTimePicker = false
                },
                onDismiss = { showTimePicker = false }
            )
        }

        // Reminder dialog
        if (uiState.showReminderDialog) {
            ReminderDialog(
                onDismiss = viewModel::toggleReminderDialog,
                onConfirm = { title, message, triggerTime, repeatInterval ->
                    viewModel.saveReminder(title, message, triggerTime, repeatInterval)
                }
            )
        }

        if (showDeleteConfirm) {
            AlertDialog(
                onDismissRequest = { showDeleteConfirm = false },
                title = { Text("Delete this entry?") },
                text = { Text("A recoverable snapshot is saved to the trash folder for 30 days.") },
                confirmButton = {
                    TextButton(onClick = {
                        showDeleteConfirm = false
                        viewModel.deleteEntry()
                        onNavigateBack()
                    }) { Text("Delete") }
                },
                dismissButton = {
                    TextButton(onClick = { showDeleteConfirm = false }) { Text("Cancel") }
                }
            )
        }
    }
}

@Composable
private fun SuggestionAssistChip(
    label: String,
    onClick: () -> Unit
) {
    Surface(
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.secondaryContainer,
        modifier = Modifier.clickable(onClick = onClick)
    ) {
        Text(
            text = label,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            style = MaterialTheme.typography.labelMedium
        )
    }
}

private fun formatDate(timestamp: Long): String {
    val entryYear = java.util.Calendar.getInstance().also { it.timeInMillis = timestamp }.get(java.util.Calendar.YEAR)
    val currentYear = java.util.Calendar.getInstance().get(java.util.Calendar.YEAR)
    val pattern = if (entryYear != currentYear) "EEEE, MMM d, yyyy" else "EEEE, MMM d"
    return SimpleDateFormat(pattern, Locale.getDefault()).format(Date(timestamp))
}
