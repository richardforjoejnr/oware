package com.richardforjoe.matchkit

import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope

/**
 * A game that survives the app closing (docs/ONLINE_PLAY.md §5): a room keeps a silent seat when
 * its timing says so, and a phone carries on from what it saved. The twin of `RoomSaveTests.swift`.
 */
class RoomSaveTest {
    private class Pair(scope: CoroutineScope, timing: RoomTiming) {
        val context = scope.roomContext
        val clock = ManualClock()
        val hostLink = LoopbackTransport(PeerID("p0"))
        val guestLink = LoopbackTransport(PeerID("p1"))
        val hostLog = EventLog()
        val guestLog = EventLog()
        val host: TallyRoom = Room.hosting(Tally(), "Ama", TallyRules, hostLink, context, clock, timing)
        val guest: TallyRoom = Room.joining("Kofi", TallyRules, guestLink, context, clock, timing)

        init {
            host.onEvent = { hostLog.events.add(it) }
            guest.onEvent = { guestLog.events.add(it) }
            hostLink.connect(guestLink)
        }

        /** A room made again from a save, as when the app is opened again. */
        fun resuming(save: RoomSave, match: Tally, transport: MatchTransport): TallyRoom =
            Room.resuming(save, match, TallyRules, transport, context, clock, keeping)
    }

    private companion object {
        /** Patient, like online play: the seat is kept after `lostAfter`. */
        val keeping = RoomTiming(heartbeatInterval = 2.0, quietAfter = 4.0, lostAfter = 15.0, keepsSeats = true)
    }

    /** Ama in charge, Kofi seated, one number each. */
    private suspend fun CoroutineScope.playing(timing: RoomTiming = keeping): Pair {
        val pair = Pair(this, timing)
        eventually("Kofi asks") { pair.host.pending.isNotEmpty() }
        pair.host.accept(pair.host.pending.keys.first())
        eventually("Kofi seated") { pair.guest.mySeat == 1 }
        pair.host.send(TallyIntent.Add(1))
        pair.guest.send(TallyIntent.Add(2))
        eventually("both have two numbers") { pair.host.match?.numbers == listOf(1, 2) && pair.guest.match?.numbers == listOf(1, 2) }
        return pair
    }

    // region The seat is kept

    @Test
    fun `online timing keeps seats and nearby does not`() {
        assertTrue(RoomTiming.online.keepsSeats)
        assertFalse(RoomTiming.nearby.keepsSeats)
    }

    @Test
    fun `a seat silent too long is reported but kept`() = rooms {
        val pair = playing()
        pair.guestLink.isQuiet = true
        pair.clock.advance(by = 16.0)
        pair.host.tick()
        assertTrue(RoomEvent.SeatLost(1) in pair.hostLog.events, "the player is asked what to do")
        assertEquals("Kofi", pair.host.seats[1]?.name, "the seat is still his")
        assertEquals(true, pair.host.seats[1]?.isReconnecting)

        // He comes back minutes later, on the same connection: the game carries on.
        pair.clock.advance(by = 300.0)
        pair.guestLink.isQuiet = false
        pair.guest.tick()
        eventually("Kofi is back") { RoomEvent.Back(1) in pair.hostLog.events }
        pair.host.send(TallyIntent.Add(3))
        eventually("he gets the next number") { pair.guest.match?.numbers == listOf(1, 2, 3) }
    }

    @Test
    fun `a kept seat is reported again after another wait`() = rooms {
        val pair = playing()
        pair.guestLink.isQuiet = true
        pair.clock.advance(by = 16.0)
        pair.host.tick()
        pair.clock.advance(by = 5.0)
        pair.host.tick()
        assertEquals(1, pair.hostLog.events.count { it == RoomEvent.SeatLost(1) }, "not on every ping")
        pair.clock.advance(by = 11.0)
        pair.host.tick()
        assertEquals(2, pair.hostLog.events.count { it == RoomEvent.SeatLost(1) }, "asked again after as long again")
    }

    @Test
    fun `a guest keeps its seat when the phone in charge is silent too long`() = rooms {
        val pair = playing()
        pair.hostLink.isQuiet = true
        pair.clock.advance(by = 16.0)
        pair.guest.tick()
        assertTrue(RoomEvent.SeatLost(0) in pair.guestLog.events)
        assertEquals("Ama", pair.guest.seats[0]?.name)

        pair.hostLink.isQuiet = false
        pair.host.tick()
        eventually("Ama is back") { RoomEvent.Back(0) in pair.guestLog.events }
    }

