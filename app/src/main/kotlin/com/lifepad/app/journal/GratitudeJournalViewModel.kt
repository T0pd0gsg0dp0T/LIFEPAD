package com.lifepad.app.journal

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lifepad.app.data.local.entity.JournalEntryEntity
import com.lifepad.app.data.repository.JournalRepository
import com.lifepad.app.data.repository.ReminderRepository
import com.lifepad.app.data.local.entity.ReminderEntity
import com.lifepad.app.domain.cbt.GratitudeJournalData
import com.lifepad.app.domain.cbt.GratitudeWizardDraft
import com.lifepad.app.domain.cbt.StructuredDataSerializer
import com.lifepad.app.domain.cbt.WizardDraftSerializer
import com.lifepad.app.util.DraftStore
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

 data class GratitudeJournalUiState(
    val entryId: Long? = null,
    val entryDate: Long = System.currentTimeMillis(),
    val itemOne: String = "",
    val itemTwo: String = "",
    val itemThree: String = "",
    val whyItMattered: String = "",
    val whoHelped: String = "",
    val mood: Int = 5,
    val isLoading: Boolean = true,
    val isSaving: Boolean = false,
    val isSaved: Boolean = false,
    val showReminderDialog: Boolean = false,
    val reminders: List<ReminderEntity> = emptyList(),
    val wasDraftRestored: Boolean = false,
    val errorMessage: String? = null
)

