package com.richardforjoe.matchkit

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking

/** Runs a test on one thread, where its rooms live too (`roomContext`). */
fun rooms(test: suspend CoroutineScope.() -> Unit) = runBlocking { test() }

/** Rooms on the in-memory transport. The twin of `RoomTests.swift`. */
class RoomTest {
    private class Table(scope: CoroutineScope) {
        private val context = scope.roomContext
        val clock = ManualClock()
        val hostLink = LoopbackTransport()
        val hostLog = EventLog()
        val host: TallyRoom = Room.hosting(Tally(), "Kofi", TallyRules, hostLink, context, clock).also {
            it.onEvent = { event -> hostLog.events.add(event) }
        }
        val hostEvents: List<RoomEvent<Tally>> get() = hostLog.events

        /** A guest who has connected and said hello, not yet accepted. */
        fun guest(name: String, protocolVersion: Int = MatchKit.PROTOCOL_VERSION): Guest {
            val link = LoopbackTransport()
            val log = EventLog()
            val room = Room.joining(name, TallyRules, link, context, clock, protocolVersion = protocolVersion)
            room.onEvent = { log.events.add(it) }
            hostLink.connect(link)
            return Guest(room, link, log)
        }
    }

    private data class Guest(val room: TallyRoom, val link: LoopbackTransport, val log: EventLog)

    private fun Table.peer(name: String): PeerID = host.pending.entries.first { it.value == name }.key

    /** A host and a seated guest. */
    private suspend fun CoroutineScope.seated(): Pair<Table, Guest> {
        val table = Table(this)
        val guest = table.guest("Ama")
        eventually("join request") { "Ama" in table.host.pending.values }
        table.host.accept(table.peer("Ama"))
        eventually("guest seated") { guest.room.mySeat == 1 && guest.room.match != null }
        return table to guest
    }

    // region Joining

    @Test
    fun `the host is asked and accepts`() = rooms {
        val table = Table(this)
        val (guest, _, log) = table.guest("Ama")
        eventually("join request") { table.hostEvents.any { it is RoomEvent.JoinRequest && it.name == "Ama" } }
        assertNull(guest.mySeat, "nobody is seated before the host says yes")

        table.host.accept(table.host.pending.keys.first())
        eventually("welcome") { guest.mySeat == 1 }
        assertEquals(Tally(), guest.match)
        assertTrue(guest.seats[0]?.name == "Kofi" && guest.seats[1]?.name == "Ama")
        assertEquals("Ama", table.host.seats[1]?.name)
        assertTrue(RoomEvent.Seated(1, "Ama") in table.hostEvents)
        assertTrue(RoomEvent.Seated(1, "Ama") in log.events)
        assertTrue(table.host.pending.isEmpty())
    }

    @Test
    fun `the host can say no`() = rooms {
        val table = Table(this)
        val (guest, _, log) = table.guest("Ama")
        eventually("join request") { table.host.pending.isNotEmpty() }
        table.host.decline(table.host.pending.keys.first())
        eventually("refusal") { RoomEvent.Refused(Refusal.Declined) in log.events }
        assertNull(guest.mySeat)
        assertNull(table.host.seats[1])
    }

    /**
     * Not now after letting someone in (before the game starts): they are told no, and the seat
     * is free for the next one to ask.
     */
    @Test
    fun `a seated guest can be sent away`() = rooms {
        val (table, guest) = seated()
        table.host.dismiss(seat = 1)
        eventually("refusal") { RoomEvent.Refused(Refusal.Declined) in guest.log.events }
        assertNull(table.host.seats[1])
        assertEquals(1, guest.room.mySeat, "the guest's own room is closed by its app, not here")

        val next = table.guest("Yaw")
        eventually("Yaw asks") { "Yaw" in table.host.pending.values }
        table.host.accept(table.peer("Yaw"))
        eventually("Yaw seated") { next.room.mySeat == 1 }
        assertEquals("Yaw", table.host.seats[1]?.name)
    }

