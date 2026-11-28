package com.lifepad.app.journal

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lifepad.app.data.local.entity.JournalEntryEntity
import com.lifepad.app.data.repository.JournalRepository
import com.lifepad.app.domain.cbt.EmotionRating
import com.lifepad.app.domain.cbt.StructuredDataSerializer
import com.lifepad.app.domain.cbt.ThinkingTrap
import com.lifepad.app.domain.cbt.ThoughtJournalData
import com.lifepad.app.domain.cbt.ThoughtWizardDraft
import com.lifepad.app.domain.cbt.WizardDraftSerializer
import com.lifepad.app.util.DraftStore
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class ThoughtJournalUiState(
    val currentStep: Int = 0,
    val entryId: Long? = null,
    val entryDate: Long = System.currentTimeMillis(),
    // Step 0: Situation
    val situation: String = "",
    // Step 1: Emotions Before
    val emotionsBefore: List<EmotionRating> = emptyList(),
    val moodBefore: Int = 5,
    // Step 2: Automatic Thoughts
    val automaticThoughts: String = "",
    val beliefBefore: Int = 50,
    // Step 3: Evidence
    val evidenceFor: String = "",
    val evidenceAgainst: String = "",
    // Step 4: Reframe
    val alternativeThought: String = "",
    val selectedTraps: Set<ThinkingTrap> = emptySet(),
    val beliefAfter: Int = 50,
    // Step 5: Re-rate
    val emotionsAfter: List<EmotionRating> = emptyList(),
    val moodAfter: Int = 5,
    // Meta
    val isLoading: Boolean = true,
    val isSaving: Boolean = false,
    val isSaved: Boolean = false,
    val wasDraftRestored: Boolean = false,
    val errorMessage: String? = null
) {
    val stepLabels = listOf("Get started", "Feelings", "Catch", "Check", "Change", "Reflect")
    val totalSteps = stepLabels.size
}

