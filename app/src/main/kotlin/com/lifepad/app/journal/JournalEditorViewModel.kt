package com.lifepad.app.journal

import android.net.Uri
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lifepad.app.data.local.entity.AttachmentEntity
import com.lifepad.app.data.local.entity.HashtagEntity
import com.lifepad.app.data.local.entity.JournalEntryEntity
import com.lifepad.app.data.local.entity.NoteEntity
import com.lifepad.app.data.local.entity.ReminderEntity
import com.lifepad.app.data.repository.HashtagRepository
import com.lifepad.app.data.repository.JournalRepository
import com.lifepad.app.data.repository.NoteRepository
import com.lifepad.app.data.repository.ReminderRepository
import com.lifepad.app.di.AppScope
import com.lifepad.app.domain.cbt.EmotionRating
import com.lifepad.app.domain.cbt.JournalEditorDraft
import com.lifepad.app.domain.cbt.WizardDraftSerializer
import com.lifepad.app.domain.parser.WikilinkParser
import com.lifepad.app.util.DraftStore
import com.lifepad.app.util.FileStorageManager
import com.lifepad.app.util.MarkdownImageInserter
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class JournalEditorUiState(
    val entryId: Long? = null,
    val content: String = "",
    val mood: Int = 5,
    val template: String = "free",
    val entryDate: Long = System.currentTimeMillis(),
    val isPinned: Boolean = false,
    val isLoading: Boolean = true,
    val isSaving: Boolean = false,
    val isPreviewMode: Boolean = false,
    val hashtags: List<HashtagEntity> = emptyList(),
    val hashtagSuggestions: List<HashtagEntity> = emptyList(),
    val showHashtagSuggestions: Boolean = false,
    val linkedNotes: List<NoteEntity> = emptyList(),
    val wikilinkSuggestions: List<NoteEntity> = emptyList(),
    val showWikilinkSuggestions: Boolean = false,
    val showTemplateSelector: Boolean = false,
    val showReminderDialog: Boolean = false,
    val reminders: List<ReminderEntity> = emptyList(),
    val emotionsBefore: List<EmotionRating> = emptyList(),
    val emotionsAfter: List<EmotionRating> = emptyList(),
    val wasDraftRestored: Boolean = false,
    val errorMessage: String? = null,
    val attachments: List<AttachmentEntity> = emptyList()
)

