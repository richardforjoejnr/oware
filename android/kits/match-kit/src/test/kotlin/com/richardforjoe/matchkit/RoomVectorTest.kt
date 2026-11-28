package com.richardforjoe.matchkit

import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.fail
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * The room protocol, version 2, as it is on the wire: every example in `shared/vectors/room-v2`
 * is read, and written back exactly as it was. The iOS app reads and writes the same files
 * (`RoomVectorTests.swift`), so a change here is a new protocol version, never an accident. If a
 * test fails, fix the Kotlin: the files are never edited to make a test pass.
 */
class RoomVectorTest {
    private val files = Vectors.files("room-v2")

    /** A game's match and intents are read as any JSON, so the kit pins the room's part without knowing the game. */
    private fun envelope(example: Vectors.Example): Envelope<RoomMessage<JsonElement, JsonElement>> =
        RoomMessage.envelope(example.data, JsonCoder.json, JsonCoder.json)

    private fun message(name: String): RoomMessage<JsonElement, JsonElement> =
        envelope(files.firstOrNull { it.name == name } ?: fail("no example $name")).body

    @Test
    fun `every kind of message has an example`() {
        val kinds = mutableSetOf<String>()
        for (file in files) {
            val body = (file.json as? JsonObject)?.get("body") as? JsonObject
            val type = (body?.get("type") as? JsonPrimitive)?.takeIf { it.isString }?.content
            if (body == null || type == null) fail("${file.name} is not an envelope")
            kinds.add(type)
            (body["reason"] as? JsonPrimitive)?.let { kinds.add("refused." + it.content) }
        }
        assertEquals(
            setOf(
                "hello", "welcome", "refused", "refused.roomFull", "refused.declined", "refused.needsUpdate",
                "intent", "snapshot", "ping", "bye", "player",
            ),
            kinds,
        )
    }

    @Test
    fun `every example is read and written back the same`() {
        assertEquals(22, files.size, "an example was added or removed")
        for (file in files) {
            val envelope = envelope(file)
            assertEquals(2, envelope.protocolVersion, file.name)
            val written = parseJson(envelope.encoded(JsonCoder.json, JsonCoder.json))
            Vectors.assertSameJson(file.json, written, file.name)
            // The version is read on its own first, before the body.
            assertEquals(2, EnvelopeHeader.decode(file.data)?.protocolVersion, file.name)
        }
    }

    @Test
    fun `hello and welcome carry what the examples say`() {
        val token = UUID.fromString("0A1B2C3D-4E5F-4A6B-8C7D-9E0F1A2B3C4D")
        assertEquals(RoomMessage.Hello("Kofi", null), message("hello.json"))
        assertEquals(RoomMessage.Hello("Kofi", token), message("hello-rejoin.json"))
        val welcome = message("oware/welcome.json") as? RoomMessage.Welcome ?: fail("welcome")
        assertEquals(1, welcome.seat)
        assertEquals(token, welcome.token)
        assertEquals(mapOf(0 to "Ama", 1 to "Kofi"), welcome.names)
        assertEquals(RoomMessage.Player("7c1d0e9f8a7b6c5d4e3f2a1b0c9d8e7f"), message("player.json"))
        assertEquals(RoomMessage.Refused(Refusal.NeedsUpdate(hostVersion = 2)), message("refused-needs-update.json"))
        assertEquals(RoomMessage.Refused(Refusal.RoomFull), message("refused-room-full.json"))
        assertEquals(RoomMessage.Refused(Refusal.Declined), message("refused-declined.json"))
        assertEquals(RoomMessage.Ping, message("ping.json"))
        assertEquals(RoomMessage.Bye, message("bye.json"))
    }

    /** Swift writes tokens in capitals and reads either case; so does this. */
    @Test
    fun `a token is written in capitals and read in either case`() {
        val token = UUID.fromString("0a1b2c3d-4e5f-4a6b-8c7d-9e0f1a2b3c4d")
        val written = RoomMessage.Hello("Kofi", token).toJson(JsonCoder.json, JsonCoder.json)
        assertEquals("0A1B2C3D-4E5F-4A6B-8C7D-9E0F1A2B3C4D", (written["rejoin"] as JsonPrimitive).content)
        val lower = parseJson("""{"type":"hello","name":"Kofi","rejoin":"0a1b2c3d-4e5f-4a6b-8c7d-9e0f1a2b3c4d"}""")
        assertEquals(RoomMessage.Hello("Kofi", token), RoomMessage.fromJson(lower, JsonCoder.json, JsonCoder.json))
        assertTrue(written["rejoin"] != null && RoomMessage.Hello("Kofi").toJson(JsonCoder.json, JsonCoder.json)["rejoin"] == null,
            "a missing optional is left out, never null")
    }

    /** A message this version has no word for is not read at all: the room drops it. */
    @Test
    fun `a kind of message or a reason this version does not know is not read`() {
        for (text in listOf("""{"type":"dance"}""", """{"type":"refused","reason":"banned"}""", """{"name":"Kofi"}""", "[]")) {
            val read = runCatching { RoomMessage.fromJson(parseJson(text), JsonCoder.json, JsonCoder.json) }
            assertTrue(read.exceptionOrNull() is Unreadable, text)
        }
    }
}
