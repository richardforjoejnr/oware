package com.richardforjoe.oware.game.online

import com.richardforjoe.matchkit.JsonCoder
import com.richardforjoe.matchkit.MatchTransport
import com.richardforjoe.matchkit.PeerID
import com.richardforjoe.matchkit.Room
import com.richardforjoe.matchkit.RoomClock
import com.richardforjoe.matchkit.RoomEvent
import com.richardforjoe.matchkit.RoomRules
import com.richardforjoe.matchkit.RoomTiming
import com.richardforjoe.matchkit.SystemClock
import com.richardforjoe.matchkit.online.OnlineTransport
import com.richardforjoe.oware.engine.OwareIntent
import com.richardforjoe.oware.engine.OwareMatch
import com.richardforjoe.oware.engine.Player
import com.richardforjoe.oware.game.AppSettings
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** The other player in a game on two phones. The twin of the iOS `RemoteGame`. */
data class RemoteGame(
    /** Whoever made the game plays South, whoever joined it North. */
    val mySide: Player,
    val opponentName: String,
    val via: Via = Via.Online,
) {
    /** How the phones reach each other. Android has online play only; nearby play is iOS. */
    enum class Via { Nearby, Online }
}

/**
 * The checks of the phone in charge, through the engine. Seat 0 (whoever made the game) is
 * South, seat 1 North. The twin of the iOS `OwareRoomRules`.
 */
object OwareRoomRules : RoomRules<OwareTable, TableIntent> {
    /** A move before both phones are ready, or after they were found out of step. */
    class NotStarted : Exception("the game has not started")

    override val seatCount = 2
    override val matchCoder: JsonCoder<OwareTable> = OwareTableCoder
    override val intentCoder: JsonCoder<TableIntent> = TableIntentCoder

    fun player(seat: Int): Player = if (seat == 0) Player.South else Player.North

    override fun applying(intent: TableIntent, from: Int, to: OwareTable): OwareTable {
        val table = to
        val player = player(from)
        val game: OwareIntent = when (intent) {
            is TableIntent.Pace ->
                return table.copy(paces = table.paces + (player to intent.pace.coerceIn(0.1, AppSettings.AnimationSpeed.Instant.rawValue)))
            is TableIntent.Ready -> {
                if (table.isStarted) return table
                return if (intent.stateHash == table.match.state().fingerprint) {
                    table.copy(ready = table.ready + player)
                } else {
                    table.copy(isOutOfStep = true)
                }
            }
            TableIntent.DeclineRematch -> {
                // Only an answer to the other player's request; anything else changes nothing.
                if (table.rematchAsked != setOf(player.opponent)) return table
                return table.copy(rematchAsked = emptySet(), rematchDeclinedBy = player, rematchLapsedFor = null, rematchRound = table.rematchRound + 1)
            }
            is TableIntent.Game -> {
                if (!table.isStarted) throw NotStarted()
                intent.intent
            }
        }
        var next = table
        when (game) {
            is OwareIntent.Play, OwareIntent.Resign -> next = next.copy(match = table.match.applying(game, player))
            OwareIntent.Rematch -> {
                if (!table.match.state().isOver) throw OwareMatch.Refused(OwareMatch.Failure.GameNotOver)
                // A new request: what happened to the last one is no longer news.
                next = next.copy(rematchAsked = table.rematchAsked + player, rematchDeclinedBy = null, rematchLapsedFor = null)
                if (next.rematchAsked.size == seatCount) {
                    // Both asked, so both are here: the new game starts at once.
                    next = next.copy(match = table.match.applying(OwareIntent.Rematch, player), rematchAsked = emptySet(), ready = Player.entries.toSet())
                }
            }
        }
        return next.copy(stateHash = runCatching { next.match.state().fingerprint }.getOrNull())
    }

    /**
     * The phone in charge: a request for a rematch that nobody answered in time is over. Null
     * when one player is not waiting on the other.
     */
    fun lapsing(table: OwareTable): OwareTable? {
        val asker = table.rematchAsked.singleOrNull() ?: return null
        return table.copy(rematchAsked = emptySet(), rematchLapsedFor = asker, rematchDeclinedBy = null, rematchRound = table.rematchRound + 1)
    }

