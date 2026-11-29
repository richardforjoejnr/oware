package com.richardforjoe.oware.ai

import com.richardforjoe.oware.engine.GameState
import com.richardforjoe.oware.engine.Move
import com.richardforjoe.oware.engine.Player
import com.richardforjoe.oware.engine.move
import com.richardforjoe.oware.engine.position
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * The computer player: the twin of the Swift `AIPlayerTests`, test for test, with the same
 * positions. Which move a slip picks is each engine's own business (shared/vectors/oware/README.md),
 * so where a Swift test plays games with slips in them, the games here are other games and what
 * is asked of them is the same.
 */
class AIPlayerTest {
    /** Swift: `captureInOne`. */
    @Test
    fun `finds a capture in one at every level above Beginner`() {
        // A6 (1 seed) makes B1 = 3 → capture. No other house ends on a 2 or 3.
        val state = position(a = listOf(4, 4, 5, 4, 4, 1), b = listOf(2, 4, 4, 4, 4, 4))
        for (level in Difficulty.entries.filter { it >= Difficulty.Learner }) {
            assertEquals(move("A6"), AIPlayer(level).analyse(state)?.move, "level $level")
        }
    }

    /** Swift: `biggerChain`. */
    @Test
    fun `prefers the bigger capture chain`() {
        // A6 (4) sows B1..B4 → 2,3,3,2 = 10 seeds. A5 (1) makes A6 = 5: nothing.
        val state = position(a = listOf(4, 4, 4, 4, 1, 4), b = listOf(1, 2, 2, 1, 4, 4))
        val analysis = assertNotNull(AIPlayer.analyse(state, depth = 2))
        assertEquals(move("A6"), analysis.move)
        assertTrue(analysis.score > 0)
    }

    /** Swift: `seesWin`. */
    @Test
    fun `sees a mate-in-one - reaching 25 wins`() {
        val state = position(a = listOf(4, 4, 5, 4, 4, 1), b = listOf(1, 4, 4, 4, 4, 4), stores = listOf(23, 0))
        val analysis = assertNotNull(AIPlayer.analyse(state, depth = 3))
        assertEquals(move("A6"), analysis.move)
        assertTrue(analysis.score >= Evaluation.WIN_SCORE - 64)
    }

    /** Swift: `avoidsBlunder`. */
    @Test
    fun `avoids handing the opponent an immediate capture when it can`() {
        // A1 holds 1 seed and north's B6 (1) or B3 (4) would make it 2 and capture it.
        // Only moving A1 itself (→ A2 = 6) is safe; every other move loses those 2 seeds.
        val state = position(a = listOf(1, 5, 5, 5, 5, 5), b = listOf(4, 4, 4, 4, 4, 1))
        assertEquals(move("A1"), AIPlayer.analyse(state, depth = 2)?.move)
    }

    /** Swift: `alwaysLegal`. Forty whole games at a level that slips four moves in ten. */
    @Test
    fun `never returns an illegal move over many random positions`() {
        val rng = SeededGenerator(7uL)
        val ai = AIPlayer(Difficulty.Learner)
        repeat(40) {
            var state = GameState.initial()
            while (!state.isOver) {
                val move = assertNotNull(ai.chooseMove(state, rng, ai.difficulty.timeBudgetMs))
                assertTrue(state.isLegal(move), "$move is not legal\n$state")
                state = state.applying(move).state
            }
        }
    }

    /** Swift: `deterministic`. */
    @Test
    fun `deterministic for the same seed`() {
        val ai = AIPlayer(Difficulty.Beginner)
        val state = GameState.initial()
        // More than the one seed Swift tries, so that both a slip and a searched move are among them.
        for (seed in listOf(99uL, 1uL, 2uL, 3uL, 4uL, 5uL)) {
            val a = SeededGenerator(seed)
            val b = SeededGenerator(seed)
            // No clock: with one, how deep the search gets, and so the move, would depend on how busy the machine is.
            assertEquals(ai.chooseMove(state, a, null), ai.chooseMove(state, b, null), "seed $seed")
        }
    }

    /** Swift: `seedVariesGames`. */
    @Test
    fun `the per-game seed decides the slips - same seed, same game, other seeds vary`() {
        val ai = AIPlayer(Difficulty.Beginner)
        fun game(seed: ULong): List<Move> {
            var state = GameState.initial()
            val moves = mutableListOf<Move>()
            while (!state.isOver && moves.size < 30) {
                val move = ai.chooseMove(state, seed) ?: break
                assertTrue(state.isLegal(move), "a slip is a legal move too: $move\n$state")
                state = state.applying(move).state
                moves += move
            }
            return moves
        }
        assertEquals(game(42uL), game(42uL))
        val openings = (0uL until 12uL).map { game(it * 0x9E3779B97F4A7C15uL) }.toSet()
        assertTrue(openings.size > 6, "different seeds should give different games: ${openings.size}")
    }

    /** Swift: `timeBudget`. */
    @Test
    fun `respects its time budget`() {
        val started = System.nanoTime()
        AIPlayer.analyse(GameState.initial(), depth = 40, timeBudgetMs = 150)
        val millis = (System.nanoTime() - started) / 1_000_000
        // A guard against the search ignoring its clock (forty moves ahead would take hours), not a
        // stopwatch: a busy machine may be seconds late noticing 150 ms have passed.
        assertTrue(millis < 20_000, "took $millis ms")
    }

    /**
     * Swift: `strongBeatsBeginner`: eight games, the stronger level to win at least six. The slips
     * are this engine's own, so these are not the eight games Swift plays.
     */
    @Test
    fun `Strong beats Beginner comfortably`() {
        val rng = SeededGenerator(2024uL)
        val strong = AIPlayer(Difficulty.Strong)
        val beginner = AIPlayer(Difficulty.Beginner)
        var strongWins = 0
        val games = 8
        for (g in 0 until games) {
            var state = GameState.initial()
            val strongSide = if (g % 2 == 0) Player.South else Player.North
            while (!state.isOver) {
                val ai = if (state.sideToMove == strongSide) strong else beginner
                // No clock, so the same eight games are played on any machine, however busy.
                state = state.applying(assertNotNull(ai.chooseMove(state, rng, null))).state
            }
            if (state.outcome?.winner == strongSide) strongWins += 1
        }
        assertTrue(strongWins >= games * 3 / 4, "strong won $strongWins/$games")
    }

    /** Swift: `keys`. */
    @Test
    fun `position keys distinguish sides and houses`() {
        val a = PositionKey.of(GameState.initial())
        val flipped = GameState.initial().copy(sideToMove = Player.North)
        assertNotEquals(a, PositionKey.of(flipped))
        val moved = GameState.initial().copy(houses = listOf(3, 4, 4, 4, 4, 4, 4, 4, 4, 4, 4, 4))
        assertNotEquals(a, PositionKey.of(moved))
    }
}
