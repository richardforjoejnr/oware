package com.richardforjoe.oware.game.online

import com.richardforjoe.matchkit.JsonCoder
import com.richardforjoe.matchkit.Unreadable
import com.richardforjoe.oware.engine.OwareIntent
import com.richardforjoe.oware.engine.OwareMatch
import com.richardforjoe.oware.engine.Player
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put

/**
 * What two phones playing Oware send each other inside the room's messages
 * (`shared/vectors/room-v2/README.md`, "Lelu Oware"): the twin of `OwareTable` and `TableIntent`
 * in `ios/apps/lelu-oware/Oware/Sources/Game/RemoteGame.swift`, with their JSON. `RoomVectorTest`
 * holds both to the examples the iOS app is held to.
 *
 * What the phones share: the match, who has asked for another game (a rematch starts only once
 * both have asked; the other player may say not now, and a request nobody answers lapses), each
 * player's sowing speed (both phones sow at the slower), and the start handshake: nobody moves
 * until both phones have acknowledged the same opening.
 */
data class OwareTable(
    val match: OwareMatch,
    val rematchAsked: Set<Player> = emptySet(),
    /** Who said not now to the last request for a rematch. Gone when someone asks again. */
    val rematchDeclinedBy: Player? = null,
    /** Whose request for a rematch went unanswered and lapsed. Gone when someone asks again. */
    val rematchLapsedFor: Player? = null,
    /** How many requests for a rematch have ended without one (declined or lapsed). */
    val rematchRound: Int = 0,
    val paces: Map<Player, Double> = emptyMap(),
    /** Players whose phone has replayed the opening and got the host's fingerprint. */
    val ready: Set<Player> = emptySet(),
    /** The host's fingerprint of the position now (`GameState.fingerprint`). */
    val stateHash: String? = null,
    /** A phone replayed the opening differently (another version of the game): no game. */
    val isOutOfStep: Boolean = false,
) {
    /** The speed both phones sow at: the slower of the two, once both are known. */
    val sharedPace: Double? get() = paces.values.minOrNull()

    /** Both phones hold the same opening and are ready: moves may be played. */
    val isStarted: Boolean get() = ready.size == Player.entries.size && !isOutOfStep

    companion object {
        /** A new table on the host, stamped with the opening's fingerprint. */
        fun opening(match: OwareMatch, paces: Map<Player, Double> = emptyMap()) =
            OwareTable(match, paces = paces, stateHash = runCatching { match.state().fingerprint }.getOrNull())
    }
}

/**
 * What a phone may ask the host: a move, resign or rematch, not now to the other player's
 * rematch, its sowing speed, or to start, with the fingerprint of the opening it replayed.
 */
sealed interface TableIntent {
    data class Game(val intent: OwareIntent) : TableIntent

    /** Not now, to the other player's request for a rematch. */
    data object DeclineRematch : TableIntent
    data class Pace(val pace: Double) : TableIntent
    data class Ready(val stateHash: String) : TableIntent
}

private fun JsonObject.present(key: String) = this[key].let { it != null && it !is JsonNull }

private fun JsonObject.number(key: String): JsonPrimitive =
    (this[key] as? JsonPrimitive)?.takeIf { !it.isString } ?: throw Unreadable("\"$key\" is not a number")

private fun JsonObject.int(key: String): Int = number(key).intOrNull ?: throw Unreadable("\"$key\" is not a whole number")

