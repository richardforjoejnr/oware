package com.richardforjoe.oware.ai

import com.richardforjoe.oware.engine.GameEndReason
import com.richardforjoe.oware.engine.GameState
import com.richardforjoe.oware.engine.Move
import com.richardforjoe.oware.engine.MoveException
import com.richardforjoe.oware.engine.Player
import com.richardforjoe.oware.engine.RuleSet
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** Result of analysing a position. */
data class MoveAnalysis(
    val move: Move,
    /** Score from the side to move's point of view (see [Evaluation]). */
    val score: Int,
    val depth: Int,
    val nodes: Int,
    val principalVariation: List<Move>,
)

/** Compact transposition-table key: 12 houses × 6 bits, side to move, territory, round and stores. */
internal data class PositionKey(val lo: Long, val hi: Long) {
    companion object {
        fun of(state: GameState): PositionKey {
            var lo = 0L
            var hi = 0L
            for (i in 0 until 6) lo = lo or ((state.houses[i] and 0x3F).toLong() shl (6 * i))
            for (i in 6 until 12) hi = hi or ((state.houses[i] and 0x3F).toLong() shl (6 * (i - 6)))
            hi = hi or (state.sideToMove.rawValue.toLong() shl 40)
            // Nam-Nam: the same seeds mean different things with different territory or round.
            var owners = 0L
            for (i in 0 until 12) if (state.territory[i] == Player.North) owners = owners or (1L shl i)
            hi = hi or (owners shl 41)
            hi = hi or (min(max(state.round, 0), 31).toLong() shl 53)
            // Stores matter for terminal detection at the win threshold.
            lo = lo or ((state.stores[0] and 0x3F).toLong() shl 40)
            lo = lo or ((state.stores[1] and 0x3F).toLong() shl 48)
            return PositionKey(lo, hi)
        }
    }
}

/**
 * Iterative-deepening alpha-beta (negamax) search with a transposition table and captures-first
 * move ordering. Deterministic for a given position and depth. The twin of `Search.swift`, step
 * for step: `ai.json` checks that both look at the same number of positions.
 */
internal class Searcher(private val weights: EvaluationWeights, private val deadlineNanos: Long?) {
    private enum class Bound { Exact, Lower, Upper }
    private class Entry(val depth: Int, val score: Int, val bound: Bound, val best: Move?)
    private class Child(val move: Move, val next: GameState, val order: Int)

    var nodes = 0
        private set
    private val table = HashMap<PositionKey, Entry>()
    private var aborted = false

    /**
     * Set when a score below the current node came from a repetition. Such scores depend on the
     * moves that led here (the key does not include the position history), so they are not cached.
     */
    private var sawRepetition = false

    private companion object {
        // Win and loss scores count plies from the root; in the table they count from the stored
        // node, so an entry reused at another depth still prefers the quicker win.
        const val WIN_THRESHOLD = Evaluation.WIN_SCORE - 1_000
        fun toTable(score: Int, ply: Int): Int = if (score >= WIN_THRESHOLD) score + ply else if (score <= -WIN_THRESHOLD) score - ply else score
        fun fromTable(score: Int, ply: Int): Int = if (score >= WIN_THRESHOLD) score - ply else if (score <= -WIN_THRESHOLD) score + ply else score
    }

