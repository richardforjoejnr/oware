package com.richardforjoe.oware.online

import java.io.File
import java.math.BigDecimal
import kotlin.test.assertEquals
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull

/** The JSON examples every side of a wire format is held to (shared/vectors/README.md). */
object Vectors {
    class Example(val name: String, val text: String) {
        val json: JsonElement get() = Json.parseToJsonElement(text)
        val data: ByteArray get() = text.toByteArray(Charsets.UTF_8)
        override fun toString() = name
    }

    /** shared/vectors, found by walking up from wherever the tests run. */
    val root: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }
            .map { File(it, "shared/vectors") }
            .firstOrNull { it.isDirectory }
            ?: error("shared/vectors was not found above ${File("").absolutePath}")
    }

    /** Every `.json` under `folder`, by path, in order. */
    fun files(folder: String): List<Example> {
        val base = File(root, folder)
        return base.walkTopDown()
            .filter { it.isFile && it.extension == "json" }
            .map { Example(it.relativeTo(base).invariantSeparatorsPath, it.readText()) }
            .sortedBy { it.name }
            .toList()
    }

    /**
     * JSON as plain values, so two documents compare as the same JSON value whatever the order of
     * their keys and however a number is spelled (`2` and `2.0`).
     */
    fun value(json: JsonElement): Any? = when (json) {
        is JsonNull -> null
        is JsonObject -> json.mapValues { value(it.value) }
        is JsonArray -> json.map { value(it) }
        is JsonPrimitive -> when {
            json.isString -> json.content
            json.booleanOrNull != null -> json.booleanOrNull
            else -> BigDecimal(json.content).stripTrailingZeros()
        }
    }

    fun assertSameJson(expected: JsonElement, actual: JsonElement, message: String) {
        assertEquals(value(expected), value(actual), message)
    }
}
