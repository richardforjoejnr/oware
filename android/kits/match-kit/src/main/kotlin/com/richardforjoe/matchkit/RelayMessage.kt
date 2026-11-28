package com.richardforjoe.matchkit

import java.net.URI
import java.net.URISyntaxException
import java.net.URLDecoder
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.CodingErrorAction
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * The relay: a small service that makes rooms with a code and passes messages between the phones
 * in a room (docs/ONLINE_PLAY.md §5). It never reads a room message; those ride inside `data`.
 *
 * This file is the relay's wire format, version 1. Every message is one JSON object with a
 * `type`. The examples in `shared/vectors/relay-v1` are the contract: this code, the Swift code
 * and the relay's are all tested against them.
 */
object Relay {
    /** Sent with `create`, `join` and `rejoin`. The relay serves the last two versions. */
    const val VERSION = 1

    /** API Gateway closes a connection on a larger frame, and bills in steps of this size. */
    const val MAX_FRAME_BYTES = 32 * 1024

    /** The phone that made the room. It is in charge of the game, as the host is in nearby play. */
    val creator = PeerID("p0")
}

/** Phone → relay. */
sealed interface RelayRequest {
    /**
     * Which game, and which versions of the room protocol and the match format this phone
     * speaks. A phone that joins a room made with other numbers is refused with `needsUpdate`.
     */
    data class Game(val name: String, val protocolVersion: Int, val formatVersion: Int)

    /** The creator's signed purchase, for when starting a game is paid (off at first). */
    data class Proof(
        /** `apple` or `google`: who signed it. */
        val store: String,
        val transaction: String,
    )

    /** The room message was not UTF-8 text, so it cannot ride inside `data`. */
    class NotText : Exception("the room message is not UTF-8 text")

    /**
     * Where a notification for this phone goes: its token, and which of the two services gave it
     * (`sandbox` for a build run from Xcode, `production` for every other).
     */
    data class Push(val token: String, val env: Env) {
        enum class Env(val rawValue: String) {
            Sandbox("sandbox"),
            Production("production");

            companion object {
                fun fromRawValue(value: String): Env? = entries.firstOrNull { it.rawValue == value }
            }
        }
    }

    data class Create(val game: Game, val seats: Int, val install: String, val proof: Proof? = null) : RelayRequest
    data class Join(val code: String, val game: Game, val install: String) : RelayRequest

    /** Takes the same seat back with the token from `room`. */
    data class Rejoin(val code: String, val token: String) : RelayRequest

    /** A room message, to one peer or to everyone else in the room. */
    data class Data(val text: String, val to: PeerID? = null) : RelayRequest

    /** Ludo: asks the relay for the next roll. */
    data object Roll : RelayRequest
    data object Leave : RelayRequest
    data object Ping : RelayRequest

    /** A `ping` that names a game: is online play there, and is this game open? Asked as the app opens. */
    data class Health(val game: String) : RelayRequest

    /**
     * This phone may be invited again: `player` is its player number, which other phones are
     * given; `secret` proves later messages come from the same phone and is told only to the
     * relay. Without `push` the phone cannot be notified.
     */
    data class Register(val game: String, val player: String, val secret: String, val push: Push? = null) : RelayRequest

    /** From the phone that made the room: notify `to` that `name` wants to play, with this room's code. */
    data class Invite(val player: String, val secret: String, val to: String, val name: String) : RelayRequest

    /** `on`: invitations from `who` are refused from now on. Off undoes it. */
    data class Block(val game: String, val player: String, val secret: String, val who: String, val on: Boolean) : RelayRequest

    /** "Not now" to an invitation: the phone waiting in that room is told. */
    data class Decline(val code: String, val player: String) : RelayRequest

