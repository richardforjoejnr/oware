package com.richardforjoe.oware.game.online

import com.richardforjoe.matchkit.PeerID
import com.richardforjoe.matchkit.RelayEvent
import com.richardforjoe.matchkit.RelayRequest
import com.richardforjoe.matchkit.Room
import com.richardforjoe.matchkit.RoomCode
import com.richardforjoe.matchkit.RoomEvent
import com.richardforjoe.matchkit.RoomSave
import com.richardforjoe.matchkit.RoomTiming
import com.richardforjoe.matchkit.online.Dial
import com.richardforjoe.matchkit.online.LocalRelay
import com.richardforjoe.matchkit.online.OnlineTransport
import com.richardforjoe.matchkit.online.RelayPlayer
import com.richardforjoe.oware.engine.OwareIntent
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.yield

/**
 * The relay as the lobby sees it: start a game (a room with a code) or join one by its code.
 * The twin of the iOS `OnlineNetwork`.
 *
 * It lives on the one-at-a-time dispatcher in `context` (the main thread in the app), with the
 * lobby and the rooms.
 *
 * @param install this phone's random ID (`OnlineConfig.installID`).
 * @param retryDelays seconds between tries to reach the relay (tests pass short ones).
 * @param demoRelay the demo: the relay inside the app, where Ama joins the game you start.
 */
