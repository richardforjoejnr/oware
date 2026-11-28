package com.richardforjoe.matchkit

import java.util.UUID
import kotlin.coroutines.ContinuationInterceptor
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * What a room needs to know about a game: how the host applies an intent, and when a guest
 * takes a snapshot. Each app supplies one (for example over `OwareMatch`).
 *
 * `Match` must compare with `==` (a data class). Swift asks for `Codable` on both types; here
 * the rules carry a [JsonCoder] for each.
 */
interface RoomRules<Match : Any, Intent> {
    /** Seat 0 is the host. */
    val seatCount: Int
    val matchCoder: JsonCoder<Match>
    val intentCoder: JsonCoder<Intent>

    /** The match after `seat` asks for `intent`; throws if the rules refuse it. */
    fun applying(intent: Intent, from: Int, to: Match): Match

    /** Whether a guest holding `current` should take `snapshot` (later, not stale or repeated). */
    fun shouldReplace(current: Match, with: Match): Boolean
}

/**
 * How patient a room is. Each transport brings its own: phones side by side notice a break in
 * seconds, while mobile data is slower to come back and every ping through the relay is paid for.
 */
data class RoomTiming(
    /** A ping goes out this often. */
    val heartbeatInterval: Double,
    /** A seat silent this long is shown as reconnecting. */
    val quietAfter: Double,
    /** A seat silent this long is given up, or, when seats are kept, the player is asked what to do. */
    val lostAfter: Double,
    /**
     * A seat silent for `lostAfter` stays that player's: it is reported (`SeatLost`), and again
     * after as long again, and the player decides whether to wait. Online, where a phone can be
     * off the network for minutes and the app closed meanwhile (docs/ONLINE_PLAY.md §5).
     */
    val keepsSeats: Boolean = false,
) {
    companion object {
        /** 15 s: the owner found a minute too long and 10 s too short. (Nearby play is iOS only; the tests use it.) */
        val nearby = RoomTiming(heartbeatInterval = 2.0, quietAfter = 4.0, lostAfter = 15.0)

        /** docs/ONLINE_PLAY.md §5, Connections. */
        val online = RoomTiming(heartbeatInterval = 10.0, quietAfter = 25.0, lostAfter = 90.0, keepsSeats = true)
    }
}

/**
 * What a phone keeps so its game can carry on after the app was closed (docs/ONLINE_PLAY.md §5):
 * enough, with the match, to make the room again with [Room.resuming]. The tokens are secrets:
 * whoever holds one is that seat.
 */
data class RoomSave(
    /** This phone's seat. Seat 0 is the phone in charge. */
    val seat: Int,
    val names: Map<Int, String>,
    /** The phone in charge: every other seat's token. Any other phone: its own. */
    val tokens: Map<Int, UUID>,
    /** The number on this phone's last message. */
    val sequence: Int,
) {
    /** For keeping on this phone. Not a wire format: no other phone reads it. */
    fun toJson(): JsonObject = buildJsonObject {
        put("seat", seat)
        put("names", buildJsonObject { names.forEach { (seat, name) -> put(seat.toString(), name) } })
        put("tokens", buildJsonObject { tokens.forEach { (seat, token) -> put(seat.toString(), token.wire) } })
        put("sequence", sequence)
    }

    companion object {
        fun fromJson(json: JsonElement): RoomSave {
            val o = json.asObject()
            val names = o.obj("names")
            val tokens = o.obj("tokens")
            return RoomSave(
                seat = o.int("seat"),
                names = names.keys.associate { seat(it) to names.text(it) },
                tokens = tokens.keys.associate { seat(it) to uuid(tokens.text(it)) },
                sequence = o.int("sequence"),
            )
        }
    }
}

private fun seat(text: String): Int = text.toIntOrNull() ?: throw Unreadable("seat $text is not a number")

sealed interface Refusal {
    data object RoomFull : Refusal
    data object Declined : Refusal

    /** The phones run different versions of the room protocol; whoever is older should update. */
    data class NeedsUpdate(val hostVersion: Int) : Refusal
}

