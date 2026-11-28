package com.richardforjoe.oware.game

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.richardforjoe.oware.engine.GameEndReason
import com.richardforjoe.oware.engine.GameOutcome
import com.richardforjoe.oware.engine.GameState
import com.richardforjoe.oware.engine.Move
import com.richardforjoe.oware.engine.MoveError
import com.richardforjoe.oware.engine.MoveException
import com.richardforjoe.oware.engine.MoveResult
import com.richardforjoe.oware.engine.OwareMatch
import com.richardforjoe.oware.engine.Player
import com.richardforjoe.oware.engine.RuleSet

/**
 * One game on one phone, two players taking turns (Pass & Play). The twin of the Pass & Play
 * part of the iOS `GameSession`: the same words for whose turn it is, why a house cannot be
 * played and how the game ended.
 *
 * The game is kept as an [OwareMatch]: the rules and the houses played. The position is that
 * match replayed through the engine, which is also what is saved, so a saved game cannot hold a
 * position the rules do not allow.
 */
class GameSession(match: OwareMatch, private val onChange: (OwareMatch) -> Unit = {}) {
    constructor(rules: RuleSet) : this(OwareMatch(rules = rules))

    var match: OwareMatch by mutableStateOf(match)
        private set

    var state: GameState by mutableStateOf(match.state())
        private set

    /** The move just played, for the board to animate. Null after an undo or a new game. */
    var lastResult: MoveResult? by mutableStateOf(null)
        private set

    /** Why the last tap did nothing, in the words the iOS app uses. Cleared by the next move. */
    var message: String? by mutableStateOf(null)
        private set

    val rules: RuleSet get() = match.rules
    val canUndo: Boolean get() = match.houses.isNotEmpty()

    /** "A to move" or "B to move"; empty once the game is over. */
    val turnText: String
        get() = if (state.isOver) "" else "${state.sideToMove.label} to move"

    /** "A wins", "B wins" or "Draw", with the reason when it is not the usual one. Null while playing. */
    val gameOverTitle: String?
        get() = state.outcome?.let { describe(it) }

    /** South's seeds, then north's. */
    val gameOverScore: String
        get() = "${state.store(Player.South)} – ${state.store(Player.North)}"

    /** Sow from `house` for whoever is to move. Returns what happened, or null if it is refused. */
    fun play(house: Int): MoveResult? {
        if (house !in 0 until GameState.HOUSE_COUNT) return null
        val result = try {
            state.applying(Move(state.sideToMove, house))
        } catch (refused: MoveException) {
            message = explain(refused.error, house)
            return null
        }
        match = match.copy(houses = match.houses + house)
        state = result.state
        lastResult = result
        message = null
        onChange(match)
        return result
    }

    /** Take back the last move. */
    fun undo() {
        if (!canUndo) return
        match = match.copy(houses = match.houses.dropLast(1))
        state = match.state()
        lastResult = null
        message = null
        onChange(match)
    }

    /** A new game with the same rules. The other player starts, as in a rematch. */
    fun playAgain() {
        match = OwareMatch(rules = match.rules, starter = match.starter.opponent, game = match.game + 1)
        state = match.state()
        lastResult = null
        message = null
        onChange(match)
    }

    private fun explain(error: MoveError, house: Int): String? = when (error) {
        MoveError.GameIsOver -> null
        MoveError.NotYourTurn, MoveError.NotYourHouse ->
            if (rules.variant == RuleSet.Variant.NamNam) "That house is theirs this round" else "Not your house"
        MoveError.EmptyHouse -> if (state.houses[house] == 0) "Empty house" else "Not allowed"
        MoveError.MustFeedOpponent -> "You must give the other side seeds"
        MoveError.GrandSlamNotAllowed -> "Not allowed"
    }

    companion object {
        fun describe(outcome: GameOutcome): String = when (outcome) {
            is GameOutcome.Win -> "${outcome.player.label} wins" + reasonSuffix(outcome.reason)
            is GameOutcome.Draw -> "Draw" + reasonSuffix(outcome.reason)
        }

        private fun reasonSuffix(reason: GameEndReason): String = when (reason) {
            GameEndReason.ReachedWinningSeeds, GameEndReason.BoardEmpty -> ""
            GameEndReason.OpponentCouldNotBeFed -> " — no seeds could be given"
            GameEndReason.Repetition -> " — the game went round in circles"
            GameEndReason.NoLegalMoves -> " — no moves left"
            GameEndReason.GrandSlam -> " — grand slam"
            GameEndReason.Agreement -> " — by agreement"
            GameEndReason.Territory -> " — every house is theirs"
            GameEndReason.RoundLimit -> " — on houses held after the last round"
        }
    }
}