    fun toJson(): JsonObject = buildJsonObject {
        fun write(game: Game) {
            put("v", Relay.VERSION)
            put("game", game.name)
            put("protocol", game.protocolVersion)
            put("format", game.formatVersion)
        }
        when (val request = this@RelayRequest) {
            is Create -> {
                put("type", "create")
                write(request.game)
                put("seats", request.seats)
                put("install", request.install)
                request.proof?.let {
                    put("proof", buildJsonObject {
                        put("store", it.store)
                        put("transaction", it.transaction)
                    })
                }
            }
            is Join -> {
                put("type", "join")
                write(request.game)
                put("code", request.code)
                put("install", request.install)
            }
            is Rejoin -> {
                put("type", "rejoin")
                put("v", Relay.VERSION)
                put("code", request.code)
                put("token", request.token)
            }
            is Data -> {
                put("type", "data")
                request.to?.let { put("to", it.raw) }
                put("data", request.text)
            }
            Roll -> put("type", "roll")
            Leave -> put("type", "leave")
            Ping -> put("type", "ping")
            is Health -> {
                put("type", "ping")
                put("game", request.game)
            }
            is Register -> {
                put("type", "register")
                put("v", Relay.VERSION)
                put("game", request.game)
                put("player", request.player)
                put("secret", request.secret)
                request.push?.let {
                    put("push", buildJsonObject {
                        put("token", it.token)
                        put("env", it.env.rawValue)
                    })
                }
            }
            is Invite -> {
                put("type", "invite")
                put("v", Relay.VERSION)
                put("player", request.player)
                put("secret", request.secret)
                put("to", request.to)
                put("name", request.name)
            }
            is Block -> {
                put("type", "block")
                put("v", Relay.VERSION)
                put("game", request.game)
                put("player", request.player)
                put("secret", request.secret)
                put("who", request.who)
                put("on", request.on)
            }
            is Decline -> {
                put("type", "decline")
                put("v", Relay.VERSION)
                put("code", request.code)
                put("player", request.player)
            }
        }
    }

    /** The text that goes over the WebSocket. */
    fun encoded(): String = toJson().toString()

    companion object {
        /** A room message as it comes from `Room`: JSON bytes. Throws [NotText] when they are not UTF-8. */
        fun data(message: ByteArray, to: PeerID?): Data {
            val strict = Charsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
            val text = try {
                strict.decode(ByteBuffer.wrap(message)).toString()
            } catch (_: CharacterCodingException) {
                throw NotText()
            }
            return Data(text, to)
        }

        /** Throws [Unreadable] when the JSON is not a request. */
        fun fromJson(json: JsonElement): RelayRequest {
            val o = json.asObject()
            fun game() = Game(o.text("game"), o.int("protocol"), o.int("format"))
            return when (val type = o.text("type")) {
                "create" -> Create(
                    game(), o.int("seats"), o.text("install"),
                    if (o.has("proof")) o.obj("proof").let { Proof(it.text("store"), it.text("transaction")) } else null,
                )
                "join" -> Join(o.text("code"), game(), o.text("install"))
                "rejoin" -> Rejoin(o.text("code"), o.text("token"))
                "data" -> Data(o.text("data"), o.textOrNull("to")?.let(::PeerID))
                "roll" -> Roll
                "leave" -> Leave
                "ping" -> o.textOrNull("game")?.let(::Health) ?: Ping
                "register" -> Register(
                    o.text("game"), o.text("player"), o.text("secret"),
                    if (o.has("push")) {
                        o.obj("push").let {
                            val env = it.text("env")
                            Push(it.text("token"), Push.Env.fromRawValue(env) ?: throw Unreadable("unknown env $env"))
                        }
                    } else {
                        null
                    },
                )
                "invite" -> Invite(o.text("player"), o.text("secret"), o.text("to"), o.text("name"))
                "block" -> Block(o.text("game"), o.text("player"), o.text("secret"), o.text("who"), o.bool("on"))
                "decline" -> Decline(o.text("code"), o.text("player"))
                else -> throw Unreadable("unknown request $type")
            }
        }

        fun decode(text: String): RelayRequest = fromJson(parseJson(text))
    }
}

