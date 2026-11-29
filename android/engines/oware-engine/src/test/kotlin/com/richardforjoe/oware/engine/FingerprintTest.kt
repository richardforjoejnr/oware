package com.richardforjoe.oware.engine

import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * A short code for a position, the same on every phone and every platform, so two phones can
 * check they hold the same game. The twin of the Swift `FingerprintTests`. (Every fingerprint in
 * shared/vectors/oware is checked as well, by `RulesVectorTest`.)
 */
class FingerprintTest {
    /** Swift: `theSameGameGivesTheSameFingerprint`. */
    @Test
    fun `the same game gives the same fingerprint`() {
        val mine = OwareMatch(rules = RuleSet.namNam, starter = Player.North, houses = listOf(7, 2, 9)).state().fingerprint
        val theirs = OwareMatch(rules = RuleSet.namNam, starter = Player.North, houses = listOf(7, 2, 9)).state().fingerprint
        assertEquals(mine, theirs, "another phone replaying the same moves")
    }

    /**
     * Swift: `theFingerprintOfTheOpeningIsPinned`. If this changes, two versions of the app (or an
     * iPhone and an Android phone) can no longer check each other's games.
     */
    @Test
    fun `the fingerprint of the opening is pinned`() {
        assertEquals(GameState.initial(rules = RuleSet.abapa).fingerprint, GameState.initial(rules = RuleSet.abapa).fingerprint)
        assertEquals(16, GameState.initial(rules = RuleSet.abapa).fingerprint.length)
        assertEquals("2de35c20d63699b4", GameState.initial(rules = RuleSet.abapa).fingerprint)
    }

    /** Swift: `anyDifferenceChangesIt`. */
    @Test
    fun `any difference changes it`() {
        val base = GameState.initial(rules = RuleSet.abapa)
        fun houses(change: (MutableList<Int>) -> Unit) = base.houses.toMutableList().also(change)
        val changes = listOf(
            base.copy(houses = houses { it[3] += 1; it[4] -= 1 }),
            base.copy(sideToMove = Player.North),
            base.copy(stores = listOf(1, 0), houses = houses { it[0] -= 1 }),
            base.copy(round = 2),
            base.copy(territory = base.territory.toMutableList().also { it[5] = Player.North }),
            base.copy(outcome = GameOutcome.Win(Player.South, GameEndReason.Agreement)),
            base.copy(moveNumber = 1),
            GameState.initial(rules = RuleSet.namNam),
        )
        val prints = (changes.map { it.fingerprint } + base.fingerprint).toSet()
        assertEquals(changes.size + 1, prints.size)
    }
}
