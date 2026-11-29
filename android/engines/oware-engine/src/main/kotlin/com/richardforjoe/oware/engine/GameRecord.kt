package com.richardforjoe.oware.engine

/**
 * A full game: starting rules plus the move list, replayable to any point. Notation is a
 * space-separated list such as "A3 B1 A6 B4". The twin of `GameRecord.swift`.
 */
data class GameRecord(
    val rules: RuleSet = RuleSet.abapa,
    val moves: List<Move> = emptyList(),
    val endedByAgreement: Boolean = false,
) {
    val notation: String get() = moves.joinToString(" ") { it.notation }

    /**
     * Replay the first `upTo` moves (all by default). Throws [MoveException] on the first illegal
     * move. Notation names the house; the mover is whoever is to move (Nam-Nam territory crosses rows).
     */
    fun replay(upTo: Int? = null): GameState {
        val count = upTo ?: moves.size
        var state = GameState.initial(rules = rules)
        for (move in moves.take(count)) state = state.applying(Move(state.sideToMove, move.absoluteIndex)).state
        if (endedByAgreement && count >= moves.size) state = state.endingByAgreement().first
        return state
    }

    /** Every intermediate state, index 0 being the initial position. */
    fun states(): List<GameState> {
        var state = GameState.initial(rules = rules)
        val out = mutableListOf(state)
        for (move in moves) {
            state = state.applying(Move(state.sideToMove, move.absoluteIndex)).state
            out += state
        }
        return out
    }

    companion object {
        /** Parse a notation string. Null if any token is invalid. */
        fun fromNotation(notation: String, rules: RuleSet = RuleSet.abapa): GameRecord? {
            val moves = notation.split(Regex("\\s+")).filter { it.isNotEmpty() }.map { Move.fromNotation(it) ?: return null }
            return GameRecord(rules, moves)
        }
    }
}