class OnlineNetwork(
    private val dial: Dial,
    private val install: String,
    private val context: CoroutineContext,
    private val retryDelays: List<Double> = listOf(1.0, 2.0, 4.0, 8.0),
    private val demoRelay: LocalRelay? = null,
    private val script: DemoPlayer.Script = DemoPlayer.Script(),
) {
    val isDemo: Boolean = demoRelay != null
    private val scope = CoroutineScope(context.minusKey(Job) + SupervisorJob())

    /** Demo: Ama, once she has joined. */
    var player: DemoPlayer? = null
        private set
    private var arriving: Job? = null
    var transport: OnlineTransport? = null
        private set
    private var watcher: Job? = null
    private var onCode: ((String) -> Unit)? = null
    private var onProblem: ((String) -> Unit)? = null
    private var onSeatRefused: ((RelayEvent.Refusal) -> Unit)? = null

    /** The transport has had its seat at the relay. */
    private var wasSeated = false
    private var farewell: Job? = null

    /** Who this phone is when it asks someone to a game. */
    var me: RelayPlayer? = null

    /** Someone asked to this phone's game said Not now (their player number). */
    var onDeclined: ((String) -> Unit)? = null
    private var declineWatcher: Job? = null

    /** How long Leave game on the Rejoin card waits for the other phone, to tell it, in seconds. */
    var goodbyeWait: Double = 5.0

    /**
     * Reports the code of the room this phone is in, and anything that stops it getting into
     * one (a wrong code, no internet), in words for the player.
     */
    fun watchRoom(code: (String) -> Unit, problem: (String) -> Unit) {
        onCode = code
        onProblem = problem
    }

    /** Start a game: a new room for two, and the transport its other player arrives on. */
    fun host(): OnlineTransport = open(OnlineTransport.Entry.Create(OnlineConfig.game, seats = 2, proof = null))

    fun connect(code: RoomCode): OnlineTransport = open(OnlineTransport.Entry.Join(code, OnlineConfig.game))

    /** This phone's place in its game at the relay, once it has one. */
    val roomSeat: OnlineTransport.Seat? get() = transport?.seat

    /**
     * From the phone that made the game now waiting: asks `to` (a player number) to it. This
     * phone registers without a notification token: Android has no notifications yet, so it can
     * ask but cannot be asked (shared/vectors/relay-v1/to-relay/register-without-push.json).
     */
    suspend fun invite(to: String, name: String): OnlineTransport.InviteAnswer {
        val me = me ?: return OnlineTransport.InviteAnswer.NoAnswer
        val transport = transport ?: return OnlineTransport.InviteAnswer.NoAnswer
        return transport.invite(to, name, me, push = null)
    }

    /** Told when the relay will not give this phone its seat back (the game has gone). */
    fun watchSeat(refused: (RelayEvent.Refusal) -> Unit) {
        onSeatRefused = refused
    }

    /** Back into a saved game: this phone's seat again, with its token. */
    fun resume(save: OnlineSave): OnlineTransport {
        val transport = open(OnlineTransport.Entry.Rejoin(save.relay), dial(save))
        if (isDemo && save.seat == 0) amaReturns(save)
        return transport
    }

    /** Closing without a goodbye: the seat is kept for later. */
    fun abandon() {
        transport?.abandon()
    }

    /**
     * Leave game on the Rejoin card: back in for a moment, to tell the other phone (if it is
     * there) and the relay that this player has left. The demo's game is gone with the app.
     */
    fun goodbye(save: OnlineSave) {
        if (isDemo) return
        val transport = OnlineTransport(OnlineTransport.Entry.Rejoin(save.relay), install, dial, retryDelays)
        val link = MatchLink.resuming(save, transport, context)
        val theirs = if (save.seat == 0) 1 else 0
        val end = System.nanoTime() + (goodbyeWait * 1e9).toLong()
        farewell = scope.launch {
            while (System.nanoTime() < end && link.room.seats[theirs]?.isReconnecting != false) {
                if (transport.status is OnlineTransport.Status.Refused) break
                delay(20)
            }
            link.leave()
        }
    }

    /** The demo's relay starts empty with the app: the saved game's room is made again first. */
    private fun dial(save: OnlineSave): Dial {
        val relay = demoRelay ?: return dial
        val tokens = listOf(save.relay.token, AMA_TOKEN)
        return {
            relay.restore(save.code, OnlineConfig.game, tokens)
            relay.dial()
        }
    }

    /**
     * Demo: Ama was in the game all along, as a friend would be. She comes back to her seat a
     * moment later with the match as it was saved.
     */
    private fun amaReturns(save: OnlineSave) {
        if (player != null) return
        val dial = dial(save)
        val hers = RoomSave(seat = 1, names = save.room.names, tokens = save.room.tokens.filterKeys { it == 1 }, sequence = 0)
        arriving = scope.launch {
            delay((script.joinDelay * 1_000).toLong())
            val seat = OnlineTransport.Seat(save.code, PeerID("p1"), AMA_TOKEN)
            val transport = OnlineTransport(OnlineTransport.Entry.Rejoin(seat), install = "ama", dial = dial)
            player = DemoPlayer.resuming(hers, save.table, transport, script, context)
        }
    }

    private fun open(entry: OnlineTransport.Entry, dial: Dial? = null): OnlineTransport {
        watcher?.cancel()
        wasSeated = false
        val transport = OnlineTransport(entry, install, dial ?: this.dial, retryDelays)
        this.transport = transport
        // Not in this turn: on the main thread a coroutine starts at once, and a relay that had
        // answered already would be heard before the lobby has finished setting up (the answer
        // went nowhere, and "Rejoining…" stayed up). After `yield` the lobby's turn has ended.
        watcher = scope.launch {
            yield()
            for (status in transport.statuses) took(status, entry)
        }
        declineWatcher?.cancel()
        declineWatcher = scope.launch { for (player in transport.declines) onDeclined?.invoke(player) }
        return transport
    }

    private fun took(status: OnlineTransport.Status, entry: OnlineTransport.Entry) {
        when (status) {
            is OnlineTransport.Status.Open -> {
                wasSeated = true
                onCode?.invoke(status.seat.code)
                if (entry is OnlineTransport.Entry.Create && isDemo && player == null) amaJoins(status.seat.code)
            }
            is OnlineTransport.Status.Refused -> {
                // No to a phone that had a seat is about the game it was in, not about getting into one.
                if (wasSeated || entry is OnlineTransport.Entry.Rejoin) onSeatRefused?.invoke(status.reason) else onProblem?.invoke(explain(status.reason))
            }
            OnlineTransport.Status.Unreachable -> onProblem?.invoke(UNREACHABLE)
            OnlineTransport.Status.Connecting, OnlineTransport.Status.Reconnecting, OnlineTransport.Status.Closed -> Unit
        }
    }

    /** Demo: Ama gets the code a moment later and joins, as a friend would. */
    private fun amaJoins(text: String) {
        val relay = demoRelay ?: return
        val code = RoomCode(text) ?: return
        arriving = scope.launch {
            delay((script.joinDelay * 1_000).toLong())
            val hers = OnlineTransport(OnlineTransport.Entry.Join(code, OnlineConfig.game), install = "ama", dial = relay.dial)
            player = DemoPlayer.joining(hers, script, context)
        }
    }

    /** Back out: stop watching, and send the demo player home. */
    fun shutDown() {
        watcher?.cancel()
        watcher = null
        declineWatcher?.cancel()
        declineWatcher = null
        arriving?.cancel()
        player?.stop()
        player = null
        transport = null
    }

    companion object {
        /** Demo: Ama's seat token in a room made again after the app was closed. */
        private const val AMA_TOKEN = "ama"

        const val UNREACHABLE = "Could not reach online play. Check your internet connection and try again."

        /** Through a relay inside the app, where the demo player, Ama, joins the game you start. */
        fun demo(context: CoroutineContext, script: DemoPlayer.Script = DemoPlayer.Script()): OnlineNetwork {
            val relay = LocalRelay()
            // Ama can be asked again: the relay in the app knows her, as if her phone had registered.
            relay.know(DemoPlayer.PLAYER_NUMBER, AMA_TOKEN, RelayRequest.Push(token = "a0a0a0a0a0a0a0a0", env = RelayRequest.Push.Env.Sandbox))
            return OnlineNetwork(relay.dial, install = "demo", context = context, demoRelay = relay, script = script)
        }

        /** Why the relay said no, in words for the player. */
        fun explain(refusal: RelayEvent.Refusal): String = when (refusal) {
            RelayEvent.Refusal.NotFound -> "No game has that code. Check it with your friend, or ask them to start a new game."
            RelayEvent.Refusal.Ended -> "That game has ended. Ask your friend to start a new one."
            RelayEvent.Refusal.Unreachable -> "They could not be reached. Send them the link instead."
            RelayEvent.Refusal.Full -> "That game already has two players."
            RelayEvent.Refusal.Paused -> "Online play is resting. Try again later."
            RelayEvent.Refusal.NeedsUpdate -> "You and your friend need the same version of Lelu Oware. Update it on both phones."
            RelayEvent.Refusal.NeedsUnlock -> "Starting an online game is not unlocked on this phone."
            RelayEvent.Refusal.TooMany -> "Too many tries. Wait a few minutes, then try again."
            RelayEvent.Refusal.Invalid, RelayEvent.Refusal.Other -> "Online play could not start. Try again."
        }
    }
}

