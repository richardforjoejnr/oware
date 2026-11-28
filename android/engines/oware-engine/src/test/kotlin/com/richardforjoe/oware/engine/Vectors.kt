package com.richardforjoe.oware.engine

import java.io.File
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/**
 * The rules vectors in shared/vectors/oware: the files the Swift engine writes and both engines
 * are held to. Their shapes are in that folder's README; this file is the Kotlin twin of
 * `Shapes.swift` (writing) and of the reading half of `RulesVectorTests.swift`.
 */
object Vectors {
    /** shared/vectors/oware, found by walking up from wherever the tests run. */
    val folder: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }
            .map { File(it, "shared/vectors/oware") }
            .firstOrNull { it.isDirectory }
            ?: error("shared/vectors/oware was not found above ${File("").absolutePath}")
    }

    fun read(name: String): JsonObject = Json.parseToJsonElement(File(folder, name).readText()).jsonObject

    // Reading

    fun JsonElement.at(key: String): JsonElement = jsonObject[key] ?: error("no \"$key\" in $this")
    fun JsonElement.text(key: String): String = at(key).jsonPrimitive.also { check(it.isString) }.content
    fun JsonElement.number(key: String): Int = at(key).jsonPrimitive.also { check(!it.isString) }.int
    fun JsonElement.flag(key: String): Boolean = at(key).jsonPrimitive.content.toBooleanStrict()
    fun JsonElement.list(key: String): JsonArray = at(key).jsonArray
    fun JsonElement.numbers(key: String): List<Int> = list(key).map { it.jsonPrimitive.int }
    fun JsonElement.isNull(key: String): Boolean = jsonObject[key].let { it == null || it is JsonNull }

    fun player(name: String): Player = when (name) {
        "south" -> Player.South
        "north" -> Player.North
        else -> error("not a player: $name")
    }

    fun rules(json: JsonElement) = RuleSet(
        variant = RuleSet.Variant.fromRawValue(json.text("variant"))!!,
        grandSlam = RuleSet.GrandSlamRule.fromRawValue(json.text("grandSlam"))!!,
        mustFeed = json.flag("mustFeed"),
        winningSeeds = json.number("winningSeeds"),
        repetitionLimit = json.number("repetitionLimit"),
        maxRounds = json.number("maxRounds"),
    )

    fun outcome(json: JsonElement): GameOutcome {
        val reason = GameEndReason.fromRawValue(json.text("reason"))!!
        return if (json.isNull("winner")) GameOutcome.Draw(reason) else GameOutcome.Win(player(json.text("winner")), reason)
    }

    /** A position built from the file alone. `lastMove` is not in the vectors: no rule reads it. */
    fun state(json: JsonElement, rules: RuleSet) = GameState(
        houses = json.numbers("houses"),
        stores = json.numbers("stores"),
        sideToMove = player(json.text("toMove")),
        rules = rules,
        moveNumber = json.number("moveNumber"),
        outcome = if (json.isNull("outcome")) null else outcome(json.at("outcome")),
        positionCounts = json.at("positionCounts").jsonObject.mapValues { it.value.jsonPrimitive.int },
        lastMove = null,
        territory = json.text("territory").map { Player.fromLabel(it.toString())!! },
        round = json.number("round"),
        roundHistory = json.list("roundHistory").map {
            RoundResult(it.number("round"), it.number("southSeeds"), it.number("northSeeds"), it.number("southHouses"), it.number("northHouses"))
        },
    )

    // Writing, in the vectors' shapes, to compare with what a file says

    private val Player.vectorName: String get() = if (this == Player.South) "south" else "north"

    private fun ints(values: List<Int>) = buildJsonArray { values.forEach { add(JsonPrimitive(it)) } }

    fun json(outcome: GameOutcome) = buildJsonObject {
        put("winner", outcome.winner?.let { JsonPrimitive(it.vectorName) } ?: JsonNull)
        put("reason", outcome.reason.rawValue)
    }

    fun json(result: RoundResult) = buildJsonObject {
        put("round", result.round)
        put("southSeeds", result.southSeeds)
        put("northSeeds", result.northSeeds)
        put("southHouses", result.southHouses)
        put("northHouses", result.northHouses)
    }

    fun json(state: GameState) = buildJsonObject {
        put("houses", ints(state.houses))
        put("stores", ints(state.stores))
        put("toMove", state.sideToMove.vectorName)
        put("moveNumber", state.moveNumber)
        put("territory", state.territory.joinToString("") { it.label })
        put("round", state.round)
        put("roundHistory", buildJsonArray { state.roundHistory.forEach { add(json(it)) } })
        put("positionCounts", buildJsonObject { state.positionCounts.forEach { (key, count) -> put(key, count) } })
        put("outcome", state.outcome?.let { json(it) } ?: JsonNull)
    }

    fun json(event: MoveEvent) = buildJsonObject {
        when (event) {
            is MoveEvent.PickUp -> { put("type", "pickUp"); put("house", event.house); put("seeds", event.seeds) }
            is MoveEvent.Sow -> { put("type", "sow"); put("house", event.house); put("count", event.count) }
            is MoveEvent.SkipOrigin -> { put("type", "skipOrigin"); put("house", event.house) }
            is MoveEvent.Relay -> { put("type", "relay"); put("house", event.house); put("seeds", event.seeds) }
            is MoveEvent.Capture -> {
                put("type", "capture"); put("house", event.house); put("seeds", event.seeds); put("by", event.by.vectorName)
            }
            is MoveEvent.GrandSlamForfeited -> {
                put("type", "grandSlamForfeited"); put("by", event.by.vectorName); put("houses", ints(event.houses))
            }
            is MoveEvent.Sweep -> { put("type", "sweep"); put("player", event.player.vectorName); put("seeds", event.seeds) }
            is MoveEvent.RoundOver -> { put("type", "roundOver"); put("result", json(event.result)) }
            is MoveEvent.GameOver -> { put("type", "gameOver"); put("outcome", json(event.outcome)) }
        }
    }

    fun json(events: List<MoveEvent>) = buildJsonArray { events.forEach { add(json(it)) } }

    /** The move from `house` by whoever is to move: its result, or why it is refused. */
    fun GameState.playing(house: Int): Result<MoveResult> = runCatching { applying(Move(sideToMove, house)) }
}
