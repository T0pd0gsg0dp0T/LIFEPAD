package com.lifepad.app.domain.cbt

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class ThinkingTrapTest {

    @Test
    fun allTwelveTraps_haveDisplayNameDescriptionAndExample() {
        val traps = ThinkingTrap.values()
        assertThat(traps.size).isEqualTo(12)

        traps.forEach { trap ->
            assertThat(trap.displayName).isNotEmpty()
            assertThat(trap.description).isNotEmpty()
            assertThat(trap.example).isNotEmpty()
            assertThat(trap.example).contains("\"") // examples are quoted
        }
    }

    @Test
    fun thinkingTrap_orderMatchesExpected() {
        val traps = ThinkingTrap.values()
        assertThat(traps[0]).isEqualTo(ThinkingTrap.ALL_OR_NOTHING)
        assertThat(traps[1]).isEqualTo(ThinkingTrap.OVERGENERALIZATION)
        assertThat(traps[2]).isEqualTo(ThinkingTrap.MENTAL_FILTER)
        assertThat(traps[3]).isEqualTo(ThinkingTrap.DISQUALIFYING_POSITIVE)
        assertThat(traps[4]).isEqualTo(ThinkingTrap.JUMPING_TO_CONCLUSIONS)
        assertThat(traps[5]).isEqualTo(ThinkingTrap.MAGNIFICATION)
        assertThat(traps[6]).isEqualTo(ThinkingTrap.EMOTIONAL_REASONING)
        assertThat(traps[7]).isEqualTo(ThinkingTrap.SHOULD_STATEMENTS)
        assertThat(traps[8]).isEqualTo(ThinkingTrap.LABELING)
        assertThat(traps[9]).isEqualTo(ThinkingTrap.PERSONALIZATION)
        assertThat(traps[10]).isEqualTo(ThinkingTrap.CATASTROPHIZING)
        assertThat(traps[11]).isEqualTo(ThinkingTrap.FORTUNE_TELLING)
    }

    @Test
    fun allOrNothing_displayNameIsCorrect() {
        assertThat(ThinkingTrap.ALL_OR_NOTHING.displayName).isEqualTo("All-or-Nothing Thinking")
    }

    @Test
    fun catastrophizing_exampleShowsWorstCase() {
        assertThat(ThinkingTrap.CATASTROPHIZING.example).contains("completely wrong")
    }

    @Test
    fun fortuneTelling_exampleShowsPrediction() {
        assertThat(ThinkingTrap.FORTUNE_TELLING.example).contains("know")
    }

    @Test
    fun emotionalReasoning_exampleShowsFeelingsAsFacts() {
        assertThat(ThinkingTrap.EMOTIONAL_REASONING.example).contains("feel")
    }

    @Test
    fun labeling_exampleShowsGlobalLabel() {
        assertThat(ThinkingTrap.LABELING.example).contains("loser")
    }

    @Test
    fun shouldStatements_exampleShowsShould() {
        assertThat(ThinkingTrap.SHOULD_STATEMENTS.example).contains("should")
    }
}