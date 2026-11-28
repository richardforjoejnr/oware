package com.richardforjoe.matchkit.online

import com.richardforjoe.matchkit.MatchTransport
import com.richardforjoe.matchkit.MessageTooLarge
import com.richardforjoe.matchkit.PeerID
import com.richardforjoe.matchkit.Relay
import com.richardforjoe.matchkit.RelayEvent
import com.richardforjoe.matchkit.RelayRequest
import com.richardforjoe.matchkit.RoomCode
import com.richardforjoe.matchkit.TransportEvent
import com.richardforjoe.matchkit.Unreadable
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.ReceiveChannel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * One WebSocket connection to the relay, as the transport needs it. The app uses
 * `OkHttpRelaySocket`; tests and the demo use [LocalRelay]'s.
 */
interface RelaySocket {
    /** Messages as they arrive, in order. Ends when the connection ends, however it ends. */
    val incoming: ReceiveChannel<String>

    /** Throws when the message could not be sent. */
    suspend fun send(text: String)

    fun close()
}

/** A new connection to the relay; throws when it cannot be reached. */
typealias Dial = suspend () -> RelaySocket

/** Waits that many seconds. */
typealias Sleep = suspend (Double) -> Unit

/**
 * Who a phone is to the relay when it asks someone for another game, or may be asked: its
 * player number, which other phones are given, and the secret that goes only to the relay.
 */
data class RelayPlayer(
    val id: String,
    val secret: String,
    /** The relay's name for the game: `oware`. */
    val game: String,
)

/**
 * Phones in one game over the internet: a [MatchTransport] that talks to the relay
 * (docs/ONLINE_PLAY.md §5).
 *
 * The relay gives every phone in a room a name that stays the same when it reconnects (`p0` made
 * the room), so this transport is a pipe that mends itself: when the connection breaks it dials
 * again and takes its seat back with the token. While it is down the room is told its peers are
 * `Disconnected`, and `Connected` again whenever either end's link is new, so the room holds a
 * guest's moves meanwhile and catches up after (`Room`).
 *
 * Safe to use from any thread. One coroutine owns the connection: it dials, reads what arrives
 * one message at a time and passes it on in that order, so the room hears things in the order
 * the relay said them.
 *
 * @param install this phone's random ID (the relay keeps only a hash).
 * @param retryDelays seconds between tries. Before the first seat they are all there is; once
 *   seated the last one repeats for as long as the transport is open.
 */