/**
 * Ama, the demo player (`onlineDemo`, for the app's own tests and for seeing online play before
 * finding a friend): a pretend player on a pretend phone inside the app, over the same rooms and
 * messages as two real phones. She plays the first move she can after a pause, always agrees to
 * a rematch, and does what the script says. The twin of the iOS `DemoPlayer`, for online play.
 */
class DemoPlayer private constructor(
    val room: OwareRoom,
    /** Her end of the connection. It dials again by itself after a drop. */
    val transport: OnlineTransport,
    private val script: Script,
    context: CoroutineContext,
) {
    data class Script(
        /** Resign the first game on her turn once she has made this many moves. */
        val resignAfter: Int? = null,
        /** Drop the connection after this many moves (as when her app goes to the background). */
        val dropAfter: Int? = null,
        /** Long enough to read "Ama's turn". */
        val thinkTime: Double = 2.0,
        val joinDelay: Double = 1.5,
    )

    private val scope = CoroutineScope(context.minusKey(Job) + SupervisorJob())
    private var firstGame: java.util.UUID? = null

    /** The finished games she has asked for a rematch after. */
    private val askedRematch = mutableSetOf<java.util.UUID>()
    private val movesIn = mutableMapOf<java.util.UUID, Int>()
    private var totalMoves = 0
    private var turn: Job? = null

    init {
        // So she is listed under Recent players and can be asked again.
        room.player = PLAYER_NUMBER
        room.onEvent = ::handle
        room.startHeartbeat()
    }

    fun stop() {
        turn?.cancel()
        room.stop()
    }

    private fun handle(event: RoomEvent<OwareTable>) {
        when (event) {
            is RoomEvent.Seated, is RoomEvent.Snapshot, is RoomEvent.Back -> consider()
            else -> Unit
        }
    }

    /** Her turn, or a finished game: decide what to do. */
    private fun consider() {
        if (turn != null) return
        val table = room.match ?: return
        val seat = room.mySeat ?: return
        val state = runCatching { table.match.state() }.getOrNull() ?: return
        val me = OwareRoomRules.player(seat)
        val id = table.match.matchID
        if (firstGame == null) firstGame = id
        // Like any phone: acknowledge the opening as her own engine replays it, then wait for both.
        if (me !in table.ready && !table.isOutOfStep) return act(TableIntent.Ready(state.fingerprint), pause = 0.0)
        if (!table.isStarted) return
        if (state.isOver) {
            // She asks once after a game (told not now, she leaves it there), and says yes when asked.
            val asked = me.opponent in table.rematchAsked
            if (me !in table.rematchAsked && (asked || id !in askedRematch)) {
                askedRematch += id
                act(TableIntent.Game(OwareIntent.Rematch))
            }
            return
        }
        if (state.sideToMove != me) return
        val limit = script.resignAfter
        if (limit != null && id == firstGame && (movesIn[id] ?: 0) >= limit) {
            act(TableIntent.Game(OwareIntent.Resign))
        } else {
            val move = state.legalMoves().firstOrNull() ?: return
            movesIn[id] = (movesIn[id] ?: 0) + 1
            act(TableIntent.Game(OwareIntent.Play(move.absoluteIndex)))
        }
    }

    private fun act(intent: TableIntent, pause: Double = script.thinkTime) {
        turn = scope.launch {
            delay((pause * 1_000).toLong())
            try {
                room.send(intent)
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
            }
            turn = null
            if (intent is TableIntent.Game && intent.intent is OwareIntent.Play) played()
            consider()
        }
    }

    private fun played() {
        totalMoves += 1
        if (totalMoves == script.dropAfter) transport.dropConnection()
    }

    companion object {
        const val NAME = "Ama"

        /** Her player number online. */
        const val PLAYER_NUMBER = "a0a0a0a0a0a0a0a0a0a0a0a0a0a0a0a0"

        /** She joins through the relay, like any friend with the code. */
        fun joining(transport: OnlineTransport, script: Script, context: CoroutineContext) =
            DemoPlayer(Room.joining(NAME, OwareRoomRules, transport, context, timing = RoomTiming.online), transport, script, context)

        /** After the app was closed: she is back in her seat, with the match as it was. */
        fun resuming(save: RoomSave, table: OwareTable, transport: OnlineTransport, script: Script, context: CoroutineContext) =
            DemoPlayer(Room.resuming(save, table, OwareRoomRules, transport, context, timing = RoomTiming.online), transport, script, context)
    }
}