    @Test
    fun `a second guest is told the room is full`() = rooms {
        val (table, _) = seated()
        val late = table.guest("Yaw")
        eventually("refusal") { RoomEvent.Refused(Refusal.RoomFull) in late.log.events }
        assertNull(late.room.mySeat)
        assertTrue(table.host.pending.isEmpty(), "the host is not even asked")
    }

    @Test
    fun `two asking at once, the second is refused when the first is accepted`() = rooms {
        val table = Table(this)
        table.guest("Ama")
        val yaw = table.guest("Yaw")
        eventually("two requests") { table.host.pending.size == 2 }
        table.host.accept(table.peer("Ama"))
        eventually("Yaw refused") { RoomEvent.Refused(Refusal.RoomFull) in yaw.log.events }
        assertTrue(table.host.pending.isEmpty())
    }

    /** A game under way takes nobody new, even into a seat someone left. */
    @Test
    fun `the host can turn someone away as full`() = rooms {
        val table = Table(this)
        val (guest, _, log) = table.guest("Yaw")
        eventually("request") { table.host.pending.isNotEmpty() }
        table.host.turnAway(table.host.pending.keys.first())
        eventually("told it is full") { RoomEvent.Refused(Refusal.RoomFull) in log.events }
        assertTrue(table.host.pending.isEmpty())
        assertNull(guest.mySeat)
    }

    @Test
    fun `a newer app is told to wait for the other to update`() = rooms {
        val table = Table(this)
        val (guest, _, log) = table.guest("Ama", protocolVersion = MatchKit.PROTOCOL_VERSION + 1)
        eventually("refusal") { RoomEvent.Refused(Refusal.NeedsUpdate(hostVersion = MatchKit.PROTOCOL_VERSION)) in log.events }
        assertNull(guest.mySeat)
        assertTrue(table.host.pending.isEmpty(), "the host is not asked about a phone it cannot talk to")
    }

    @Test
    fun `an older app is told to update`() = rooms {
        val clock = ManualClock()
        val hostLink = LoopbackTransport()
        val host = Room.hosting(Tally(), "Kofi", TallyRules, hostLink, roomContext, clock, protocolVersion = MatchKit.PROTOCOL_VERSION + 1)
        val link = LoopbackTransport()
        val log = EventLog()
        val guest = Room.joining("Ama", TallyRules, link, roomContext, clock)
        guest.onEvent = { log.events.add(it) }
        hostLink.connect(link)
        eventually("refusal") { RoomEvent.Refused(Refusal.NeedsUpdate(hostVersion = MatchKit.PROTOCOL_VERSION + 1)) in log.events }
        assertTrue(guest.mySeat == null && guest.match == null)
        assertTrue(host.pending.isEmpty(), "the host is not asked about a phone it cannot talk to")
    }

    /**
     * iPhones with the first nearby play speak version 1, in another JSON form. Its hello is not
     * read as a join request; it is answered so that the old phone asks its player to update.
     */
    @Test
    fun `a phone on version one is answered, not ignored`() = rooms {
        val hostLink = LoopbackTransport()
        val oldPhone = LoopbackTransport()
        val host = Room.hosting(Tally(), "Kofi", TallyRules, hostLink, roomContext, ManualClock())
        hostLink.connect(oldPhone)
        oldPhone.send("""{"protocolVersion":1,"sequence":1,"body":{"hello":{"name":"Ama"}}}""".toByteArray(), null)
        val answers = mutableListOf<ByteArray>()
        val reading = launch {
            for (event in oldPhone.events) if (event is TransportEvent.Received) answers.add(event.data)
        }
        eventually("an answer") { answers.isNotEmpty() }
        reading.cancel()
        assertEquals(2, EnvelopeHeader.decode(answers.first())?.protocolVersion, "an old phone reads this number and nothing else")
        assertTrue(host.pending.isEmpty())
        host.stop()
    }

    // endregion
    // region Play

    @Test
    fun `intents go to the host and snapshots come back`() = rooms {
        val (table, guest) = seated()
        table.host.send(TallyIntent.Add(5))   // seat 0 moves first
        eventually("guest sees the host's move") { guest.room.match?.numbers == listOf(5) }

        guest.room.send(TallyIntent.Add(7))
        eventually("host applies the guest's move") { table.host.match?.numbers == listOf(5, 7) }
        eventually("guest sees its own move only once the host agrees") { guest.room.match?.numbers == listOf(5, 7) }
        assertTrue(guest.log.events.count { it is RoomEvent.Snapshot } >= 2)
    }