    /**
     * Search to increasing depths until `maxDepth` or the deadline. Always returns the best move
     * from the deepest completed iteration.
     */
    fun search(root: GameState, maxDepth: Int): MoveAnalysis? {
        val moves = root.legalMoves()
        if (moves.isEmpty()) return null
        if (moves.size == 1) return MoveAnalysis(moves[0], 0, 0, 0, listOf(moves[0]))

        var best: MoveAnalysis? = null
        val rootOrder = orderedChildren(root).toMutableList()
        if (rootOrder.isEmpty()) return null
        for (depth in 1..max(1, maxDepth)) {
            aborted = false
            // An explicit root loop, so the chosen move never depends on a table entry that a
            // shallower re-visit of the root position could have overwritten.
            var alpha = -Evaluation.WIN_SCORE * 2
            val beta = Evaluation.WIN_SCORE * 2
            var bestMove: Move? = null
            var bestScore = 0
            for (child in rootOrder) {
                val score = childScore(child.next, root, depth - 1, 1, alpha, beta)
                if (aborted) break
                if (bestMove == null || score > bestScore) {
                    bestMove = child.move
                    bestScore = score
                }
                alpha = max(alpha, score)
            }
            if (aborted) break
            val found = bestMove ?: break
            best = MoveAnalysis(found, bestScore, depth, nodes, principalVariation(root, found, depth))
            // Search the previous best first next iteration.
            val index = rootOrder.indexOfFirst { it.move == found }
            if (index > 0) {
                val first = rootOrder[0]
                rootOrder[0] = rootOrder[index]
                rootOrder[index] = first
            }
            // Stop early on a forced win or loss.
            if (abs(bestScore) >= Evaluation.WIN_SCORE - 64) break
        }
        return best ?: MoveAnalysis(rootOrder[0].move, 0, 0, nodes, emptyList())
    }

    /** Negamax value of `state` to `depth` plies with a full window, sharing this searcher's table. */
    fun valueOf(state: GameState, depth: Int): Int = negamax(state, depth, 0, -Evaluation.WIN_SCORE * 2, Evaluation.WIN_SCORE * 2)

    /** Score of `next` (reached by a move from `parent`) from the parent's side to move. */
    private fun childScore(next: GameState, parent: GameState, depth: Int, ply: Int, alpha: Int, beta: Int): Int {
        if (next.isOver) {
            if (next.outcome?.reason == GameEndReason.Repetition || endedRoundByRepetition(next, parent)) sawRepetition = true
            // Terminal: evaluate from the mover's point of view.
            return Evaluation.score(next, parent.sideToMove, weights, ply)
        }
        if (endedRoundByRepetition(next, parent)) sawRepetition = true
        // Nam-Nam can give the same player another move; only negate when the turn passes.
        if (next.sideToMove == parent.sideToMove) return negamax(next, depth, ply, alpha, beta)
        return -negamax(next, depth, ply, -beta, -alpha)
    }

    /**
     * Nam-Nam: whether the move from `parent` may have ended the round on a repetition. The state
     * does not record why a round ended, so this is conservative.
     */
    private fun endedRoundByRepetition(next: GameState, parent: GameState): Boolean {
        if (parent.rules.variant != RuleSet.Variant.NamNam || next.roundHistory.size <= parent.roundHistory.size) return false
        val limit = parent.rules.repetitionLimit
        return parent.positionCounts.values.any { it >= limit - 1 }
    }

    private fun negamax(state: GameState, depth: Int, ply: Int, alphaIn: Int, betaIn: Int): Int {
        nodes += 1
        // Every node applies each of its moves, so check the clock often.
        if (nodes and 63 == 0 && deadlineNanos != null && System.nanoTime() >= deadlineNanos) {
            aborted = true
            return 0
        }
        if (state.isOver || depth == 0) return Evaluation.score(state, state.sideToMove, weights, ply)

        val key = PositionKey.of(state)
        var alpha = alphaIn
        var beta = betaIn
        val cached = table[key]
        if (cached != null && cached.depth >= depth) {
            val score = fromTable(cached.score, ply)
            when (cached.bound) {
                Bound.Exact -> return score
                Bound.Lower -> alpha = max(alpha, score)
                Bound.Upper -> beta = min(beta, score)
            }
            if (alpha >= beta) return score
        }

        val children = orderedChildren(state).toMutableList()
        // A hand-built position can be stuck without being marked over; score it as it stands.
        if (children.isEmpty()) return Evaluation.score(state, state.sideToMove, weights, ply)
        val hint = cached?.best
        if (hint != null) {
            val index = children.indexOfFirst { it.move == hint }
            if (index > 0) {
                val first = children[0]
                children[0] = children[index]
                children[index] = first
            }
        }

        val outerRepetition = sawRepetition
        sawRepetition = false
        val originalAlpha = alpha
        var bestScore = Int.MIN_VALUE
        var bestMove: Move? = null
        for (child in children) {
            val score = childScore(child.next, state, depth - 1, ply + 1, alpha, beta)
            if (aborted) return 0
            if (score > bestScore) {
                bestScore = score
                bestMove = child.move
            }
            alpha = max(alpha, score)
            if (alpha >= beta) break
        }
        val historyDependent = sawRepetition
        sawRepetition = outerRepetition || historyDependent

        val bound = if (bestScore <= originalAlpha) Bound.Upper else if (bestScore >= beta) Bound.Lower else Bound.Exact
        if (!historyDependent) {
            val existing = table[key]
            // Keep the deeper result.
            if (existing == null || existing.depth <= depth) table[key] = Entry(depth, toTable(bestScore, ply), bound, bestMove)
        }
        return bestScore
    }

