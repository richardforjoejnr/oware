package com.richardforjoe.matchkit

import kotlin.coroutines.ContinuationInterceptor
import kotlin.coroutines.CoroutineContext
import kotlin.test.fail
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.yield
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/** A tiny game for testing rooms: players take turns adding numbers. Seat 0 moves first. */
data class Tally(val game: Int = 1, val numbers: List<Int> = emptyList(), val note: String = "")

sealed interface TallyIntent {
    data class Add(val n: Int) : TallyIntent

    /** Any seat, any time: a small message that makes the match `bytes` larger, too large to send. */
    data class Grow(val bytes: Int) : TallyIntent
}

class NotYourTurn : Exception("not your turn")

/** The JSON is the form Swift writes for the same test game, so the same raw messages can be sent. */
object TallyRules : RoomRules<Tally, TallyIntent> {
    override val seatCount = 2

    override val matchCoder = object : JsonCoder<Tally> {
        override fun encode(value: Tally) = buildJsonObject {
            put("game", value.game)
            put("numbers", buildJsonArray { value.numbers.forEach { add(JsonPrimitive(it)) } })
            put("note", value.note)
        }

        override fun decode(json: JsonElement): Tally {
            val o = json.jsonObject
            return Tally(
                game = o.getValue("game").jsonPrimitive.int,
                numbers = (o.getValue("numbers") as JsonArray).map { it.jsonPrimitive.int },
                note = o.getValue("note").jsonPrimitive.content,
            )
        }
    }

    override val intentCoder = object : JsonCoder<TallyIntent> {
        override fun encode(value: TallyIntent) = buildJsonObject {
            when (value) {
                is TallyIntent.Add -> put("add", buildJsonObject { put("_0", value.n) })
                is TallyIntent.Grow -> put("grow", buildJsonObject { put("bytes", value.bytes) })
            }
        }

        override fun decode(json: JsonElement): TallyIntent {
            val o = json.jsonObject
            (o["add"] as? JsonObject)?.let { return TallyIntent.Add(it.getValue("_0").jsonPrimitive.int) }
            (o["grow"] as? JsonObject)?.let { return TallyIntent.Grow(it.getValue("bytes").jsonPrimitive.int) }
            throw Unreadable("unknown intent $json")
        }
    }

    override fun applying(intent: TallyIntent, from: Int, to: Tally): Tally = when (intent) {
        is TallyIntent.Add -> {
            if (from != to.numbers.size % seatCount) throw NotYourTurn()
            to.copy(numbers = to.numbers + intent.n)
        }
        is TallyIntent.Grow -> to.copy(note = "x".repeat(intent.bytes))
    }

    override fun shouldReplace(current: Tally, with: Tally): Boolean =
        with.game > current.game ||
            (with.game == current.game && with.numbers.size > current.numbers.size &&
                with.numbers.subList(0, current.numbers.size) == current.numbers)
}

typealias TallyRoom = Room<Tally, TallyIntent>

class EventLog {
    val events = mutableListOf<RoomEvent<Tally>>()
}

/**
 * Where a test's rooms live: the test's own thread (the `runBlocking` loop), as Swift's tests
 * keep theirs on the main actor. Without the test's job, so a room left listening does not keep
 * the test from ending.
 */
val CoroutineScope.roomContext: CoroutineContext get() = coroutineContext[ContinuationInterceptor]!!

/** Lets the rooms' listening coroutines run until `condition` holds. */
suspend fun eventually(what: String, condition: () -> Boolean) {
    repeat(2_000) {
        if (condition()) return
        yield()
    }
    fail("timed out waiting: $what")
}

/** Lets queued messages arrive, for checking that something did *not* happen. */
suspend fun settle() {
    repeat(200) { yield() }
}
