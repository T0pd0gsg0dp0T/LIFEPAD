package com.lifepad.app.journal

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lifepad.app.data.local.entity.JournalEntryEntity
import com.lifepad.app.data.repository.JournalRepository
import com.lifepad.app.domain.cbt.EmotionRating
import com.lifepad.app.domain.cbt.ExposureJournalData
import com.lifepad.app.domain.cbt.ExposureWizardDraft
import com.lifepad.app.domain.cbt.StructuredDataSerializer
import com.lifepad.app.domain.cbt.WizardDraftSerializer
import com.lifepad.app.util.DraftStore
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class ExposureJournalUiState(
    val entryId: Long? = null,
    val entryDate: Long = System.currentTimeMillis(),
    val fearDescription: String = "",
    val avoidanceBehavior: String = "",
    val emotionsBefore: List<EmotionRating> = emptyList(),
    val moodBefore: Int = 5,
    val sudsBefore: Int = 50,
    val sudsDuring: Int = 50,
    val sudsAfter: Int = 50,
    val exposurePlan: String = "",
    val reflection: String = "",
    val emotionsAfter: List<EmotionRating> = emptyList(),
    val moodAfter: Int = 5,
    val isLoading: Boolean = true,
    val isSaving: Boolean = false,
    val isSaved: Boolean = false,
    val wasDraftRestored: Boolean = false,
    val errorMessage: String? = null
)

