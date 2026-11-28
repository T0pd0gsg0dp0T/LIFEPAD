package com.lifepad.app.journal

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lifepad.app.data.local.entity.JournalEntryEntity
import com.lifepad.app.data.repository.JournalRepository
import com.lifepad.app.domain.cbt.ReflectionJournalData
import com.lifepad.app.domain.cbt.ReflectionWizardDraft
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

 data class ReflectionJournalUiState(
    val entryId: Long? = null,
    val entryDate: Long = System.currentTimeMillis(),
    val intention: String = "",
    val highlights: String = "",
    val challenges: String = "",
    val improveTomorrow: String = "",
    val mood: Int = 5,
    val isLoading: Boolean = true,
    val isSaving: Boolean = false,
    val isSaved: Boolean = false,
    val wasDraftRestored: Boolean = false,
    val errorMessage: String? = null
)

@HiltViewModel
class ReflectionJournalViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val journalRepository: JournalRepository,
    private val draftStore: DraftStore
) : ViewModel() {
    private val entryId: Long? = savedStateHandle.get<Long>("entryId")?.takeIf { it != 0L }
    private val draftKey: String = DraftStore.keyReflection(entryId)

    private val _uiState = MutableStateFlow(ReflectionJournalUiState(entryId = entryId))
    val uiState: StateFlow<ReflectionJournalUiState> = _uiState.asStateFlow()

    init {
        loadEntry()
    }

    private fun loadEntry(skipDraft: Boolean = false) {
        viewModelScope.launch {
            try {
                val draft: ReflectionWizardDraft? =
                    if (skipDraft) null
                    else draftStore.load(draftKey)?.let { WizardDraftSerializer.decode(it) }

                if (entryId != null) {
                    val entry = journalRepository.getEntryById(entryId)
                    if (entry != null && entry.structuredData.isNotBlank()) {
                        val data = StructuredDataSerializer.decodeReflection(entry.structuredData)
                        _uiState.update {
                            it.copy(
                                intention = draft?.intention?.ifBlank { data.intention } ?: data.intention,
                                highlights = draft?.highlights?.ifBlank { data.highlights } ?: data.highlights,
                                challenges = draft?.challenges?.ifBlank { data.challenges } ?: data.challenges,
                                improveTomorrow = draft?.improveTomorrow?.ifBlank { data.improveTomorrow } ?: data.improveTomorrow,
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
                            intention = draft.intention,
                            highlights = draft.highlights,
                            challenges = draft.challenges,
                            improveTomorrow = draft.improveTomorrow,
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
        if (s.intention.isBlank() && s.highlights.isBlank() &&
            s.challenges.isBlank() && s.improveTomorrow.isBlank()
        ) return
        val draft = ReflectionWizardDraft(
            intention = s.intention,
            highlights = s.highlights,
            challenges = s.challenges,
            improveTomorrow = s.improveTomorrow,
            mood = s.mood,
            entryDate = s.entryDate
        )
        draftStore.save(draftKey, WizardDraftSerializer.encode(draft))
    }

    fun onIntentionChange(text: String) { _uiState.update { it.copy(intention = text) }; persistDraft() }
    fun onHighlightsChange(text: String) { _uiState.update { it.copy(highlights = text) }; persistDraft() }
    fun onChallengesChange(text: String) { _uiState.update { it.copy(challenges = text) }; persistDraft() }
    fun onImproveTomorrowChange(text: String) { _uiState.update { it.copy(improveTomorrow = text) }; persistDraft() }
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

    fun saveEntry() {
        viewModelScope.launch {
            _uiState.update { it.copy(isSaving = true) }
            try {
                val state = _uiState.value
                val structuredData = StructuredDataSerializer.encodeReflection(
                    ReflectionJournalData(
                        intention = state.intention,
                        highlights = state.highlights,
                        challenges = state.challenges,
                        improveTomorrow = state.improveTomorrow,
                        mood = state.mood
                    )
                )

                val content = buildString {
                    if (state.intention.isNotBlank()) appendLine("Intention: ${state.intention}")
                    if (state.highlights.isNotBlank()) appendLine("Highlights: ${state.highlights}")
                    if (state.challenges.isNotBlank()) appendLine("Challenges: ${state.challenges}")
                    if (state.improveTomorrow.isNotBlank()) appendLine("Improve tomorrow: ${state.improveTomorrow}")
                }

                val entry = JournalEntryEntity(
                    id = state.entryId ?: 0L,
                    content = content,
                    mood = state.mood,
                    template = "reflection",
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
            _uiState.value = ReflectionJournalUiState(entryId = null, isLoading = false)
        } else {
            _uiState.update { it.copy(isLoading = true, wasDraftRestored = false) }
            loadEntry(skipDraft = true)
        }
    }
}
