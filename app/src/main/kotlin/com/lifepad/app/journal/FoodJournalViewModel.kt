package com.lifepad.app.journal

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lifepad.app.data.local.entity.JournalEntryEntity
import com.lifepad.app.data.repository.JournalRepository
import com.lifepad.app.domain.cbt.FoodJournalData
import com.lifepad.app.domain.cbt.FoodWizardDraft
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

data class FoodJournalUiState(
    val entryId: Long? = null,
    val entryDate: Long = System.currentTimeMillis(),
    val meal: String = "",
    val hungerBefore: Int = 50,
    val hungerAfter: Int = 50,
    val moodBefore: Int = 5,
    val moodAfter: Int = 5,
    val reflection: String = "",
    val isLoading: Boolean = true,
    val isSaving: Boolean = false,
    val isSaved: Boolean = false,
    val wasDraftRestored: Boolean = false,
    val errorMessage: String? = null
)

@HiltViewModel
class FoodJournalViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val journalRepository: JournalRepository,
    private val draftStore: DraftStore
) : ViewModel() {
    private val entryId: Long? = savedStateHandle.get<Long>("entryId")?.takeIf { it != 0L }
    private val draftKey: String = DraftStore.keyFood(entryId)

    private val _uiState = MutableStateFlow(FoodJournalUiState(entryId = entryId))
    val uiState: StateFlow<FoodJournalUiState> = _uiState.asStateFlow()

    init {
        loadEntry()
    }

    private fun loadEntry(skipDraft: Boolean = false) {
        viewModelScope.launch {
            try {
                val draft: FoodWizardDraft? =
                    if (skipDraft) null
                    else draftStore.load(draftKey)?.let { WizardDraftSerializer.decode(it) }

                if (entryId != null) {
                    val entry = journalRepository.getEntryById(entryId)
                    if (entry != null && entry.structuredData.isNotBlank()) {
                        val data = StructuredDataSerializer.decodeFood(entry.structuredData)
                        _uiState.update {
                            it.copy(
                                meal = draft?.meal?.ifBlank { data.meal } ?: data.meal,
                                hungerBefore = (draft?.hungerBefore ?: data.hungerBefore).coerceIn(0, 100),
                                hungerAfter = (draft?.hungerAfter ?: data.hungerAfter).coerceIn(0, 100),
                                moodBefore = (draft?.moodBefore ?: data.moodBefore).coerceIn(1, 10),
                                moodAfter = (draft?.moodAfter ?: data.moodAfter).coerceIn(1, 10),
                                reflection = draft?.reflection?.ifBlank { data.reflection } ?: data.reflection,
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
                            meal = draft.meal,
                            hungerBefore = draft.hungerBefore.coerceIn(0, 100),
                            hungerAfter = draft.hungerAfter.coerceIn(0, 100),
                            moodBefore = draft.moodBefore.coerceIn(1, 10),
                            moodAfter = draft.moodAfter.coerceIn(1, 10),
                            reflection = draft.reflection,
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
        if (s.meal.isBlank() && s.reflection.isBlank()) return
        val draft = FoodWizardDraft(
            meal = s.meal,
            hungerBefore = s.hungerBefore,
            hungerAfter = s.hungerAfter,
            moodBefore = s.moodBefore,
            moodAfter = s.moodAfter,
            reflection = s.reflection,
            entryDate = s.entryDate
        )
        draftStore.save(draftKey, WizardDraftSerializer.encode(draft))
    }

    fun onMealChange(text: String) { _uiState.update { it.copy(meal = text) }; persistDraft() }
    fun onHungerBeforeChange(value: Int) { _uiState.update { it.copy(hungerBefore = value.coerceIn(0, 100)) }; persistDraft() }
    fun onHungerAfterChange(value: Int) { _uiState.update { it.copy(hungerAfter = value.coerceIn(0, 100)) }; persistDraft() }
    fun onMoodBeforeChange(value: Int) { _uiState.update { it.copy(moodBefore = value.coerceIn(1, 10)) }; persistDraft() }
    fun onMoodAfterChange(value: Int) { _uiState.update { it.copy(moodAfter = value.coerceIn(1, 10)) }; persistDraft() }
    fun onReflectionChange(text: String) { _uiState.update { it.copy(reflection = text) }; persistDraft() }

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
                val structuredData = StructuredDataSerializer.encodeFood(
                    FoodJournalData(
                        meal = state.meal,
                        hungerBefore = state.hungerBefore,
                        hungerAfter = state.hungerAfter,
                        moodBefore = state.moodBefore,
                        moodAfter = state.moodAfter,
                        reflection = state.reflection
                    )
                )

                val content = buildString {
                    if (state.meal.isNotBlank()) appendLine("Meal: ${state.meal}")
                    appendLine("Hunger before: ${state.hungerBefore}/100")
                    appendLine("Hunger after: ${state.hungerAfter}/100")
                    appendLine("Mood before: ${state.moodBefore}/10")
                    appendLine("Mood after: ${state.moodAfter}/10")
                    if (state.reflection.isNotBlank()) appendLine("Reflection: ${state.reflection}")
                }

                val entry = JournalEntryEntity(
                    id = state.entryId ?: 0L,
                    content = content,
                    mood = state.moodAfter,
                    template = "food",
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
            _uiState.value = FoodJournalUiState(entryId = null, isLoading = false)
        } else {
            _uiState.update { it.copy(isLoading = true, wasDraftRestored = false) }
            loadEntry(skipDraft = true)
        }
    }
}