/**
 * What the phones in one game send each other, inside an [Envelope]. The JSON is written by
 * hand (below) and pinned by the examples in `shared/vectors/room-v2`.
 *
 * One object with a `type`, and that kind's values beside it:
 * `{"type": "hello", "name": "Kofi"}`, `{"type": "refused", "reason": "roomFull"}`.
 */
sealed interface RoomMessage<out M, out I> {
    /** `rejoin` is the token from an earlier `welcome`, to take the same seat back. */
    data class Hello(val name: String, val rejoin: UUID? = null) : RoomMessage<Nothing, Nothing>
    data class Welcome<out M>(val seat: Int, val token: UUID, val names: Map<Int, String>, val snapshot: M) : RoomMessage<M, Nothing>
    data class Refused(val refusal: Refusal) : RoomMessage<Nothing, Nothing>
    data class Intent<out I>(val intent: I) : RoomMessage<Nothing, I>
    data class Snapshot<out M>(val snapshot: M) : RoomMessage<M, Nothing>
    data object Ping : RoomMessage<Nothing, Nothing>
    data object Bye : RoomMessage<Nothing, Nothing>

    /**
     * The sender's player number, so the other player can ask for another game later. Sent once
     * seated, and only by a phone that has one. An app from before this was added drops it.
     */
    data class Player(val player: String) : RoomMessage<Nothing, Nothing>

    companion object {
        /** Throws [Unreadable], or whatever a coder throws, when the JSON is not a room message. */
        fun <M, I> fromJson(json: JsonElement, match: JsonCoder<M>, intent: JsonCoder<I>): RoomMessage<M, I> {
            val o = json.asObject()
            return when (val type = o.text("type")) {
                "hello" -> Hello(o.text("name"), o.textOrNull("rejoin")?.let(::uuid))
                "welcome" -> {
                    val names = o.obj("names")
                    Welcome(
                        seat = o.int("seat"),
                        token = uuid(o.text("token")),
                        names = names.keys.associate { seat(it) to names.text(it) },
                        snapshot = match.decode(o.need("snapshot")),
                    )
                }
                "refused" -> when (val reason = o.text("reason")) {
                    "roomFull" -> Refused(Refusal.RoomFull)
                    "declined" -> Refused(Refusal.Declined)
                    "needsUpdate" -> Refused(Refusal.NeedsUpdate(o.int("hostVersion")))
                    else -> throw Unreadable("unknown reason $reason")
                }
                "intent" -> Intent(intent.decode(o.need("intent")))
                "snapshot" -> Snapshot(match.decode(o.need("snapshot")))
                "ping" -> Ping
                "bye" -> Bye
                "player" -> Player(o.text("player"))
                else -> throw Unreadable("unknown message $type")
            }
        }

        /** An envelope with a room message in it, from the bytes a transport delivers. */
        fun <M, I> envelope(data: ByteArray, match: JsonCoder<M>, intent: JsonCoder<I>): Envelope<RoomMessage<M, I>> =
            Envelope.fromJson(parseJson(data)) { fromJson(it, match, intent) }
    }
}

fun <M, I> RoomMessage<M, I>.toJson(match: JsonCoder<M>, intent: JsonCoder<I>): JsonObject {
    val message = this
    return buildJsonObject {
        when (message) {
            is RoomMessage.Hello -> {
                put("type", "hello")
                put("name", message.name)
                message.rejoin?.let { put("rejoin", it.wire) }
            }
            is RoomMessage.Welcome -> {
                put("type", "welcome")
                put("seat", message.seat)
                put("token", message.token.wire)
                put("names", buildJsonObject { message.names.forEach { (seat, name) -> put(seat.toString(), name) } })
                put("snapshot", match.encode(message.snapshot))
            }
            is RoomMessage.Refused -> {
                put("type", "refused")
                when (val refusal = message.refusal) {
                    Refusal.RoomFull -> put("reason", "roomFull")
                    Refusal.Declined -> put("reason", "declined")
                    is Refusal.NeedsUpdate -> {
                        put("reason", "needsUpdate")
                        put("hostVersion", refusal.hostVersion)
                    }
                }
            }
            is RoomMessage.Intent -> {
                put("type", "intent")
                put("intent", intent.encode(message.intent))
            }
            is RoomMessage.Snapshot -> {
                put("type", "snapshot")
                put("snapshot", match.encode(message.snapshot))
            }
            RoomMessage.Ping -> put("type", "ping")
            RoomMessage.Bye -> put("type", "bye")
            is RoomMessage.Player -> {
                put("type", "player")
                put("player", JsonPrimitive(message.player))
            }
        }
    }
}

