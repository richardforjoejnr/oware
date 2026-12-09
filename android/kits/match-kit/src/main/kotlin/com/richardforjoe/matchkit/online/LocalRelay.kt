package com.richardforjoe.matchkit.online

import com.richardforjoe.matchkit.PeerID
import com.richardforjoe.matchkit.RelayEvent
import com.richardforjoe.matchkit.RelayRequest
import com.richardforjoe.matchkit.RoomCode
import com.richardforjoe.matchkit.Unreadable
import java.io.IOException
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.random.Random
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.ReceiveChannel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * A relay inside the app: the same rooms, seats and messages as the one on AWS, in memory. For
 * tests, UI tests and the demo player, as `LoopbackTransport` is for rooms. It speaks the
 * wire format in `shared/vectors/relay-v1` through real [OnlineTransport]s.
 *
 * In Swift this is an actor. Here one lock does the same: every message is taken in whole, one
 * at a time, and what it sends out is queued before the next is looked at.
 *
 * @param codes the codes rooms get, in order; random after that.
 */
class LocalRelay(codes: List<String> = listOf("K7M2QD")) {
    private class Seat(val token: String, var connection: Int?)

    private class Room(val game: RelayRequest.Game, val seatCount: Int, val seats: MutableMap<Int, Seat> = mutableMapOf()) {
        var isClosed = false
    }

    private inner class Socket(val id: Int) : RelaySocket {
        val out = Channel<String>(Channel.UNLIMITED)
        override val incoming: ReceiveChannel<String> get() = out
        private val closed = AtomicBoolean(false)

        override suspend fun send(text: String) {
            if (closed.get()) throw IOException("the connection is closed")
            receive(text, id)
        }

        override fun close() {
            if (!closed.compareAndSet(false, true)) return
            out.close()
            disconnected(id)
        }

        /** The relay's end: the connection is gone. */
        fun end() {
            closed.set(true)
            out.close()
        }
    }

    class Unreachable : IOException("the relay cannot be reached")

    /** A notification the real relay would have sent through Apple or Google. */
    data class Invitation(
        val code: String,
        /** Who asks: their player number, and the name they play under. */
        val from: String,
        val name: String,
        val to: String,
    )

    private class Player(val secret: String, val push: RelayRequest.Push?)

    private class Place(val code: String, val seat: Int)

    private val lock = Any()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val players = mutableMapOf<String, Player>()

    /** "blocker>blocked". */
    private val blocks = mutableSetOf<String>()
    private val sent = mutableListOf<Invitation>()
    private var onInvitation: ((Invitation) -> Unit)? = null
    private val rooms = mutableMapOf<String, Room>()
    private val sockets = mutableMapOf<Int, Socket>()

    /** Connection → room and seat. */
    private val places = mutableMapOf<Int, Place>()
    private var nextConnection = 0
    private val codes = codes.toMutableList()
    private var reachable = true

    /**
     * Messages between phones arrive a little late and not always in the order sent, as they
     * can through the real relay (each is handled on its own, side by side).
     */
    private var disorder = false
    private var paused = false
    private val counts = mutableMapOf<String, Int>()

    /** Every invitation sent, in order. */
    val invitations: List<Invitation> get() = synchronized(lock) { sent.toList() }

    /** Every message the relay took in, by `type` (for counting what a game costs). */
    val received: Map<String, Int> get() = synchronized(lock) { counts.toMap() }

    /** Stands in for the notification arriving on the other phone. */
    fun whenInvited(handler: (Invitation) -> Unit) = synchronized(lock) { onInvitation = handler }

    /** A player who can be invited, as if their phone had registered (the demo's Ama). */
    fun know(player: String, secret: String, push: RelayRequest.Push?) = synchronized(lock) {
        players[player] = Player(secret, push)
    }

    /** A connection to this relay, for `OnlineTransport(dial = …)`. */
    val dial: Dial = { connect() }

    /** No signal: new connections fail, and with `cutting` the ones there are break. */
    fun setReachable(on: Boolean, cutting: Boolean = false) = synchronized(lock) {
        reachable = on
        if (!on && cutting) for (id in sockets.keys.toList()) cut(id)
    }

    /** Room messages take a random moment each, so two sent close together can swap places. */
    fun setDisorder(on: Boolean) = synchronized(lock) { disorder = on }

    /** Online play is switched off: `create` and `join` are refused. */
    fun setPaused(on: Boolean) = synchronized(lock) { paused = on }

    /** Breaks one phone's connection, as its network would. */
    fun cut(peer: PeerID, code: String) = synchronized(lock) {
        val id = seat(peer)?.let { rooms[code]?.seats?.get(it)?.connection } ?: return@synchronized
        cut(id)
    }

