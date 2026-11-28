package com.richardforjoe.oware.engine

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * What a move would do, without playing it. The twin of the Swift `MovePreviewTests`, with the
 * same positions. (`RuleInvariantTest` checks the preview against the move at every move of
 * hundreds of random games, under Nam-Nam too.)
 */
class MovePreviewTest {
    /** Swift: `preview`. */
    @Test
    fun `preview reports path, landing house and captures without changing the state`() {
        val state = position(a = listOf(0, 0, 0, 0, 0, 4), b = listOf(1, 2, 2, 1, 4, 4))
        val p = assertNotNull(state.preview(move("A6")))
        assertEquals(listOf(6, 7, 8, 9), p.path)
        assertEquals(9, p.landingHouse)
        assertEquals(listOf(9, 8, 7, 6), p.captures)
        assertEquals(10, p.capturedSeeds)
        assertFalse(p.grandSlamForfeited)
        assertEquals(4, state.houses[5])
        // More than the Swift test asks: the rest of what a preview says.
        assertEquals(move("A6"), p.move)
        assertEquals(listOf(0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 4, 4), p.resultingHouses)
    }

    /** Swift: `grandSlam`. */
    @Test
    fun `preview flags a forfeited grand slam and shows no captures`() {
        val state = position(a = listOf(0, 0, 0, 0, 0, 3), b = listOf(1, 1, 2, 0, 0, 0))
        val p = assertNotNull(state.preview(move("A6")))
        assertTrue(p.grandSlamForfeited)
        assertTrue(p.captures.isEmpty())
        assertEquals(0, p.capturedSeeds)
        assertEquals(listOf(0, 0, 0, 0, 0, 0, 2, 2, 3, 0, 0, 0), p.resultingHouses)
    }

    /** Swift: `nils`. */
    @Test
    fun `preview is null for empty houses, the wrong side, or a finished game`() {
        val state = position(a = listOf(0, 4, 4, 4, 4, 4), b = listOf(4, 4, 4, 4, 4, 4))
        assertNull(state.preview(move("A1")))
        assertNull(state.preview(move("B1")))
        assertNull(state.copy(outcome = GameOutcome.Draw(GameEndReason.Agreement)).preview(move("A2")))
    }
}