/** The bytes a transport carries: the envelope as JSON text. */
fun <M, I> Envelope<RoomMessage<M, I>>.encoded(match: JsonCoder<M>, intent: JsonCoder<I>): ByteArray =
    toJson { it.toJson(match, intent) }.toString().toByteArray(Charsets.UTF_8)

sealed interface RoomEvent<out Match> {
    /** Host: someone asks to join. Answer with `accept` or `decline`. */
    data class JoinRequest(val peer: PeerID, val name: String) : RoomEvent<Nothing>

    /** A seat was taken: on the host, by a guest; on a guest, its own seat. */
    data class Seated(val seat: Int, val name: String) : RoomEvent<Nothing>

    /** Guest: the host said no, or cannot talk to this phone. */
    data class Refused(val refusal: Refusal) : RoomEvent<Nothing>
    data class Snapshot<out Match>(val match: Match) : RoomEvent<Match>

    /** Nothing heard from that seat for a while. */
    data class Reconnecting(val seat: Int) : RoomEvent<Nothing>
    data class Back(val seat: Int) : RoomEvent<Nothing>

    /**
     * That seat has gone silent too long. On a guest, seat 0 means the host's phone. Where seats
     * are kept ([RoomTiming.keepsSeats]) the seat is still theirs, `Back` may follow, and this
     * is sent again after each further wait.
     */
    data class SeatLost(val seat: Int) : RoomEvent<Nothing>

    /** That seat left on purpose (said goodbye): no point waiting for it. */
    data class Left(val seat: Int) : RoomEvent<Nothing>
}

/**
 * Seats, the host's checks, snapshots and rejoining, over any transport (docs/MULTIPLAYER.md §2).
 *
 * The host is in charge: guests send intents, the host applies them with [RoomRules] and sends
 * everyone the whole match. The host's own moves go through the same path.
 *
 * Swift keeps a room on the main actor. Here a room lives on the dispatcher in the `context` it
 * is made with, which must run one thing at a time: `Dispatchers.Main` in an app, or
 * `Dispatchers.Default.limitedParallelism(1)`. Events from the transport are handled there one
 * after another, in the order they came; `onEvent` and `onPlayer` are called there; and the
 * room's values (`match`, `seats`, `pending`…) and its plain functions (`reconnect`, `stop`,
 * `startHeartbeat`, `save`) are for that dispatcher only. The suspending functions move to it by
 * themselves, so they can be called from anywhere.
 */