    @Test
    fun `the host refuses a move out of turn`() = rooms {
        val (table, guest) = seated()
        guest.room.send(TallyIntent.Add(9))   // seat 0 is to move
        settle()
        assertEquals(emptyList(), table.host.match?.numbers)
        assertEquals(emptyList(), guest.room.match?.numbers)
        assertFailsWith<NotYourTurn> {
            table.host.send(TallyIntent.Add(1))
            table.host.send(TallyIntent.Add(2))   // now seat 1 is to move
        }
    }

    @Test
    fun `a guest's snapshot is ignored`() = rooms {
        val (table, guest) = seated()
        // A guest (broken, or tampered with) tries to tell the host what the match is.
        val forged = Envelope<RoomMessage<Tally, TallyIntent>>(
            MatchKit.PROTOCOL_VERSION, sequence = 99, body = RoomMessage.Snapshot(Tally(numbers = listOf(1, 2, 3))),
        )
        guest.link.send(forged.encoded(TallyRules.matchCoder, TallyRules.intentCoder), null)
        settle()
        assertEquals(Tally(), table.host.match)
    }

    @Test
    fun `messages too large for online are not sent`() = rooms {
        val (table, guest) = seated()
        assertFailsWith<MessageTooLarge> { table.host.send(TallyIntent.Grow(bytes = MatchKit.MAX_MESSAGE_BYTES)) }
        assertEquals(Tally(), table.host.match, "the host keeps the match it can still send")

        // From a guest, the host refuses it the same way.
        guest.room.send(TallyIntent.Grow(bytes = MatchKit.MAX_MESSAGE_BYTES))
        settle()
        assertEquals(Tally(), table.host.match)
    }

    // endregion
    // region Connection

    /**
     * A phone that has gone is "reconnecting" after 4 s of silence and gone after 15 s (the
     * owner's call, 2026-10-31: 30 s or a minute felt too long, 10 s too short).
     */
    @Test
    fun `silence means reconnecting, then the seat ends`() = rooms {
        val (table, guest) = seated()
        guest.link.isQuiet = true   // the guest walks out of range

        table.clock.advance(by = 3.0)
        table.host.tick()
        assertEquals(false, table.host.seats[1]?.isReconnecting, "3 s of silence is fine")

        table.clock.advance(by = 1.5)
        table.host.tick()
        assertEquals(true, table.host.seats[1]?.isReconnecting)
        assertTrue(RoomEvent.Reconnecting(1) in table.hostEvents)
        guest.room.tick()
        assertEquals(true, guest.room.seats[0]?.isReconnecting, "the guest sees the host go quiet too")
        assertTrue(RoomEvent.Reconnecting(0) in guest.log.events)

        table.clock.advance(by = 10.0)   // 14.5 s in all
        table.host.tick()
        assertNotNull(table.host.seats[1], "still time to come back")

        table.clock.advance(by = 1.0)   // 15.5 s
        table.host.tick()
        assertNull(table.host.seats[1])
        assertTrue(RoomEvent.SeatLost(1) in table.hostEvents)
        guest.room.tick()
        assertTrue(RoomEvent.SeatLost(0) in guest.log.events)
    }

    /**
     * The connection breaks (the other phone's app went to the background) without going quiet
     * first: both ends say reconnecting at once, and the guest can take its seat back.
     */
    @Test
    fun `a dropped connection is reconnecting on both phones`() = rooms {
        val (table, guest) = seated()
        guest.link.drop()
        eventually("host notices") { table.host.seats[1]?.isReconnecting == true }
        eventually("guest notices") { RoomEvent.Reconnecting(0) in guest.log.events }
        assertEquals(true, guest.room.seats[0]?.isReconnecting)

        val back = LoopbackTransport()
        guest.room.reconnect(over = back)
        table.hostLink.connect(back)
        eventually("back on the host") { RoomEvent.Back(1) in table.hostEvents }
        eventually("back on the guest") { RoomEvent.Back(0) in guest.log.events }
        assertEquals(false, guest.room.seats[0]?.isReconnecting)
        assertEquals(false, table.host.seats[1]?.isReconnecting)
    }

