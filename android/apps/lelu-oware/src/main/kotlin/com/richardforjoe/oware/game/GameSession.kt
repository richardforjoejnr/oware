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
import com.richardforjoe.oware.engine.MoveEvent
import com.richardforjoe.oware.engine.MoveException
import com.richardforjoe.oware.engine.MoveResult
import com.richardforjoe.oware.engine.OwareMatch
import com.richardforjoe.oware.engine.Player
import com.richardforjoe.oware.engine.RoundResult
import com.richardforjoe.oware.engine.RuleSet
import com.richardforjoe.matchkit.Refusal
import com.richardforjoe.matchkit.RoomEvent
import com.richardforjoe.oware.engine.OwareIntent
import com.richardforjoe.oware.game.online.MatchLink
import com.richardforjoe.oware.game.online.OnlineSave
import com.richardforjoe.oware.game.online.OnlineSaves
import com.richardforjoe.oware.game.online.OwareTable
import com.richardforjoe.oware.game.online.RemoteGame
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.random.Random

/**
 * A game as it is saved: the match, who is playing whom, and the seed for the computer's slips.
 *
 * `stops` are the times both players agreed to stop (Stop here and count, End this round): each
 * is how many moves had been played when they did. A match holds only the houses played, and two
 * phones never stop this way, so the stops are kept beside it.
 */
