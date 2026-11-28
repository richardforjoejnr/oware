package com.richardforjoe.oware

import com.richardforjoe.oware.engine.RuleSet
import com.richardforjoe.oware.game.Tutorial
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The lesson must be followable on a phone held either way: it names houses (shown on the board)
 * and points at the glowing one, instead of saying "bottom row" or "to the right". The twin of
 * the iOS `LessonClarityTests`.
 */
class LessonClarityTest {
    private val lessons = listOf(RuleSet.Variant.Abapa, RuleSet.Variant.NamNam)

    @Test
    fun `every step that needs a tap points at the glowing house`() {
        for (variant in lessons) {
            for (step in Tutorial.steps(variant)) {
                val move = step.requiredMove ?: continue
                assertTrue("Tap the glowing house, ${move.notation}" in step.prompt, "$variant · ${step.title}: ${step.prompt}")
            }
        }
    }

    @Test
    fun `no step depends on how the phone is held`() {
        val directions = listOf("bottom row", "top row", "to the right", "to the left", "clockwise", "anticlockwise")
        for (variant in lessons) {
            for (step in Tutorial.steps(variant)) {
                val text = (step.prompt + " " + (step.afterText ?: "")).lowercase()
                for (word in directions) assertFalse(word in text, "$variant · ${step.title} says '$word'")
            }
        }
    }

    @Test
    fun `the first step explains the house names and counts`() {
        for (variant in lessons) {
            val first = Tutorial.steps(variant)[0].prompt
            assertTrue("A1 to A6" in first && "B1 to B6" in first, "$variant")
            assertTrue("how many seeds" in first, "$variant: says what the numbers mean")
        }
    }

    /** On iOS this asks `GameSession`; here the lesson's own rules answer (see `Tutorial`). */
    @Test
    fun `tapping a house on a step with nothing to play says how to go on`() {
        val abapa = RuleSet.Variant.Abapa
        fun reason(house: Int, index: Int, stepDone: Boolean? = null): String? {
            val step = Tutorial.steps(abapa)[index]
            return Tutorial.reasonHouseIsBlocked(house, Tutorial.position(step, abapa), index, stepDone ?: Tutorial.startsDone(step), abapa)
        }
        assertEquals("Tap Next to carry on", reason(0, 0)) // Welcome: nothing to play
        assertEquals("Tap Play to start a game", reason(0, Tutorial.steps.size - 1))
        assertEquals("That's A1. Tap the glowing house, A3", reason(0, 1)) // Sowing: A3 is asked for
        assertNull(reason(2, 1), "the glowing house can be played")
        assertEquals("Not your house", reason(7, 1))
        assertEquals("Tap Next to carry on", reason(2, 1, stepDone = true), "played: on to the next step")
        // Feeding: A1 holds a seed but does not reach across; A2 is empty.
        assertEquals("That's A1. Tap the glowing house, A6", reason(0, 5))
        assertEquals("Empty house", reason(1, 5))
    }

    @Test
    fun `each step names itself and glows only until it is played`() {
        assertEquals("Step 1 of 7 · Akwaaba", Tutorial.turnDescription(0, RuleSet.Variant.Abapa))
        assertEquals("Step 2 of 7 · Sowing", Tutorial.turnDescription(1, RuleSet.Variant.Abapa))
        assertEquals("Step 9 of 9 · Winning", Tutorial.turnDescription(8, RuleSet.Variant.NamNam))
        assertNull(Tutorial.turnDescription(7, RuleSet.Variant.Abapa))
        assertNull(Tutorial.turnDescription(-1, RuleSet.Variant.Abapa))

        val sowing = Tutorial.steps[1]
        assertFalse(Tutorial.startsDone(sowing))
        assertEquals(2, Tutorial.highlightedHouse(sowing, stepDone = false))
        assertNull(Tutorial.highlightedHouse(sowing, stepDone = true))
        assertTrue(Tutorial.startsDone(Tutorial.steps[0]))
        assertNull(Tutorial.highlightedHouse(Tutorial.steps[0], stepDone = true))
    }
}