    @Test
    fun `pings keep a quiet game alive`() = rooms {
        val (table, guest) = seated()
        repeat(40) {   // 80 s with nobody moving
            table.clock.advance(by = 2.0)
            guest.room.tick()
            table.host.tick()
            settle()
        }
        assertEquals(false, table.host.seats[1]?.isReconnecting)
        assertEquals(false, guest.room.seats[0]?.isReconnecting)
    }

    /**
     * The host moved while the guest was out of range: when the guest is heard again, the host
     * sends the match as it stands, or both phones would wait for each other.
     */
    @Test
    fun `a guest back from a quiet spell catches up`() = rooms {
        val (table, guest) = seated()
        guest.link.isQuiet = true
        table.host.send(TallyIntent.Add(5))   // missed
        table.clock.advance(by = 7.0)
        table.host.tick()
        assertEquals(true, table.host.seats[1]?.isReconnecting)

        guest.link.isQuiet = false
        guest.room.tick()   // the guest's ping is heard
        eventually("the host is back for the guest") { RoomEvent.Back(1) in table.hostEvents }
        eventually("the guest has the move it missed") { guest.room.match?.numbers == listOf(5) }
        assertTrue(RoomEvent.Snapshot(Tally(numbers = listOf(5))) in guest.log.events)
    }

    @Test
    fun `rejoining in time gets the same seat and the latest match`() = rooms {
        val (table, guest) = seated()
        guest.link.close()   // the guest's app was in the background and its connection dropped
        eventually("host notices") { table.host.seats[1]?.isReconnecting == true }

        table.host.send(TallyIntent.Add(4))   // the host moves while the guest is away
        table.clock.advance(by = 13.0)
        table.host.tick()
        assertNotNull(table.host.seats[1])

        val back = LoopbackTransport()
        guest.room.reconnect(over = back)
        table.hostLink.connect(back)
        eventually("same seat, latest match") { guest.room.match?.numbers == listOf(4) }
        assertEquals(1, guest.room.mySeat)
        assertEquals(false, table.host.seats[1]?.isReconnecting)
        assertTrue(RoomEvent.Back(1) in table.hostEvents)
        assertTrue(table.host.pending.isEmpty(), "rejoining does not ask the host again")
        assertTrue(RoomEvent.Back(0) in guest.log.events || RoomEvent.Seated(1, "Ama") in guest.log.events)

        guest.room.send(TallyIntent.Add(8))
        eventually("play carries on") { table.host.match?.numbers == listOf(4, 8) }
    }

    /**
     * A move sent while the new connection is still being made is kept, and sent once the host
     * has the guest back, not lost.
     */
    @Test
    fun `a move sent while reconnecting is sent once back`() = rooms {
        val (table, guest) = seated()
        table.host.send(TallyIntent.Add(1))   // the guest's turn now
        eventually("guest has it") { guest.room.match?.numbers == listOf(1) }
        guest.link.drop()
        eventually("host notices") { table.host.seats[1]?.isReconnecting == true }
        val back = LoopbackTransport()
        guest.room.reconnect(over = back)
        guest.room.send(TallyIntent.Add(2))        // before the new connection is up
        table.hostLink.connect(back)
        eventually("the move arrives") { table.host.match?.numbers == listOf(1, 2) }
    }

    @Test
    fun `rejoining too late asks again`() = rooms {
        val (table, guest) = seated()
        guest.link.close()
        table.clock.advance(by = 16.0)
        table.host.tick()
        assertNull(table.host.seats[1])

        val back = LoopbackTransport()
        guest.room.reconnect(over = back)
        table.hostLink.connect(back)
        eventually("asked again") { "Ama" in table.host.pending.values }
    }