@HiltViewModel
class ThoughtJournalViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val journalRepository: JournalRepository,
    private val draftStore: DraftStore
) : ViewModel() {

    private val entryId: Long? = savedStateHandle.get<Long>("entryId")?.takeIf { it != 0L }
    private val draftKey: String = DraftStore.keyThought(entryId)

    private val _uiState = MutableStateFlow(ThoughtJournalUiState(entryId = entryId))
    val uiState: StateFlow<ThoughtJournalUiState> = _uiState.asStateFlow()

    init {
        loadEntry()
    }

    private fun loadEntry(skipDraft: Boolean = false) {
        viewModelScope.launch {
            try {
                val draftJson = if (skipDraft) null else draftStore.load(draftKey)
                val draft: ThoughtWizardDraft? = draftJson?.let { WizardDraftSerializer.decode(it) }

                if (entryId != null) {
                    val entry = journalRepository.getEntryById(entryId)
                    if (entry != null && entry.structuredData.isNotBlank()) {
                        val data = StructuredDataSerializer.decodeThought(entry.structuredData)
                        val emotionsBefore = journalRepository.getEmotionsByPhase(entryId, "before")
                            .map { EmotionRating(it.emotionName, it.intensity) }
                        val emotionsAfter = journalRepository.getEmotionsByPhase(entryId, "after")
                            .map { EmotionRating(it.emotionName, it.intensity) }
                        val trapEntities = journalRepository.getTrapsForEntry(entryId)
                            .first()
                        val trapSet = trapEntities.mapNotNull { entity ->
                            ThinkingTrap.entries.find { it.name == entity.trapType }
                        }.toSet()

                        _uiState.update {
                            it.copy(
                                situation = draft?.situation?.ifBlank { data.situation } ?: data.situation,
                                automaticThoughts = draft?.automaticThoughts?.ifBlank { data.automaticThoughts } ?: data.automaticThoughts,
                                evidenceFor = draft?.evidenceFor?.ifBlank { data.evidenceFor } ?: data.evidenceFor,
                                evidenceAgainst = draft?.evidenceAgainst?.ifBlank { data.evidenceAgainst } ?: data.evidenceAgainst,
                                alternativeThought = draft?.alternativeThought?.ifBlank { data.alternativeThought } ?: data.alternativeThought,
                                beliefBefore = draft?.beliefBefore ?: data.beliefBefore,
                                beliefAfter = draft?.beliefAfter ?: data.beliefAfter,
                                emotionsBefore = draft?.emotionsBefore?.takeIf { it.isNotEmpty() } ?: emotionsBefore,
                                emotionsAfter = draft?.emotionsAfter?.takeIf { it.isNotEmpty() } ?: emotionsAfter,
                                selectedTraps = draft?.selectedTraps?.takeIf { it.isNotEmpty() }
                                    ?.mapNotNull { name -> ThinkingTrap.entries.find { it.name == name } }
                                    ?.toSet()
                                    ?: trapSet,
                                moodBefore = (draft?.moodBefore ?: data.moodBefore).coerceIn(1, 10),
                                moodAfter = (draft?.moodAfter ?: data.moodAfter).coerceIn(1, 10),
                                entryDate = if (draft != null && draft.entryDate > 0L) draft.entryDate else entry.entryDate,
                                currentStep = draft?.currentStep ?: 0,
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
                            situation = draft.situation,
                            automaticThoughts = draft.automaticThoughts,
                            evidenceFor = draft.evidenceFor,
                            evidenceAgainst = draft.evidenceAgainst,
                            alternativeThought = draft.alternativeThought,
                            beliefBefore = draft.beliefBefore,
                            beliefAfter = draft.beliefAfter,
                            emotionsBefore = draft.emotionsBefore,
                            emotionsAfter = draft.emotionsAfter,
                            selectedTraps = draft.selectedTraps
                                .mapNotNull { name -> ThinkingTrap.entries.find { it.name == name } }
                                .toSet(),
                            moodBefore = draft.moodBefore.coerceIn(1, 10),
                            moodAfter = draft.moodAfter.coerceIn(1, 10),
                            entryDate = if (draft.entryDate > 0L) draft.entryDate else it.entryDate,
                            currentStep = draft.currentStep,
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
        val state = _uiState.value
        // Skip writing a draft for a totally empty wizard.
        if (state.situation.isBlank() &&
            state.automaticThoughts.isBlank() &&
            state.evidenceFor.isBlank() &&
            state.evidenceAgainst.isBlank() &&
            state.alternativeThought.isBlank() &&
            state.emotionsBefore.isEmpty() &&
            state.emotionsAfter.isEmpty() &&
            state.selectedTraps.isEmpty()
        ) return
        val draft = ThoughtWizardDraft(
            situation = state.situation,
            automaticThoughts = state.automaticThoughts,
            evidenceFor = state.evidenceFor,
            evidenceAgainst = state.evidenceAgainst,
            alternativeThought = state.alternativeThought,
            beliefBefore = state.beliefBefore,
            beliefAfter = state.beliefAfter,
            moodBefore = state.moodBefore,
            moodAfter = state.moodAfter,
            emotionsBefore = state.emotionsBefore,
            emotionsAfter = state.emotionsAfter,
            selectedTraps = state.selectedTraps.map { it.name },
            entryDate = state.entryDate,
            currentStep = state.currentStep
        )
        draftStore.save(draftKey, WizardDraftSerializer.encode(draft))
    }

    fun nextStep() {
        _uiState.update { state ->
            if (state.currentStep < state.totalSteps - 1) {
                val next = state.currentStep + 1
                // Pre-fill emotionsAfter from emotionsBefore when entering step 5
                if (next == 5 && state.emotionsAfter.isEmpty() && state.emotionsBefore.isNotEmpty()) {
                    state.copy(
                        currentStep = next,
                        emotionsAfter = state.emotionsBefore.map { it.copy() },
                        moodAfter = state.moodBefore
                    )
                } else {
                    state.copy(currentStep = next)
                }
            } else state
        }
        persistDraft()
    }

    fun prevStep() {
        _uiState.update { state ->
            if (state.currentStep > 0) state.copy(currentStep = state.currentStep - 1)
            else state
        }
        persistDraft()
    }

    fun onSituationChange(text: String) {
        _uiState.update { it.copy(situation = text) }
        persistDraft()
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

    fun onEmotionsBeforeChange(emotions: List<EmotionRating>) {
        _uiState.update { it.copy(emotionsBefore = emotions) }
        persistDraft()
    }

    fun onMoodBeforeChange(mood: Int) {
        _uiState.update { it.copy(moodBefore = mood) }
        persistDraft()
    }

    fun onAutomaticThoughtsChange(text: String) {
        _uiState.update { it.copy(automaticThoughts = text) }
        persistDraft()
    }

    fun onBeliefBeforeChange(value: Int) {
        _uiState.update { it.copy(beliefBefore = value) }
        persistDraft()
    }

    fun onEvidenceForChange(text: String) {
        _uiState.update { it.copy(evidenceFor = text) }
        persistDraft()
    }

    fun onEvidenceAgainstChange(text: String) {
        _uiState.update { it.copy(evidenceAgainst = text) }
        persistDraft()
    }

    fun onAlternativeThoughtChange(text: String) {
        _uiState.update { it.copy(alternativeThought = text) }
        persistDraft()
    }

    fun onTrapsChange(traps: Set<ThinkingTrap>) {
        _uiState.update { it.copy(selectedTraps = traps) }
        persistDraft()
    }

    fun onBeliefAfterChange(value: Int) {
        _uiState.update { it.copy(beliefAfter = value) }
        persistDraft()
    }

    fun onEmotionsAfterChange(emotions: List<EmotionRating>) {
        _uiState.update { it.copy(emotionsAfter = emotions) }
        persistDraft()
    }

    fun onMoodAfterChange(mood: Int) {
        _uiState.update { it.copy(moodAfter = mood) }
        persistDraft()
    }

    fun saveEntry() {
        viewModelScope.launch {
            _uiState.update { it.copy(isSaving = true) }
            try {
                val state = _uiState.value

                val structuredData = StructuredDataSerializer.encodeThought(
                    ThoughtJournalData(
                        situation = state.situation,
                        automaticThoughts = state.automaticThoughts,
                        evidenceFor = state.evidenceFor,
                        evidenceAgainst = state.evidenceAgainst,
                        alternativeThought = state.alternativeThought,
                        beliefBefore = state.beliefBefore,
                        beliefAfter = state.beliefAfter,
                        moodBefore = state.moodBefore,
                        moodAfter = state.moodAfter
                    )
                )

                // Build human-readable content for search/FTS
                val content = buildString {
                    appendLine("Situation: ${state.situation}")
                    if (state.emotionsBefore.isNotEmpty()) {
                        appendLine("Emotions: ${state.emotionsBefore.joinToString(", ") { "${it.name} (${it.intensity})" }}")
                    }
                    appendLine("Automatic thoughts: ${state.automaticThoughts}")
                    appendLine("Evidence for: ${state.evidenceFor}")
                    appendLine("Evidence against: ${state.evidenceAgainst}")
                    appendLine("Alternative thought: ${state.alternativeThought}")
                    if (state.selectedTraps.isNotEmpty()) {
                        appendLine("Thinking traps: ${state.selectedTraps.joinToString(", ") { it.displayName }}")
                    }
                }

                val entry = JournalEntryEntity(
                    id = state.entryId ?: 0L,
                    content = content,
                    mood = state.moodAfter,
                    template = "thought_record",
                    entryDate = state.entryDate,
                    structuredData = structuredData
                )

                val savedId = journalRepository.saveEntry(entry)
                val actualId = state.entryId ?: savedId

                // Save emotions (before + after)
                journalRepository.saveEmotions(actualId, state.emotionsBefore, "before")
                journalRepository.saveEmotions(actualId, state.emotionsAfter, "after")

                // Save thinking traps
                journalRepository.saveThinkingTraps(actualId, state.selectedTraps)

                _uiState.update {
                    it.copy(entryId = actualId, isSaving = false, isSaved = true)
                }
                draftStore.clear(draftKey)
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(isSaving = false, errorMessage = "Failed to save: ${e.message}")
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

    fun discardDraft() {
        draftStore.clear(draftKey)
        if (entryId == null) {
            _uiState.value = ThoughtJournalUiState(entryId = null, isLoading = false)
        } else {
            _uiState.update { it.copy(isLoading = true, wasDraftRestored = false) }
            loadEntry(skipDraft = true)
        }
    }
}