/** Relay → phone. */
sealed interface RelayEvent {
    enum class PeerState(val rawValue: String) {
        Joined("joined"),

        /** Left on purpose. */
        Left("left"),

        /** Its connection broke; it may come back with `rejoin`. */
        Dropped("dropped");

        companion object {
            fun fromRawValue(value: String): PeerState? = entries.firstOrNull { it.rawValue == value }
        }
    }

    enum class Refusal(val rawValue: String) {
        /** No room has that code (or it has closed), or the token is not that room's. */
        NotFound("notFound"),
        Full("full"),

        /** Online play is switched off for now. */
        Paused("paused"),

        /** The room was made by another version of the app. */
        NeedsUpdate("needsUpdate"),

        /** Starting a game needs the purchase. */
        NeedsUnlock("needsUnlock"),

        /** Too many rooms or wrong codes from this phone or network. */
        TooMany("tooMany"),

        /** The room was there but has closed or run out of time. */
        Ended("ended"),

        /** The player invited cannot be notified (the relay does not say why). */
        Unreachable("unreachable"),

        /** The relay could not read the message. */
        Invalid("invalid"),

        /** A reason from a newer relay. */
        Other("other");

        companion object {
            fun fromRawValue(value: String): Refusal? = entries.firstOrNull { it.rawValue == value }
        }
    }

    /** You are in. `peer` is you, `token` takes the seat back later, `peers` are already here. */
    data class Room(val code: String, val peer: PeerID, val token: String, val peers: List<PeerID>) : RelayEvent
    data class Peer(val peer: PeerID, val state: PeerState) : RelayEvent
    data class Data(val text: String, val from: PeerID) : RelayEvent

    /** Ludo: roll number `n` of this room, the same for every phone. */
    data class Rolled(val n: Int, val value: Int) : RelayEvent
    data class Refused(val reason: Refusal) : RelayEvent
    data object Pong : RelayEvent

    /** The answer to `health`: false while the game is paused by the relay's off switch. */
    data class Health(val open: Boolean) : RelayEvent
    data object Registered : RelayEvent

    /** The notification is on its way to that player. */
    data class Invited(val to: String) : RelayEvent
    data class Blocked(val who: String, val on: Boolean) : RelayEvent

    /** That player said "Not now" to the invitation. */
    data class Declined(val player: String) : RelayEvent

    /** Something a newer relay says. Passed over. */
    data class Unknown(val type: String) : RelayEvent

    fun toJson(): JsonObject = buildJsonObject {
        when (val event = this@RelayEvent) {
            is Room -> {
                put("type", "room")
                put("code", event.code)
                put("peer", event.peer.raw)
                put("token", event.token)
                put("peers", buildJsonArray { event.peers.forEach { add(JsonPrimitive(it.raw)) } })
            }
            is Peer -> {
                put("type", "peer")
                put("peer", event.peer.raw)
                put("state", event.state.rawValue)
            }
            is Data -> {
                put("type", "data")
                put("from", event.from.raw)
                put("data", event.text)
            }
            is Rolled -> {
                put("type", "rolled")
                put("n", event.n)
                put("value", event.value)
            }
            is Refused -> {
                put("type", "refused")
                put("reason", event.reason.rawValue)
            }
            Pong -> put("type", "pong")
            is Health -> {
                put("type", "pong")
                put("open", event.open)
            }
            Registered -> put("type", "registered")
            is Invited -> {
                put("type", "invited")
                put("to", event.to)
            }
            is Blocked -> {
                put("type", "blocked")
                put("who", event.who)
                put("on", event.on)
            }
            is Declined -> {
                put("type", "declined")
                put("player", event.player)
            }
            is Unknown -> put("type", event.type)
        }
    }

    /** The text that goes over the WebSocket. */
    fun encoded(): String = toJson().toString()

