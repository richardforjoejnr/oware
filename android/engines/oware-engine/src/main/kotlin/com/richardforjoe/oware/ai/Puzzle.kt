package com.richardforjoe.oware.ai

import com.richardforjoe.oware.engine.GameState
import com.richardforjoe.oware.engine.Move
import com.richardforjoe.oware.engine.Player
import com.richardforjoe.oware.engine.RuleSet
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put

// The twin of ios/packages/OwareEngine/Sources/OwareAI/Puzzles/Puzzle.swift. The riddles themselves
// are made by the Swift tool (`PuzzleGenerator`, not ported) and read here from the JSON it writes.

/** A hand-checkable training position with a single correct answer. */
data class Puzzle(
    val id: String,
    val kind: Kind,
    /** Houses A1…A6 then B1…B6. */
    val houses: List<Int>,
    val stores: List<Int>,
    val toMove: Player,
    /** The only correct first move. */
    val solution: Move,
    /** Seeds gained (or, for traps, seeds saved) by the solution — shown as the goal. */
    val target: Int,
    /** Difficulty 1 (easy) … 5 (hard); used for ordering. */
    val difficulty: Int,
    /** The rules the riddle was generated under (absent in older files: Abapa). */
    val variant: RuleSet.Variant? = null,
) {
    enum class Kind(val rawValue: String) {
        /** Capture at least `target` seeds with one move. */
        CaptureInOne("captureInOne"),

        /** Guarantee at least `target` captured seeds within two of your moves, whatever the reply. */
        CaptureInTwo("captureInTwo"),

        /** Exactly one move avoids losing seeds to the opponent's best reply. */
        EscapeTheTrap("escapeTheTrap"),

        /** The opponent is empty: only one move both feeds them and keeps you safe. */
        FeedOrLose("feedOrLose"),

        /** Win the game with one move (reach 25). */
        WinInOne("winInOne");

        val title: String
            get() = when (this) {
                CaptureInOne -> "Capture in one"
                CaptureInTwo -> "Capture in two"
                EscapeTheTrap -> "Escape the trap"
                FeedOrLose -> "Feed or lose"
                WinInOne -> "Win in one"
            }

        val instruction: String
            get() = when (this) {
                CaptureInOne -> "Find the move that captures the most seeds."
                CaptureInTwo -> "Set up a capture the opponent cannot stop."
                EscapeTheTrap -> "Only one move keeps your seeds safe. Find it."
                FeedOrLose -> "The other side is empty. Give them seeds — the right way."
                WinInOne -> "One move wins the game."
            }

        companion object {
            fun fromRawValue(value: String): Kind? = entries.firstOrNull { it.rawValue == value }
        }
    }

    val state: GameState
        get() = GameState.of(
            houses = houses,
            stores = stores,
            sideToMove = toMove,
            rules = if (variant == RuleSet.Variant.NamNam) RuleSet.namNam else RuleSet.abapa,
        )

    /** Whether `move` solves the puzzle. */
    fun isSolved(move: Move): Boolean = move == solution
}

/** A collection loaded from JSON. */
data class PuzzleSet(val puzzles: List<Puzzle>) {
    /** Thrown when a text is not a set of puzzles. (Swift throws a decoding error here.) */
    class Unreadable(why: String) : Exception(why)

    fun puzzles(kind: Puzzle.Kind): List<Puzzle> = puzzles.filter { it.kind == kind }

    /**
     * Deterministic daily pick: same puzzle for everyone on the same calendar day, and the same
     * one the iOS app picks. Days before the epoch (a clock set to the past) are negative and
     * must not fail. `dayNumber` is 64 bits wide, as a Swift `Int` is.
     */
    fun daily(dayNumber: Long): Puzzle? {
        if (puzzles.isEmpty()) return null
        val rng = SeededGenerator(dayNumber.toULong() * 0x9E3779B97F4A7C15uL)
        return puzzles[(rng.next() % puzzles.size.toULong()).toInt()]
    }

