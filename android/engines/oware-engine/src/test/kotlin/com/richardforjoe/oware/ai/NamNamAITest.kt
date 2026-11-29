package com.richardforjoe.oware.ai

import com.richardforjoe.oware.engine.GameState
import com.richardforjoe.oware.engine.Move
import com.richardforjoe.oware.engine.Player
import com.richardforjoe.oware.engine.RuleSet
import com.richardforjoe.oware.engine.territory
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/** The computer player under Nam-Nam: the twin of the Swift `NamNamAITests`, with the same positions. */
class NamNamAITest {
    /** Swift: `keyIncludesTerritory`. */
    @Test
    fun `different territory never shares a search-cache key`() {
        val a = GameState.of(List(12) { 4 }, rules = RuleSet.namNam)
        val b = GameState.of(List(12) { 4 }, rules = RuleSet.namNam, territory = territory(southHouses = 7))
        assertNotEquals(PositionKey.of(a), PositionKey.of(b))
    }

    /** Swift: `evaluationSteadyAcrossRoundEnd`. */
    @Test
    fun `a player who is ahead stays clearly ahead across the round reset`() {
        // South (41 won) cannot feed North, so sowing A1 ends the round: South keeps its seed,
        // 41–7 becomes eleven houses to one, and the board is refilled for round 2.
        val start = GameState.of(listOf(1, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0), stores = listOf(40, 7), rules = RuleSet.namNam)
        val before = Evaluation.score(start, Player.South, EvaluationWeights.balanced)
        val s = start.applying(Move(Player.South, 0)).state
        assertEquals(2, s.round)
        assertFalse(s.isOver)
        assertEquals(11, s.housesOf(Player.South).size)
        val after = Evaluation.score(s, Player.South, EvaluationWeights.balanced)
        assertTrue(before > 3_000)
        assertTrue(after > 3_000, "the lead must survive the reset (before $before, after $after)")
        assertTrue(abs(after - before) < before / 4)
    }

    /** Swift: `endsWinningRound`. */
    @Test
    fun `the AI ends a round it is winning rather than playing on`() {
        // A1 drops its seed on A2 (3 → 4): South takes that four, only four seeds remain, so South
        // takes them too and the round ends 44–4. A2 instead plays on with the round still open.
        val s = GameState.of(listOf(1, 3, 0, 0, 0, 0, 1, 1, 1, 1, 0, 0), stores = listOf(36, 4), rules = RuleSet.namNam)
        val ending = s.applying(Move(Player.South, 0)).state
        assertEquals(2, ending.round)
        assertEquals(44, ending.roundHistory.last().southSeeds)
        for (depth in listOf(1, 2, 4)) {
            assertEquals(Move(Player.South, 0), AIPlayer.analyse(s, depth)?.move, "depth $depth")
        }
    }

    /** Swift: `selfPlay`. The slips are this engine's own; what is asked of the games is the same. */
    @Test
    fun `AI-versus-AI Nam-Nam games finish with 48 seeds accounted for`() {
        for (seed in 0uL until 3uL) {
            var s = GameState.initial(rules = RuleSet.namNam)
            val south = AIPlayer(Difficulty.Beginner)
            val north = AIPlayer(Difficulty.Learner)
            var plies = 0
            while (!s.isOver && plies < 3_000) {
                val ai = if (s.sideToMove == Player.South) south else north
                val move = ai.chooseMove(s, seed + plies.toULong()) ?: break
                s = s.applying(move).state
                assertEquals(48, s.totalSeeds)
                plies += 1
            }
            assertTrue(s.isOver)
        }
    }
}