data class SavedGame(
    val match: OwareMatch,
    val mode: GameMode = GameMode.PassAndPlay,
    val aiSeed: ULong = 0uL,
    val stops: List<Int> = emptyList(),
) {
    /**
     * The position at the opening and after each move and each stop, replayed through the rules.
     * Throws (`MoveException`, `IllegalArgumentException`) if the rules do not allow the game.
     */
    fun positions(): List<GameState> {
        var position = GameState.initial(rules = match.rules, sideToMove = match.starter)
        val out = mutableListOf(position)
        for (ply in 0..match.houses.size) {
            repeat(stops.count { it == ply }) {
                position = position.endingByAgreement().first
                out += position
            }
            if (ply < match.houses.size) {
                position = position.applying(Move(position.sideToMove, match.houses[ply])).state
                out += position
            }
        }
        return out
    }

    /** The position now: the last of [positions], lost by whoever resigned. */
    fun state(): GameState {
        val last = positions().last()
        val loser = match.resignedBy
        return if (loser != null && !last.isOver) last.copy(outcome = GameOutcome.Win(loser.opponent, GameEndReason.Agreement)) else last
    }
}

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

    /** When both players agreed to stop, as `SavedGame.stops`. */
    var stops: List<Int> = saved.stops
        private set

    var state: GameState by mutableStateOf(saved.state())
        private set

    /** Set once this game's result has been told to `onFinished`; cleared when a new game starts. */
    private var resultRecorded = state.isOver

    /** Nam-Nam: what the round just ended did to the houses, for the screen to show for a few seconds. */
    var roundMessage: String? by mutableStateOf(null)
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
    val saved: SavedGame get() = SavedGame(match, mode, aiSeed, stops)

    /** True when a person on this phone is to move. */
    val humanToMove: Boolean
        get() {
            // Two phones: not before both are ready, not while the other phone is reconnecting (the
            // move could be lost), and not while the board has moves still to show.
            if (mode is GameMode.Remote && (!isStarted || isReconnecting || isBehind)) return false
            return !state.isOver && state.sideToMove != mode.otherSide
        }

    /** True when it is the computer's turn. */
    val computerToMove: Boolean get() = !state.isOver && state.sideToMove == mode.aiSide

    /** Against the computer, there is something to take back once you have moved. */
    val canUndo: Boolean
        get() {
            // No undo on two phones.
            if (mode is GameMode.Remote) return false
            val before = positions()
            if (before.size < 2) return false
            val ai = mode.aiSide ?: return true
            return before.dropLast(1).any { it.sideToMove != ai }
        }

    /** Hints are offered when it is your move. Never on two phones. */
    val canHint: Boolean get() = humanToMove && !isThinking && mode !is GameMode.Remote

    val canChangeDifficulty: Boolean get() = mode is GameMode.VersusAI

    /** Journey: the stars this finished game earned (0 for a loss). */
    val journeyStars: Int? get() = if (mode is GameMode.JourneyMatch && state.isOver) Journey.stars(state) else null

    /** Whose turn it is, in the iOS app's words; how the game ended once it is over. */
    val turnText: String
        get() {
            state.outcome?.let { return describe(it, mode) }
            if (isThinking) return "Thinking…"
            return when (val mode = mode) {
                GameMode.PassAndPlay -> "${state.sideToMove.label} to move"
                is GameMode.VersusAI, is GameMode.JourneyMatch -> if (humanToMove) "Your move" else "…"
                is GameMode.Remote -> when {
                    isOutOfStep -> "Update Lelu Oware on both phones"
                    !isStarted -> "Waiting for the other player…"
                    humanToMove -> "Your turn"
                    state.sideToMove == mode.game.mySide -> "…"
                    else -> "${mode.game.opponentName}'s turn"
                }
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
        if (mode is GameMode.Remote) return playRemote(house)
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
        noteRound(result.events, result.state)
        onChange(saved)
        if (result.state.isOver) finish()
        return result
    }

    /** Nam-Nam: a round ended in these events, so say what it did to the houses. */
    private fun noteRound(events: List<MoveEvent>, after: GameState) {
        val round = events.filterIsInstance<MoveEvent.RoundOver>().lastOrNull()?.result ?: return
        roundMessage = describe(round, after.roundHistory.dropLast(1).lastOrNull(), mode)
    }

    /**
     * The game has ended: tell `onFinished`, once per game. Undoing past the end and finishing
     * again is the same game and is not told twice, as on iOS (`recordResult`).
     */
    private fun finish() {
        if (resultRecorded) return
        resultRecorded = true
        onFinished(this)
    }

    /**
     * Take back a move (or a stop both players agreed to). Against the computer, its replies go
     * too: back to a position where it is your turn (in Nam-Nam the computer can move twice
     * running). A resignation is taken back with the move before it, as on iOS.
     */
    fun undo() {
        if (!canUndo) return
        val ai = mode.aiSide
        val before = positions()
        var keep = before.size - 2
        if (ai != null) while (keep > 0 && before[keep].sideToMove == ai) keep -= 1
        // What was done, in order: a house sown from, or null for a stop.
        val done = buildList {
            for (ply in 0..match.houses.size) {
                repeat(stops.count { it == ply }) { add(null) }
                if (ply < match.houses.size) add(match.houses[ply])
            }
        }.take(keep)
        stops = done.indices.filter { done[it] == null }.map { index -> done.take(index).count { it != null } }
        match = match.copy(houses = done.filterNotNull(), resignedBy = null)
        state = saved.state()
        lastResult = null
        message = null
        hintHouse = null
        isThinking = false
        onChange(saved)
    }

    /** A new game with the same rules. In Pass & Play the other player starts, as in a rematch. */
    fun playAgain() {
        // On two phones another game is a rematch, which both players ask for.
        if (mode is GameMode.Remote) return
        val starter = if (mode == GameMode.PassAndPlay) match.starter.opponent else match.starter
        match = OwareMatch(rules = match.rules, starter = starter, game = match.game + 1)
        stops = emptyList()
        resultRecorded = false
        roundMessage = null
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
        leaveRemote()
        this.mode = mode
        match = OwareMatch(rules = match.rules, game = 1)
        stops = emptyList()
        resultRecorded = false
        roundMessage = null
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

    // region Two phones (the twin of "Two phones" in the iOS GameSession)

    /** The other phone, in a `Remote` game. */
    var link: MatchLink? by mutableStateOf(null)
        private set

    /** Nothing heard from the other phone for a while. */
    var isReconnecting: Boolean by mutableStateOf(false)
        private set

    /** The other phone has been gone long enough to ask: the player may finish against the computer. */
    var offersComputer: Boolean by mutableStateOf(false)
        private set

    /** The other phone has left or been lost: no rematch. */
    var opponentGone: Boolean by mutableStateOf(false)
        private set

    /** The other player left on purpose (not a lost connection). */
    var opponentLeft: Boolean by mutableStateOf(false)
        private set

    /** Both phones hold the same opening and are ready; until then nobody moves. */
    var isStarted: Boolean by mutableStateOf(false)
        private set

    /** The phones replayed the opening differently (different versions of the game). */
    var isOutOfStep: Boolean by mutableStateOf(false)
        private set

    /** Who has asked for another game after this one. */
    var rematchAsked: Set<Player> by mutableStateOf(emptySet())
        private set

    /** Who said not now to the last request, and whose request lapsed unanswered. */
    var rematchDeclinedBy: Player? by mutableStateOf(null)
        private set
    var rematchLapsedFor: Player? by mutableStateOf(null)
        private set

    /**
     * Online: the game is kept here after every snapshot, so it survives the app closing
     * (docs/ONLINE_PLAY.md §5). Null in tests that do not ask for it.
     */
    var onlineSaves: OnlineSaves? = null

    /** Online: the game is no longer there to go back to (it expired, or was closed). */
    var gameEnded: Boolean by mutableStateOf(false)
        private set

    /** The speed both phones sow at (the slower of the two); null when this phone plays alone. */
    var sharedPace: Double? by mutableStateOf(null)
        private set

    /** The joining phone: why the creator's phone said no. */
    var refusal: Refusal? by mutableStateOf(null)
        private set

    /** The latest match from the phone in charge. The board shows `match`, and catches up with this. */
    private var latestMatch: OwareMatch? by mutableStateOf(null)

    /** The joining phone: the match with this phone's own move, sown here before the phone in charge has answered. */
    private var aheadMatch: OwareMatch? = null

    /** The joining phone: the match as the phone in charge last sent it. */
    private var hostMatch: OwareMatch? = null
    private var unanswered: Job? = null

    /**
     * The joining phone: the link broke while a move sown here was unanswered. If the phone in
     * charge turns out not to have it, it is sent again.
     */
    private var askAgain = false

    /** The joining phone: how long a move sown here waits for its answer before it is taken back. */
    var unansweredMoveWaitMs: Long = 8_000

    /**
     * A screen is showing this game and sows one move at a time: it calls [showNext] when the
     * board has caught up. Without a screen (tests, the app on Home) every move is taken at once.
     */
    var boardKeepsPace: Boolean = false
        set(value) {
            field = value
            if (!value) sync()
        }

    val remoteGame: RemoteGame? get() = mode.remoteGame

    /**
     * The row nearest the player: on two phones whoever joined plays North, so their board is
     * turned round (`BoardView(bottomSide = …)`). The colours stay: gold made the game, red joined.
     */
    val bottomSide: Player get() = remoteGame?.mySide ?: Player.South

    /** A short name for whoever the person on this phone is playing, as on iOS. */
    val opponentName: String
        get() = when (val mode = mode) {
            is GameMode.VersusAI -> mode.difficulty.displayName
            GameMode.PassAndPlay -> if (state.sideToMove == Player.South) "B" else "A"
            is GameMode.JourneyMatch -> mode.journeyOpponent?.name ?: "Journey"
            is GameMode.Remote -> mode.game.opponentName
        }

    /** The phone in charge has sent moves the board has not shown yet. */
    val isBehind: Boolean get() = mode is GameMode.Remote && latestMatch.let { it != null && it != match }

    /** The game on two phones is over and this phone has not yet asked for another. */
    val canAskRematch: Boolean
        get() {
            val game = remoteGame ?: return false
            if (link == null || !state.isOver) return false
            return !opponentGone && !isReconnecting && game.mySide !in rematchAsked
        }

    /** The other player has asked for another game and is still there: Rematch or Not now. */
    val canAnswerRematch: Boolean get() = canAskRematch && remoteGame?.mySide?.opponent in rematchAsked

    /** "Kofi wants a rematch", while there is a request to answer. */
    val rematchRequest: String? get() = if (canAnswerRematch) "$opponentName wants a rematch" else null

    /** What became of this phone's last request for a rematch, for the player who made it. */
    val rematchNote: String?
        get() {
            val game = remoteGame ?: return null
            if (!state.isOver || rematchAsked.isNotEmpty()) return null
            return rematchNote(rematchDeclinedBy, rematchLapsedFor, game.mySide, opponentName)
        }

    /** Online, after a long silence: the other player's seat is kept, so waiting on is a choice. */
    val keepsSeatWhileWaiting: Boolean get() = link?.room?.timing?.keepsSeats ?: false

    /** Asked what to do about the silence, Keep waiting is one of the answers. */
    val canKeepWaiting: Boolean get() = offersComputer && keepsSeatWhileWaiting && !opponentLeft && !gameEnded

    /**
     * A game in progress that a player may end (resign or agree to stop). The screen also waits
     * until the seeds have stopped moving: the result would be drawn under the move.
     */
    val canEndGame: Boolean get() = (mode.isResumable || (mode is GameMode.Remote && isStarted)) && !state.isOver

    /** Stopping by agreement needs both players at one board; on two phones there is Resign. */
    val canAgreeToStop: Boolean get() = mode.isResumable && canEndGame

    /**
     * `player` resigns (otherwise: you against the computer, or whoever is to move in Pass &
     * Play). Resigning ends the whole game (in Nam-Nam, not just the round): the other side wins.
     * On two phones you resign, and the other player wins on both.
     */
    fun resign(player: Player? = null) {
        if (!canEndGame) return
        if (mode is GameMode.Remote) {
            val link = link ?: return
            link.scope.launch { link.send(OwareIntent.Resign) }
            return
        }
        val loser = player ?: mode.aiSide?.opponent ?: state.sideToMove
        match = match.copy(resignedBy = loser)
        state = state.copy(outcome = GameOutcome.Win(loser.opponent, GameEndReason.Agreement))
        lastResult = null
        message = null
        hintHouse = null
        isThinking = false
        onChange(saved)
        finish()
    }

    /**
     * Both sides stop here and each keeps the seeds on their own side. Abapa: the game ends and
     * the scores decide it. Nam-Nam: the round ends and houses are shared out as usual.
     */
    fun agreeToStop() {
        if (!canAgreeToStop) return
        val (ended, events) = state.endingByAgreement()
        stops = stops + match.houses.size
        state = ended
        noteRound(events, ended)
        lastResult = null
        message = null
        hintHouse = null
        isThinking = false
        onChange(saved)
        if (ended.isOver) finish()
    }

    /**
     * A house tapped in a game on two phones. The phone in charge decides. On that phone that is
     * at once. On the joining phone the answer takes a moment, so the move is sown here now and
     * the snapshot confirms it; the engine on this phone has already found it legal.
     */
    private fun playRemote(house: Int): MoveResult? {
        val link = link ?: return null
        val result = try {
            state.applying(Move(state.sideToMove, house))
        } catch (refused: MoveException) {
            message = explain(refused.error, house)
            return null
        }
        // The turn the move is for, so a copy that arrives late is not played as another move.
        val ply = (latestMatch ?: link.table?.match)?.houses?.size
        var sown: MoveResult? = null
        if (!link.isHost && aheadMatch == null && match == latestMatch) {
            val ahead = match.copy(houses = match.houses + house)
            aheadMatch = ahead
            latestMatch = ahead
            sync()
            waitForAnswer(ahead)
            sown = result
        }
        link.scope.launch { link.send(OwareIntent.Play(house, ply)) }
        return sown
    }

    /**
     * Shows the game on the other end of `link`: the phone in charge decides every move, and
     * its snapshots are played on this board like the computer's moves.
     */
    fun startRemote(link: MatchLink, via: RemoteGame.Via = RemoteGame.Via.Online) {
        leaveRemote()
        this.link = link
        mode = GameMode.Remote(RemoteGame(link.mySide ?: if (link.isHost) Player.South else Player.North, link.opponentName ?: "", via))
        settleAhead()
        val table = link.table
        table?.match?.let { match = it }
        stops = emptyList()
        roundMessage = null
        latestMatch = match
        hostMatch = match
        state = runCatching { match.state() }.getOrDefault(state)
        lastResult = null
        message = null
        hintHouse = null
        isThinking = false
        // Back in a saved game, the other phone has not been heard from yet.
        val theirSeat = if (link.room.mySeat == 0) 1 else 0
        isReconnecting = link.room.seats[theirSeat]?.isReconnecting ?: false
        offersComputer = false
        opponentGone = false
        opponentLeft = false
        gameEnded = false
        takeTable(table)
        refusal = null
        link.onEvent = ::handle
        // The snapshot that started the game came before this session had the link.
        keepOnlineGame()
    }

    private fun takeTable(table: OwareTable?) {
        isStarted = table?.isStarted ?: false
        isOutOfStep = table?.isOutOfStep ?: false
        rematchAsked = table?.rematchAsked ?: emptySet()
        rematchDeclinedBy = table?.rematchDeclinedBy
        rematchLapsedFor = table?.rematchLapsedFor
        sharedPace = table?.sharedPace
    }

    /**
     * A game on two phones is under way and the other player is there: not one to walk out of
     * unasked. Reconnecting, gone, finished or not yet started, there is nobody to interrupt.
     */
    val isPlayingWithSomeone: Boolean get() = link != null && isStarted && !state.isOver && !isReconnecting && !opponentGone

    /** Asks for another game once this one is over; it starts when both have asked. */
    fun requestRematch() {
        val link = link ?: return
        if (mode !is GameMode.Remote || !state.isOver) return
        link.scope.launch { link.send(OwareIntent.Rematch) }
    }

    /** Not now, to the other player's request for another game. They are told, and may ask again. */
    fun declineRematch() {
        val link = link ?: return
        if (!canAnswerRematch) return
        link.scope.launch { link.declineRematch() }
    }

    /**
     * Online, asked what to do after a long silence: keep waiting. The seat is the other
     * player's still, and the question comes again if they stay away.
     */
    fun keepWaiting() {
        if (!canKeepWaiting) return
        offersComputer = false
        opponentGone = false
        isReconnecting = true
    }

    /**
     * Online: the game cannot be gone back to (the relay no longer has it). Nothing to wait for:
     * the player may carry on against the computer, or leave.
     */
    fun onlineGameEnded() {
        if (link == null || remoteGame?.via != RemoteGame.Via.Online) return
        onlineSaves?.clear()
        gameEnded = true
        isReconnecting = false
        opponentGone = true
        offersComputer = !state.isOver
    }

    /** Online: keeps the game as it now stands, or removes it once there is nothing to come back to. */
    private fun keepOnlineGame() {
        val saves = onlineSaves ?: return
        val link = link ?: return
        val game = remoteGame ?: return
        val table = link.table ?: return
        if (game.via != RemoteGame.Via.Online) return
        val isOver = runCatching { table.match.state().isOver }.getOrDefault(true)
        if (!table.isStarted || isOver) {
            // Finished (a rematch is saved when it starts). Before the start there is nothing yet.
            if (table.isStarted || table.isOutOfStep) saves.clear()
            return
        }
        val relay = link.relaySeat?.invoke() ?: return
        val room = link.room.save ?: return
        saves.save(OnlineSave(relay, room, table, game.opponentName))
    }

    /** The other phone has gone: carry on from this position against the computer, as an ordinary game. */
    fun finishAgainstComputer(difficulty: Difficulty = Difficulty.Player) {
        val game = remoteGame ?: return
        if (!offersComputer) return
        if (game.via == RemoteGame.Via.Online) onlineSaves?.clear()
        link?.stop()
        link = null
        settleAhead()
        latestMatch = null
        hostMatch = null
        mode = GameMode.VersusAI(difficulty, humanPlays = game.mySide)
        sharedPace = null
        offersComputer = false
        isReconnecting = false
        isStarted = false
        rematchAsked = emptySet()
        aiSeed = Random.nextLong().toULong()
        lastResult = null
        message = null
        onChange(saved)
    }

    /** Leaves the game on two phones, saying goodbye to the other phone. */
    fun leaveNearbyGame() {
        if (link == null) return
        offersComputer = false
        isReconnecting = false
        isStarted = false
        leaveRemote()
    }

    private fun leaveRemote() {
        sharedPace = null
        settleAhead()
        latestMatch = null
        hostMatch = null
        val link = link ?: return
        // Leaving an online game for good: it is not kept for later.
        if (remoteGame?.via == RemoteGame.Via.Online) onlineSaves?.clear()
        this.link = null
        link.onEvent = null
        link.scope.launch { link.leave() }
    }

    private fun handle(event: RoomEvent<OwareTable>) {
        val link = link ?: return
        if (mode !is GameMode.Remote) return
        val mySeat = link.room.mySeat
        when (event) {
            is RoomEvent.Seated -> {
                link.mySide?.let { mode = GameMode.Remote(RemoteGame(it, link.opponentName ?: "", remoteGame?.via ?: RemoteGame.Via.Online)) }
                keepOnlineGame()
            }
            is RoomEvent.Snapshot -> {
                takeTable(event.match)
                take(event.match.match)
                sync()
                keepOnlineGame()
            }
            is RoomEvent.Reconnecting -> {
                if (event.seat != mySeat) isReconnecting = true
                if (aheadMatch != null) askAgain = true
            }
            is RoomEvent.Back -> {
                if (event.seat != mySeat) {
                    isReconnecting = false
                    // Online the seat was kept through a long silence: the game is on again.
                    if (!opponentLeft && !gameEnded) {
                        opponentGone = false
                        offersComputer = false
                    }
                }
                // Back with the phone in charge, whose match may be just as it was: no snapshot follows then.
                sendAgainIfLost()
                keepOnlineGame()
            }
            is RoomEvent.SeatLost -> {
                if (event.seat == mySeat) return
                isReconnecting = false
                opponentGone = true
                offersComputer = !state.isOver
            }
            is RoomEvent.Left -> {
                if (event.seat == mySeat) return
                isReconnecting = false
                opponentGone = true
                opponentLeft = true
                offersComputer = !state.isOver
                // Nobody to carry on with.
                if (remoteGame?.via == RemoteGame.Via.Online) onlineSaves?.clear()
            }
            is RoomEvent.Refused -> refusal = event.refusal
            is RoomEvent.JoinRequest -> {
                // Once the game is under way nobody new is let in, including a player who left and
                // came back to the old invitation. They are told, not left waiting.
                if (isStarted) link.scope.launch { link.room.turnAway(event.peer) }
            }
        }
    }

    /**
     * The match from the phone in charge becomes the one to show, unless this phone is a move
     * ahead of it: then that copy is the game before the move, on its way to being answered.
     */
    private fun take(match: OwareMatch) {
        hostMatch = match
        val ahead = aheadMatch
        if (ahead != null) {
            val sameGame = match.matchID == ahead.matchID && match.resignedBy == null
            if (sameGame && match.houses.size < ahead.houses.size && ahead.houses.subList(0, match.houses.size) == match.houses) {
                sendAgainIfLost()
                return
            }
            settleAhead()
        }
        latestMatch = match
    }

    /**
     * The phone in charge is back and still has the game before this phone's move: the move was
     * lost with the connection. Send it again; the board already shows it. If it had the move
     * after all, the second asking is for a turn already played (`ply`) and is refused.
     */
    private fun sendAgainIfLost() {
        val link = link ?: return
        val ahead = aheadMatch ?: return
        val host = hostMatch ?: return
        val house = ahead.houses.lastOrNull() ?: return
        if (!askAgain || host.matchID != ahead.matchID || host.houses.size != ahead.houses.size - 1) return
        askAgain = false
        waitForAnswer(ahead)
        link.scope.launch { link.send(OwareIntent.Play(house, ahead.houses.size - 1)) }
    }

    private fun settleAhead() {
        aheadMatch = null
        askAgain = false
        unanswered?.cancel()
        unanswered = null
    }

    /** The move sown here was never answered (it was lost on the way): back to the game as the phone in charge has it. */
    private fun waitForAnswer(ahead: OwareMatch) {
        unanswered?.cancel()
        val wait = unansweredMoveWaitMs
        unanswered = link?.scope?.launch {
            delay(wait)
            if (aheadMatch != ahead) return@launch
            aheadMatch = null
            unanswered = null
            latestMatch = hostMatch ?: return@launch
            sync()
        }
    }

    /** Without a screen keeping pace, the board takes everything the phone in charge has sent. */
    private fun sync() {
        if (boardKeepsPace) return
        while (showNext()) {
            // One step at a time until the board is up to date.
        }
    }

    /**
     * Shows the next thing the phone in charge sent: one more move of the same game, sown as it
     * was played, or the match as it stands (a resignation, a rematch, catching up after
     * rejoining). False when the board is up to date.
     */
    fun showNext(): Boolean {
        if (mode !is GameMode.Remote) return false
        val target = latestMatch ?: return false
        if (target == match) return false
        val shown = match.houses.size
        val further = target.matchID == match.matchID && !state.isOver && target.houses.size > shown && target.houses.subList(0, shown) == match.houses
        if (further) {
            val house = target.houses[shown]
            val result = try {
                state.applying(Move(state.sideToMove, house))
            } catch (_: MoveException) {
                null
            }
            if (result != null) {
                match = if (shown + 1 == target.houses.size && target.resignedBy == null) target else match.copy(houses = match.houses + house)
                state = result.state
                lastResult = result
                message = null
                noteRound(result.events, result.state)
                return true
            }
        }
        state = runCatching { target.state() }.getOrDefault(state)
        match = target
        lastResult = null
        message = null
        hintHouse = null
        roundMessage = null
        return true
    }

    // endregion

    /** The position at the opening and after each move and each stop (`SavedGame.positions`). */
    private fun positions(): List<GameState> = saved.positions()

    /** TalkBack's way of looking ahead: where the last seed from `house` lands and what it takes. Null if it cannot be sown. */
    fun previewDescription(house: Int): String? {
        if (house !in 0 until GameState.HOUSE_COUNT) return null
        return state.preview(Move(state.owner(house), house))?.let { previewDescription(it) }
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
        /** What the player who asked for a rematch is told when it did not happen. */
        fun rematchNote(declinedBy: Player?, lapsedFor: Player?, mySide: Player, opponentName: String): String? = when {
            declinedBy == mySide.opponent -> "$opponentName said not now"
            lapsedFor == mySide -> "$opponentName did not answer. You can ask again."
            else -> null
        }

        fun describe(outcome: GameOutcome, mode: GameMode = GameMode.PassAndPlay): String = when (outcome) {
            is GameOutcome.Win -> {
                val who = when (mode) {
                    GameMode.PassAndPlay -> "${outcome.player.label} wins"
                    is GameMode.VersusAI, is GameMode.JourneyMatch -> if (outcome.player == mode.humanSide) "You win" else "You lose"
                    is GameMode.Remote -> if (outcome.player == mode.game.mySide) "You win" else "You lose"
                }
                who + reasonSuffix(outcome.reason)
            }
            is GameOutcome.Draw -> "Draw" + reasonSuffix(outcome.reason)
        }

        /**
         * What TalkBack says once a move has finished on the board: who played where, what was
         * taken, how a round or the game ended, and whose turn it is. The iOS app's words.
         */
        fun announcement(move: Move, events: List<MoveEvent>, after: GameState, mode: GameMode, opponentName: String): String {
            fun name(player: Player): String = when {
                mode == GameMode.PassAndPlay -> player.label
                player == mode.otherSide -> opponentName
                else -> "You"
            }
            val taken = IntArray(2)
            for (event in events) if (event is MoveEvent.Capture) taken[event.by.rawValue] += event.seeds
            val mover = move.player
            val parts = mutableListOf("${name(mover)} played ${move.notation}")
            if (taken[mover.rawValue] > 0) parts[0] += " and took ${taken[mover.rawValue]} seeds"
            if (taken[mover.opponent.rawValue] > 0) parts += "${name(mover.opponent)} got ${taken[mover.opponent.rawValue]}"
            events.filterIsInstance<MoveEvent.RoundOver>().lastOrNull()?.let {
                parts += describe(it.result, after.roundHistory.dropLast(1).lastOrNull(), mode)
            }
            val outcome = after.outcome
            when {
                outcome != null -> parts += describe(outcome, mode)
                mode is GameMode.VersusAI || mode is GameMode.JourneyMatch -> if (after.sideToMove != mode.aiSide) parts += "Your move"
                mode == GameMode.PassAndPlay -> parts += "${after.sideToMove.label} to move"
                mode is GameMode.Remote -> parts += if (after.sideToMove == mode.game.mySide) "Your move" else "${mode.game.opponentName}'s turn"
            }
            return parts.joinToString(". ") + "."
        }

        /** Spoken for the "Preview this move" action. */
        fun previewDescription(preview: MovePreview): String {
            val landing = Move(preview.move.player, preview.landingHouse).notation
            val taking = if (preview.capturedSeeds > 0) "takes ${preview.capturedSeeds} seeds" else "takes nothing"
            val forfeit = if (preview.grandSlamForfeited) ", but the grand slam is forfeited" else ""
            return "${preview.move.notation}: last seed lands in $landing, $taking$forfeit."
        }

        /**
         * "Round 1: you 28, them 20 — you gain 1 house, now 7". The round's seeds and what they
         * did to the houses, measured against the round before: houses are refilled from each
         * round's seeds, so winning a round can still cost a house.
         */
        fun describe(round: RoundResult, previous: RoundResult?, mode: GameMode): String {
            fun houses(result: RoundResult?, player: Player): Int = when {
                result == null -> 6
                player == Player.South -> result.southHouses
                else -> result.northHouses
            }
            fun change(n: Int) = "${abs(n)} house${if (abs(n) == 1) "" else "s"}"
            if (mode == GameMode.PassAndPlay) {
                val before = houses(previous, Player.South)
                val after = houses(round, Player.South)
                val moved = after - before
                val what = if (moved == 0) "houses stay as they were" else if (moved > 0) "A takes ${change(moved)}" else "B takes ${change(moved)}"
                return "Round ${round.round}: A ${round.southSeeds}, B ${round.northSeeds} — $what. A $after, B ${12 - after}"
            }
            val you = mode.otherSide?.opponent ?: Player.South
            val mine = if (you == Player.South) round.southSeeds else round.northSeeds
            val theirs = if (you == Player.South) round.northSeeds else round.southSeeds
            val before = houses(previous, you)
            val after = houses(round, you)
            val moved = after - before
            val what = when {
                // Houses come from this round's seeds, four each: winning the round is not enough to
                // keep them all. Say why, or a won round that costs a house looks like a mistake.
                moved < 0 && mine > theirs -> "$before houses need ${before * 4} seeds: now $after"
                moved > 0 && mine < theirs -> "$before houses need only ${before * 4}: now $after"
                moved == 0 -> "you keep $after houses"
                moved > 0 -> "you gain ${change(moved)}, now $after"
                else -> "you lose ${change(moved)}, now $after"
            }
            return "Round ${round.round}: you $mine, them $theirs — $what"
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