    override fun shouldReplace(current: OwareTable, with: OwareTable): Boolean {
        val snapshot = with
        if (snapshot.match.supersedes(current.match)) return true
        if (snapshot.match != current.match) return false
        // A request for a rematch ended (declined or lapsed) since: newer, though nobody is asking.
        if (snapshot.rematchRound != current.rematchRound) return snapshot.rematchRound > current.rematchRound
        // The same match, with more asked for a rematch, more speeds known or more phones ready.
        return snapshot.rematchAsked.containsAll(current.rematchAsked) &&
            snapshot.paces.keys.containsAll(current.paces.keys) &&
            snapshot.ready.containsAll(current.ready) && (snapshot.isOutOfStep || !current.isOutOfStep) &&
            snapshot != current
    }
}

typealias OwareRoom = Room<OwareTable, TableIntent>

/**
 * Room ⇄ session: what a `GameSession` needs from a game on two phones. The twin of the iOS
 * `MatchLink`.
 *
 * It lives where its room lives: on the one-at-a-time dispatcher in `context` (the main thread
 * in the app, the test's own thread in tests). Everything here is for that thread.
 *
 * Not ported: making a new connection to the other phone every two seconds after a break
 * (`rejoin`). That is for nearby play; online, the transport mends its own connection.
 */