    /**
     * Forgets one phone's connection while leaving it open, as the real relay did when it was
     * wrongly told the phone had gone. The phone's next message is refused with `notFound`.
     */
    fun forget(peer: PeerID, code: String) = synchronized(lock) {
        val seat = seat(peer) ?: return@synchronized
        val place = rooms[code]?.seats?.get(seat) ?: return@synchronized
        val id = place.connection ?: return@synchronized
        places.remove(id)
        place.connection = null
        tell(code, seat, RelayEvent.PeerState.Dropped)
    }

    /**
     * A room from before, with nobody connected: `tokens` are its seats' tokens in order, the
     * creator's first. For a relay that starts empty with the app (the demo), so a saved game
     * can be rejoined. Does nothing if the room is there already.
     */
    fun restore(code: String, game: RelayRequest.Game, tokens: List<String>) = synchronized(lock) {
        if (rooms[code] != null || tokens.size !in 2..4) return@synchronized
        codes.removeAll { it == code }
        val seats = tokens.mapIndexed { seat, token -> seat to Seat(token, null) }.toMap(mutableMapOf())
        rooms[code] = Room(game, tokens.size, seats)
    }

    fun hasRoom(code: String): Boolean = synchronized(lock) { rooms[code]?.let { !it.isClosed } ?: false }

    /** How many seats of a room are taken, connected or not: a seat is only free once its player has left. */
    fun seatsTaken(code: String): Int = synchronized(lock) { rooms[code]?.seats?.size ?: 0 }

    // region Connections

    private fun connect(): RelaySocket = synchronized(lock) {
        if (!reachable) throw Unreachable()
        nextConnection += 1
        Socket(nextConnection).also { sockets[it.id] = it }
    }

    private fun cut(id: Int) {
        sockets[id]?.end()
        disconnected(id)
    }

    private fun disconnected(id: Int) = synchronized(lock) {
        sockets.remove(id)
        val place = places.remove(id) ?: return@synchronized
        val seat = rooms[place.code]?.seats?.get(place.seat)
        if (seat?.connection != id) return@synchronized
        seat.connection = null
        tell(place.code, place.seat, RelayEvent.PeerState.Dropped)
    }

    private fun receive(text: String, id: Int) {
        synchronized(lock) { take(text, id) }
    }

