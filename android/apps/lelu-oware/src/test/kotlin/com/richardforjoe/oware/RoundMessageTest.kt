package com.richardforjoe.oware

import com.richardforjoe.oware.ai.Difficulty
import com.richardforjoe.oware.engine.Player
import com.richardforjoe.oware.engine.RoundResult
import com.richardforjoe.oware.game.GameMode
import com.richardforjoe.oware.game.GameSession
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * The words after a Nam-Nam round say what happened to your houses, measured against the round
 * before. The twin of the iOS `RoundMessageTests`.
 */
class RoundMessageTest {
    private val vsAI = GameMode.VersusAI(Difficulty.Beginner, humanPlays = Player.South)
    private fun r(n: Int, s: Int, sh: Int) = RoundResult(round = n, southSeeds = s, northSeeds = 48 - s, southHouses = sh, northHouses = 12 - sh)

    @Test
    fun `gaining one house`() {
        assertEquals("Round 1: you 28, them 20 — you gain 1 house, now 7", GameSession.describe(r(1, 28, 7), previous = null, mode = vsAI))
    }

    @Test
    fun `gaining two houses`() {
        assertEquals("Round 1: you 32, them 16 — you gain 2 houses, now 8", GameSession.describe(r(1, 32, 8), previous = null, mode = vsAI))
    }

    /** The case that looks like a bug: a won round that costs a house. The words say why. */
    @Test
    fun `winning the round but losing a house`() {
        assertEquals(
            "Round 2: you 26, them 22 — 8 houses need 32 seeds: now 7",
            GameSession.describe(r(2, 26, 7), previous = r(1, 32, 8), mode = vsAI),
        )
    }

    @Test
    fun `losing the round but gaining houses`() {
        assertEquals(
            "Round 3: you 20, them 28 — 3 houses need only 12: now 5",
            GameSession.describe(r(3, 20, 5), previous = r(2, 12, 3), mode = vsAI),
        )
    }

    @Test
    fun `losing the round and houses`() {
        assertEquals("Round 2: you 20, them 28 — you lose 2 houses, now 5", GameSession.describe(r(2, 20, 5), previous = r(1, 28, 7), mode = vsAI))
    }

    @Test
    fun `keeping houses`() {
        assertEquals("Round 2: you 28, them 20 — you keep 7 houses", GameSession.describe(r(2, 28, 7), previous = r(1, 28, 7), mode = vsAI))
    }

    @Test
    fun `Pass and Play`() {
        assertEquals("Round 2: A 20, B 28 — B takes 2 houses. A 5, B 7", GameSession.describe(r(2, 20, 5), previous = r(1, 28, 7), mode = GameMode.PassAndPlay))
    }

    /** Not in the iOS tests: you play North (a game finished against the computer after two phones), so "you" is North. */
    @Test
    fun `the words are about your side, whichever it is`() {
        val north = GameMode.VersusAI(Difficulty.Beginner, humanPlays = Player.North)
        assertEquals("Round 1: you 20, them 28 — you lose 1 house, now 5", GameSession.describe(r(1, 28, 7), previous = null, mode = north))
    }
}