    /** Leaving on purpose is told apart from going silent: "Ama left the game", not "reconnecting". */
    @Test
    fun `leaving ends the seat at once`() = rooms {
        val (table, guest) = seated()
        guest.room.leave()
        eventually("seat ended") { table.host.seats[1] == null }
        assertTrue(RoomEvent.Left(1) in table.hostEvents)
        assertFalse(RoomEvent.SeatLost(1) in table.hostEvents, "left, not lost")
    }

    @Test
    fun `the host leaving is told to the guest`() = rooms {
        val (table, guest) = seated()
        table.host.leave()
        eventually("the guest hears it") { RoomEvent.Left(0) in guest.log.events }
        assertFalse(RoomEvent.SeatLost(0) in guest.log.events)
    }

    // endregion
}

/** The twin of `RoomTimingTests` in `RoomTests.swift`. */
class RoomTimingTest {
    @Test
    fun `nearby keeps its timings and online waits longer`() {
        assertEquals(RoomTiming(heartbeatInterval = 2.0, quietAfter = 4.0, lostAfter = 15.0), RoomTiming.nearby)
        assertEquals(RoomTiming(heartbeatInterval = 10.0, quietAfter = 25.0, lostAfter = 90.0, keepsSeats = true), RoomTiming.online)
    }

    @Test
    fun `a room uses nearby timings unless told`() = rooms {
        val room = Room.hosting(Tally(), "Ama", TallyRules, LoopbackTransport(), roomContext)
        assertEquals(RoomTiming.nearby, room.timing)
        room.stop()
    }

    /**
     * With online timings a seat is still only "reconnecting" long after nearby play would have
     * given it up.
     */
    @Test
    fun `a room waits as long as its timing says`() = rooms {
        val clock = ManualClock()
        val hostSide = LoopbackTransport()
        val guestSide = LoopbackTransport()
        val host = Room.hosting(Tally(), "Ama", TallyRules, hostSide, roomContext, clock, RoomTiming.online)
        val guest = Room.joining("Kofi", TallyRules, guestSide, roomContext, clock, RoomTiming.online)
        val events = mutableListOf<RoomEvent<Tally>>()
        host.onEvent = { events.add(it) }
        hostSide.connect(guestSide)
        eventually("Kofi asks") { host.pending.isNotEmpty() }
        host.accept(guestSide.me)
        eventually("Kofi seated") { guest.mySeat != null }
        guestSide.isQuiet = true

        clock.advance(by = 20.0)
        host.tick()
        assertEquals(false, host.seats[1]?.isReconnecting, "20 s of silence is ordinary on mobile data")
        clock.advance(by = 5.0)
        host.tick()
        assertTrue(RoomEvent.Reconnecting(1) in events)
        clock.advance(by = 60.0)
        host.tick()
        assertNotNull(host.seats[1], "85 s: still waiting")
        clock.advance(by = 5.0)
        host.tick()
        assertTrue(RoomEvent.SeatLost(1) in events)
        host.stop()
        guest.stop()
    }

    /** A real heartbeat, on the clock: pings go out by themselves and stop with the room. */
    @Test
    fun `the heartbeat pings by itself until the room stops`() = rooms {
        val link = LoopbackTransport()
        val other = LoopbackTransport()
        val timing = RoomTiming(heartbeatInterval = 0.01, quietAfter = 60.0, lostAfter = 120.0)
        val host = Room.hosting(Tally(), "Ama", TallyRules, link, roomContext, timing = timing)
        val guest = Room.joining("Kofi", TallyRules, other, roomContext, timing = timing)
        link.connect(other)
        eventually("Kofi asks") { host.pending.isNotEmpty() }
        host.accept(other.me)
        eventually("Kofi seated") { guest.mySeat == 1 }
        val before = host.save!!.sequence
        host.startHeartbeat()
        // Waited for, not timed: on a busy machine a 10 ms heartbeat may take far longer to beat.
        var waited = 0
        while (host.save!!.sequence <= before && waited < 15_000) {
            delay(5)
            waited += 5
        }
        assertTrue(host.save!!.sequence > before, "pings were sent")
        host.stop()
        val stopped = host.save!!.sequence
        delay(50)
        assertEquals(stopped, host.save!!.sequence, "and no more once stopped")
        guest.stop()
    }
}