    private fun take(text: String, id: Int) {
        val request = try {
            RelayRequest.decode(text)
        } catch (_: Unreadable) {
            return send(RelayEvent.Refused(RelayEvent.Refusal.Invalid), id)
        }
        fun refuse(reason: RelayEvent.Refusal) = send(RelayEvent.Refused(reason), id)
        when (request) {
            is RelayRequest.Create -> {
                count("create")
                if (paused) return refuse(RelayEvent.Refusal.Paused)
                if (places[id] != null || request.seats !in 2..4) return refuse(RelayEvent.Refusal.Invalid)
                val code = newCode()
                val token = token()
                rooms[code] = Room(request.game, request.seats, mutableMapOf(0 to Seat(token, id)))
                places[id] = Place(code, 0)
                send(RelayEvent.Room(code, peer(0), token, emptyList()), id)
            }
            is RelayRequest.Join -> {
                count("join")
                if (paused) return refuse(RelayEvent.Refusal.Paused)
                if (places[id] != null) return refuse(RelayEvent.Refusal.Invalid)
                val room = rooms[request.code] ?: return refuse(RelayEvent.Refusal.NotFound)
                if (room.isClosed) return refuse(RelayEvent.Refusal.Ended)
                if (room.game != request.game) return refuse(RelayEvent.Refusal.NeedsUpdate)
                val seat = (1 until room.seatCount).firstOrNull { room.seats[it] == null } ?: return refuse(RelayEvent.Refusal.Full)
                val token = token()
                room.seats[seat] = Seat(token, id)
                places[id] = Place(request.code, seat)
                send(RelayEvent.Room(request.code, peer(seat), token, here(request.code, except = seat)), id)
                tell(request.code, seat, RelayEvent.PeerState.Joined)
            }
            is RelayRequest.Rejoin -> {
                count("rejoin")
                if (places[id] != null) return refuse(RelayEvent.Refusal.Invalid)
                val room = rooms[request.code] ?: return refuse(RelayEvent.Refusal.NotFound)
                if (room.isClosed) return refuse(RelayEvent.Refusal.Ended)
                val (seat, place) = room.seats.entries.firstOrNull { it.value.token == request.token }
                    ?: return refuse(RelayEvent.Refusal.NotFound)
                // The old connection may not have been noticed dead yet: this one takes the seat over.
                val old = place.connection
                if (old != null && old != id) {
                    places.remove(old)
                    sockets[old]?.end()
                    sockets.remove(old)
                }
                place.connection = id
                places[id] = Place(request.code, seat)
                send(RelayEvent.Room(request.code, peer(seat), request.token, here(request.code, except = seat)), id)
                tell(request.code, seat, RelayEvent.PeerState.Joined)
            }
            is RelayRequest.Data -> {
                count("data")
                // Not in a room on this connection (any more).
                val place = places[id] ?: return refuse(RelayEvent.Refusal.NotFound)
                val room = rooms[place.code] ?: return refuse(RelayEvent.Refusal.NotFound)
                if (room.isClosed) return
                for ((seat, other) in room.seats) {
                    if (seat == place.seat || !(request.to == null || request.to == peer(seat))) continue
                    val connection = other.connection ?: continue
                    val event = RelayEvent.Data(request.text, peer(place.seat))
                    if (disorder) {
                        val wait = Random.nextLong(0, 7)
                        scope.launch {
                            delay(wait)
                            synchronized(lock) { send(event, connection) }
                        }
                    } else {
                        send(event, connection)
                    }
                }
            }
            RelayRequest.Leave -> {
                count("leave")
                val place = places.remove(id) ?: return refuse(RelayEvent.Refusal.NotFound)
                if (place.seat == 0) rooms[place.code]?.isClosed = true else rooms[place.code]?.seats?.remove(place.seat)
                tell(place.code, place.seat, RelayEvent.PeerState.Left)
            }
            is RelayRequest.Health -> {
                count("health")
                send(RelayEvent.Health(open = !paused), id)
            }
            RelayRequest.Ping -> {
                count("ping")
                send(RelayEvent.Pong, id)
            }
            RelayRequest.Roll -> {
                count("roll")
                refuse(RelayEvent.Refusal.Invalid)
            }
            is RelayRequest.Register -> {
                count("register")
                // The first phone to register a player number owns it.
                val known = players[request.player]
                if (known != null && known.secret != request.secret) return refuse(RelayEvent.Refusal.Invalid)
                players[request.player] = Player(request.secret, request.push)
                send(RelayEvent.Registered, id)
            }
            is RelayRequest.Invite -> {
                count("invite")
                // Only into the room this connection made.
                val place = places[id]
                if (place == null || place.seat != 0 || request.to == request.player || players[request.player]?.secret != request.secret) {
                    return refuse(RelayEvent.Refusal.Invalid)
                }
                if (rooms[place.code]?.isClosed != false) return refuse(RelayEvent.Refusal.Ended)
                // One answer for unknown, notifications off and blocked.
                if (players[request.to]?.push == null || "${request.to}>${request.player}" in blocks) {
                    return refuse(RelayEvent.Refusal.Unreachable)
                }
                val invitation = Invitation(place.code, request.player, request.name, request.to)
                sent.add(invitation)
                send(RelayEvent.Invited(request.to), id)
                onInvitation?.invoke(invitation)
            }
            is RelayRequest.Block -> {
                count("block")
                if (players[request.player]?.secret != request.secret) return refuse(RelayEvent.Refusal.Invalid)
                val block = "${request.player}>${request.who}"
                if (request.on) blocks.add(block) else blocks.remove(block)
                send(RelayEvent.Blocked(request.who, request.on), id)
            }
            is RelayRequest.Decline -> {
                count("decline")
                val room = rooms[request.code]?.takeIf { !it.isClosed } ?: return
                val creator = room.seats[0]?.connection ?: return
                send(RelayEvent.Declined(request.player), creator)
            }
        }
    }

    // endregion
    // region Helpers

    private fun count(type: String) {
        counts[type] = (counts[type] ?: 0) + 1
    }

    private fun send(event: RelayEvent, id: Int) {
        sockets[id]?.out?.trySend(event.encoded())
    }

    private fun tell(code: String, seat: Int, state: RelayEvent.PeerState) {
        val room = rooms[code] ?: return
        for ((other, place) in room.seats) {
            if (other == seat) continue
            place.connection?.let { send(RelayEvent.Peer(peer(seat), state), it) }
        }
    }

    private fun here(code: String, except: Int): List<PeerID> =
        (rooms[code]?.seats ?: emptyMap()).filter { it.key != except && it.value.connection != null }.keys.sorted().map(::peer)

    private fun newCode(): String {
        if (codes.isNotEmpty()) return codes.removeAt(0)
        while (true) {
            val code = (0 until RoomCode.LENGTH).map { RoomCode.ALPHABET.random() }.joinToString("")
            if (rooms[code] == null) return code
        }
    }

    private fun token(): String = UUID.randomUUID().toString().uppercase() + UUID.randomUUID().toString().uppercase()
    private fun peer(seat: Int): PeerID = PeerID("p$seat")
    private fun seat(peer: PeerID): Int? = peer.raw.drop(1).toIntOrNull()

    // endregion
}