class OnlineTransport(
    private val entry: Entry,
    private val install: String,
    private val dial: Dial,
    retryDelays: List<Double> = listOf(1.0, 2.0, 4.0, 8.0),
    private val sleep: Sleep = { delay((it * 1_000).toLong()) },
    dispatcher: CoroutineDispatcher = Dispatchers.Default,
) : MatchTransport {
    /** How this phone comes into the room. */
    sealed interface Entry {
        data class Create(val game: RelayRequest.Game, val seats: Int, val proof: RelayRequest.Proof? = null) : Entry
        data class Join(val code: RoomCode, val game: RelayRequest.Game) : Entry

        /** Back into a game from before (after the app was closed). */
        data class Rejoin(val seat: Seat) : Entry
    }

    /** This phone's place in a room: enough to come back to it. The token is a secret. */
    data class Seat(val code: String, val peer: PeerID, val token: String) {
        /** For keeping on this phone. Not a wire format: no other phone reads it. */
        fun toJson(): JsonObject = buildJsonObject {
            put("code", code)
            put("peer", peer.raw)
            put("token", token)
        }

        companion object {
            fun fromJson(json: JsonElement): Seat {
                val o = json as? JsonObject ?: throw Unreadable("a seat is an object")
                fun text(key: String) = (o[key] as? JsonPrimitive)?.takeIf { it.isString }?.content ?: throw Unreadable("no \"$key\"")
                return Seat(text("code"), PeerID(text("peer")), text("token"))
            }
        }
    }

    sealed interface Status {
        data object Connecting : Status

        /** In the room. */
        data class Open(val seat: Seat) : Status

        /** Was in the room; dialling again. */
        data object Reconnecting : Status

        /** The relay said no: wrong code, full, paused, another version. Final. */
        data class Refused(val reason: RelayEvent.Refusal) : Status

        /** The relay could not be reached at all. Final. */
        data object Unreachable : Status
        data object Closed : Status
    }

    /** What came of asking someone played before to join this game. */
    sealed interface InviteAnswer {
        /** The notification is on its way. */
        data object Sent : InviteAnswer

        /** `Unreachable`: they cannot be notified. Any other reason: the relay would not send it. */
        data class Refused(val reason: RelayEvent.Refusal) : InviteAnswer

        /** No connection, or the relay said nothing in time. */
        data object NoAnswer : InviteAnswer
    }

    private val eventsOut = Channel<TransportEvent>(Channel.UNLIMITED)
    private val statusOut = Channel<Status>(Channel.UNLIMITED)
    private val declinesOut = Channel<String>(Channel.UNLIMITED)

    override val events: ReceiveChannel<TransportEvent> get() = eventsOut

    /** Players who said "Not now" to an invitation to this game, by player number. */
    val declines: ReceiveChannel<String> get() = declinesOut

    /** Every change of [status], in order, for the lobby. Ends when the transport does. */
    val statuses: ReceiveChannel<Status> get() = statusOut

    /** The one question the relay has not answered yet (`ask`). */
    private class Asking(val id: Int, val answer: CompletableDeferred<RelayEvent?>)

    private var asking: Asking? = null
    private var askCount = 0

    /** How long the relay has to answer a question, in seconds. */
    @Volatile
    var answerWait: Double = 10.0

    private val retryDelays = retryDelays.ifEmpty { listOf(1.0) }
    private val lock = Any()
    private var socket: RelaySocket? = null
    private var currentSeat: Seat? = (entry as? Entry.Rejoin)?.seat
    private var currentStatus: Status = Status.Connecting
    private var isOpen = false
    private var isClosed = false

    /** Peers the room has been told are connected. */
    private val present = mutableSetOf<PeerID>()

    /** Never cancelled as a whole: `close` stops the runner, and the small tasks end by themselves. */
    private val scope = CoroutineScope(SupervisorJob() + dispatcher)
    private val runner: Job = scope.launch { run() }

    /** `p0`… once seated; before that, a placeholder. */
    override val me: PeerID get() = synchronized(lock) { currentSeat?.peer } ?: PeerID("-")
    val seat: Seat? get() = synchronized(lock) { currentSeat }
    val status: Status get() = synchronized(lock) { currentStatus }

    private fun live(): RelaySocket? = synchronized(lock) { if (isOpen && !isClosed) socket else null }

    override suspend fun send(data: ByteArray, to: PeerID?) {
        // A guest only ever talks to the phone in charge, never to the other guests.
        val target = to ?: if (me == Relay.creator) null else Relay.creator
        val text = RelayRequest.data(data, target).encoded()
        val size = text.toByteArray(Charsets.UTF_8).size
        if (size > Relay.MAX_FRAME_BYTES) throw MessageTooLarge(size)
        // With no connection the message is dropped: the room has been told its peers are
        // disconnected, and catches up when they are back.
        val live = live() ?: return
        // The connection is dead but has not said so yet: end it, and dial again.
        if (attempt { live.send(text) } == null) live.close()
    }

    /**
     * Asks someone played before to join this game: the relay sends their phone a notification
     * with the code. Only the phone that made the game can. `from` is registered first (with
     * `push`, where this phone's own notifications go), so the relay knows who asks.
     */
    suspend fun invite(to: String, name: String, from: RelayPlayer, push: RelayRequest.Push?): InviteAnswer {
        when (val answer = ask(RelayRequest.Register(from.game, from.id, from.secret, push))) {
            RelayEvent.Registered -> Unit
            is RelayEvent.Refused -> return InviteAnswer.Refused(answer.reason)
            else -> return InviteAnswer.NoAnswer
        }
        return when (val answer = ask(RelayRequest.Invite(from.id, from.secret, to, name))) {
            is RelayEvent.Invited -> InviteAnswer.Sent
            is RelayEvent.Refused -> InviteAnswer.Refused(answer.reason)
            else -> InviteAnswer.NoAnswer
        }
    }

    /**
     * One question to the relay on this game's connection, and its answer; null with no
     * connection or no answer in time. One at a time: a second question ends the first.
     */
    private suspend fun ask(request: RelayRequest): RelayEvent? {
        val text = request.encoded()
        val live = live() ?: return null
        val wait = (answerWait.coerceAtLeast(0.0) * 1_000).toLong()
        val answer = CompletableDeferred<RelayEvent?>()
        val (id, earlier) = synchronized(lock) {
            askCount += 1
            val before = asking?.answer
            asking = Asking(askCount, answer)
            askCount to before
        }
        earlier?.complete(null)
        scope.launch {
            if (attempt { live.send(text) } != null) delay(wait)
            answered(null, only = id)
        }
        return answer.await()
    }

    /** The relay answered (or, with `only`, that question ran out of time). */
    private fun answered(event: RelayEvent?, only: Int? = null) {
        val waiting = synchronized(lock) {
            val current = asking
            if (current == null || (only != null && current.id != only)) {
                null
            } else {
                asking = null
                current.answer
            }
        }
        waiting?.complete(event)
    }

    /** Leaves the room for good and stops. */
    override fun close() {
        val (live, wasOpen) = synchronized(lock) {
            if (isClosed) {
                null to false
            } else {
                isClosed = true
                val was = socket
                socket = null
                was to isOpen
            }
        }
        set(Status.Closed)
        finishStreams()
        answered(null)
        if (live == null) {
            runner.cancel()
            return
        }
        // Say goodbye to the relay before the connection goes, so the others are told at once.
        scope.launch {
            if (wasOpen) attempt { live.send(RelayRequest.Leave.encoded()) }
            live.close()
            runner.cancel()
        }
    }

    /**
     * Stops without leaving the room, as when the app is closed: no goodbye to the relay, so the
     * seat is kept and the token takes it back later ([Entry.Rejoin]).
     */
    fun abandon() {
        val live = synchronized(lock) {
            if (isClosed) {
                null
            } else {
                isClosed = true
                socket.also { socket = null }
            }
        }
        set(Status.Closed)
        finishStreams()
        answered(null)
        live?.close()
        runner.cancel()
    }

    /** Breaks the connection without leaving the room, as losing signal does (tests, the demo). */
    fun dropConnection() {
        synchronized(lock) { socket }?.close()
    }

    // region The connection

    private suspend fun run() {
        var failures = 0
        while (!synchronized(lock) { isClosed }) {
            val seated = connectOnce()
            if (synchronized(lock) { isClosed }) return
            when (seated) {
                Outcome.Final -> return
                Outcome.WasSeated -> failures = 0
                Outcome.Never -> failures += 1
            }
            val hasSeat = synchronized(lock) { currentSeat != null }
            if (!hasSeat && failures >= retryDelays.size) {
                finish(Status.Unreachable)
                return
            }
            if (hasSeat) set(Status.Reconnecting)
            sleep(retryDelays[minOf(failures, retryDelays.size - 1)])
        }
    }

    private enum class Outcome { WasSeated, Never, Final }

    /** One connection, from dialling until it ends. */
    private suspend fun connectOnce(): Outcome {
        val live = attempt { dial() } ?: return Outcome.Never
        val stillWanted = synchronized(lock) {
            if (isClosed) {
                false
            } else {
                socket = live
                true
            }
        }
        if (!stillWanted) {
            live.close()
            return Outcome.Final
        }
        try {
            attempt { live.send(firstRequest().encoded()) } ?: return Outcome.Never
            var seated = false
            for (text in live.incoming) {
                val event = try {
                    RelayEvent.decode(text)
                } catch (_: Unreadable) {
                    continue
                }
                when (event) {
                    is RelayEvent.Room -> {
                        val mine = Seat(event.code, event.peer, event.token)
                        synchronized(lock) {
                            currentSeat = mine
                            isOpen = true
                        }
                        seated = true
                        set(Status.Open(mine))
                        for (other in event.peers) if (shows(other)) tell(other, isHere = true)
                    }
                    is RelayEvent.Peer -> {
                        if (!shows(event.peer)) continue
                        if (event.state == RelayEvent.PeerState.Left) {
                            // On purpose: nothing to wait for, so not "reconnecting".
                            synchronized(lock) { present.remove(event.peer) }
                            eventsOut.trySend(TransportEvent.Left(event.peer))
                        } else {
                            tell(event.peer, isHere = event.state == RelayEvent.PeerState.Joined)
                        }
                    }
                    is RelayEvent.Data -> {
                        if (shows(event.from)) {
                            eventsOut.trySend(TransportEvent.Received(event.text.toByteArray(Charsets.UTF_8), event.from))
                        }
                    }
                    is RelayEvent.Refused -> {
                        if (seated) {
                            // The relay no longer has this connection in the room, though it is open (it
                            // was wrongly told the phone had gone): take the seat back on a new one.
                            // Any other refusal is about one message (too large, say), not the seat.
                            if (event.reason == RelayEvent.Refusal.NotFound) live.close() else answered(event)
                            continue
                        }
                        finish(Status.Refused(event.reason))
                        return Outcome.Final
                    }
                    RelayEvent.Registered, is RelayEvent.Invited, is RelayEvent.Blocked -> answered(event)
                    is RelayEvent.Declined -> declinesOut.trySend(event.player)
                    is RelayEvent.Rolled, RelayEvent.Pong, is RelayEvent.Health, is RelayEvent.Unknown -> Unit
                }
            }
            return if (seated) Outcome.WasSeated else Outcome.Never
        } finally {
            val gone = synchronized(lock) {
                isOpen = false
                socket = null
                present.toList().also { present.clear() }
            }
            live.close()
            answered(null)
            // This phone's own link is down: to the room, everyone else has gone quiet.
            for (peer in gone.sortedBy { it.raw }) eventsOut.trySend(TransportEvent.Disconnected(peer))
        }
    }

    private fun firstRequest(): RelayRequest {
        synchronized(lock) { currentSeat }?.let { return RelayRequest.Rejoin(it.code, it.token) }
        return when (entry) {
            is Entry.Create -> RelayRequest.Create(entry.game, entry.seats, install, entry.proof)
            is Entry.Join -> RelayRequest.Join(entry.code.text, entry.game, install)
            is Entry.Rejoin -> RelayRequest.Rejoin(entry.seat.code, entry.seat.token)
        }
    }

    /** The phone in charge sees everyone; everyone else sees only the phone in charge. */
    private fun shows(peer: PeerID): Boolean {
        val mine = me
        return peer != mine && (mine == Relay.creator || peer == Relay.creator)
    }

    private fun tell(peer: PeerID, isHere: Boolean) {
        synchronized(lock) { if (isHere) present.add(peer) else present.remove(peer) }
        eventsOut.trySend(if (isHere) TransportEvent.Connected(peer) else TransportEvent.Disconnected(peer))
    }

    private fun set(status: Status) {
        val changed = synchronized(lock) {
            if (currentStatus == status) {
                false
            } else {
                currentStatus = status
                true
            }
        }
        if (changed) statusOut.trySend(status)
    }

    private fun finish(status: Status) {
        synchronized(lock) { isClosed = true }
        set(status)
        finishStreams()
    }

    private fun finishStreams() {
        eventsOut.close()
        statusOut.close()
        declinesOut.close()
    }

    // endregion
}