    @Test
    fun `nearby timing still gives the seat up`() = rooms {
        val pair = playing(timing = RoomTiming.nearby)
        pair.guestLink.isQuiet = true
        pair.clock.advance(by = 16.0)
        pair.host.tick()
        assertTrue(RoomEvent.SeatLost(1) in pair.hostLog.events)
        assertNull(pair.host.seats[1])
    }

    // endregion
    // region Carrying on from a save

    @Test
    fun `a room has nothing to save until it has a seat`() = rooms {
        val guest = Room.joining("Kofi", TallyRules, LoopbackTransport(), roomContext)
        assertNull(guest.save)
    }

    @Test
    fun `the save holds the seat, the names and the tokens`() = rooms {
        val pair = playing()
        val hosts = assertNotNull(pair.host.save)
        val guests = assertNotNull(pair.guest.save)
        assertTrue(hosts.seat == 0 && guests.seat == 1)
        assertTrue(hosts.names == mapOf(0 to "Ama", 1 to "Kofi") && guests.names == hosts.names)
        assertEquals(1, guests.tokens.size)
        assertEquals(guests.tokens[1], hosts.tokens[1], "the phone in charge knows the token it gave out")
        val again = RoomSave.fromJson(parseJson(hosts.toJson().toString()))
        assertEquals(hosts, again)
    }

    @Test
    fun `the phone in charge carries on from its save`() = rooms {
        val pair = playing()
        val save = assertNotNull(pair.host.save)
        val match = assertNotNull(pair.host.match)
        // Ama's app is closed: her connection goes without a goodbye.
        pair.hostLink.drop()
        eventually("Kofi sees her go quiet") { RoomEvent.Reconnecting(0) in pair.guestLog.events }

        // She opens it again: a new room from the save, on a new connection with the same name.
        val newLink = LoopbackTransport(PeerID("p0"))
        val log = EventLog()
        val host = pair.resuming(save, match, newLink)
        host.onEvent = { log.events.add(it) }
        assertTrue(host.role == Room.Role.Host && host.mySeat == 0)
        assertEquals("Ama", host.name)
        assertEquals(listOf(1, 2), host.match?.numbers)
        assertEquals("Kofi", host.seats[1]?.name)
        assertEquals(true, host.seats[1]?.isReconnecting, "not heard from yet")

        newLink.connect(pair.guestLink)
        eventually("Kofi is back in his seat") { RoomEvent.Back(1) in log.events }
        eventually("and has her back") { RoomEvent.Back(0) in pair.guestLog.events }
        assertFalse(log.events.any { it is RoomEvent.JoinRequest }, "he is not asked to join again")

        host.send(TallyIntent.Add(3))
        eventually("the game goes on") { pair.guest.match?.numbers == listOf(1, 2, 3) }
        pair.guest.send(TallyIntent.Add(4))
        eventually("both ways") { host.match?.numbers == listOf(1, 2, 3, 4) }
    }

    @Test
    fun `a guest carries on from its save`() = rooms {
        val pair = playing()
        val save = assertNotNull(pair.guest.save)
        val match = assertNotNull(pair.guest.match)
        pair.guestLink.drop()
        eventually("Ama sees him go quiet") { RoomEvent.Reconnecting(1) in pair.hostLog.events }
        // She plays on while he is away.
        pair.host.send(TallyIntent.Add(3))

        val newLink = LoopbackTransport(PeerID("p1"))
        val log = EventLog()
        val guest = pair.resuming(save, match, newLink)
        guest.onEvent = { log.events.add(it) }
        assertTrue(guest.role == Room.Role.Guest && guest.mySeat == 1)
        assertEquals(listOf(1, 2), guest.match?.numbers, "the match as he saved it, until she answers")
        assertEquals(true, guest.seats[0]?.isReconnecting)

        pair.hostLink.connect(newLink)
        eventually("he has his seat back") { RoomEvent.Back(1) in pair.hostLog.events }
        eventually("and catches up") { guest.match?.numbers == listOf(1, 2, 3) }
        assertTrue(RoomEvent.Back(0) in log.events)
        assertFalse(log.events.any { it is RoomEvent.Refused })
        assertTrue(pair.host.pending.isEmpty(), "he is let straight back in")

        guest.send(TallyIntent.Add(4))
        eventually("his move is taken") { pair.host.match?.numbers == listOf(1, 2, 3, 4) }
    }

    @Test
    fun `a move made before the other phone is back is sent once it is`() = rooms {
        val pair = playing()
        val save = assertNotNull(pair.guest.save)
        pair.guestLink.drop()
        pair.host.send(TallyIntent.Add(3))
        val match = assertNotNull(pair.guest.match).copy(numbers = listOf(1, 2, 3))

        val newLink = LoopbackTransport(PeerID("p1"))
        val guest = pair.resuming(save, match, newLink)
        guest.send(TallyIntent.Add(4))
        settle()
        assertEquals(listOf(1, 2, 3), pair.host.match?.numbers, "nowhere to send it yet")
        pair.hostLink.connect(newLink)
        eventually("sent when she has him back") { pair.host.match?.numbers == listOf(1, 2, 3, 4) }
    }

