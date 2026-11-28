package com.richardforjoe.matchkit

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.test.fail

/**
 * What a phone and the relay say to each other (docs/ONLINE_PLAY.md §5), held to the examples in
 * `shared/vectors/relay-v1`. The relay's own tests and the Swift kit's (`RelayMessageTests.swift`)
 * read the same files.
 */
class RelayMessageTest {
    private val toRelay = Vectors.files("relay-v1/to-relay")
    private val fromRelay = Vectors.files("relay-v1/from-relay")

    private fun request(name: String): RelayRequest =
        RelayRequest.decode((toRelay.firstOrNull { it.name == "$name.json" } ?: fail("no example $name")).text)

    private fun event(name: String): RelayEvent =
        RelayEvent.decode((fromRelay.firstOrNull { it.name == "$name.json" } ?: fail("no example $name")).text)

    @Test
    fun `a request is written as its example`() {
        for (file in toRelay) {
            val request = RelayRequest.decode(file.text)
            Vectors.assertSameJson(file.json, parseJson(request.encoded()), file.name)
        }
    }

    @Test
    fun `an event is written as its example`() {
        for (file in fromRelay) {
            val event = RelayEvent.decode(file.text)
            Vectors.assertSameJson(file.json, parseJson(event.encoded()), file.name)
        }
    }

    @Test
    fun `requests say what the examples say`() {
        val ama = "3f9c1e0a7b2d4c5e8f6a1b0c9d8e7f6a"
        val oware = RelayRequest.Game(name = "oware", protocolVersion = 1, formatVersion = 2)
        assertEquals(RelayRequest.Create(oware, seats = 2, install = ama, proof = null), request("create"))
        assertEquals(
            RelayRequest.Create(oware, seats = 2, install = ama, proof = RelayRequest.Proof("apple", "eyJhbGciOiJFUzI1NiJ9.e30.c2ln")),
            request("create-with-proof"),
        )
        assertEquals(
            RelayRequest.Create(RelayRequest.Game("ludo", protocolVersion = 1, formatVersion = 1), seats = 4, install = ama, proof = null),
            request("create-ludo"),
        )
        assertEquals(RelayRequest.Join("K7M2QD", oware, install = "a0b1c2d3e4f5a6b7c8d9e0f1a2b3c4d5"), request("join"))
        assertEquals(RelayRequest.Rejoin("K7M2QD", token = "Zk3vT8qLw2nR5xYc7bJ9mD4hF6gS1pA0"), request("rejoin"))
        assertEquals(
            RelayRequest.Data("""{"body":{"ping":{}},"protocolVersion":1,"sequence":16}""", to = null),
            request("data-to-everyone"),
        )
        assertEquals(
            RelayRequest.Data("""{"body":{"refused":{"_0":{"declined":{}}}},"protocolVersion":1,"sequence":5}""", to = PeerID("p1")),
            request("data-to-one"),
        )
        assertEquals(RelayRequest.Roll, request("roll"))
        assertEquals(RelayRequest.Leave, request("leave"))
        assertEquals(RelayRequest.Ping, request("ping"))
        assertEquals(RelayRequest.Health("oware"), request("ping-game"))
        // Players who may be invited again: a player number, and a secret only the relay is told.
        val player = "7c1d0e9f8a7b6c5d4e3f2a1b0c9d8e7f"
        val kofi = "1a2b3c4d5e6f708192a3b4c5d6e7f809"
        val secret = "Wq8nZ2rT5yLk3vB7xM1cP9dG4hJ6sF0a"
        val push = RelayRequest.Push("9f1c2a7b3d4e5f60718293a4b5c6d7e8f9a0b1c2d3e4f5061728394a5b6c7d8e", RelayRequest.Push.Env.Production)
        assertEquals(RelayRequest.Register("oware", player, secret, push), request("register"))
        assertEquals(RelayRequest.Register("oware", player, secret, push = null), request("register-without-push"))
        assertEquals(RelayRequest.Invite(player, secret, to = kofi, name = "Ama"), request("invite"))
        assertEquals(RelayRequest.Block("oware", player, secret, who = kofi, on = true), request("block"))
        assertEquals(RelayRequest.Decline("K7M2QD", player = kofi), request("decline"))
        assertEquals(16, toRelay.size, "an example was added: say here what it means")
    }