/**
 * One message to the relay on a connection of its own, for a phone that is not in a game:
 * registering so it can be invited, blocking someone, saying "Not now".
 */
object RelayCall {
    /**
     * Sends `request` and gives back the relay's first answer; null if the relay could not be
     * reached or said nothing within `wait` seconds.
     */
    suspend fun ask(request: RelayRequest, dial: Dial, wait: Double = 10.0): RelayEvent? = coroutineScope {
        val socket = attempt { dial() } ?: return@coroutineScope null
        try {
            attempt { socket.send(request.encoded()) } ?: return@coroutineScope null
            val timer = launch {
                delay((wait.coerceAtLeast(0.0) * 1_000).toLong())
                socket.close()
            }
            try {
                var answer: RelayEvent? = null
                for (text in socket.incoming) {
                    answer = try {
                        RelayEvent.decode(text)
                    } catch (_: Unreadable) {
                        continue
                    }
                    break
                }
                answer
            } finally {
                timer.cancel()
            }
        } finally {
            socket.close()
        }
    }

    /** Sends `request` where the relay says nothing back (`decline`). False if it did not go. */
    suspend fun tell(request: RelayRequest, dial: Dial): Boolean {
        val socket = attempt { dial() } ?: return false
        try {
            return attempt { socket.send(request.encoded()) } != null
        } finally {
            socket.close()
        }
    }
}

/** Swift's `try?`: null when `block` throws. Being cancelled is not a failure and is passed on. */
internal inline fun <T> attempt(block: () -> T): T? = try {
    block()
} catch (error: CancellationException) {
    throw error
} catch (_: Exception) {
    null
}