    /**
     * The other phone was never told this one went (it stayed in the game): its count of this
     * phone's messages is high, and a room starting again from 1 would be taken for old news.
     */
    @Test
    fun `a room carrying on is heard by a phone that never saw it go`() = rooms {
        val pair = playing()
        repeat(80) { pair.host.tick() }
        val save = assertNotNull(pair.host.save)
        val match = assertNotNull(pair.host.match)
        pair.hostLink.isQuiet = true   // gone, and Kofi's phone is told nothing

        val newLink = LoopbackTransport(PeerID("p0"))
        val host = pair.resuming(save, match, newLink)
        newLink.connect(pair.guestLink)
        eventually("Kofi asks for his seat on the new connection") { host.seats[1]?.isReconnecting == false }
        host.send(TallyIntent.Add(3))
        eventually("and hears her") { pair.guest.match?.numbers == listOf(1, 2, 3) }
    }

    @Test
    fun `a token from another game is not let in`() = rooms {
        val pair = playing()
        val save = assertNotNull(pair.guest.save).copy(tokens = mapOf(1 to UUID.randomUUID()))
        pair.guestLink.drop()
        val newLink = LoopbackTransport(PeerID("p1"))
        val log = EventLog()
        val stranger = pair.resuming(save, Tally(), newLink)
        stranger.onEvent = { log.events.add(it) }
        pair.hostLink.connect(newLink)
        eventually("refused: the seat is Kofi's") { RoomEvent.Refused(Refusal.RoomFull) in log.events }
    }

    // endregion
    // region An intent this version does not know

    /**
     * A newer app may ask for something this one has no word for (a later kind of intent). The
     * message is dropped: nothing changes and nothing breaks, and the game goes on.
     */
    @Test
    fun `an intent this phone cannot read is dropped`() = rooms {
        val pair = playing()
        val unknown = """{"protocolVersion":2,"sequence":900,"body":{"type":"intent","intent":{"somethingNew":{}}}}"""
        pair.guestLink.send(unknown.toByteArray(), PeerID("p0"))
        settle()
        assertEquals(listOf(1, 2), pair.host.match?.numbers)
        pair.host.send(TallyIntent.Add(3))
        pair.guest.send(TallyIntent.Add(4))
        eventually("the game goes on") { pair.host.match?.numbers == listOf(1, 2, 3, 4) }
    }

    // endregion
    // region Player numbers

    /**
     * Each phone tells the other its player number once seated, so either can ask the other
     * for another game later (docs/ONLINE_PLAY.md §6).
     */
    @Test
    fun `phones tell each other their player numbers`() = rooms {
        val pair = Pair(this, keeping)
        pair.host.player = "aaaa"
        pair.guest.player = "bbbb"
        val heard = mutableMapOf<Int, String>()
        pair.host.onPlayer = { seat, player -> heard[seat] = player }
        eventually("Kofi asks") { pair.host.pending.isNotEmpty() }
        pair.host.accept(pair.host.pending.keys.first())
        eventually("each knows the other's") { pair.host.players[1] == "bbbb" && pair.guest.players[0] == "aaaa" }
        assertEquals(mapOf(1 to "bbbb"), heard)
    }

    @Test
    fun `a phone with no player number says nothing`() = rooms {
        val pair = playing()
        settle()
        assertTrue(pair.host.players.isEmpty() && pair.guest.players.isEmpty())
    }

    @Test
    fun `player numbers are told again to a room carrying on`() = rooms {
        val pair = playing()
        pair.guest.player = "bbbb"
        val save = assertNotNull(pair.host.save)
        val match = assertNotNull(pair.host.match)
        pair.hostLink.drop()
        val newLink = LoopbackTransport(PeerID("p0"))
        val host = pair.resuming(save, match, newLink)
        host.player = "aaaa"
        newLink.connect(pair.guestLink)
        eventually("each knows the other's") { host.players[1] == "bbbb" && pair.guest.players[0] == "aaaa" }
    }

    @Test
    fun `something too long to be a player number is not kept`() = rooms {
        val pair = playing()
        val long = "a".repeat(65)
        val message = """{"protocolVersion":2,"sequence":900,"body":{"type":"player","player":"$long"}}"""
        pair.guestLink.send(message.toByteArray(), PeerID("p0"))
        settle()
        assertTrue(pair.host.players.isEmpty())
    }

    // endregion
}