class MatchLink private constructor(
    val room: OwareRoom,
    /** This phone's sowing speed (`AppSettings.effectiveSpeed`), shared on Ready. */
    private val pace: Double,
    private val myName: String,
    private val clock: RoomClock,
    context: CoroutineContext,
    private var saidReady: Boolean,
) {
    data class JoinRequest(val peer: PeerID, val name: String)

    /** For whatever this game starts and must stop with it: sending, the heartbeat, small waits. */
    val scope = CoroutineScope(context.minusKey(Job) + SupervisorJob())

    /** The phone in charge: people asking to play. */
    var joinRequests: List<JoinRequest> = emptyList()
        private set

    /** Set by the session, which turns room events into moves on the board. */
    var onEvent: ((RoomEvent<OwareTable>) -> Unit)? = null

    /** The phone in charge: the request being waited on, and when it was made. */
    private class RematchWaiting(val asked: Set<Player>, val round: Int, val since: Double)

    private var rematchWaiting: RematchWaiting? = null
    private var heartbeat: Job? = null

    /** This phone's place at the relay, to save with the game (`OnlineSave`). */
    var relaySeat: (() -> OnlineTransport.Seat?)? = null

    val isHost: Boolean get() = room.role == Room.Role.Host
    val mySide: Player? get() = room.mySeat?.let(OwareRoomRules::player)

    /** With the side's colour added when both players have the same name (Oware Player). */
    val opponentName: String?
        get() {
            val theirSeat = if (room.mySeat == 0) 1 else 0
            val theirs = room.seats[theirSeat]?.name ?: return null
            val mine = room.mySeat?.let { room.seats[it]?.name } ?: myName
            return OnlineLobby.tellApart(OnlineLobby.shown(theirs), mine, OwareRoomRules.player(theirSeat))
        }

    /** The other player's player number and name, once their phone has said who it is. */
    val opponentPlayer: Pair<String, String>?
        get() {
            val mine = room.mySeat ?: return null
            val theirs = if (mine == 0) 1 else 0
            val id = room.players[theirs] ?: return null
            val name = room.seats[theirs]?.name ?: return null
            return id to OnlineLobby.shown(name)
        }

    /** Whether this phone has pressed Ready (and the phone in charge has it). */
    val iAmReady: Boolean get() = mySide?.let { table?.ready?.contains(it) } ?: false
    val table: OwareTable? get() = room.match

    init {
        room.onEvent = ::handle
    }

    private fun handle(event: RoomEvent<OwareTable>) {
        when (event) {
            is RoomEvent.JoinRequest -> joinRequests = joinRequests + JoinRequest(event.peer, event.name)
            is RoomEvent.Seated -> joinRequests = emptyList()
            is RoomEvent.Snapshot -> watchRematch(event.match)
            else -> Unit
        }
        onEvent?.invoke(event)
    }

    /** The phone in charge times a request for a rematch from when it was made. */
    private fun watchRematch(table: OwareTable) {
        if (!isHost || table.rematchAsked.size != 1) {
            rematchWaiting = null
            return
        }
        val waiting = rematchWaiting
        if (waiting != null && waiting.asked == table.rematchAsked && waiting.round == table.rematchRound) return
        rematchWaiting = RematchWaiting(table.rematchAsked, table.rematchRound, clock.now)
    }

    /** The phone in charge: a request nobody answered for `REMATCH_WAIT` is over, on both phones. */
    private suspend fun lapseRematch() {
        val waiting = rematchWaiting ?: return
        if (clock.now - waiting.since < REMATCH_WAIT) return
        rematchWaiting = null
        val table = table ?: return
        if (table.rematchAsked != waiting.asked || table.rematchRound != waiting.round) return
        val lapsed = OwareRoomRules.lapsing(table) ?: return
        room.replaceMatch(lapsed)
    }

    /**
     * The Ready button: the joining phone's sowing speed (the creator's went in with the match),
     * then ready, with the fingerprint of the opening as this phone's own engine replays it. The
     * game starts once both have said it.
     */
    suspend fun ready() {
        if (saidReady) return
        val table = room.match ?: return
        val fingerprint = runCatching { table.match.state().fingerprint }.getOrNull() ?: return
        saidReady = true
        if (room.role == Room.Role.Guest) attempt { room.send(TableIntent.Pace(pace)) }
        attempt { room.send(TableIntent.Ready(fingerprint)) }
    }

    suspend fun accept(peer: PeerID) {
        joinRequests = joinRequests.filter { it.peer != peer }
        room.accept(peer)
    }

    suspend fun decline(peer: PeerID) {
        joinRequests = joinRequests.filter { it.peer != peer }
        room.decline(peer)
    }

    /** The creator, before the game: Not now to the joining player, already let in. */
    suspend fun sendAway() {
        if (!isHost || room.seats[1] == null) return
        room.dismiss(1)
        startOver()
    }

    /**
     * The creator, before the game: the joining player went or was sent away. Nobody is ready
     * and only this phone's speed is known, so the next one to join starts clean.
     */
    suspend fun startOver() {
        if (!isHost) return
        val table = table ?: return
        if (table.isStarted) return
        saidReady = false
        room.replaceMatch(table.copy(ready = emptySet(), paces = table.paces.filterKeys { it == Player.South }))
    }

    /** The phone in charge: applied at once, or refused by the rules. The other: sent to it. */
    suspend fun send(intent: OwareIntent) {
        attempt { room.send(TableIntent.Game(intent)) }
    }

    /** Not now, to the other player's request for a rematch. */
    suspend fun declineRematch() {
        attempt { room.send(TableIntent.DeclineRematch) }
    }

    /** A ping, a look at who has gone quiet, and at a rematch nobody has answered. */
    suspend fun tick() {
        room.tick()
        lapseRematch()
    }

    fun startHeartbeat() {
        heartbeat?.cancel()
        val interval = (room.timing.heartbeatInterval * 1_000).toLong()
        heartbeat = scope.launch {
            while (isActive) {
                delay(interval)
                tick()
            }
        }
    }

    suspend fun leave() {
        heartbeat?.cancel()
        room.leave()
    }

    /** Stops without a goodbye (the room is finished with, or is carried on elsewhere). */
    fun stop() {
        heartbeat?.cancel()
        room.stop()
    }

    /** Swift's `try?`: a refusal by the rules is not an error here; the snapshot says what happened. */
    private inline fun attempt(block: () -> Unit) {
        try {
            block()
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
        }
    }

    companion object {
        /** How long a request for a rematch waits for the other player's answer, in seconds. */
        const val REMATCH_WAIT = 60.0

        fun hosting(
            match: OwareMatch, name: String, transport: MatchTransport, context: CoroutineContext,
            pace: Double = AppSettings.AnimationSpeed.Normal.rawValue, clock: RoomClock = SystemClock(), timing: RoomTiming = RoomTiming.online,
        ) = MatchLink(
            Room.hosting(OwareTable.opening(match, paces = mapOf(Player.South to pace)), name, OwareRoomRules, transport, context, clock, timing),
            pace, name, clock, context, saidReady = false,
        )

        fun joining(
            name: String, transport: MatchTransport, context: CoroutineContext,
            pace: Double = AppSettings.AnimationSpeed.Normal.rawValue, clock: RoomClock = SystemClock(), timing: RoomTiming = RoomTiming.online,
        ) = MatchLink(Room.joining(name, OwareRoomRules, transport, context, clock, timing), pace, name, clock, context, saidReady = false)

        /** Back in a game from before the app was closed: the same seat, and the match as it was saved. */
        fun resuming(
            save: OnlineSave, transport: MatchTransport, context: CoroutineContext,
            pace: Double = AppSettings.AnimationSpeed.Normal.rawValue, clock: RoomClock = SystemClock(), timing: RoomTiming = RoomTiming.online,
        ) = MatchLink(
            Room.resuming(save.room, save.table, OwareRoomRules, transport, context, clock, timing),
            pace, save.room.names[save.room.seat] ?: "", clock, context, saidReady = true,
        )
    }
}
