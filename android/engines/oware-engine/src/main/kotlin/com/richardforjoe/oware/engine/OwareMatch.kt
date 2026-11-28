package com.richardforjoe.oware.engine

import java.util.UUID
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put

/**
 * What a phone asks the host to do. The host applies it to its [OwareMatch] and, if the rules
 * allow it, sends everyone the new match.
 */
sealed interface OwareIntent {
    /**
     * `ply` is the turn the move is for: how many moves the game had when it was made. The host
     * refuses a move for any other turn (a copy that arrived late). Null from an older app: not checked.
     */
    data class Play(val house: Int, val ply: Int? = null) : OwareIntent
    data object Resign : OwareIntent

    /** Both players have asked for another game. */
    data object Rematch : OwareIntent
}

/**
 * A match as it travels between two phones. It holds only the rules, who started and the houses
 * played; every copy is replayed through the rules engine, so a tampered or out-of-date message
 * is refused instead of trusted. The twin of `OwareMatch.swift`, and the same JSON.
 */
data class OwareMatch(
    val rules: RuleSet,
    /** Who sowed first. The other player starts the rematch. */
    val starter: Player = Player.South,
    /** Tells this game apart from others, for rejoining and so an old game's messages are ignored. */
    val matchID: UUID = UUID.randomUUID(),
    /** 1 for the first game between these phones, 2 for the first rematch, and so on. */
    val game: Int = 1,
    /** Absolute houses (0–11) in the order they were played; the mover is whoever was to move. */
    val houses: List<Int> = emptyList(),
    /** Set when a player resigned; the other player wins. */
    val resignedBy: Player? = null,
    val version: Int = FORMAT_VERSION,
) {
    sealed interface Failure {
        data class NewerFormat(val version: Int) : Failure
        data class IllegalMove(val ply: Int, val house: Int) : Failure
        data object TooLarge : Failure
        data object GameIsOver : Failure
        data object NotYourTurn : Failure

        /** The move was made for another turn than the one the game is at. */
        data class NotThisTurn(val expected: Int, val got: Int) : Failure

        /** A rematch was asked for before the game ended. */
        data object GameNotOver : Failure

        /** The text is not a match at all. (Swift throws a decoding error here.) */
        data class Unreadable(val why: String) : Failure
    }

    /** Thrown when a match or a request is refused. */
    class Refused(val failure: Failure) : Exception(failure.toString())

    /** The position after every move, checked against the rules. */
    fun state(): GameState {
        var state = GameState.initial(rules = rules, sideToMove = starter)
        houses.forEachIndexed { ply, house ->
            if (house !in 0 until GameState.HOUSE_COUNT) throw Refused(Failure.IllegalMove(ply, house))
            val move = Move(state.sideToMove, house)
            if (!state.isLegal(move)) throw Refused(Failure.IllegalMove(ply, house))
            state = state.applying(move).state
        }
        val loser = resignedBy
        if (loser != null && !state.isOver) {
            state = state.copy(outcome = GameOutcome.Win(loser.opponent, GameEndReason.Agreement))
        }
        return state
    }

    /** Whose turn it is, or null when the match has ended. */
    fun playerToMove(): Player? {
        val s = state()
        return if (s.isOver) null else s.sideToMove
    }

    /** This match with one more move, refused if the move is not legal now. */
    fun playing(house: Int): OwareMatch {
        val current = state()
        if (current.isOver) throw Refused(Failure.GameIsOver)
        if (house !in 0 until GameState.HOUSE_COUNT || !current.isLegal(Move(current.sideToMove, house))) {
            throw Refused(Failure.IllegalMove(houses.size, house))
        }
        return copy(houses = houses + house)
    }

    fun resigning(player: Player): OwareMatch {
        if (state().isOver) throw Refused(Failure.GameIsOver)
        return copy(resignedBy = player)
    }

    /** The match after `player` asks for `intent`, or the reason the host refuses it. */
    fun applying(intent: OwareIntent, from: Player): OwareMatch = when (intent) {
        is OwareIntent.Play -> {
            if (intent.ply != null && intent.ply != houses.size) {
                throw Refused(Failure.NotThisTurn(expected = houses.size, got = intent.ply))
            }
            val mover = playerToMove() ?: throw Refused(Failure.GameIsOver)
            if (mover != from) throw Refused(Failure.NotYourTurn)
            playing(intent.house)
        }
        OwareIntent.Resign -> resigning(from)
        OwareIntent.Rematch -> {
            if (!state().isOver) throw Refused(Failure.GameNotOver)
            OwareMatch(rules = rules, starter = starter.opponent, game = game + 1)
        }
    }

    /**
     * Whether a phone holding `current` should take this match in its place: a later game, or
     * the same game carried further. Repeats, stale copies and other games are ignored.
     */
    fun supersedes(current: OwareMatch): Boolean {
        if (game != current.game) return game > current.game
        if (matchID != current.matchID || rules != current.rules || starter != current.starter ||
            houses.size < current.houses.size || houses.subList(0, current.houses.size) != current.houses
        ) {
            return false
        }
        if (current.resignedBy != null) return false
        return houses.size > current.houses.size || resignedBy != null
    }

    /** The match as JSON, as the Swift app writes it. `resignedBy` is left out when nobody has resigned. */
    fun encoded(): String {
        val json = buildJsonObject {
            put("version", version)
            put("rules", buildJsonObject {
                put("variant", rules.variant.rawValue)
                put("grandSlam", rules.grandSlam.rawValue)
                put("mustFeed", rules.mustFeed)
                put("winningSeeds", rules.winningSeeds)
                put("repetitionLimit", rules.repetitionLimit)
                put("maxRounds", rules.maxRounds)
            })
            put("starter", starter.rawValue)
            put("matchID", matchID.toString().uppercase())
            put("game", game)
            put("houses", buildJsonArray { houses.forEach { add(JsonPrimitive(it)) } })
            resignedBy?.let { put("resignedBy", it.rawValue) }
        }.toString()
        if (json.toByteArray(Charsets.UTF_8).size > MAX_ENCODED_BYTES) throw Refused(Failure.TooLarge)
        return json
    }

    companion object {
        /**
         * Bump when the format changes; older apps refuse newer matches rather than misread them.
         * Version 2 added `starter`, `matchID` and `game`; version 1 data still decodes.
         */
        const val FORMAT_VERSION = 2
        const val MAX_ENCODED_BYTES = 64 * 1024

        /** Decodes and validates a received match. */
        fun decode(text: String): OwareMatch {
            val match = try {
                read(Json.parseToJsonElement(text))
            } catch (error: SerializationException) {
                throw Refused(Failure.Unreadable(error.message ?: "not JSON"))
            }
            if (match.version > FORMAT_VERSION) throw Refused(Failure.NewerFormat(match.version))
            match.state()
            return match
        }

        private fun unreadable(what: String): Nothing = throw Refused(Failure.Unreadable(what))

        private fun JsonObject.int(key: String): Int? = (this[key] as? JsonPrimitive)?.takeIf { !it.isString }?.intOrNull

        private fun JsonObject.text(key: String): String? = (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content

        private fun JsonObject.present(key: String): Boolean = this[key].let { it != null && it !is JsonNull }

        private fun read(element: JsonElement): OwareMatch {
            val o = element as? JsonObject ?: unreadable("a match is an object")
            val r = o["rules"] as? JsonObject ?: unreadable("rules")
            // Older matches have no `variant` or `maxRounds`: Abapa, 20 rounds.
            val rules = RuleSet(
                variant = if (r.present("variant")) {
                    RuleSet.Variant.fromRawValue(r.text("variant") ?: unreadable("variant")) ?: unreadable("variant")
                } else {
                    RuleSet.Variant.Abapa
                },
                grandSlam = RuleSet.GrandSlamRule.fromRawValue(r.text("grandSlam") ?: unreadable("grandSlam")) ?: unreadable("grandSlam"),
                mustFeed = (r["mustFeed"] as? JsonPrimitive)?.takeIf { !it.isString }?.booleanOrNull ?: unreadable("mustFeed"),
                winningSeeds = r.int("winningSeeds") ?: unreadable("winningSeeds"),
                repetitionLimit = r.int("repetitionLimit") ?: unreadable("repetitionLimit"),
                maxRounds = if (r.present("maxRounds")) r.int("maxRounds") ?: unreadable("maxRounds") else 20,
            )
            fun player(key: String): Player? =
                if (o.present(key)) Player.fromRawValue(o.int(key) ?: unreadable(key)) ?: unreadable(key) else null
            val houses = (o["houses"] as? JsonArray ?: unreadable("houses")).map {
                (it as? JsonPrimitive)?.takeIf { p -> !p.isString }?.intOrNull ?: unreadable("houses")
            }
            // Version 1 matches always started with South and had no id.
            val id = if (o.present("matchID")) {
                try {
                    UUID.fromString(o.text("matchID") ?: unreadable("matchID"))
                } catch (_: IllegalArgumentException) {
                    unreadable("matchID")
                }
            } else {
                UUID.randomUUID()
            }
            return OwareMatch(
                rules = rules,
                starter = player("starter") ?: Player.South,
                matchID = id,
                game = if (o.present("game")) o.int("game") ?: unreadable("game") else 1,
                houses = houses,
                resignedBy = player("resignedBy"),
                version = o.int("version") ?: unreadable("version"),
            )
        }
    }
}