@HiltViewModel
class ExposureJournalViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val journalRepository: JournalRepository,
    private val draftStore: DraftStore
) : ViewModel() {

    private val entryId: Long? = savedStateHandle.get<Long>("entryId")?.takeIf { it != 0L }
    private val draftKey: String = DraftStore.keyExposure(entryId)

    private val _uiState = MutableStateFlow(ExposureJournalUiState(entryId = entryId))
    val uiState: StateFlow<ExposureJournalUiState> = _uiState.asStateFlow()

    init {
        loadEntry()
    }

    private fun loadEntry(skipDraft: Boolean = false) {
        viewModelScope.launch {
            try {
                val draft: ExposureWizardDraft? =
                    if (skipDraft) null
                    else draftStore.load(draftKey)?.let { WizardDraftSerializer.decode(it) }

                if (entryId != null) {
                    val entry = journalRepository.getEntryById(entryId)
                    if (entry != null && entry.structuredData.isNotBlank()) {
                        val data = StructuredDataSerializer.decodeExposure(entry.structuredData)
                        val emotionsBefore = journalRepository.getEmotionsByPhase(entryId, "before")
                            .map { EmotionRating(it.emotionName, it.intensity) }
                        val emotionsAfter = journalRepository.getEmotionsByPhase(entryId, "after")
                            .map { EmotionRating(it.emotionName, it.intensity) }

                        _uiState.update {
                            it.copy(
                                fearDescription = draft?.fearDescription?.ifBlank { data.fearDescription } ?: data.fearDescription,
                                avoidanceBehavior = draft?.avoidanceBehavior?.ifBlank { data.avoidanceBehavior } ?: data.avoidanceBehavior,
                                sudsBefore = draft?.sudsBefore ?: data.sudsBefore,
                                sudsDuring = draft?.sudsDuring ?: data.sudsDuring,
                                sudsAfter = draft?.sudsAfter ?: data.sudsAfter,
                                exposurePlan = draft?.exposurePlan?.ifBlank { data.exposurePlan } ?: data.exposurePlan,
                                reflection = draft?.reflection?.ifBlank { data.reflection } ?: data.reflection,
                                emotionsBefore = draft?.emotionsBefore?.takeIf { it.isNotEmpty() } ?: emotionsBefore,
                                emotionsAfter = draft?.emotionsAfter?.takeIf { it.isNotEmpty() } ?: emotionsAfter,
                                moodBefore = (draft?.moodBefore ?: data.moodBefore).coerceIn(1, 10),
                                moodAfter = (draft?.moodAfter ?: data.moodAfter).coerceIn(1, 10),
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
                            fearDescription = draft.fearDescription,
                            avoidanceBehavior = draft.avoidanceBehavior,
                            sudsBefore = draft.sudsBefore,
                            sudsDuring = draft.sudsDuring,
                            sudsAfter = draft.sudsAfter,
                            exposurePlan = draft.exposurePlan,
                            reflection = draft.reflection,
                            emotionsBefore = draft.emotionsBefore,
                            emotionsAfter = draft.emotionsAfter,
                            moodBefore = draft.moodBefore.coerceIn(1, 10),
                            moodAfter = draft.moodAfter.coerceIn(1, 10),
                            entryDate = if (draft.entryDate > 0L) draft.entryDate else it.entryDate,
                            isLoading = false,
                            wasDraftRestored = true
                        )
                    }
                } else {
                    _uiState.update { it.copy(isLoading = false) }
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(isLoading = false, errorMessage = "Failed to load: ${e.message}")
                }
            }
        }
    }

    private fun persistDraft() {
        val s = _uiState.value
        if (s.fearDescription.isBlank() && s.avoidanceBehavior.isBlank() &&
            s.exposurePlan.isBlank() && s.reflection.isBlank() &&
            s.emotionsBefore.isEmpty() && s.emotionsAfter.isEmpty()
        ) return
        val draft = ExposureWizardDraft(
            fearDescription = s.fearDescription,
            avoidanceBehavior = s.avoidanceBehavior,
            exposurePlan = s.exposurePlan,
            reflection = s.reflection,
            sudsBefore = s.sudsBefore,
            sudsDuring = s.sudsDuring,
            sudsAfter = s.sudsAfter,
            moodBefore = s.moodBefore,
            moodAfter = s.moodAfter,
            emotionsBefore = s.emotionsBefore,
            emotionsAfter = s.emotionsAfter,
            entryDate = s.entryDate
        )
        draftStore.save(draftKey, WizardDraftSerializer.encode(draft))
    }

    fun onFearDescriptionChange(text: String) { _uiState.update { it.copy(fearDescription = text) }; persistDraft() }
    fun onAvoidanceBehaviorChange(text: String) { _uiState.update { it.copy(avoidanceBehavior = text) }; persistDraft() }
    fun onEmotionsBeforeChange(emotions: List<EmotionRating>) { _uiState.update { it.copy(emotionsBefore = emotions) }; persistDraft() }
    fun onMoodBeforeChange(mood: Int) { _uiState.update { it.copy(moodBefore = mood) }; persistDraft() }
    fun onSudsBeforeChange(value: Int) { _uiState.update { it.copy(sudsBefore = value) }; persistDraft() }
    fun onSudsDuringChange(value: Int) { _uiState.update { it.copy(sudsDuring = value) }; persistDraft() }
    fun onSudsAfterChange(value: Int) { _uiState.update { it.copy(sudsAfter = value) }; persistDraft() }
    fun onExposurePlanChange(text: String) { _uiState.update { it.copy(exposurePlan = text) }; persistDraft() }
    fun onReflectionChange(text: String) { _uiState.update { it.copy(reflection = text) }; persistDraft() }
    fun onEmotionsAfterChange(emotions: List<EmotionRating>) { _uiState.update { it.copy(emotionsAfter = emotions) }; persistDraft() }
    fun onMoodAfterChange(mood: Int) { _uiState.update { it.copy(moodAfter = mood) }; persistDraft() }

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

                val structuredData = StructuredDataSerializer.encodeExposure(
                    ExposureJournalData(
                        fearDescription = state.fearDescription,
                        avoidanceBehavior = state.avoidanceBehavior,
                        sudsBefore = state.sudsBefore,
                        sudsDuring = state.sudsDuring,
                        sudsAfter = state.sudsAfter,
                        exposurePlan = state.exposurePlan,
                        reflection = state.reflection,
                        moodBefore = state.moodBefore,
                        moodAfter = state.moodAfter
                    )
                )

                val content = buildString {
                    appendLine("Fear: ${state.fearDescription}")
                    appendLine("Avoidance: ${state.avoidanceBehavior}")
                    appendLine("SUDS: ${state.sudsBefore} -> ${state.sudsDuring} -> ${state.sudsAfter}")
                    appendLine("Plan: ${state.exposurePlan}")
                    appendLine("Reflection: ${state.reflection}")
                }

                val entry = JournalEntryEntity(
                    id = state.entryId ?: 0L,
                    content = content,
                    mood = state.moodAfter,
                    template = "exposure",
                    entryDate = state.entryDate,
                    structuredData = structuredData
                )

                val savedId = journalRepository.saveEntry(entry)
                val actualId = state.entryId ?: savedId

                journalRepository.saveEmotions(actualId, state.emotionsBefore, "before")
                journalRepository.saveEmotions(actualId, state.emotionsAfter, "after")

                _uiState.update { it.copy(entryId = actualId, isSaving = false, isSaved = true) }
                draftStore.clear(draftKey)
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(isSaving = false, errorMessage = "Failed to save: ${e.message}")
                }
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
            _uiState.value = ExposureJournalUiState(entryId = null, isLoading = false)
        } else {
            _uiState.update { it.copy(isLoading = true, wasDraftRestored = false) }
            loadEntry(skipDraft = true)
        }
    }
}