    companion object {
        /** Throws [Unreadable] when the JSON is not an event; a `type` this app does not know is [Unknown]. */
        fun fromJson(json: JsonElement): RelayEvent {
            val o = json.asObject()
            return when (val type = o.text("type")) {
                "room" -> Room(
                    o.text("code"), PeerID(o.text("peer")), o.text("token"),
                    (o.need("peers") as? JsonArray ?: throw Unreadable("\"peers\" is not a list")).map {
                        PeerID((it as? JsonPrimitive)?.takeIf { p -> p.isString }?.content ?: throw Unreadable("a peer is not text"))
                    },
                )
                "peer" -> {
                    val state = PeerState.fromRawValue(o.text("state")) ?: return Unknown(type)
                    Peer(PeerID(o.text("peer")), state)
                }
                "data" -> Data(o.text("data"), PeerID(o.text("from")))
                "rolled" -> Rolled(o.int("n"), o.int("value"))
                "refused" -> Refused(Refusal.fromRawValue(o.text("reason")) ?: Refusal.Other)
                // An older relay says only `pong`: there, and nothing known against the game.
                "pong" -> o.boolOrNull("open")?.let(::Health) ?: Pong
                "registered" -> Registered
                "invited" -> Invited(o.text("to"))
                "blocked" -> Blocked(o.text("who"), o.bool("on"))
                "declined" -> Declined(o.text("player"))
                else -> Unknown(type)
            }
        }

        fun decode(text: String): RelayEvent = fromJson(parseJson(text))
    }
}

// region Room codes

/**
 * What a friend types or taps to join: six characters from 31 that are hard to confuse
 * (no `0 O 1 I L`), about 890 million codes.
 */
class RoomCode private constructor(val text: String) {
    override fun equals(other: Any?): Boolean = other is RoomCode && other.text == text
    override fun hashCode(): Int = text.hashCode()
    override fun toString(): String = text

    /** For TalkBack, which would otherwise try to read the code as a word. */
    val spelledOut: String get() = text.toList().joinToString(" ")

    companion object {
        const val ALPHABET = "23456789ABCDEFGHJKMNPQRSTUVWXYZ"
        const val LENGTH = 6

        /** As typed: any case, with spaces or hyphens. Null when it is not a code. */
        operator fun invoke(typed: String): RoomCode? {
            val tidy = typed.uppercase().filter { !it.isWhitespace() && it != '-' }
            return if (tidy.length == LENGTH && tidy.all { it in ALPHABET }) RoomCode(tidy) else null
        }

        /**
         * From an invitation link: `https://leluoware.com/<app>/join?c=<code>` (what the apps share),
         * the app's own `<scheme>://join?c=<code>`, or the code as the last part of the path
         * (`…/join/<code>`).
         */
        fun fromLink(link: String): RoomCode? {
            val uri = try {
                URI(link)
            } catch (_: URISyntaxException) {
                return null
            }
            return fromLink(uri)
        }

        fun fromLink(link: URI): RoomCode? {
            val parts = (link.path ?: "").split("/").filter { it.isNotEmpty() }
            val isJoin = parts.lastOrNull() == "join" || link.host == "join" && parts.isEmpty()
            if (isJoin) {
                val typed = (link.rawQuery ?: "").split("&")
                    .map { it.split("=", limit = 2) }
                    .firstOrNull { it.size == 2 && it[0] == "c" }
                    ?.let { runCatching { URLDecoder.decode(it[1], "UTF-8") }.getOrNull() }
                typed?.let { invoke(it) }?.let { return it }
            }
            if (parts.size < 2 || parts[parts.size - 2] != "join") return null
            return invoke(parts[parts.size - 1])
        }

        /** What a player typed or pasted: a code, or a whole invitation link (or a message with one in it). */
        fun fromPasted(text: String): RoomCode? {
            invoke(text)?.let { return it }
            for (word in text.split(Regex("\\s+"))) {
                val uri = try {
                    URI(word)
                } catch (_: URISyntaxException) {
                    continue
                }
                if (uri.scheme != null) fromLink(uri)?.let { return it }
            }
            return null
        }
    }
}

// endregion