class Room<Match : Any, Intent> private constructor(
    val role: Role,
    val rules: RoomRules<Match, Intent>,
    val name: String,
    /** How often a ping goes out, and how long a silent seat is waited for. */
    val timing: RoomTiming,
    private var transport: MatchTransport,
    private val clock: RoomClock,
    private val protocolVersion: Int,
    context: CoroutineContext,
) {
    enum class Role { Host, Guest }

    data class Seat(val name: String, val isReconnecting: Boolean = false)

    private val confined: CoroutineContext = context.minusKey(Job).also {
        requireNotNull(it[ContinuationInterceptor]) { "a room needs a dispatcher that runs one thing at a time" }
    }
    private val scope = CoroutineScope(confined + SupervisorJob())

    var match: Match? = null
        private set
    var mySeat: Int? = null
        private set
    private var seated = mutableMapOf<Int, Seat>()
    val seats: Map<Int, Seat> get() = seated
    private val asking = LinkedHashMap<PeerID, String>()

    /** Host: people waiting for an answer, by peer. */
    val pending: Map<PeerID, String> get() = asking
    var onEvent: ((RoomEvent<Match>) -> Unit)? = null

    /** This phone's player number, told to the others once seated. Set before anyone connects. */
    var player: String? = null
    private val met = mutableMapOf<Int, String>()

    /** The other seats' player numbers, as their phones gave them. */
    val players: Map<Int, String> get() = met

    /** A seat's player number has arrived. */
    var onPlayer: ((seat: Int, player: String) -> Unit)? = null

    private var listener: Job? = null

    /** Which `listen()` is the current one: an older listener stops at its next event. */
    private var listening = 0
    private var heartbeat: Job? = null
    private var sequence = 0
    private var filter = SequenceFilter()
    private val peerForSeat = mutableMapOf<Int, PeerID>()
    private val lastHeard = mutableMapOf<Int, Double>()

    /** Seats are kept: when each silent seat was last reported. */
    private val reportedLost = mutableMapOf<Int, Double>()

    /** Host: each guest seat's rejoin token. */
    private val tokens = mutableMapOf<Int, UUID>()

    /** Guest: the host, and the token to take this seat back. */
    private var hostPeer: PeerID? = null
    private var token: UUID? = null

    /** Guest: moves sent while not connected to the host, sent once it has us back. */
    private var waiting = mutableListOf<Intent>()

    /** Guest: on a new connection, not yet let back in by the host. */
    private var awaitingWelcome = false
    private var stopped = false

    /** Peers whose leaving has been told. */
    private val goodbyes = mutableSetOf<PeerID>()

    companion object {
        /** More messages than a phone sends between saving and the app closing. */
        const val RESUME_GAP = 1_000_000

        /** Opens a room with the host in seat 0. */
        fun <Match : Any, Intent> hosting(
            match: Match,
            name: String,
            rules: RoomRules<Match, Intent>,
            transport: MatchTransport,
            context: CoroutineContext,
            clock: RoomClock = SystemClock(),
            timing: RoomTiming = RoomTiming.nearby,
            protocolVersion: Int = MatchKit.PROTOCOL_VERSION,
        ): Room<Match, Intent> = Room(Role.Host, rules, name, timing, transport, clock, protocolVersion, context).apply {
            this.match = match
            mySeat = 0
            seated[0] = Seat(name)
            listen()
        }

        /** Joins the room at the other end of `transport` once it connects. */
        fun <Match : Any, Intent> joining(
            name: String,
            rules: RoomRules<Match, Intent>,
            transport: MatchTransport,
            context: CoroutineContext,
            clock: RoomClock = SystemClock(),
            timing: RoomTiming = RoomTiming.nearby,
            protocolVersion: Int = MatchKit.PROTOCOL_VERSION,
        ): Room<Match, Intent> = Room(Role.Guest, rules, name, timing, transport, clock, protocolVersion, context).apply { listen() }

        /**
         * Carries on a game this phone was in before the app closed: the same seat, names and
         * tokens, and the match as it was saved. Nobody else has been heard from yet, so every other
         * seat starts as reconnecting; a guest asks for its seat back as soon as the host connects.
         */
        fun <Match : Any, Intent> resuming(
            save: RoomSave,
            match: Match,
            rules: RoomRules<Match, Intent>,
            transport: MatchTransport,
            context: CoroutineContext,
            clock: RoomClock = SystemClock(),
            timing: RoomTiming = RoomTiming.online,
            protocolVersion: Int = MatchKit.PROTOCOL_VERSION,
        ): Room<Match, Intent> = Room(
            if (save.seat == 0) Role.Host else Role.Guest, rules, save.names[save.seat] ?: "", timing, transport, clock, protocolVersion, context,
        ).apply {
            this.match = match
            mySeat = save.seat
            for ((seat, seatName) in save.names) {
                seated[seat] = Seat(seatName, isReconnecting = seat != save.seat)
                if (seat != save.seat) lastHeard[seat] = clock.now
            }
            if (role == Role.Host) {
                tokens.putAll(save.tokens)
            } else {
                token = save.tokens[save.seat]
                awaitingWelcome = true
            }
            // A phone that stayed in the game has counted this one's messages: carry on well past
            // the last it can have heard, or everything from here would be dropped as old.
            sequence = save.sequence + RESUME_GAP
            listen()
        }
    }

    /** What to keep so this phone can come back to the game; null until it has a seat and a match. */
    val save: RoomSave?
        get() {
            val seat = mySeat ?: return null
            if (match == null) return null
            val held = if (role == Role.Host) tokens.toMap() else token?.let { mapOf(seat to it) } ?: emptyMap()
            return RoomSave(seat, names, held, sequence)
        }

    // region Asking

    /** Host: seats someone who asked. Anyone else waiting is refused once the room is full. */
    suspend fun accept(peer: PeerID) = withContext(confined) {
        if (role != Role.Host) return@withContext
        val current = match ?: return@withContext
        val guestName = asking.remove(peer) ?: return@withContext
        val seat = (1 until rules.seatCount).firstOrNull { seated[it] == null }
        if (seat == null) {
            post(RoomMessage.Refused(Refusal.RoomFull), peer)
            return@withContext
        }
        val seatToken = UUID.randomUUID()
        tokens[seat] = seatToken
        seated[seat] = Seat(guestName)
        peerForSeat[seat] = peer
        lastHeard[seat] = clock.now
        post(RoomMessage.Welcome(seat, seatToken, names, current), peer)
        introduce(peer)
        onEvent?.invoke(RoomEvent.Seated(seat, guestName))
        if (isFull) {
            for (other in asking.keys.toList()) {
                asking.remove(other)
                post(RoomMessage.Refused(Refusal.RoomFull), other)
            }
        }
    }

    suspend fun decline(peer: PeerID) = withContext(confined) {
        if (role == Role.Host && asking.remove(peer) != null) post(RoomMessage.Refused(Refusal.Declined), peer)
    }

    /**
     * Host: no more players, whatever seats are free (the game is under way). Whoever asked is
     * told the room is full.
     */
    suspend fun turnAway(peer: PeerID) = withContext(confined) {
        if (role == Role.Host && asking.remove(peer) != null) post(RoomMessage.Refused(Refusal.RoomFull), peer)
    }

    /**
     * Host: sends away someone already seated, before the game (Not now after letting them in).
     * They are told no, as if declined, and the seat is free for the next one to ask.
     */
    suspend fun dismiss(seat: Int) = withContext(confined) {
        if (role != Role.Host || seat == 0) return@withContext
        val peer = peerForSeat[seat] ?: return@withContext
        seated.remove(seat)
        tokens.remove(seat)
        peerForSeat.remove(seat)
        lastHeard.remove(seat)
        post(RoomMessage.Refused(Refusal.Declined), peer)
    }

    // endregion
    // region Playing

    /**
     * Host: applies the intent from seat 0 and sends everyone the result; throws if the rules
     * refuse it (or [MessageTooLarge]). Guest: sends it to the host, whose snapshot comes back as
     * an event.
     */
    suspend fun send(intent: Intent) = withContext(confined) {
        when (role) {
            Role.Host -> {
                val current = match ?: return@withContext
                val next = rules.applying(intent, 0, current)
                checkSize(RoomMessage.Snapshot(next))
                match = next
                onEvent?.invoke(RoomEvent.Snapshot(next))
                post(RoomMessage.Snapshot(next), null)
            }
            Role.Guest -> {
                val host = hostPeer
                if (host == null || awaitingWelcome) {
                    waiting.add(intent)
                } else {
                    post(RoomMessage.Intent(intent), host)
                }
            }
        }
    }

    /** Host: starts a new match with everyone seated (a rematch both players agreed to). */
    suspend fun replaceMatch(with: Match) = withContext(confined) {
        if (role != Role.Host) return@withContext
        match = with
        onEvent?.invoke(RoomEvent.Snapshot(with))
        post(RoomMessage.Snapshot(with), null)
    }

    // endregion
    // region Connection

    /**
     * Sends a ping and checks who has gone quiet. [startHeartbeat] calls it every
     * `timing.heartbeatInterval`; tests call it by hand with a [ManualClock].
     */
    suspend fun tick() = withContext(confined) {
        if (stopped) return@withContext
        post(RoomMessage.Ping, if (role == Role.Host) null else hostPeer)
        val now = clock.now
        for ((seat, heard) in lastHeard.toMap()) {
            if (seat == mySeat) continue
            val silence = now - heard
            if (silence >= timing.lostAfter) {
                if (timing.keepsSeats) reportLost(seat, now) else lose(seat)
            } else if (silence >= timing.quietAfter && seated[seat]?.isReconnecting == false) {
                setReconnecting(seat, true)
                onEvent?.invoke(RoomEvent.Reconnecting(seat))
            }
        }
    }

    fun startHeartbeat() {
        heartbeat?.cancel()
        val interval = (timing.heartbeatInterval * 1_000).toLong()
        heartbeat = scope.launch {
            while (isActive) {
                delay(interval)
                tick()
            }
        }
    }

    /** Guest: carries on over a new connection to the same host, asking for the same seat. */
    fun reconnect(over: MatchTransport) {
        if (role != Role.Guest) return
        transport.close()
        transport = over
        hostPeer = null
        awaitingWelcome = true
        filter = SequenceFilter()
        listen()
    }

    /** Says goodbye and stops. */
    suspend fun leave() = withContext(confined) {
        post(RoomMessage.Bye, if (role == Role.Host) null else hostPeer)
        stop()
    }

    fun stop() {
        stopped = true
        heartbeat?.cancel()
        listener?.cancel()
        transport.close()
    }

    // endregion
    // region Receiving

    /**
     * One reader per transport, taking its events one at a time and in order. A new `listen()`
     * (after `reconnect`) retires the one before: it finishes the event it is on, as a cancelled
     * Swift task does, and takes no more.
     */
    private fun listen() {
        val events = transport.events
        listening += 1
        val mine = listening
        listener = scope.launch {
            for (event in events) {
                if (mine != listening || stopped) break
                handle(event)
            }
        }
    }

    private suspend fun handle(event: TransportEvent) {
        when (event) {
            is TransportEvent.Connected -> {
                val peer = event.peer
                goodbyes.remove(peer)   // someone new may hold this place at the carrier
                when (role) {
                    Role.Guest -> {
                        // The first connection, or the same host on a fresh one (online, after either
                        // phone's link came back): ask for the seat again and take the match as it is now.
                        if (hostPeer == null || hostPeer == peer) {
                            hostPeer = peer
                            if (token != null) awaitingWelcome = true
                            post(RoomMessage.Hello(name, token), peer)
                        }
                    }
                    Role.Host -> {
                        // A seated phone on a fresh connection may have missed moves.
                        val current = match
                        if (seat(of = peer) != null && current != null) post(RoomMessage.Snapshot(current), peer)
                    }
                }
            }
            is TransportEvent.Disconnected -> {
                val peer = event.peer
                asking.remove(peer)
                filter.forget(peer)
                // Guest: the link to the host is down. Moves made now are held until it has us back.
                if (role == Role.Guest && peer == hostPeer && token != null) awaitingWelcome = true
                val seat = seat(of = peer)
                if (seat != null) {
                    peerForSeat.remove(seat)
                    if (seated[seat]?.isReconnecting == false) {
                        setReconnecting(seat, true)
                        onEvent?.invoke(RoomEvent.Reconnecting(seat))
                    }
                }
            }
            is TransportEvent.Left -> {
                // Whoever next holds this place at the carrier starts afresh.
                asking.remove(event.peer)
                filter.forget(event.peer)
                farewell(event.peer)
            }
            is TransportEvent.Received -> receive(event.data, event.from)
        }
    }

    /** A phone has gone for good: by its own goodbye, or the carrier's word. Told once. */
    private fun farewell(from: PeerID) {
        if (!goodbyes.add(from)) return
        when (role) {
            Role.Host -> seat(of = from)?.let { lose(it, left = true) }
            Role.Guest -> if (hostPeer == null || from == hostPeer) lose(0, left = true)
        }
    }

    private suspend fun receive(data: ByteArray, from: PeerID) {
        val header = EnvelopeHeader.decode(data) ?: return
        // Another version of the protocol, older or newer: the body cannot be trusted to mean the same.
        if (header.protocolVersion != protocolVersion) {
            when (role) {
                Role.Host -> post(RoomMessage.Refused(Refusal.NeedsUpdate(protocolVersion)), from)
                Role.Guest -> if (from == hostPeer) onEvent?.invoke(RoomEvent.Refused(Refusal.NeedsUpdate(header.protocolVersion)))
            }
            return
        }
        // A message this phone cannot read (a later kind of intent, say) is dropped, and not counted.
        val envelope = attempt { RoomMessage.envelope(data, rules.matchCoder, rules.intentCoder) } ?: return
        if (!filter.accept(envelope.sequence, from)) return
        val seat = seat(of = from)
        if (seat != null && heard(seat) && role == Role.Host) {
            // Back from a quiet spell: it may have missed moves.
            match?.let { post(RoomMessage.Snapshot(it), from) }
        }
        when (role) {
            Role.Host -> hostReceives(envelope.body, from)
            Role.Guest -> if (from == hostPeer) guestReceives(envelope.body)
        }
    }

    private suspend fun hostReceives(message: RoomMessage<Match, Intent>, from: PeerID) {
        when (message) {
            is RoomMessage.Hello -> {
                val current = match
                val seat = message.rejoin?.let { rejoin -> tokens.entries.firstOrNull { it.value == rejoin }?.key }
                if (message.rejoin != null && seat != null && current != null) {
                    peerForSeat[seat] = from
                    heard(seat)
                    post(RoomMessage.Welcome(seat, message.rejoin, names, current), from)
                    introduce(from)
                } else if (isFull) {
                    post(RoomMessage.Refused(Refusal.RoomFull), from)
                } else {
                    asking[from] = message.name
                    onEvent?.invoke(RoomEvent.JoinRequest(from, message.name))
                }
            }
            is RoomMessage.Intent -> {
                val seat = seat(of = from) ?: return
                val current = match ?: return
                val next = attempt {
                    rules.applying(message.intent, seat, current).also { checkSize(RoomMessage.Snapshot(it)) }
                }
                if (next != null) {
                    match = next
                    onEvent?.invoke(RoomEvent.Snapshot(next))
                    post(RoomMessage.Snapshot(next), null)
                } else {
                    // Refused: send the match as it stands, so the guest's screen catches up.
                    post(RoomMessage.Snapshot(current), from)
                }
            }
            RoomMessage.Bye -> farewell(from)
            is RoomMessage.Player -> seat(of = from)?.let { met(it, message.player) }
            is RoomMessage.Snapshot, is RoomMessage.Welcome, is RoomMessage.Refused, RoomMessage.Ping -> Unit   // only the host decides what the match is
        }
    }

    private fun guestReceives(message: RoomMessage<Match, Intent>) {
        when (message) {
            is RoomMessage.Welcome -> {
                val rejoining = token == message.token
                mySeat = message.seat
                token = message.token
                seated = message.names.mapValuesTo(mutableMapOf()) { Seat(it.value) }
                heard(0)
                onEvent?.invoke(if (rejoining) RoomEvent.Back(0) else RoomEvent.Seated(message.seat, name))
                take(message.snapshot)
                awaitingWelcome = false
                val held = waiting
                waiting = mutableListOf()
                val host = hostPeer
                if (host != null) {
                    scope.launch {
                        introduce(host)
                        for (intent in held) post(RoomMessage.Intent(intent), host)
                    }
                }
            }
            is RoomMessage.Refused -> onEvent?.invoke(RoomEvent.Refused(message.refusal))
            is RoomMessage.Snapshot -> take(message.snapshot)
            RoomMessage.Bye -> hostPeer?.let { farewell(it) } ?: lose(0, left = true)
            is RoomMessage.Player -> if (mySeat != null) met(0, message.player)
            is RoomMessage.Hello, is RoomMessage.Intent, RoomMessage.Ping -> Unit
        }
    }

    // endregion
    // region Helpers

    private val isFull: Boolean get() = (1 until rules.seatCount).all { seated[it] != null }

    private val names: Map<Int, String> get() = seated.mapValues { it.value.name }

    /** Tells a phone just seated who this one is, if it has a player number. */
    private suspend fun introduce(to: PeerID) {
        val mine = player
        if (!mine.isNullOrEmpty()) post(RoomMessage.Player(mine), to)
    }

    private fun met(seat: Int, theirs: String) {
        if (theirs.isEmpty() || theirs.codePointCount(0, theirs.length) > 64 || met[seat] == theirs) return
        met[seat] = theirs
        onPlayer?.invoke(seat, theirs)
    }

    private fun seat(of: PeerID): Int? = when (role) {
        Role.Guest -> if (of == hostPeer && mySeat != null) 0 else null
        Role.Host -> peerForSeat.entries.firstOrNull { it.value == of }?.key
    }

    private fun setReconnecting(seat: Int, on: Boolean) {
        seated[seat]?.let { seated[seat] = it.copy(isReconnecting = on) }
    }

    /** True when the seat was reconnecting and is back. */
    private fun heard(seat: Int): Boolean {
        lastHeard[seat] = clock.now
        reportedLost.remove(seat)
        if (seated[seat]?.isReconnecting != true) return false
        setReconnecting(seat, false)
        onEvent?.invoke(RoomEvent.Back(seat))
        return true
    }

    private fun take(snapshot: Match) {
        val current = match
        if (current != null && (current == snapshot || !rules.shouldReplace(current, snapshot))) return
        match = snapshot
        onEvent?.invoke(RoomEvent.Snapshot(snapshot))
    }

    /** The seat is kept: say it has been silent too long, now and after each further `lostAfter`. */
    private fun reportLost(seat: Int, now: Double) {
        val last = reportedLost[seat]
        if (last != null && now - last < timing.lostAfter) return
        reportedLost[seat] = now
        setReconnecting(seat, true)
        onEvent?.invoke(RoomEvent.SeatLost(seat))
    }

    private fun lose(seat: Int, left: Boolean = false) {
        if (seated[seat] == null && !(role == Role.Guest && seat == 0)) return
        seated.remove(seat)
        if (role == Role.Host) {
            tokens.remove(seat)
            peerForSeat.remove(seat)
        }
        lastHeard.remove(seat)
        reportedLost.remove(seat)
        onEvent?.invoke(if (left) RoomEvent.Left(seat) else RoomEvent.SeatLost(seat))
    }

    private fun sized(envelope: Envelope<RoomMessage<Match, Intent>>): ByteArray {
        val data = envelope.encoded(rules.matchCoder, rules.intentCoder)
        if (data.size > MatchKit.MAX_MESSAGE_BYTES) throw MessageTooLarge(data.size)
        return data
    }

    private fun encode(message: RoomMessage<Match, Intent>): ByteArray {
        sequence += 1
        return sized(Envelope(protocolVersion, sequence, message))
    }

    private fun checkSize(message: RoomMessage<Match, Intent>) {
        sized(Envelope(protocolVersion, sequence + 1, message))
    }

    private suspend fun post(message: RoomMessage<Match, Intent>, to: PeerID?) {
        if (stopped) return
        val data = attempt { encode(message) } ?: return
        // To everyone, the host means everyone seated, not people still waiting for an answer.
        if (role == Role.Host && to == null) {
            for (target in peerForSeat.values.toList()) attempt { transport.send(data, target) }
        } else {
            attempt { transport.send(data, to) }
        }
    }

    /** Swift's `try?`: null when `block` throws. Being cancelled is not a failure and is passed on. */
    private inline fun <T> attempt(block: () -> T): T? = try {
        block()
    } catch (error: CancellationException) {
        throw error
    } catch (_: Exception) {
        null
    }

    // endregion
}