    /** The JSON the Swift `PuzzleSet` writes and reads. */
    fun encoded(): String = buildJsonObject {
        put("puzzles", buildJsonArray {
            for (puzzle in puzzles) add(buildJsonObject {
                put("difficulty", puzzle.difficulty)
                put("houses", ints(puzzle.houses))
                put("id", puzzle.id)
                put("kind", puzzle.kind.rawValue)
                put("solution", buildJsonObject {
                    put("absoluteIndex", puzzle.solution.absoluteIndex)
                    put("player", puzzle.solution.player.rawValue)
                })
                put("stores", ints(puzzle.stores))
                put("target", puzzle.target)
                put("toMove", puzzle.toMove.rawValue)
                puzzle.variant?.let { put("variant", it.rawValue) }
            })
        })
    }.toString()

    companion object {
        /**
         * Reads the JSON the Swift tool writes. One puzzle that cannot be read refuses the whole
         * file, as Swift's decoder does. Stricter than Swift in one way: a puzzle whose board is
         * not twelve houses and two stores, each of 0 to 48 seeds, is refused here instead of
         * failing when it is shown. (The limits are the ones Swift puts on a saved `GameState`. A
         * house of two thousand million seeds is a number that reads, and a sowing that never ends.)
         */
        fun decode(text: String): PuzzleSet {
            val root = try {
                Json.parseToJsonElement(text)
            } catch (e: SerializationException) {
                throw Unreadable("not JSON: ${e.message}")
            }
            return PuzzleSet(root.list("puzzles").map(::puzzle))
        }

        private fun puzzle(json: JsonElement): Puzzle {
            val houses = json.list("houses").map { it.int("houses") }
            val stores = json.list("stores").map { it.int("stores") }
            if (houses.size != GameState.HOUSE_COUNT || stores.size != 2 || (houses + stores).any { it !in 0..GameState.TOTAL_SEEDS }) {
                throw Unreadable("not a board: $houses $stores")
            }
            val variant = json.field("variant")?.let { RuleSet.Variant.fromRawValue(it.text("variant")) ?: throw Unreadable("not a variant: $it") }
            return Puzzle(
                id = json.at("id").text("id"),
                kind = json.at("kind").text("kind").let { Puzzle.Kind.fromRawValue(it) ?: throw Unreadable("not a kind: $it") },
                houses = houses,
                stores = stores,
                toMove = player(json.at("toMove")),
                solution = move(json.at("solution")),
                target = json.at("target").int("target"),
                difficulty = json.at("difficulty").int("difficulty"),
                variant = variant,
            )
        }

        /** `{"player":0,"absoluteIndex":7}`; files from before Nam-Nam have `house` (0–5 in the player's row). */
        private fun move(json: JsonElement): Move {
            val player = player(json.at("player"))
            val absolute = json.field("absoluteIndex")?.int("absoluteIndex")
            if (absolute != null) {
                if (absolute !in 0 until GameState.HOUSE_COUNT) throw Unreadable("house must be 0...11")
                return Move(player, absolute)
            }
            val house = json.at("house").int("house")
            if (house !in 0..5) throw Unreadable("house must be 0...5")
            return Move.inRow(player, house)
        }

        private fun player(json: JsonElement): Player =
            Player.fromRawValue(json.int("player")) ?: throw Unreadable("not a player: $json")

        private fun ints(values: List<Int>) = buildJsonArray { values.forEach { add(JsonPrimitive(it)) } }

        // Reading

        /** The value for `key`, or null when it is absent or null. */
        private fun JsonElement.field(key: String): JsonElement? {
            val fields = this as? JsonObject ?: throw Unreadable("not an object: $this")
            return fields[key].takeUnless { it is JsonNull }
        }

        private fun JsonElement.at(key: String): JsonElement = field(key) ?: throw Unreadable("no \"$key\"")

        private fun JsonElement.list(key: String): JsonArray = at(key) as? JsonArray ?: throw Unreadable("\"$key\" is not a list")

        private fun JsonElement.int(name: String): Int =
            (this as? JsonPrimitive)?.takeUnless { it.isString }?.intOrNull ?: throw Unreadable("\"$name\" is not a number: $this")

        private fun JsonElement.text(name: String): String =
            (this as? JsonPrimitive)?.takeIf { it.isString }?.content ?: throw Unreadable("\"$name\" is not text: $this")
    }
}
