package com.richardforjoe.matchkit

import java.util.UUID
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.intOrNull

/** The JSON is not a message this kit can read. (Swift throws a `DecodingError` here.) */
class Unreadable(what: String) : Exception(what)

/**
 * How a game's own values (its match, its intents) are written as JSON and read back. Swift asks
 * for `Codable` on the type; Kotlin is handed one of these beside it (`RoomRules`).
 */
interface JsonCoder<T> {
    fun encode(value: T): JsonElement

    /** Throws when `json` is not a `T`: the message is then dropped. */
    fun decode(json: JsonElement): T

    companion object {
        /** Any JSON, kept as it is: for tests that pin the room's part of a message without knowing the game. */
        val json: JsonCoder<JsonElement> = object : JsonCoder<JsonElement> {
            override fun encode(value: JsonElement) = value
            override fun decode(json: JsonElement) = json
        }
    }
}

internal fun parseJson(text: String): JsonElement = try {
    Json.parseToJsonElement(text)
} catch (error: SerializationException) {
    throw Unreadable(error.message ?: "not JSON")
}

internal fun parseJson(data: ByteArray): JsonElement = parseJson(String(data, Charsets.UTF_8))

internal fun JsonElement.asObject(): JsonObject = this as? JsonObject ?: throw Unreadable("not an object")

/** There, and not `null`. */
internal fun JsonObject.has(key: String): Boolean = this[key].let { it != null && it !is JsonNull }

internal fun JsonObject.need(key: String): JsonElement = this[key] ?: throw Unreadable("no \"$key\"")

internal fun JsonObject.text(key: String): String =
    (need(key) as? JsonPrimitive)?.takeIf { it.isString }?.content ?: throw Unreadable("\"$key\" is not text")

internal fun JsonObject.textOrNull(key: String): String? = if (has(key)) text(key) else null

internal fun JsonObject.int(key: String): Int =
    (need(key) as? JsonPrimitive)?.takeIf { !it.isString }?.intOrNull ?: throw Unreadable("\"$key\" is not a whole number")

internal fun JsonObject.bool(key: String): Boolean =
    (need(key) as? JsonPrimitive)?.takeIf { !it.isString }?.booleanOrNull ?: throw Unreadable("\"$key\" is not true or false")

internal fun JsonObject.boolOrNull(key: String): Boolean? = if (has(key)) bool(key) else null

internal fun JsonObject.obj(key: String): JsonObject = need(key) as? JsonObject ?: throw Unreadable("\"$key\" is not an object")

private val uuidShape = Regex("[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}")

/** Tokens and match ids are UUIDs. Either case is read. */
internal fun uuid(text: String): UUID =
    if (uuidShape.matches(text)) UUID.fromString(text) else throw Unreadable("\"$text\" is not a UUID")

/** Capitals, as Swift writes them. */
internal val UUID.wire: String get() = toString().uppercase()