    @Test
    fun `events say what the examples say`() {
        assertEquals(RelayEvent.Room("K7M2QD", PeerID("p0"), "Hq2Wm8ZsX4vB6nK9tR3yL7cP5dG1jF0a", emptyList()), event("room-created"))
        assertEquals(RelayEvent.Room("K7M2QD", PeerID("p1"), "Zk3vT8qLw2nR5xYc7bJ9mD4hF6gS1pA0", listOf(PeerID("p0"))), event("room-joined"))
        assertEquals(RelayEvent.Peer(PeerID("p1"), RelayEvent.PeerState.Joined), event("peer-joined"))
        assertEquals(RelayEvent.Peer(PeerID("p1"), RelayEvent.PeerState.Dropped), event("peer-dropped"))
        assertEquals(RelayEvent.Peer(PeerID("p1"), RelayEvent.PeerState.Left), event("peer-left"))
        assertEquals(RelayEvent.Data("""{"body":{"ping":{}},"protocolVersion":1,"sequence":16}""", from = PeerID("p0")), event("data"))
        assertEquals(RelayEvent.Rolled(n = 3, value = 6), event("rolled"))
        assertEquals(RelayEvent.Pong, event("pong"))
        assertEquals(RelayEvent.Health(open = true), event("pong-open"))
        assertEquals(RelayEvent.Health(open = false), event("pong-resting"))
        // `Other` stands for a reason this app does not know, so the relay never sends it.
        val reasons = RelayEvent.Refusal.entries.filter { it != RelayEvent.Refusal.Other }
        for (reason in reasons) {
            assertEquals(RelayEvent.Refused(reason), event("refused-${reason.rawValue}"))
        }
        val kofi = "1a2b3c4d5e6f708192a3b4c5d6e7f809"
        assertEquals(RelayEvent.Registered, event("registered"))
        assertEquals(RelayEvent.Invited(to = kofi), event("invited"))
        assertEquals(RelayEvent.Blocked(who = kofi, on = true), event("blocked"))
        assertEquals(RelayEvent.Declined(player = kofi), event("declined"))
        assertTrue(RelayEvent.Refusal.Ended in reasons && RelayEvent.Refusal.Unreachable in reasons)
        assertEquals(9, reasons.size, "the nine reasons in relay-v1/README.md")
        assertEquals(14 + reasons.size, fromRelay.size, "an example was added: say here what it means")
    }

    /**
     * A newer relay may say things this app has never heard of. They are passed over, not a crash
     * and not a dropped connection.
     */
    @Test
    fun `what a newer relay says is passed over`() {
        assertEquals(RelayEvent.Unknown("turn"), RelayEvent.decode("""{"type":"turn","seat":2}"""))
        assertEquals(RelayEvent.Refused(RelayEvent.Refusal.Other), RelayEvent.decode("""{"type":"refused","reason":"banned"}"""))
        assertEquals(RelayEvent.Unknown("peer"), RelayEvent.decode("""{"type":"peer","peer":"p1","state":"watching"}"""))
    }

    /** A room message rides inside `data` as its own JSON text, untouched. */
    @Test
    fun `a room message rides inside data`() {
        val envelope = Envelope<RoomMessage<Tally, TallyIntent>>(protocolVersion = 1, sequence = 7, body = RoomMessage.Intent(TallyIntent.Add(3)))
        val bytes = envelope.encoded(TallyRules.matchCoder, TallyRules.intentCoder)
        val request = RelayRequest.data(bytes, to = null)
        val wire = request.encoded()
        val back = RelayRequest.decode(wire) as? RelayRequest.Data ?: fail("not data")
        assertNull(back.to)
        assertContentEquals(bytes, back.text.toByteArray(Charsets.UTF_8))
        assertFailsWith<RelayRequest.NotText> { RelayRequest.data(byteArrayOf(0xFF.toByte(), 0xFE.toByte()), to = null) }
    }