@HiltViewModel
class GratitudeJournalViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val journalRepository: JournalRepository,
    private val reminderRepository: ReminderRepository,
    private val draftStore: DraftStore
) : ViewModel() {
    private val entryId: Long? = savedStateHandle.get<Long>("entryId")?.takeIf { it != 0L }
    private val draftKey: String = DraftStore.keyGratitude(entryId)

    private val _uiState = MutableStateFlow(GratitudeJournalUiState(entryId = entryId))
    val uiState: StateFlow<GratitudeJournalUiState> = _uiState.asStateFlow()

    init {
        loadEntry()
        viewModelScope.launch {
            reminderRepository.getForItem(JournalTemplateReminders.ITEM_TYPE, JournalTemplateReminders.GRATITUDE_ID).collect { reminders ->
                _uiState.update { it.copy(reminders = reminders) }
            }
        }
    }

    private fun loadEntry(skipDraft: Boolean = false) {
        viewModelScope.launch {
            try {
                val draft: GratitudeWizardDraft? =
                    if (skipDraft) null
                    else draftStore.load(draftKey)?.let { WizardDraftSerializer.decode(it) }

                if (entryId != null) {
                    val entry = journalRepository.getEntryById(entryId)
                    if (entry != null && entry.structuredData.isNotBlank()) {
                        val data = StructuredDataSerializer.decodeGratitude(entry.structuredData)
                        _uiState.update {
                            it.copy(
                                itemOne = draft?.itemOne?.ifBlank { data.itemOne } ?: data.itemOne,
                                itemTwo = draft?.itemTwo?.ifBlank { data.itemTwo } ?: data.itemTwo,
                                itemThree = draft?.itemThree?.ifBlank { data.itemThree } ?: data.itemThree,
                                whyItMattered = draft?.whyItMattered?.ifBlank { data.whyItMattered } ?: data.whyItMattered,
                                whoHelped = draft?.whoHelped?.ifBlank { data.whoHelped } ?: data.whoHelped,
                                mood = (draft?.mood ?: data.mood).coerceIn(1, 10),
                                entryDate = if (draft != null && draft.entryDate > 0L) draft.entryDate else entry.entryDate,
                                isLoading = false,
                                wasDraftRestored = draft != null
                            )
                        }
                    } else {
                        _uiState.update { it.copy(isLoading = false) }
                    }
                } else if (draft != null) {
                    _uiState.update {
                        it.copy(
                            itemOne = draft.itemOne,
                            itemTwo = draft.itemTwo,
                            itemThree = draft.itemThree,
                            whyItMattered = draft.whyItMattered,
                            whoHelped = draft.whoHelped,
                            mood = draft.mood.coerceIn(1, 10),
                            entryDate = if (draft.entryDate > 0L) draft.entryDate else it.entryDate,
                            isLoading = false,
                            wasDraftRestored = true
                        )
                    }
                } else {
                    _uiState.update { it.copy(isLoading = false) }
                }
            } catch (e: Exception) {
                _uiState.update { it.copy(isLoading = false, errorMessage = "Failed to load: ${e.message}") }
            }
        }
    }

    private fun persistDraft() {
        val s = _uiState.value
        if (s.itemOne.isBlank() && s.itemTwo.isBlank() && s.itemThree.isBlank() &&
            s.whyItMattered.isBlank() && s.whoHelped.isBlank()
        ) return
        val draft = GratitudeWizardDraft(
            itemOne = s.itemOne,
            itemTwo = s.itemTwo,
            itemThree = s.itemThree,
            whyItMattered = s.whyItMattered,
            whoHelped = s.whoHelped,
            mood = s.mood,
            entryDate = s.entryDate
        )
        draftStore.save(draftKey, WizardDraftSerializer.encode(draft))
    }

    fun onItemOneChange(text: String) { _uiState.update { it.copy(itemOne = text) }; persistDraft() }
    fun onItemTwoChange(text: String) { _uiState.update { it.copy(itemTwo = text) }; persistDraft() }
    fun onItemThreeChange(text: String) { _uiState.update { it.copy(itemThree = text) }; persistDraft() }
    fun onWhyItMatteredChange(text: String) { _uiState.update { it.copy(whyItMattered = text) }; persistDraft() }
    fun onWhoHelpedChange(text: String) { _uiState.update { it.copy(whoHelped = text) }; persistDraft() }
    fun onMoodChange(mood: Int) { _uiState.update { it.copy(mood = mood) }; persistDraft() }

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
        persistDraft()
    }

    fun onTimeChange(hour: Int, minute: Int) {
        val cal = java.util.Calendar.getInstance()
        cal.timeInMillis = _uiState.value.entryDate
        cal.set(java.util.Calendar.HOUR_OF_DAY, hour)
        cal.set(java.util.Calendar.MINUTE, minute)
        cal.set(java.util.Calendar.SECOND, 0)
        cal.set(java.util.Calendar.MILLISECOND, 0)
        _uiState.update { it.copy(entryDate = cal.timeInMillis) }
        persistDraft()
    }

    fun toggleReminderDialog() {
        _uiState.update { it.copy(showReminderDialog = !it.showReminderDialog) }
    }

    fun saveReminder(title: String, message: String, triggerTime: Long, repeatInterval: Long) {
        viewModelScope.launch {
            val existing = _uiState.value.reminders
            existing.forEach { reminderRepository.delete(it.id) }
            val reminder = ReminderEntity(
                title = title,
                message = message,
                triggerTime = triggerTime,
                repeatInterval = repeatInterval,
                linkedItemType = JournalTemplateReminders.ITEM_TYPE,
                linkedItemId = JournalTemplateReminders.GRATITUDE_ID
            )
            reminderRepository.save(reminder)
            _uiState.update { it.copy(showReminderDialog = false) }
        }
    }

    fun saveEntry() {
        viewModelScope.launch {
            _uiState.update { it.copy(isSaving = true) }
            try {
                val state = _uiState.value
                val structuredData = StructuredDataSerializer.encodeGratitude(
                    GratitudeJournalData(
                        itemOne = state.itemOne,
                        itemTwo = state.itemTwo,
                        itemThree = state.itemThree,
                        whyItMattered = state.whyItMattered,
                        whoHelped = state.whoHelped,
                        mood = state.mood
                    )
                )

                val content = buildString {
                    appendLine("Gratitude 1: ${state.itemOne}")
                    appendLine("Gratitude 2: ${state.itemTwo}")
                    appendLine("Gratitude 3: ${state.itemThree}")
                    if (state.whyItMattered.isNotBlank()) appendLine("Why it mattered: ${state.whyItMattered}")
                    if (state.whoHelped.isNotBlank()) appendLine("Who/what helped: ${state.whoHelped}")
                }

                val entry = JournalEntryEntity(
                    id = state.entryId ?: 0L,
                    content = content,
                    mood = state.mood,
                    template = "gratitude",
                    entryDate = state.entryDate,
                    structuredData = structuredData
                )

                val savedId = journalRepository.saveEntry(entry)
                val actualId = state.entryId ?: savedId
                _uiState.update { it.copy(entryId = actualId, isSaving = false, isSaved = true) }
                draftStore.clear(draftKey)
            } catch (e: Exception) {
                _uiState.update { it.copy(isSaving = false, errorMessage = "Failed to save: ${e.message}") }
            }
        }
    }

    fun clearError() { _uiState.update { it.copy(errorMessage = null) } }

    fun acknowledgeDraftRestored() {
        _uiState.update { it.copy(wasDraftRestored = false) }
    }

    fun discardDraft() {
        draftStore.clear(draftKey)
        if (entryId == null) {
            val reminders = _uiState.value.reminders
            _uiState.value = GratitudeJournalUiState(
                entryId = null,
                isLoading = false,
                reminders = reminders
            )
        } else {
            _uiState.update { it.copy(isLoading = true, wasDraftRestored = false) }
            loadEntry(skipDraft = true)
        }
    }

}
