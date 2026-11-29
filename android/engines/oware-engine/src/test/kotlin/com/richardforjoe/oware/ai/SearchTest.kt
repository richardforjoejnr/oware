package com.richardforjoe.oware.ai

import com.richardforjoe.oware.engine.GameEndReason
import com.richardforjoe.oware.engine.GameOutcome
import com.richardforjoe.oware.engine.GameState
import com.richardforjoe.oware.engine.MoveException
import com.richardforjoe.oware.engine.Player
import com.richardforjoe.oware.engine.RuleSet
import kotlin.math.abs
import kotlin.math.max
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Checks the transposition table against a search that has none. The twin of the Swift
 * `SearchTests`, test for test. The positions are found the way Swift finds them, by seeded
 * random play; Swift picks each move with its own `randomElement`, so they are other positions.
 */
class SearchTest {
    companion object {
        /** Plain negamax: no pruning, no table, same scoring conventions as `Searcher`. */
        fun plain(state: GameState, depth: Int, ply: Int = 0, weights: EvaluationWeights = EvaluationWeights.balanced): Int {
            if (state.isOver || depth == 0) return Evaluation.score(state, state.sideToMove, weights, ply)
            var best = Int.MIN_VALUE
            for (move in state.legalMoves()) {
                val next = try {
                    state.applying(move).state
                } catch (_: MoveException) {
                    continue
                }
                val score = when {
                    next.isOver -> Evaluation.score(next, state.sideToMove, weights, ply + 1)
                    next.sideToMove == state.sideToMove -> plain(next, depth - 1, ply + 1, weights)
                    else -> -plain(next, depth - 1, ply + 1, weights)
                }
                best = max(best, score)
            }
            return if (best == Int.MIN_VALUE) Evaluation.score(state, state.sideToMove, weights, ply) else best
        }

        /**
         * Mid-game positions from seeded random play, plus Abapa endgames near the winning line so
         * that forced wins (ply-relative scores) are in reach of the search.
         */
        val cases: List<GameState> by lazy { positions() }

        private fun positions(): List<GameState> {
            val rng = SeededGenerator(2026uL)
            val out = mutableListOf<GameState>()
            for (rules in listOf(RuleSet.abapa, RuleSet.namNam)) {
                repeat(5) {
                    var s = GameState.initial(rules = rules)
                    val plies = 10 + (rng.next() % 30uL).toInt()
                    for (i in 0 until plies) {
                        val moves = s.legalMoves()
                        if (moves.isEmpty()) break
                        s = s.applying(moves[rng.below(moves.size)]).state
                    }
                    if (!s.isOver) out += s
                }
            }
            // Abapa endgames with a forced win or loss 2–4 plies away (not an immediate win), so
            // ply-relative win scores are stored in the table and read back at other plies.
            var forced = 0
            while (forced < 8) {
                var s = GameState.initial()
                while (!s.isOver) {
                    val moves = s.legalMoves()
                    if (moves.isEmpty()) break
                    s = s.applying(moves[rng.below(moves.size)]).state
                    if (!s.isOver && max(s.stores[0], s.stores[1]) >= 18 && s.legalMoves().size > 1 &&
                        abs(plain(s, depth = 1)) < Evaluation.WIN_SCORE - 64 &&
                        abs(plain(s, depth = 4)) >= Evaluation.WIN_SCORE - 64
                    ) {
                        out += s
                        forced += 1
                        break
                    }
                }
            }
            return out
        }
    }

    /** Swift: `tableMatchesPlainSearch`. */
    @Test
    fun `iterative deepening with the table scores the root exactly like a plain search`() {
        val positions = cases
        assertTrue(positions.size >= 15, "${positions.size} positions")
        var forcedResults = 0
        for (state in positions) {
            val analysis = AIPlayer.analyse(state, depth = 4) ?: continue
            if (analysis.depth <= 0) continue
            if (abs(analysis.score) >= Evaluation.WIN_SCORE - 64) forcedResults += 1
            assertEquals(plain(state, analysis.depth), analysis.score, "$state")
        }
        assertTrue(forcedResults >= 8, "some positions should hold a forced win or loss: $forcedResults")
    }

    /** Swift: `sharedTableMatchesPlainSearch`. */
    @Test
    fun `a table shared across searches of related positions still gives exact values`() {
        val searcher = Searcher(EvaluationWeights.balanced, null)
        for (state in cases) {
            for (depth in 1..3) {
                assertEquals(plain(state, depth), searcher.valueOf(state, depth), "depth $depth\n$state")
            }
            // Children re-use entries stored while searching the parent at other plies.
            for (move in state.legalMoves()) {
                val next = state.applying(move).state
                if (next.isOver) continue
                assertEquals(plain(next, 2), searcher.valueOf(next, 2), "$next")
            }
        }
    }

    /** Swift: `repetitionScoresAreNotCached`. */
    @Test
    fun `a score that came from a repetition is not reused for the same houses with a fresh history`() {
        // One seed each chasing round the board: the feeding rule forces every move, so play
        // cycles until the position repeats and each side keeps its seed — North then wins 23–25.
        // (A new searcher each step: the cycle is 12 plies, and a shared table would legitimately
        // answer from deeper entries, which a fixed-depth plain search cannot match.)
        var late = GameState.of(listOf(0, 0, 0, 0, 0, 1, 0, 0, 0, 0, 0, 1), stores = listOf(22, 24))
        var checked = 0
        var historyMattered = 0
        while (!late.isOver) {
            val fresh = GameState.of(late.houses, stores = late.stores, sideToMove = late.sideToMove)
            val searcher = Searcher(EvaluationWeights.balanced, null)
            assertEquals(plain(late, 6), searcher.valueOf(late, 6))   // may see the repetition coming
            if (plain(late, 6) != plain(fresh, 6)) historyMattered += 1
            assertEquals(plain(fresh, 6), searcher.valueOf(fresh, 6), "$fresh")
            checked += 1
            late = late.applying(late.legalMoves()[0]).state
        }
        assertEquals(GameOutcome.Win(Player.North, GameEndReason.Repetition), late.outcome)
        assertTrue(checked > 12 && historyMattered > 3, "checked $checked, history mattered $historyMattered")
    }

    /** Swift: `stuckPosition`. */
    @Test
    fun `a stuck position that is not marked over is scored, not crashed on`() {
        // South has nothing to sow, but nothing marked the game over (hand-built, not reached by play).
        val stuck = GameState.of(listOf(0, 0, 0, 0, 0, 0, 4, 4, 4, 4, 4, 4), stores = listOf(12, 12))
        assertTrue(stuck.legalMoves().isEmpty())
        assertFalse(stuck.isOver)
        val searcher = Searcher(EvaluationWeights.balanced, null)
        assertEquals(Evaluation.score(stuck, Player.South, EvaluationWeights.balanced), searcher.valueOf(stuck, 3))
        assertNull(AIPlayer.analyse(stuck, depth = 3))
        assertNull(AIPlayer(Difficulty.Grandmaster).chooseMove(stuck))
    }
}