    /** The limits the two sides agree on: a room message, and one frame to the relay. */
    @Test
    fun `the versions and limits are the ones the Swift kit has`() {
        assertEquals(2, MatchKit.PROTOCOL_VERSION)
        assertEquals(64 * 1024, MatchKit.MAX_MESSAGE_BYTES)
        assertEquals(1, Relay.VERSION)
        assertEquals(32 * 1024, Relay.MAX_FRAME_BYTES)
        assertEquals(PeerID("p0"), Relay.creator)
        assertFalse(RelayRequest.Ping.encoded().contains("\"v\""), "a ping carries no version")
    }
}

class RoomCodeTest {
    @Test
    fun `a code is six of thirty-one characters that are hard to confuse`() {
        assertEquals(31, RoomCode.ALPHABET.length)
        for (confusing in "0O1IL") assertFalse(confusing in RoomCode.ALPHABET)
        assertEquals("K7M2QD", RoomCode("K7M2QD")?.text)
    }

    @Test
    fun `typing is forgiven`() {
        assertEquals("K7M2QD", RoomCode("k7m2qd")?.text)
        assertEquals("K7M2QD", RoomCode(" k7m 2qd ")?.text)
        assertEquals("K7M2QD", RoomCode("K7M-2QD")?.text)
    }

    @Test
    fun `anything else is not a code`() {
        assertNull(RoomCode(""))
        assertNull(RoomCode("K7M2Q"))
        assertNull(RoomCode("K7M2QDX"))
        assertNull(RoomCode("K7M2Q0"), "0 is not used, so that it is never read as O")
        assertNull(RoomCode("K7M2QL"))
    }

    @Test
    fun `a code is found in a join link`() {
        assertEquals("K7M2QD", RoomCode.fromLink("https://leluoware.com/lelu-oware/join/K7M2QD")?.text)
        assertEquals("K7M2QD", RoomCode.fromLink("https://leluoware.com/lelu-ludo/join/k7m2qd/")?.text)
        assertNull(RoomCode.fromLink("https://leluoware.com/lelu-oware/privacy"))
        assertNull(RoomCode.fromLink("https://leluoware.com/join/K7M2QD/more"))
    }

    @Test
    fun `the link the apps share carries the code as a query`() {
        assertEquals("K7M2QD", RoomCode.fromLink("https://leluoware.com/lelu-oware/join?c=K7M2QD")?.text)
        assertEquals("K7M2QD", RoomCode.fromLink("https://leluoware.com/lelu-oware/join/?c=k7m2qd")?.text)
        assertEquals("K7M2QD", RoomCode.fromLink("leluoware://join?c=K7M2QD")?.text, "the app's own link")
        assertNull(RoomCode.fromLink("https://leluoware.com/lelu-oware/join?c=K7M2Q0"))
        assertNull(RoomCode.fromLink("https://leluoware.com/lelu-oware/join"))
        assertNull(RoomCode.fromLink("https://leluoware.com/lelu-oware/support?c=K7M2QD"), "only a join link")
    }

    @Test
    fun `a pasted link or message gives the code`() {
        assertEquals("K7M2QD", RoomCode.fromPasted("k7m 2qd")?.text)
        assertEquals("K7M2QD", RoomCode.fromPasted("https://leluoware.com/lelu-oware/join?c=K7M2QD")?.text)
        assertEquals("K7M2QD", RoomCode.fromPasted("Play Oware with me. https://leluoware.com/lelu-oware/join?c=K7M2QD")?.text)
        assertNull(RoomCode.fromPasted("see you at six"))
        assertNull(RoomCode.fromPasted(""))
    }

    @Test
    fun `reads aloud letter by letter`() {
        assertEquals("K 7 M 2 Q D", RoomCode("K7M2QD")?.spelledOut)
    }

    @Test
    fun `two codes typed differently are the same code`() {
        assertEquals(RoomCode("k7m-2qd"), RoomCode("K7M2QD"))
    }
}
