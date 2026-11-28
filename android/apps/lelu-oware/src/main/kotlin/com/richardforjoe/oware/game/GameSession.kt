package com.richardforjoe.oware.game

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.richardforjoe.oware.ai.AIPlayer
import com.richardforjoe.oware.ai.Difficulty
import com.richardforjoe.oware.ai.SeededGenerator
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
import kotlin.random.Random

/** A game as it is saved: the match, who is playing whom, and the seed for the computer's slips. */
data class SavedGame(val match: OwareMatch, val mode: GameMode = GameMode.PassAndPlay, val aiSeed: ULong = 0uL)

/**
 * One game on this phone: two players taking turns, or one player against the computer. The twin
 * of the iOS `GameSession` for those two ways of playing: the same words for whose turn it is,
 * why a house cannot be played and how the game ended.
 *
 * The game is kept as an [OwareMatch]: the rules and the houses played. The position is that
 * match replayed through the engine, which is also what is saved, so a saved game cannot hold a
 * position the rules do not allow.
 *
 * The session never starts work by itself. The screen asks [computerMove] off the main thread
 * when [computerToMove] is true and hands the answer to [playComputer], so everything here can be
 * tested without a phone or a clock.
 */
class GameSession(
    saved: SavedGame,
    private val onChange: (SavedGame) -> Unit = {},
    /** Called once when a game is played to its end on this phone (not for a finished game read back). */
    private val onFinished: (GameSession) -> Unit = {},
) {
    constructor(rules: RuleSet, mode: GameMode = GameMode.PassAndPlay) :
        this(SavedGame(OwareMatch(rules = rules), mode, Random.nextLong().toULong()))

    var match: OwareMatch by mutableStateOf(saved.match)
        private set

    var mode: GameMode by mutableStateOf(saved.mode)
        private set

    /** Drawn afresh for each game, so the computer's slips differ from game to game. */
    var aiSeed: ULong = saved.aiSeed
        private set

    var state: GameState by mutableStateOf(saved.match.state())
        private set

    /** The move just played, for the board to animate. Null after an undo or a new game. */
    var lastResult: MoveResult? by mutableStateOf(null)
        private set

    /** Why the last tap did nothing, or a short note, in the words the iOS app uses. */
    var message: String? by mutableStateOf(null)
        private set

    /** True while the computer is choosing its move. */
    var isThinking: Boolean by mutableStateOf(false)

    /** Nyansapo: the house the strong engine suggests, shown for a moment. */
    var hintHouse: Int? by mutableStateOf(null)

    val rules: RuleSet get() = match.rules
    val saved: SavedGame get() = SavedGame(match, mode, aiSeed)

    /** True when a person on this phone is to move. */
    val humanToMove: Boolean get() = !state.isOver && state.sideToMove != mode.aiSide

    /** True when it is the computer's turn. */
    val computerToMove: Boolean get() = !state.isOver && state.sideToMove == mode.aiSide

    /** Against the computer, there is something to take back once you have moved. */
    val canUndo: Boolean
        get() = when (val ai = mode.aiSide) {
            null -> match.houses.isNotEmpty()
            else -> match.houses.isNotEmpty() && positions().dropLast(1).any { it.sideToMove != ai }
        }

    /** Hints are offered when it is your move. */
    val canHint: Boolean get() = humanToMove && !isThinking

    val canChangeDifficulty: Boolean get() = mode is GameMode.VersusAI

    /** Journey: the stars this finished game earned (0 for a loss). */
    val journeyStars: Int? get() = if (mode is GameMode.JourneyMatch && state.isOver) Journey.stars(state) else null

    /** Whose turn it is, in the iOS app's words; how the game ended once it is over. */
    val turnText: String
        get() {
            state.outcome?.let { return describe(it, mode) }
            if (isThinking) return "Thinking…"
            return when (mode) {
                GameMode.PassAndPlay -> "${state.sideToMove.label} to move"
                is GameMode.VersusAI, is GameMode.JourneyMatch -> if (humanToMove) "Your move" else "…"
            }
        }

    /** How the game ended ("You win", "A wins — no moves left"). Null while playing. */
    val gameOverTitle: String?
        get() = state.outcome?.let { describe(it, mode) }

    /** South's seeds, then north's. */
    val gameOverScore: String
        get() = "${state.store(Player.South)} – ${state.store(Player.North)}"

    /** Sow from `house` for the person to move. Returns what happened, or null if it is refused. */
    fun play(house: Int): MoveResult? {
        if (house !in 0 until GameState.HOUSE_COUNT || state.isOver) return null
        if (!humanToMove) return null
        return apply(house, explain = true)
    }

    /**
     * The computer's thinking for the position now, as work to run off the main thread, or null
     * if it is not its turn. The work reads nothing from this session while it runs and changes
     * nothing; pass its answer to [playComputer]. `timeBudgetMs` null searches to the level's full
     * depth whatever the machine's speed (tests).
     */
    fun computerThinking(timeBudgetMs: Long? = mode.aiPlayer?.difficulty?.timeBudgetMs): (() -> Move?)? {
        if (!computerToMove) return null
        val ai = mode.aiPlayer ?: return null
        val position = state
        val seed = aiSeed xor (position.moveNumber.toULong() * 0x9E3779B9uL)
        return { ai.chooseMove(position, SeededGenerator(seed), timeBudgetMs) }
    }

    /** Play the move the computer chose, if the position is still the one it was chosen for. */
    fun playComputer(move: Move): MoveResult? {
        if (!computerToMove || move.player != state.sideToMove) return null
        return apply(move.absoluteIndex, explain = false)
    }

    private fun apply(house: Int, explain: Boolean): MoveResult? {
        val result = try {
            state.applying(Move(state.sideToMove, house))
        } catch (refused: MoveException) {
            if (explain) message = explain(refused.error, house)
            return null
        }
        match = match.copy(houses = match.houses + house)
        state = result.state
        lastResult = result
        message = null
        hintHouse = null
        onChange(saved)
        if (result.state.isOver) onFinished(this)
        return result
    }

    /**
     * Take back a move. Against the computer, its replies go too: back to a position where it is
     * your turn (in Nam-Nam the computer can move twice running).
     */
    fun undo() {
        if (!canUndo) return
        val ai = mode.aiSide
        val before = positions()
        var keep = match.houses.size - 1
        if (ai != null) while (keep > 0 && before[keep].sideToMove == ai) keep -= 1
        match = match.copy(houses = match.houses.take(keep))
        state = match.state()
        lastResult = null
        message = null
        hintHouse = null
        isThinking = false
        onChange(saved)
    }

    /** A new game with the same rules. In Pass & Play the other player starts, as in a rematch. */
    fun playAgain() {
        val starter = if (mode == GameMode.PassAndPlay) match.starter.opponent else match.starter
        match = OwareMatch(rules = match.rules, starter = starter, game = match.game + 1)
        aiSeed = Random.nextLong().toULong()
        state = match.state()
        lastResult = null
        message = null
        hintHouse = null
        isThinking = false
        onChange(saved)
    }

    /** Start another game in `mode` with the same rules (the next Journey opponent, say). You open. */
    fun newGame(mode: GameMode) {
        this.mode = mode
        match = OwareMatch(rules = match.rules, game = 1)
        aiSeed = Random.nextLong().toULong()
        state = match.state()
        lastResult = null
        message = null
        hintHouse = null
        isThinking = false
        onChange(saved)
    }

    /** Change the computer's level in the middle of a game. The position is kept. */
    fun changeDifficulty(difficulty: Difficulty) {
        val current = mode as? GameMode.VersusAI ?: return
        mode = current.copy(difficulty = difficulty)
        isThinking = false
        message = "Now playing against ${difficulty.displayName}"
        onChange(saved)
    }

    /**
     * Nyansapo: the strong engine's suggestion for the position now, as work to run off the main
     * thread, or null when no hint is on offer. Show the answer with [showHint].
     */
    fun hintThinking(): (() -> Move?)? {
        if (!canHint) return null
        val position = state
        return { AIPlayer.analyse(position, depth = 8, timeBudgetMs = 900)?.move }
    }

    /** Light the suggested house, if the position is still the one it was found for. */
    fun showHint(move: Move, forState: GameState) {
        if (state == forState && humanToMove) hintHouse = move.absoluteIndex
    }

    /** The position before each move: index 0 is the opening, index n the position after n moves. */
    private fun positions(): List<GameState> {
        var position = GameState.initial(rules = match.rules, sideToMove = match.starter)
        val out = mutableListOf(position)
        for (house in match.houses) {
            position = position.applying(Move(position.sideToMove, house)).state
            out += position
        }
        return out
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
        fun describe(outcome: GameOutcome, mode: GameMode = GameMode.PassAndPlay): String = when (outcome) {
            is GameOutcome.Win -> {
                val who = when (mode) {
                    GameMode.PassAndPlay -> "${outcome.player.label} wins"
                    is GameMode.VersusAI, is GameMode.JourneyMatch -> if (outcome.player == mode.humanSide) "You win" else "You lose"
                }
                who + reasonSuffix(outcome.reason)
            }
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
