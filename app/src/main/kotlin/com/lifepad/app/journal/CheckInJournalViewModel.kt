package com.lifepad.app.journal

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lifepad.app.data.local.entity.JournalEntryEntity
import com.lifepad.app.data.repository.JournalRepository
import com.lifepad.app.data.repository.ReminderRepository
import com.lifepad.app.data.local.entity.ReminderEntity
import com.lifepad.app.domain.cbt.CheckInJournalData
import com.lifepad.app.domain.cbt.CheckInWizardDraft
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

data class CheckInJournalUiState(
    val entryId: Long? = null,
    val entryDate: Long = System.currentTimeMillis(),
    val mood: Int = 5,
    val energy: Int = 50,
    val stress: Int = 50,
    val notes: String = "",
    val isLoading: Boolean = true,
    val isSaving: Boolean = false,
    val isSaved: Boolean = false,
    val showReminderDialog: Boolean = false,
    val reminders: List<ReminderEntity> = emptyList(),
    val wasDraftRestored: Boolean = false,
    val errorMessage: String? = null
)

@HiltViewModel
class CheckInJournalViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val journalRepository: JournalRepository,
    private val reminderRepository: ReminderRepository,
    private val draftStore: DraftStore
) : ViewModel() {
    private val entryId: Long? = savedStateHandle.get<Long>("entryId")?.takeIf { it != 0L }
    private val draftKey: String = DraftStore.keyCheckIn(entryId)

    private val _uiState = MutableStateFlow(CheckInJournalUiState(entryId = entryId))
    val uiState: StateFlow<CheckInJournalUiState> = _uiState.asStateFlow()

    init {
        loadEntry()
        viewModelScope.launch {
            reminderRepository.getForItem(JournalTemplateReminders.ITEM_TYPE, JournalTemplateReminders.CHECK_IN_ID).collect { reminders ->
                _uiState.update { it.copy(reminders = reminders) }
            }
        }
    }

    private fun loadEntry(skipDraft: Boolean = false) {
        viewModelScope.launch {
            try {
                val draft: CheckInWizardDraft? =
                    if (skipDraft) null
                    else draftStore.load(draftKey)?.let { WizardDraftSerializer.decode(it) }

                if (entryId != null) {
                    val entry = journalRepository.getEntryById(entryId)
                    if (entry != null && entry.structuredData.isNotBlank()) {
                        val data = StructuredDataSerializer.decodeCheckIn(entry.structuredData)
                        _uiState.update {
                            it.copy(
                                mood = (draft?.mood ?: data.mood).coerceIn(1, 10),
                                energy = (draft?.energy ?: data.energy).coerceIn(0, 100),
                                stress = (draft?.stress ?: data.stress).coerceIn(0, 100),
                                notes = draft?.notes?.ifBlank { data.notes } ?: data.notes,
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
                            mood = draft.mood.coerceIn(1, 10),
                            energy = draft.energy.coerceIn(0, 100),
                            stress = draft.stress.coerceIn(0, 100),
                            notes = draft.notes,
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
        if (s.notes.isBlank() && s.mood == 5 && s.energy == 50 && s.stress == 50) return
        val draft = CheckInWizardDraft(
            mood = s.mood,
            energy = s.energy,
            stress = s.stress,
            notes = s.notes,
            entryDate = s.entryDate
        )
        draftStore.save(draftKey, WizardDraftSerializer.encode(draft))
    }

    fun onMoodChange(mood: Int) { _uiState.update { it.copy(mood = mood) }; persistDraft() }
    fun onEnergyChange(value: Int) { _uiState.update { it.copy(energy = value.coerceIn(0, 100)) }; persistDraft() }
    fun onStressChange(value: Int) { _uiState.update { it.copy(stress = value.coerceIn(0, 100)) }; persistDraft() }
    fun onNotesChange(text: String) { _uiState.update { it.copy(notes = text) }; persistDraft() }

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
                linkedItemId = JournalTemplateReminders.CHECK_IN_ID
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
                val structuredData = StructuredDataSerializer.encodeCheckIn(
                    CheckInJournalData(
                        mood = state.mood,
                        energy = state.energy,
                        stress = state.stress,
                        notes = state.notes
                    )
                )

                val content = buildString {
                    appendLine("Mood: ${state.mood}/10")
                    appendLine("Energy: ${state.energy}/100")
                    appendLine("Stress: ${state.stress}/100")
                    if (state.notes.isNotBlank()) appendLine("Notes: ${state.notes}")
                }

                val entry = JournalEntryEntity(
                    id = state.entryId ?: 0L,
                    content = content,
                    mood = state.mood,
                    template = "check_in",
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
            // Preserve already-loaded reminders so the dialog state still works.
            val reminders = _uiState.value.reminders
            _uiState.value = CheckInJournalUiState(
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