private fun JsonObject.text(key: String): String =
    (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content ?: throw Unreadable("\"$key\" is not text")

private fun player(number: Int?): Player = number?.let(Player::fromRawValue) ?: throw Unreadable("no player $number")

private fun JsonObject.players(key: String): Set<Player> =
    (this[key] as? JsonArray ?: throw Unreadable("\"$key\" is not a list"))
        .map { player((it as? JsonPrimitive)?.takeIf { p -> !p.isString }?.intOrNull) }.toSet()

/**
 * Players are numbers (0 South, 1 North), sets are lists in order, and `paces` is an object
 * keyed by the player's number: `{"0": 0.35, "1": 0.6}`. `rematchDeclinedBy`, `rematchLapsedFor`
 * and `rematchRound` are left out until they mean something.
 */
object OwareTableCoder : JsonCoder<OwareTable> {
    override fun encode(value: OwareTable): JsonElement = buildJsonObject {
        put("match", Json.parseToJsonElement(value.match.encoded()))
        put("rematchAsked", buildJsonArray { value.rematchAsked.sortedBy { it.rawValue }.forEach { add(JsonPrimitive(it.rawValue)) } })
        put("ready", buildJsonArray { value.ready.sortedBy { it.rawValue }.forEach { add(JsonPrimitive(it.rawValue)) } })
        put("paces", buildJsonObject { value.paces.forEach { (player, pace) -> put(player.rawValue.toString(), pace) } })
        value.stateHash?.let { put("stateHash", it) }
        put("isOutOfStep", value.isOutOfStep)
        value.rematchDeclinedBy?.let { put("rematchDeclinedBy", it.rawValue) }
        value.rematchLapsedFor?.let { put("rematchLapsedFor", it.rawValue) }
        if (value.rematchRound != 0) put("rematchRound", value.rematchRound)
    }

    override fun decode(json: JsonElement): OwareTable {
        val o = json as? JsonObject ?: throw Unreadable("a table is an object")
        val match = try {
            OwareMatch.decode((o["match"] ?: throw Unreadable("no match")).toString())
        } catch (refused: OwareMatch.Refused) {
            throw Unreadable("the match is refused: ${refused.failure}")
        }
        val paces = o["paces"] as? JsonObject ?: throw Unreadable("\"paces\" is not an object")
        return OwareTable(
            match = match,
            rematchAsked = o.players("rematchAsked"),
            ready = o.players("ready"),
            paces = paces.keys.associate { player(it.toIntOrNull()) to (paces.number(it).doubleOrNull ?: throw Unreadable("a pace is not a number")) },
            stateHash = if (o.present("stateHash")) o.text("stateHash") else null,
            isOutOfStep = o.number("isOutOfStep").booleanOrNull ?: throw Unreadable("\"isOutOfStep\" is not true or false"),
            rematchDeclinedBy = if (o.present("rematchDeclinedBy")) player(o.int("rematchDeclinedBy")) else null,
            rematchLapsedFor = if (o.present("rematchLapsedFor")) player(o.int("rematchLapsedFor")) else null,
            rematchRound = if (o.present("rematchRound")) o.int("rematchRound") else 0,
        )
    }
}

/**
 * One object with a `type`: `play` (`house`, and `ply`: the turn it is for), `resign`, `rematch`,
 * `declineRematch`, `pace` (`pace`), `ready` (`stateHash`).
 */
object TableIntentCoder : JsonCoder<TableIntent> {
    override fun encode(value: TableIntent): JsonElement = buildJsonObject {
        when (value) {
            is TableIntent.Game -> when (val intent = value.intent) {
                is OwareIntent.Play -> {
                    put("type", "play")
                    put("house", intent.house)
                    intent.ply?.let { put("ply", it) }
                }
                OwareIntent.Resign -> put("type", "resign")
                OwareIntent.Rematch -> put("type", "rematch")
            }
            TableIntent.DeclineRematch -> put("type", "declineRematch")
            is TableIntent.Pace -> {
                put("type", "pace")
                put("pace", value.pace)
            }
            is TableIntent.Ready -> {
                put("type", "ready")
                put("stateHash", value.stateHash)
            }
        }
    }

    override fun decode(json: JsonElement): TableIntent {
        val o = json as? JsonObject ?: throw Unreadable("an intent is an object")
        return when (val type = o.text("type")) {
            "play" -> TableIntent.Game(OwareIntent.Play(o.int("house"), if (o.present("ply")) o.int("ply") else null))
            "resign" -> TableIntent.Game(OwareIntent.Resign)
            "rematch" -> TableIntent.Game(OwareIntent.Rematch)
            "declineRematch" -> TableIntent.DeclineRematch
            "pace" -> TableIntent.Pace(o.number("pace").doubleOrNull ?: throw Unreadable("\"pace\" is not a number"))
            "ready" -> TableIntent.Ready(o.text("stateHash"))
            else -> throw Unreadable("unknown intent $type")
        }
    }
}