    /**
     * Legal moves with the positions they lead to, ordered by seeds the mover gains (most first),
     * then by fewest seeds left in the house sown from. Moves that tie keep the order of the
     * houses: the sort is stable, which the Swift search relies on too.
     */
    private fun orderedChildren(state: GameState): List<Child> =
        state.legalMoves().mapNotNull { move ->
            val next = try {
                state.applying(move).state
            } catch (_: MoveException) {
                return@mapNotNull null
            }
            val gained = next.store(move.player) - state.store(move.player)
            Child(move, next, gained * 10 - next.houses[move.absoluteIndex])
        }.sortedByDescending { it.order }

    private fun principalVariation(root: GameState, first: Move, maxLength: Int): List<Move> {
        var state = try {
            root.applying(first).state
        } catch (_: MoveException) {
            return listOf(first)
        }
        val line = mutableListOf(first)
        val seen = hashSetOf(PositionKey.of(root))
        while (line.size < maxLength && !state.isOver) {
            val key = PositionKey.of(state)
            if (key in seen) break
            val move = table[key]?.best ?: break
            seen += key
            line += move
            state = try {
                state.applying(move).state
            } catch (_: MoveException) {
                break
            }
        }
        return line
    }
}

/** A computer opponent. */
data class AIPlayer(val difficulty: Difficulty = Difficulty.Player, val personality: Personality = Personality.balanced) {
    /**
     * Pick a move for the side to move, or null if the game is over. Heavy: call it off the main
     * thread. Honours the level's time budget and depth. `seed` should differ from game to game;
     * the move number is mixed in so each move of a game rolls afresh.
     */
    fun chooseMove(state: GameState, seed: ULong = 0uL): Move? =
        chooseMove(state, SeededGenerator(seed xor (state.moveNumber.toULong() * 0x9E3779B9uL)), difficulty.timeBudgetMs)

    /** `timeBudgetMs` null searches to the full depth whatever the machine's speed. */
    fun chooseMove(state: GameState, random: SeededGenerator, timeBudgetMs: Long?): Move? {
        val moves = state.legalMoves()
        if (moves.isEmpty()) return null
        if (moves.size == 1) return moves[0]
        // The slips. Which move a slip picks is this engine's own business: the Swift engine uses
        // Swift's random functions here, and nothing needs the two to slip alike.
        if (difficulty.blunderRate > 0 && random.nextUnit() < difficulty.blunderRate) return moves[random.below(moves.size)]
        return analyse(state, difficulty.maxDepth, timeBudgetMs, personality.weights)?.move ?: moves[0]
    }

    /** Full analysis of the position at this level (used for hints). */
    fun analyse(state: GameState): MoveAnalysis? = analyse(state, difficulty.maxDepth, difficulty.timeBudgetMs, personality.weights)

    companion object {
        /** Analysis with explicit limits, independent of level. No time budget: the answer depends only on the position. */
        fun analyse(state: GameState, depth: Int, timeBudgetMs: Long? = null, weights: EvaluationWeights = EvaluationWeights.balanced): MoveAnalysis? {
            val deadline = timeBudgetMs?.let { System.nanoTime() + it * 1_000_000 }
            return Searcher(weights, deadline).search(state, depth)
        }

        /** Plain value of a position to a depth, for tests that compare the search with one that has no table. */
        internal fun valueOf(state: GameState, depth: Int, weights: EvaluationWeights = EvaluationWeights.balanced): Int =
            Searcher(weights, null).valueOf(state, depth)
    }
}
