package com.lifepad.app.domain.cbt

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Snapshots of in-progress wizard state, persisted via DraftStore so that
 * screen-off / process-kill never destroys work-in-progress.
 *
 * These mirror their corresponding UiState classes but contain only fields
 * the user has actually typed — no transient loading/error flags.
 */

@Serializable
data class ThoughtWizardDraft(
    val situation: String = "",
    val automaticThoughts: String = "",
    val evidenceFor: String = "",
    val evidenceAgainst: String = "",
    val alternativeThought: String = "",
    val beliefBefore: Int = 50,
    val beliefAfter: Int = 50,
    val moodBefore: Int = 5,
    val moodAfter: Int = 5,
    val emotionsBefore: List<EmotionRating> = emptyList(),
    val emotionsAfter: List<EmotionRating> = emptyList(),
    val selectedTraps: List<String> = emptyList(), // ThinkingTrap.name values
    val entryDate: Long = 0L,
    val currentStep: Int = 0
)

@Serializable
data class ExposureWizardDraft(
    val fearDescription: String = "",
    val avoidanceBehavior: String = "",
    val exposurePlan: String = "",
    val reflection: String = "",
    val sudsBefore: Int = 50,
    val sudsDuring: Int = 50,
    val sudsAfter: Int = 50,
    val moodBefore: Int = 5,
    val moodAfter: Int = 5,
    val emotionsBefore: List<EmotionRating> = emptyList(),
    val emotionsAfter: List<EmotionRating> = emptyList(),
    val entryDate: Long = 0L
)

@Serializable
data class SavoringWizardDraft(
    val experience: String = "",
    val sensoryDetails: String = "",
    val savoring: String = "",
    val mood: Int = 5,
    val entryDate: Long = 0L
)

@Serializable
data class CheckInWizardDraft(
    val mood: Int = 5,
    val energy: Int = 50,
    val stress: Int = 50,
    val notes: String = "",
    val entryDate: Long = 0L
)

@Serializable
data class FoodWizardDraft(
    val meal: String = "",
    val hungerBefore: Int = 50,
    val hungerAfter: Int = 50,
    val moodBefore: Int = 5,
    val moodAfter: Int = 5,
    val reflection: String = "",
    val entryDate: Long = 0L
)

@Serializable
data class GratitudeWizardDraft(
    val itemOne: String = "",
    val itemTwo: String = "",
    val itemThree: String = "",
    val whyItMattered: String = "",
    val whoHelped: String = "",
    val mood: Int = 5,
    val entryDate: Long = 0L
)

@Serializable
data class ReflectionWizardDraft(
    val intention: String = "",
    val highlights: String = "",
    val challenges: String = "",
    val improveTomorrow: String = "",
    val mood: Int = 5,
    val entryDate: Long = 0L
)

@Serializable
data class NoteEditorDraft(
    val title: String = "",
    val content: String = "",
    val folderId: Long? = null,
    val isPinned: Boolean = false,
    val isChecklist: Boolean = false,
    val createdAt: Long = 0L
)

@Serializable
data class TransactionEditorDraft(
    val amount: String = "",
    val description: String = "",
    val type: String = "EXPENSE",
    val categoryId: Long? = null,
    val transactionDate: Long = 0L,
    val linkedEntryId: Long? = null
)

@Serializable
data class JournalEditorDraft(
    val content: String = "",
    val mood: Int = 5,
    val template: String = "free",
    val entryDate: Long = 0L,
    val isPinned: Boolean = false,
    val emotionsBefore: List<EmotionRating> = emptyList(),
    val emotionsAfter: List<EmotionRating> = emptyList()
)

object WizardDraftSerializer {
    @PublishedApi
    internal val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    inline fun <reified T> encode(value: T): String = json.encodeToString(value)
    inline fun <reified T> decode(jsonStr: String): T? {
        if (jsonStr.isBlank()) return null
        return try {
            json.decodeFromString<T>(jsonStr)
        } catch (_: Exception) {
            null
        }
    }
}