@HiltViewModel
class JournalEditorViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val journalRepository: JournalRepository,
    private val noteRepository: NoteRepository,
    private val hashtagRepository: HashtagRepository,
    private val reminderRepository: ReminderRepository,
    private val fileStorageManager: FileStorageManager,
    private val draftStore: DraftStore,
    @AppScope private val appScope: CoroutineScope
) : ViewModel() {

    private val entryId: Long? = savedStateHandle.get<Long>("entryId")?.takeIf { it != 0L }
    private val initialTemplate: String = savedStateHandle.get<String>("template") ?: "free"

    private val _uiState = MutableStateFlow(JournalEditorUiState(entryId = entryId))
    val uiState: StateFlow<JournalEditorUiState> = _uiState.asStateFlow()

    private var autoSaveJob: Job? = null
    private var hasUnsavedChanges: Boolean = false
    private val draftKey: String = DraftStore.keyJournalEditor(entryId)

    init {
        if (entryId == null) {
            _uiState.update {
                it.copy(
                    template = initialTemplate,
                    content = if (initialTemplate != "free") getTemplatePrompt(initialTemplate) else it.content
                )
            }
        }
        loadEntry()
    }

    private fun loadEntry(skipDraft: Boolean = false) {
        viewModelScope.launch {
            try {
                val draftJson = if (skipDraft) null else draftStore.load(draftKey)
                val draft: JournalEditorDraft? = draftJson?.let { WizardDraftSerializer.decode(it) }

                if (entryId != null) {
                    val entry = journalRepository.getEntryById(entryId)
                    if (entry != null) {
                        val content = draft?.content?.takeIf { it.isNotBlank() } ?: entry.content
                        val mood = draft?.mood ?: entry.mood
                        val template = draft?.template?.takeIf { it.isNotBlank() } ?: entry.template
                        val entryDate = if (draft != null && draft.entryDate > 0L) draft.entryDate else entry.entryDate
                        val isPinned = draft?.isPinned ?: entry.isPinned
                        _uiState.update {
                            it.copy(
                                content = content,
                                mood = mood,
                                template = template,
                                entryDate = entryDate,
                                isPinned = isPinned,
                                emotionsBefore = draft?.emotionsBefore ?: it.emotionsBefore,
                                emotionsAfter = draft?.emotionsAfter ?: it.emotionsAfter,
                                isLoading = false,
                                wasDraftRestored = draft != null
                            )
                        }
                        if (draft != null) {
                            hasUnsavedChanges = true
                            scheduleAutoSave()
                        }
                        refreshLinkedNotes(content)
                    } else {
                        _uiState.update { it.copy(isLoading = false) }
                    }
                } else {
                    if (draft != null) {
                        _uiState.update {
                            it.copy(
                                content = draft.content,
                                mood = draft.mood,
                                template = draft.template,
                                entryDate = if (draft.entryDate > 0L) draft.entryDate else it.entryDate,
                                isPinned = draft.isPinned,
                                emotionsBefore = draft.emotionsBefore,
                                emotionsAfter = draft.emotionsAfter,
                                isLoading = false,
                                wasDraftRestored = true
                            )
                        }
                        hasUnsavedChanges = true
                        scheduleAutoSave()
                        refreshLinkedNotes(draft.content)
                    } else {
                        _uiState.update { it.copy(isLoading = false) }
                    }
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = "Failed to load entry: ${e.message}"
                    )
                }
            }
        }

        if (entryId != null) {
            viewModelScope.launch {
                journalRepository.getHashtagsForEntry(entryId).collect { hashtags ->
                    _uiState.update { it.copy(hashtags = hashtags) }
                }
            }
            viewModelScope.launch {
                reminderRepository.getForItem("ENTRY", entryId).collect { reminders ->
                    _uiState.update { it.copy(reminders = reminders) }
                }
            }
            viewModelScope.launch {
                val before = journalRepository.getEmotionsByPhase(entryId, "before")
                    .map { EmotionRating(it.emotionName, it.intensity) }
                val after = journalRepository.getEmotionsByPhase(entryId, "after")
                    .map { EmotionRating(it.emotionName, it.intensity) }
                _uiState.update { it.copy(emotionsBefore = before, emotionsAfter = after) }
            }
            viewModelScope.launch {
                journalRepository.getAttachmentsForEntry(entryId).collect { attachments ->
                    _uiState.update { it.copy(attachments = attachments) }
                }
            }
        }
    }

    fun onContentChange(content: String) {
        _uiState.update { it.copy(content = content) }
        checkForSuggestions(content)
        refreshLinkedNotes(content)
        scheduleAutoSave()
    }

    fun onMoodChange(mood: Int) {
        _uiState.update { it.copy(mood = mood) }
        scheduleAutoSave()
    }

    fun onDateChange(dateMillis: Long) {
        val currentCal = java.util.Calendar.getInstance()
        currentCal.timeInMillis = _uiState.value.entryDate
        val hour = currentCal.get(java.util.Calendar.HOUR_OF_DAY)
        val minute = currentCal.get(java.util.Calendar.MINUTE)
        val utcCal = java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC"))
        utcCal.timeInMillis = dateMillis
        currentCal.set(
            utcCal.get(java.util.Calendar.YEAR),
            utcCal.get(java.util.Calendar.MONTH),
            utcCal.get(java.util.Calendar.DAY_OF_MONTH),
            hour, minute, 0
        )
        currentCal.set(java.util.Calendar.MILLISECOND, 0)
        _uiState.update { it.copy(entryDate = currentCal.timeInMillis) }
        scheduleAutoSave()
    }

    fun onTimeChange(hour: Int, minute: Int) {
        val cal = java.util.Calendar.getInstance()
        cal.timeInMillis = _uiState.value.entryDate
        cal.set(java.util.Calendar.HOUR_OF_DAY, hour)
        cal.set(java.util.Calendar.MINUTE, minute)
        cal.set(java.util.Calendar.SECOND, 0)
        cal.set(java.util.Calendar.MILLISECOND, 0)
        _uiState.update { it.copy(entryDate = cal.timeInMillis) }
        scheduleAutoSave()
    }

    fun onTemplateSelected(template: String) {
        _uiState.update {
            it.copy(
                template = template,
                showTemplateSelector = false,
                content = if (it.content.isBlank()) getTemplatePrompt(template) else it.content
            )
        }
        scheduleAutoSave()
    }

    fun toggleTemplateSelector() {
        _uiState.update { it.copy(showTemplateSelector = !it.showTemplateSelector) }
    }

    fun togglePreviewMode() {
        _uiState.update { it.copy(isPreviewMode = !it.isPreviewMode) }
    }

    private fun getTemplatePrompt(template: String): String {
        return when (template) {
            "thought_record" -> """**Situation:**
What happened?

**Thoughts:**
What went through your mind?

**Feelings:**
How did you feel? (Rate intensity 1-10)

**Behavior:**
What did you do?

**Alternative thoughts:**
Is there another way to look at this?"""

            "gratitude" -> """**Today I'm grateful for:**

1.
2.
3.

**Why these matter to me:**
"""

            "reflection" -> """**Morning reflection:**
How do I want to feel today?

**Evening reflection:**
What went well today?

What could be improved?

What did I learn?"""

            "savoring" -> """**Positive experience:**
What happened?

**Sensory details:**
What did you see, hear, feel, smell, taste?

**Emotions:**
How did it make you feel?

**Savoring:**
How can you hold onto this feeling?"""

            "exposure" -> """**Situation/Fear:**
What are you facing?

**SUDS rating before (0-10):**

**Thoughts before:**
What do you expect to happen?

**SUDS rating during (0-10):**

**What actually happened:**

**SUDS rating after (0-10):**

**What I learned:**"""

            "check_in" -> """**Mood right now (1-10):**

**Current situation:**
Where am I? What am I doing?

**Thoughts:**
What's on my mind?

**Actions:**
What will I do next?"""

            "food" -> """**Meal type:** Breakfast / Lunch / Dinner / Snack

**Foods eaten:**
-

**Portions:** Small / Medium / Large

**Hunger before (1-10):**

**Fullness after (1-10):**

**Mood after eating:**

**Notes:**"""

            else -> ""
        }
    }

    private fun checkForSuggestions(content: String) {
        viewModelScope.launch {
            val hashtagMatch = Regex("""#(\w*)$""").find(content)
            if (hashtagMatch != null) {
                val prefix = hashtagMatch.groupValues[1]
                if (prefix.isNotEmpty()) {
                    val suggestions = hashtagRepository.searchHashtags(prefix)
                    _uiState.update {
                        it.copy(
                            hashtagSuggestions = suggestions,
                            showHashtagSuggestions = suggestions.isNotEmpty()
                        )
                    }
                } else {
                    _uiState.update { it.copy(showHashtagSuggestions = false) }
                }
            } else {
                _uiState.update { it.copy(showHashtagSuggestions = false) }
            }

            val wikilinkMatch = Regex("""\[\[([^\]]*?)$""").find(content)
            if (wikilinkMatch != null) {
                val prefix = wikilinkMatch.groupValues[1].substringBefore('|').substringBefore('#')
                val suggestions = noteRepository.searchNotesByTitle(prefix)
                _uiState.update {
                    it.copy(
                        wikilinkSuggestions = suggestions,
                        showWikilinkSuggestions = suggestions.isNotEmpty()
                    )
                }
            } else {
                _uiState.update { it.copy(showWikilinkSuggestions = false) }
            }
        }
    }

    private fun refreshLinkedNotes(content: String) {
        viewModelScope.launch {
            val targets = WikilinkParser.extractWikilinks(content)
            if (targets.isEmpty()) {
                _uiState.update { it.copy(linkedNotes = emptyList()) }
                return@launch
            }
            val resolved = targets.mapNotNull { title ->
                noteRepository.getNoteByTitleIgnoreCase(title)
            }.distinctBy { it.id }
            _uiState.update { it.copy(linkedNotes = resolved) }
        }
    }

    fun insertHashtag(hashtag: HashtagEntity) {
        val currentContent = _uiState.value.content
        val newContent = currentContent.replace(
            Regex("""#\w*$"""),
            "#${hashtag.name} "
        )
        _uiState.update {
            it.copy(
                content = newContent,
                showHashtagSuggestions = false
            )
        }
        scheduleAutoSave()
    }

    fun insertWikilink(note: NoteEntity) {
        val currentContent = _uiState.value.content
        val newContent = currentContent.replace(
            Regex("""\[\[[^\]]*$"""),
            "[[${note.title}]]"
        )
        _uiState.update {
            it.copy(
                content = newContent,
                showWikilinkSuggestions = false
            )
        }
        refreshLinkedNotes(newContent)
        scheduleAutoSave()
    }

    fun dismissSuggestions() {
        _uiState.update {
            it.copy(
                showHashtagSuggestions = false,
                showWikilinkSuggestions = false
            )
        }
    }

    fun openWikilink(targetTitle: String, onResolved: (Long) -> Unit) {
        viewModelScope.launch {
            val note = noteRepository.getNoteByTitleIgnoreCase(targetTitle)
            if (note != null) {
                onResolved(note.id)
            } else {
                _uiState.update { it.copy(errorMessage = "Linked note not found: $targetTitle") }
            }
        }
    }

    fun onEmotionsBeforeChange(emotions: List<EmotionRating>) {
        _uiState.update { it.copy(emotionsBefore = emotions) }
    }

    fun onEmotionsAfterChange(emotions: List<EmotionRating>) {
        _uiState.update { it.copy(emotionsAfter = emotions) }
    }

    fun toggleReminderDialog() {
        _uiState.update { it.copy(showReminderDialog = !it.showReminderDialog) }
    }

    fun saveReminder(title: String, message: String, triggerTime: Long, repeatInterval: Long) {
        val currentEntryId = _uiState.value.entryId ?: return
        viewModelScope.launch {
            val reminder = ReminderEntity(
                title = title,
                message = message,
                triggerTime = triggerTime,
                repeatInterval = repeatInterval,
                linkedItemType = "ENTRY",
                linkedItemId = currentEntryId
            )
            reminderRepository.save(reminder)
            _uiState.update { it.copy(showReminderDialog = false) }
        }
    }

    fun togglePin() {
        _uiState.update { it.copy(isPinned = !it.isPinned) }
        scheduleAutoSave()
    }

    private fun scheduleAutoSave() {
        hasUnsavedChanges = true
        persistDraft()
        autoSaveJob?.cancel()
        // For a brand-new "Just write" entry we deliberately do NOT commit to the
        // DB on every keystroke. The on-disk draft is the source of truth until
        // the user navigates away — that way the next tap on "New Entry" can
        // restore the in-progress text instead of starting blank. For existing
        // entries, keep the 300ms debounced auto-save so edits never get lost.
        if (_uiState.value.entryId != null) {
            autoSaveJob = viewModelScope.launch {
                delay(300)
                saveEntry()
            }
        }
    }

    private fun persistDraft() {
        val state = _uiState.value
        if (state.content.isBlank() && state.emotionsBefore.isEmpty() && state.emotionsAfter.isEmpty()) return
        val draft = JournalEditorDraft(
            content = state.content,
            mood = state.mood,
            template = state.template,
            entryDate = state.entryDate,
            isPinned = state.isPinned,
            emotionsBefore = state.emotionsBefore,
            emotionsAfter = state.emotionsAfter
        )
        draftStore.save(draftKey, WizardDraftSerializer.encode(draft))
    }

    suspend fun saveEntry(): Long? {
        _uiState.update { it.copy(isSaving = true) }

        return try {
            val state = _uiState.value
            val entry = JournalEntryEntity(
                id = state.entryId ?: 0L,
                content = state.content,
                mood = state.mood,
                template = state.template,
                entryDate = state.entryDate,
                isPinned = state.isPinned
            )

            val savedId = journalRepository.saveEntry(entry)
            val actualId = state.entryId ?: savedId

            if (state.template == "savoring") {
                journalRepository.saveEmotions(actualId, state.emotionsBefore, "before")
                journalRepository.saveEmotions(actualId, state.emotionsAfter, "after")
            }

            _uiState.update {
                it.copy(
                    entryId = actualId,
                    isSaving = false
                )
            }
            hasUnsavedChanges = false
            draftStore.clear(draftKey)
            actualId
        } catch (e: Exception) {
            _uiState.update {
                it.copy(
                    isSaving = false,
                    errorMessage = "Failed to save entry: ${e.message}"
                )
            }
            null
        }
    }

    fun addAttachment(uri: Uri, cursorPosition: Int) {
        viewModelScope.launch {
            val entryId = _uiState.value.entryId ?: saveEntry() ?: return@launch
            val filePath = fileStorageManager.saveFile(uri)
            if (filePath != null) {
                journalRepository.addAttachment(entryId, filePath)
                val state = _uiState.value
                if (!state.content.contains(filePath)) {
                    val updated = MarkdownImageInserter.insertImage(state.content, cursorPosition, filePath)
                    _uiState.update { it.copy(content = updated) }
                    refreshLinkedNotes(updated)
                    scheduleAutoSave()
                }
            } else {
                _uiState.update { it.copy(errorMessage = "Failed to save attachment.") }
            }
        }
    }

    fun removeAttachment(attachment: AttachmentEntity) {
        viewModelScope.launch {
            fileStorageManager.deleteFile(attachment.filePath)
            journalRepository.deleteAttachment(attachment)
            val state = _uiState.value
            if (state.content.contains(attachment.filePath)) {
                val pattern = Regex("""\n?!\[[^\]]*]\(${Regex.escape(attachment.filePath)}\)\n?""")
                val updated = state.content.replace(pattern, "\n").trimEnd()
                _uiState.update { it.copy(content = updated) }
                scheduleAutoSave()
            }
        }
    }

    fun deleteEntry() {
        viewModelScope.launch {
            try {
                entryId?.let { journalRepository.deleteEntry(it) }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(errorMessage = "Failed to delete entry: ${e.message}")
                }
            }
        }
    }

    fun clearError() {
        _uiState.update { it.copy(errorMessage = null) }
    }

    fun acknowledgeDraftRestored() {
        _uiState.update { it.copy(wasDraftRestored = false) }
    }

    /**
     * Throws away the restored draft. For a brand-new entry, this resets editor
     * state and deletes any row the auto-save may have already created. For an
     * existing entry, the draft was merged with DB content and may have been
     * auto-saved already; we reload from DB on a best-effort basis.
     */
    fun discardDraft() {
        autoSaveJob?.cancel()
        draftStore.clear(draftKey)
        hasUnsavedChanges = false
        if (entryId == null) {
            val justCreatedId = _uiState.value.entryId
            if (justCreatedId != null) {
                viewModelScope.launch {
                    runCatching { journalRepository.deleteEntry(justCreatedId) }
                }
            }
            _uiState.value = JournalEditorUiState(
                entryId = null,
                template = initialTemplate,
                content = if (initialTemplate != "free") getTemplatePrompt(initialTemplate) else "",
                isLoading = false
            )
        } else {
            _uiState.update { it.copy(isLoading = true, wasDraftRestored = false) }
            loadEntry(skipDraft = true)
        }
    }

    override fun onCleared() {
        super.onCleared()
        // viewModelScope is already cancelled in onCleared, so any save launched
        // there would silently never run. Use the long-lived app scope instead.
        if (autoSaveJob?.isActive == true || hasUnsavedChanges) {
            autoSaveJob?.cancel()
            persistDraft()
            appScope.launch {
                saveEntry()
            }
        }
    }
}
