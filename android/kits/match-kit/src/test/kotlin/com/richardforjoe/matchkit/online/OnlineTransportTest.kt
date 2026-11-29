package com.richardforjoe.matchkit.online

import com.richardforjoe.matchkit.JsonCoder
import com.richardforjoe.matchkit.ManualClock
import com.richardforjoe.matchkit.MatchKit
import com.richardforjoe.matchkit.MessageTooLarge
import com.richardforjoe.matchkit.PeerID
import com.richardforjoe.matchkit.Relay
import com.richardforjoe.matchkit.RelayEvent
import com.richardforjoe.matchkit.RelayRequest
import com.richardforjoe.matchkit.Room
import com.richardforjoe.matchkit.RoomCode
import com.richardforjoe.matchkit.RoomEvent
import com.richardforjoe.matchkit.RoomRules
import com.richardforjoe.matchkit.RoomSave
import com.richardforjoe.matchkit.RoomTiming
import com.richardforjoe.matchkit.TransportEvent
import com.richardforjoe.matchkit.roomContext
import com.richardforjoe.matchkit.rooms
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.test.fail
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.yield
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable

/** A tiny game: players take turns adding numbers. Seat 0 moves first. */
data class Sum(val numbers: List<Int> = emptyList())

class NotYourTurn : Exception("not your turn")

object SumRules : RoomRules<Sum, Int> {
    override val seatCount = 2

    override val matchCoder = object : JsonCoder<Sum> {
        override fun encode(value: Sum) = buildJsonObject {
            put("numbers", buildJsonArray { value.numbers.forEach { add(JsonPrimitive(it)) } })
        }

        override fun decode(json: JsonElement) = Sum((json.jsonObject.getValue("numbers") as JsonArray).map { it.jsonPrimitive.int })
    }

    override val intentCoder = object : JsonCoder<Int> {
        override fun encode(value: Int) = JsonPrimitive(value)
        override fun decode(json: JsonElement) = json.jsonPrimitive.int
    }

    override fun applying(intent: Int, from: Int, to: Sum): Sum {
        if (from != to.numbers.size % seatCount) throw NotYourTurn()
        return Sum(to.numbers + intent)
    }

    override fun shouldReplace(current: Sum, with: Sum): Boolean =
        with.numbers.size > current.numbers.size && with.numbers.subList(0, current.numbers.size) == current.numbers
}

typealias SumRoom = Room<Sum, Int>

class Log {
    val events = mutableListOf<RoomEvent<Sum>>()
}

/**
 * Waits for `condition`, for as long as `tries` × 5 ms (fifteen seconds unless told: room for a slow CI machine). The transports
 * run on their own threads, so this polls on the clock rather than counting yields.
 */
suspend fun eventually(what: String, tries: Int = 3_000, condition: () -> Boolean) {
    repeat(tries) {
        if (condition()) return
        delay(5)
    }
    fail("timed out waiting: $what")
}

/** Long enough for anything on its way to arrive, for checking that something did not happen. */
suspend fun settle() = delay(60)

/** Phones in a room through the relay. The twin of `OnlineTransportTests.swift`, on [LocalRelay]: no network. */
class OnlineTransportTest {
    private companion object {
        val game = RelayRequest.Game(name = "sum", protocolVersion = MatchKit.PROTOCOL_VERSION, formatVersion = 1)

        /** No waiting between tries. */
        val noSleep: Sleep = { yield() }

        val ama = RelayPlayer(id = "7c1d0e9f8a7b6c5d4e3f2a1b0c9d8e7f", secret = "amas-secret", game = "sum")
        val kofi = RelayPlayer(id = "1a2b3c4d5e6f708192a3b4c5d6e7f809", secret = "kofis-secret", game = "sum")
        val push = RelayRequest.Push(token = "9f1c2a7b3d4e5f60", env = RelayRequest.Push.Env.Sandbox)
    }

    private val relay = LocalRelay()
    private val clock = ManualClock()

    private fun create(seats: Int = 2) =
        OnlineTransport(OnlineTransport.Entry.Create(game, seats, proof = null), install = "ama", dial = relay.dial, sleep = noSleep)

    private fun join(code: String = "K7M2QD", game: RelayRequest.Game = OnlineTransportTest.game, install: String = "kofi") =
        OnlineTransport(OnlineTransport.Entry.Join(RoomCode(code)!!, game), install = install, dial = relay.dial, sleep = noSleep)

    private fun isOpen(transport: OnlineTransport) = transport.status is OnlineTransport.Status.Open

    private class Table(
        val host: SumRoom, val guest: SumRoom, val hostLink: OnlineTransport, val guestLink: OnlineTransport,
        val hostLog: Log, val guestLog: Log,
    )

    /** Ama's game with Kofi seated in it. */
    private suspend fun CoroutineScope.seated(): Table {
        val hostLink = create()
        val host = Room.hosting(Sum(), "Ama", SumRules, hostLink, roomContext, clock, RoomTiming.online)
        val hostLog = Log()
        host.onEvent = { hostLog.events.add(it) }
        eventually("the room is made") { isOpen(hostLink) }
        val guestLink = join()
        val guest = Room.joining("Kofi", SumRules, guestLink, roomContext, clock, RoomTiming.online)
        val guestLog = Log()
        guest.onEvent = { guestLog.events.add(it) }
        eventually("Kofi asks to join") { host.pending.isNotEmpty() }
        host.accept(host.pending.keys.first())
        eventually("Kofi is seated") { guest.mySeat == 1 }
        return Table(host, guest, hostLink, guestLink, hostLog, guestLog)
    }

    // region Getting in

    @Test
    fun `starting a game gives a code to share`() = rooms {
        val link = create()
        eventually("open") { isOpen(link) }
        assertEquals("K7M2QD", link.seat?.code)
        assertEquals(Relay.creator, link.me)
        assertEquals(false, link.seat?.token?.isEmpty())
        link.close()
    }

    @Test
    fun `a friend joins with the code and they play`() = rooms {
        val table = seated()
        assertEquals(PeerID("p1"), table.guestLink.me)
        table.host.send(4)
        eventually("Kofi sees the move") { table.guest.match?.numbers == listOf(4) }
        table.guest.send(7)
        eventually("Ama sees his") { table.host.match?.numbers == listOf(4, 7) }
        eventually("and so does he") { table.guest.match?.numbers == listOf(4, 7) }
    }

    @Test
    fun `a wrong code is refused`() = rooms {
        val link = join("ZZZZZZ")
        eventually("refused") { link.status == OnlineTransport.Status.Refused(RelayEvent.Refusal.NotFound) }
    }

    @Test
    fun `a third phone finds the room full`() = rooms {
        seated()
        val third = join(install = "yaw")
        eventually("refused") { third.status == OnlineTransport.Status.Refused(RelayEvent.Refusal.Full) }
    }

    @Test
    fun `another version of the app is told to update`() = rooms {
        val host = create()
        eventually("open") { isOpen(host) }
        val newer = RelayRequest.Game(name = "sum", protocolVersion = MatchKit.PROTOCOL_VERSION + 1, formatVersion = 1)
        val link = join(game = newer)
        eventually("refused") { link.status == OnlineTransport.Status.Refused(RelayEvent.Refusal.NeedsUpdate) }
        host.close()
    }

    @Test
    fun `when online play is resting nobody starts a game`() = rooms {
        relay.setPaused(true)
        val link = create()
        eventually("refused") { link.status == OnlineTransport.Status.Refused(RelayEvent.Refusal.Paused) }
    }

    @Test
    fun `with no internet it gives up and says so`() = rooms {
        relay.setReachable(false)
        val link = create()
        eventually("unreachable") { link.status == OnlineTransport.Status.Unreachable }
    }

    /** The lobby is told every change, in order, and then nothing more. */
    @Test
    fun `the statuses are told in order and end when the transport closes`() = rooms {
        val link = create()
        eventually("open") { isOpen(link) }
        link.close()
        val seen = withTimeout(15_000) { buildList { for (status in link.statuses) add(status) } }
        assertEquals(listOf(OnlineTransport.Status.Open(link.seat!!), OnlineTransport.Status.Closed), seen)
    }

    // endregion
    // region Connections that break

    /**
     * Kofi walks into a lift. Ama is told at once; her move while he is away reaches him when
     * his phone is back, without either of them doing anything.
     */
    @Test
    fun `a guest whose connection breaks comes back to the same game`() = rooms {
        val table = seated()
        relay.cut(PeerID("p1"), "K7M2QD")
        eventually("Ama sees him reconnecting") { RoomEvent.Reconnecting(1) in table.hostLog.events }
        table.host.send(4)
        eventually("he is back") { RoomEvent.Back(1) in table.hostLog.events }
        eventually("with her move") { table.guest.match?.numbers == listOf(4) }
        assertEquals(PeerID("p1"), table.guestLink.me, "the same seat")
        table.guest.send(7)
        eventually("and play goes on") { table.host.match?.numbers == listOf(4, 7) }
        assertEquals(1, relay.received["rejoin"])
    }

    /** The phone in charge loses its connection: the game is still there when it is back. */
    @Test
    fun `the creator's connection breaks and the game goes on`() = rooms {
        val table = seated()
        table.host.send(4)
        eventually("first move") { table.guest.match?.numbers == listOf(4) }
        relay.cut(Relay.creator, "K7M2QD")
        eventually("Kofi sees her reconnecting") { RoomEvent.Reconnecting(0) in table.guestLog.events }
        eventually("she is back") { RoomEvent.Back(0) in table.guestLog.events }
        table.guest.send(7)
        eventually("his move is played") { table.host.match?.numbers == listOf(4, 7) }
        eventually("and he sees it") { table.guest.match?.numbers == listOf(4, 7) }
    }

    /** A move made with no signal is not lost: it goes when the connection is back. */
    @Test
    fun `a move made with no signal is sent when it returns`() = rooms {
        val table = seated()
        table.host.send(4)
        eventually("first move") { table.guest.match?.numbers == listOf(4) }
        relay.setReachable(false, cutting = true)
        eventually("Kofi's phone knows") { RoomEvent.Reconnecting(0) in table.guestLog.events }
        // Swift checks this at once. The transport tells the room first and sets its status a moment
        // after, on its own thread, so here the test waits for it.
        eventually("his transport is dialling again") { table.guestLink.status == OnlineTransport.Status.Reconnecting }
        table.guest.send(7)
        settle()
        assertEquals(listOf(4), table.host.match?.numbers)
        relay.setReachable(true)
        eventually("his move is played") { table.host.match?.numbers == listOf(4, 7) }
        eventually("and he sees it") { table.guest.match?.numbers == listOf(4, 7) }
    }

    /**
     * Seen on AWS: the relay was told a phone had gone when it had not, and forgot it. The
     * phone's connection was still open, so nothing told it. Its next message is refused as
     * "not in a room", and it takes its seat back by itself.
     */
    @Test
    fun `a phone the relay forgot takes its seat back`() = rooms {
        val table = seated()
        table.host.send(4)
        eventually("first move") { table.guest.match?.numbers == listOf(4) }
        relay.forget(PeerID("p1"), "K7M2QD")
        eventually("Ama sees him reconnecting") { RoomEvent.Reconnecting(1) in table.hostLog.events }

        clock.advance(by = 10.0)
        table.guest.tick()   // his next ping is the message that is refused
        eventually("his phone takes its seat back") { relay.received["rejoin"] == 1 }
        eventually("and Ama sees him back") { RoomEvent.Back(1) in table.hostLog.events }
        assertEquals(PeerID("p1"), table.guestLink.me)
        table.guest.send(7)
        eventually("play goes on") { table.host.match?.numbers == listOf(4, 7) }
        eventually("on both phones") { table.guest.match?.numbers == listOf(4, 7) }
    }

    @Test
    fun `a game whose room has gone is not rejoined`() = rooms {
        val gone = OnlineTransport.Seat(code = "K7M2QD", peer = PeerID("p1"), token = "old")
        val link = OnlineTransport(OnlineTransport.Entry.Rejoin(gone), install = "kofi", dial = relay.dial, sleep = noSleep)
        eventually("refused") { link.status == OnlineTransport.Status.Refused(RelayEvent.Refusal.NotFound) }
    }

    // endregion
    // region The app is closed and opened again

    /** What a phone keeps: its place at the relay, its room, and the match. */
    private class Kept(val seat: OnlineTransport.Seat, val room: RoomSave, val match: Sum)

    /** The app is closed: the connection goes, with no goodbye to the relay or the room. */
    private fun closeApp(room: SumRoom, link: OnlineTransport): Kept {
        // Kept as text, as an app would keep it, and read back.
        val seat = OnlineTransport.Seat.fromJson(assertNotNull(link.seat).toJson())
        val save = RoomSave.fromJson(assertNotNull(room.save).toJson())
        val kept = Kept(seat, save, assertNotNull(room.match))
        link.abandon()
        room.stop()
        return kept
    }

    private class Opened(val room: SumRoom, val link: OnlineTransport, val log: Log)

    private fun CoroutineScope.openApp(kept: Kept): Opened {
        val link = OnlineTransport(OnlineTransport.Entry.Rejoin(kept.seat), install = "x", dial = relay.dial, sleep = noSleep)
        val room = Room.resuming(kept.room, kept.match, SumRules, link, roomContext, clock, RoomTiming.online)
        val log = Log()
        room.onEvent = { log.events.add(it) }
        return Opened(room, link, log)
    }

    @Test
    fun `closing the app does not leave the room`() = rooms {
        val table = seated()
        closeApp(table.guest, table.guestLink)
        eventually("Ama sees him reconnecting") { RoomEvent.Reconnecting(1) in table.hostLog.events }
        settle()
        assertFalse(RoomEvent.Left(1) in table.hostLog.events, "he has not left")
        assertNull(relay.received["leave"], "the relay was not told he left")
    }

    @Test
    fun `the guest closes the app and comes back to the same game`() = rooms {
        val table = seated()
        table.host.send(4)
        eventually("first move") { table.guest.match?.numbers == listOf(4) }
        val kept = closeApp(table.guest, table.guestLink)
        eventually("Ama sees him reconnecting") { RoomEvent.Reconnecting(1) in table.hostLog.events }

        val back = openApp(kept)
        eventually("his seat at the relay") { isOpen(back.link) }
        assertEquals(PeerID("p1"), back.link.me)
        eventually("Ama has him back") { RoomEvent.Back(1) in table.hostLog.events }
        eventually("and he has her") { RoomEvent.Back(0) in back.log.events }
        back.room.send(7)
        eventually("play goes on") { table.host.match?.numbers == listOf(4, 7) }
    }

    @Test
    fun `the creator closes the app and is in charge again`() = rooms {
        val table = seated()
        table.host.send(4)
        eventually("first move") { table.guest.match?.numbers == listOf(4) }
        val kept = closeApp(table.host, table.hostLink)
        eventually("Kofi sees her reconnecting") { RoomEvent.Reconnecting(0) in table.guestLog.events }
        // He plays while she is away: held until she is back.
        table.guest.send(7)

        val back = openApp(kept)
        eventually("her seat at the relay") { isOpen(back.link) }
        assertEquals(Relay.creator, back.link.me)
        eventually("Kofi is back in his seat") { RoomEvent.Back(1) in back.log.events }
        eventually("his move reaches her") { back.room.match?.numbers == listOf(4, 7) }
        back.room.send(9)
        eventually("and hers reaches him") { table.guest.match?.numbers == listOf(4, 7, 9) }
    }

    @Test
    fun `both close the app and the game goes on when both are back`() = rooms {
        val table = seated()
        table.host.send(4)
        eventually("first move") { table.guest.match?.numbers == listOf(4) }
        val hers = closeApp(table.host, table.hostLink)
        val his = closeApp(table.guest, table.guestLink)

        // He is back first, and waits in the room.
        val guest = openApp(his)
        eventually("his seat at the relay") { isOpen(guest.link) }
        assertEquals(true, guest.room.seats[0]?.isReconnecting)
        val host = openApp(hers)
        eventually("she has him") { RoomEvent.Back(1) in host.log.events }
        eventually("he has her") { RoomEvent.Back(0) in guest.log.events }
        guest.room.send(7)
        eventually("play goes on") { host.room.match?.numbers == listOf(4, 7) && guest.room.match?.numbers == listOf(4, 7) }
    }

    /** The relay inside the app is new each time the app starts: it is given the room again. */
    @Test
    fun `the relay in the app can be given a room again`() = rooms {
        val fresh = LocalRelay()
        fresh.restore("K7M2QD", game, tokens = listOf("mine", "hers"))
        assertTrue(fresh.hasRoom("K7M2QD"))
        val seat = OnlineTransport.Seat(code = "K7M2QD", peer = Relay.creator, token = "mine")
        val link = OnlineTransport(OnlineTransport.Entry.Rejoin(seat), install = "x", dial = fresh.dial, sleep = noSleep)
        eventually("in") { isOpen(link) }
        val other = OnlineTransport(
            OnlineTransport.Entry.Rejoin(OnlineTransport.Seat("K7M2QD", PeerID("p1"), "hers")), install = "y", dial = fresh.dial, sleep = noSleep,
        )
        eventually("the other too") { isOpen(other) }
        assertEquals(PeerID("p1"), other.me)
        // Giving it again changes nothing for phones already in it.
        fresh.restore("K7M2QD", game, tokens = listOf("mine", "hers"))
        assertTrue(isOpen(link))
    }

    // endregion
    // region Asking someone played before

    /** Kofi's phone can be notified: it has told the relay who it is and where notifications go. */
    private suspend fun kofiRegisters(push: RelayRequest.Push? = OnlineTransportTest.push) {
        val answer = RelayCall.ask(RelayRequest.Register("sum", kofi.id, kofi.secret, push), relay.dial)
        assertEquals(RelayEvent.Registered, answer)
    }

    @Test
    fun `someone played before is invited to the game just started`() = rooms {
        kofiRegisters()
        val link = create()
        eventually("open") { isOpen(link) }
        val answer = link.invite(kofi.id, name = "Ama", from = ama, push = null)
        assertEquals(OnlineTransport.InviteAnswer.Sent, answer)
        assertEquals(
            listOf(LocalRelay.Invitation(code = "K7M2QD", from = ama.id, name = "Ama", to = kofi.id)), relay.invitations,
            "his phone is given the code, and who asks",
        )
        link.close()
    }

    @Test
    fun `someone who cannot be notified is unreachable`() = rooms {
        val link = create()
        eventually("open") { isOpen(link) }
        // Never heard of.
        var answer = link.invite(kofi.id, name = "Ama", from = ama, push = null)
        assertEquals(OnlineTransport.InviteAnswer.Refused(RelayEvent.Refusal.Unreachable), answer)
        // Known, but notifications are off on his phone.
        kofiRegisters(push = null)
        answer = link.invite(kofi.id, name = "Ama", from = ama, push = null)
        assertEquals(OnlineTransport.InviteAnswer.Refused(RelayEvent.Refusal.Unreachable), answer)
        assertTrue(relay.invitations.isEmpty())
        link.close()
    }

    @Test
    fun `a blocked player is told only that the other cannot be reached`() = rooms {
        kofiRegisters()
        val blocked = RelayCall.ask(RelayRequest.Block("sum", kofi.id, kofi.secret, who = ama.id, on = true), relay.dial)
        assertEquals(RelayEvent.Blocked(who = ama.id, on = true), blocked)
        val link = create()
        eventually("open") { isOpen(link) }
        var answer = link.invite(kofi.id, name = "Ama", from = ama, push = null)
        assertEquals(OnlineTransport.InviteAnswer.Refused(RelayEvent.Refusal.Unreachable), answer, "the same answer as for someone never heard of")

        // He changes his mind.
        RelayCall.ask(RelayRequest.Block("sum", kofi.id, kofi.secret, who = ama.id, on = false), relay.dial)
        answer = link.invite(kofi.id, name = "Ama", from = ama, push = null)
        assertEquals(OnlineTransport.InviteAnswer.Sent, answer)
        link.close()
    }

    @Test
    fun `a block needs the player's own secret`() = rooms {
        kofiRegisters()
        val answer = RelayCall.ask(RelayRequest.Block("sum", kofi.id, "a guess", who = ama.id, on = true), relay.dial)
        assertEquals(RelayEvent.Refused(RelayEvent.Refusal.Invalid), answer)
        // Nor can someone else take his player number.
        val taken = RelayCall.ask(RelayRequest.Register("sum", kofi.id, "a guess", push), relay.dial)
        assertEquals(RelayEvent.Refused(RelayEvent.Refusal.Invalid), taken)
    }

    @Test
    fun `only the phone that made the game invites to it`() = rooms {
        kofiRegisters()
        val table = seated()
        val answer = table.guestLink.invite(kofi.id, name = "Kofi", from = ama, push = null)
        assertEquals(OnlineTransport.InviteAnswer.Refused(RelayEvent.Refusal.Invalid), answer)
        // And nobody is invited before there is a game.
        val early = create()
        early.close()
        val none = early.invite(kofi.id, name = "Ama", from = ama, push = null)
        assertEquals(OnlineTransport.InviteAnswer.NoAnswer, none)
    }

    /** The relay says nothing in time: the question ends by itself. */
    @Test
    fun `a question the relay does not answer in time has no answer`() = rooms {
        val silent = object : RelaySocket {
            val out = Channel<String>(Channel.UNLIMITED)
            override val incoming get() = out
            override suspend fun send(text: String) {
                // Lets the phone in, then says nothing more.
                if (RelayRequest.decode(text) is RelayRequest.Create) out.trySend(RelayEvent.Room("K7M2QD", Relay.creator, "t", emptyList()).encoded())
            }
            override fun close() {
                out.close()
            }
        }
        val link = OnlineTransport(OnlineTransport.Entry.Create(game, 2), install = "ama", dial = { silent }, sleep = noSleep)
        link.answerWait = 0.05
        eventually("open") { isOpen(link) }
        assertEquals(OnlineTransport.InviteAnswer.NoAnswer, withTimeout(15_000) { link.invite(kofi.id, name = "Ama", from = ama, push = null) })
        link.abandon()
    }

    @Test
    fun `Not now reaches the phone that is waiting`() = rooms {
        kofiRegisters()
        val link = create()
        eventually("open") { isOpen(link) }
        link.invite(kofi.id, name = "Ama", from = ama, push = null)
        assertTrue(RelayCall.tell(RelayRequest.Decline("K7M2QD", kofi.id), relay.dial))
        val who = withTimeout(15_000) { link.declines.receive() }
        assertEquals(kofi.id, who)
        link.close()
    }

    @Test
    fun `a game that has closed has ended and is not a wrong code`() = rooms {
        val table = seated()
        table.host.leave()
        eventually("the room is closed") { !relay.hasRoom("K7M2QD") }
        val late = join(install = "yaw")
        eventually("refused") { late.status == OnlineTransport.Status.Refused(RelayEvent.Refusal.Ended) }
    }

    // endregion
    // region Leaving

    @Test
    fun `when the creator leaves the other is told and the room closes`() = rooms {
        val table = seated()
        table.host.leave()
        eventually("Kofi is told") { RoomEvent.Left(0) in table.guestLog.events }
        eventually("the room is closed") { !relay.hasRoom("K7M2QD") }
    }

    /**
     * The room's own goodbye can be lost (it races the relay's `leave`): the relay's word that a
     * phone left on purpose is enough. Nobody is left watching "Reconnecting".
     */
    @Test
    fun `a creator who left is seen to leave though its goodbye was lost`() = rooms {
        val table = seated()
        table.host.stop()   // the relay is told; the room says nothing
        eventually("Kofi is told she left") { RoomEvent.Left(0) in table.guestLog.events }
        assertFalse(RoomEvent.Reconnecting(0) in table.guestLog.events)
    }

    @Test
    fun `a guest who left is seen to leave though its goodbye was lost`() = rooms {
        val table = seated()
        table.guest.stop()
        eventually("Ama is told he left") { RoomEvent.Left(1) in table.hostLog.events }
        assertFalse(RoomEvent.Reconnecting(1) in table.hostLog.events)
    }

    /**
     * Someone who leaves before the game and comes straight back holds the same place at the
     * relay: they are heard as someone new, not ignored as the one who left.
     */
    @Test
    fun `a guest who left can come straight back`() = rooms {
        val table = seated()
        table.guest.leave()
        eventually("Ama is told") { RoomEvent.Left(1) in table.hostLog.events }
        val again = join()
        val guest = Room.joining("Kofi", SumRules, again, roomContext, clock, RoomTiming.online)
        eventually("Kofi asks again") { table.host.pending.isNotEmpty() }
        table.host.accept(table.host.pending.keys.first())
        eventually("and is seated") { guest.mySeat == 1 }
    }

    @Test
    fun `leaving is told once when both goodbyes arrive`() = rooms {
        val table = seated()
        table.host.leave()
        eventually("Kofi is told") { RoomEvent.Left(0) in table.guestLog.events }
        settle()
        assertEquals(1, table.guestLog.events.count { it == RoomEvent.Left(0) })
    }

    @Test
    fun `when the guest leaves the creator is told`() = rooms {
        val table = seated()
        table.guest.leave()
        eventually("Ama is told") { RoomEvent.Left(1) in table.hostLog.events }
        assertTrue(relay.hasRoom("K7M2QD"), "her room is still there for someone else")
    }

    // endregion
    // region Four phones

    /** In a four-seat room the guests never hear each other: each talks only to the phone in charge. */
    @Test
    fun `guests see only the phone in charge`() = rooms {
        val host = create(seats = 4)
        eventually("open") { isOpen(host) }
        val kofis = join(install = "kofi")
        val yaw = join(install = "yaw")
        val esi = join(install = "esi")
        for (link in listOf(kofis, yaw, esi)) eventually("joined") { isOpen(link) }
        assertEquals(setOf("p1", "p2", "p3"), listOf(kofis, yaw, esi).map { it.me.raw }.toSet())

        val heardByYaw = mutableListOf<TransportEvent>()
        val listening = launch { for (event in yaw.events) heardByYaw.add(event) }
        kofis.send("from kofi".toByteArray(), null)
        host.send("from ama".toByteArray(), null)
        eventually("Yaw hears Ama") { heardByYaw.any { it is TransportEvent.Received } }
        settle()
        listening.cancel()
        for (event in heardByYaw) {
            val peer = when (event) {
                is TransportEvent.Connected -> event.peer
                is TransportEvent.Disconnected -> event.peer
                is TransportEvent.Left -> event.peer
                is TransportEvent.Received -> event.from
            }
            assertEquals(Relay.creator, peer)
        }
        listOf(host, kofis, yaw, esi).forEach { it.close() }
    }

    // endregion
    // region Is it there

    /** What an app asks when it opens: is online play there, and is this game open? */
    @Test
    fun `the relay says whether a game is open`() = rooms {
        assertEquals(RelayEvent.Health(open = true), RelayCall.ask(RelayRequest.Health("oware"), relay.dial))
        relay.setPaused(true)
        assertEquals(RelayEvent.Health(open = false), RelayCall.ask(RelayRequest.Health("oware"), relay.dial))
        relay.setPaused(false)
        relay.setReachable(false)
        assertNull(RelayCall.ask(RelayRequest.Health("oware"), relay.dial, wait = 0.2), "down: no answer")
        relay.setReachable(true)
    }

    // endregion
    // region Limits

    @Test
    fun `a message too large for the relay is not sent`() = rooms {
        val link = create()
        eventually("open") { isOpen(link) }
        val big = "x".repeat(Relay.MAX_FRAME_BYTES).toByteArray()
        assertFailsWith<MessageTooLarge> { link.send(big, null) }
        link.close()
    }

    /**
     * Through the relay two messages sent close together can swap places. A game still comes
     * out the same on both phones: the room does not depend on the order.
     */
    @Test
    fun `a game is played though messages arrive out of order`() = rooms {
        relay.setDisorder(true)
        val table = seated()
        for (n in 1..6) {
            if (n % 2 == 1) table.host.send(n) else table.guest.send(n)
            eventually("move $n on both phones") { table.host.match?.numbers?.size == n && table.guest.match?.numbers?.size == n }
        }
        assertEquals(listOf(1, 2, 3, 4, 5, 6), table.guest.match?.numbers)
    }

    // endregion
}

/**
 * The same game through a real relay: `RELAY_URL=ws://localhost:8787` with `npm run dev` running
 * in the AWS repo's `apps/lelu-play`, or a deployed stage's address. Skipped unless `RELAY_URL`
 * is set, as the Swift `LiveRelayTests` are: no other test here uses the network.
 */
@EnabledIfEnvironmentVariable(named = "RELAY_URL", matches = ".+")
class LiveRelayTest {
    @Test
    fun `two phones play and one reconnects`() = rooms {
        val url = System.getenv("RELAY_URL") ?: fail("RELAY_URL is not set")
        val game = RelayRequest.Game(name = "oware", protocolVersion = MatchKit.PROTOCOL_VERSION, formatVersion = 2)
        val dial = OkHttpRelaySocket.dial(url)
        val hostLink = OnlineTransport(OnlineTransport.Entry.Create(game, seats = 2), UUID.randomUUID().toString(), dial, retryDelays = listOf(0.2))
        val host = Room.hosting(Sum(), "Ama", SumRules, hostLink, roomContext, timing = RoomTiming.online)
        suspend fun longer(what: String, condition: () -> Boolean) = eventually(what, tries = 2_000, condition)
        longer("the room is made") { hostLink.seat != null }
        val code = RoomCode(hostLink.seat?.code ?: "") ?: fail("the relay's code is one a player can type")
        val guestLink = OnlineTransport(OnlineTransport.Entry.Join(code, game), UUID.randomUUID().toString(), dial, retryDelays = listOf(0.2))
        val guest = Room.joining("Kofi", SumRules, guestLink, roomContext, timing = RoomTiming.online)
        val log = Log()
        guest.onEvent = { log.events.add(it) }
        longer("Kofi asks") { host.pending.isNotEmpty() }
        host.accept(host.pending.keys.first())
        longer("seated") { guest.mySeat == 1 }
        host.send(4)
        longer("first move") { guest.match?.numbers == listOf(4) }

        guestLink.dropConnection()
        longer("Kofi's phone notices") { RoomEvent.Reconnecting(0) in log.events }
        longer("and is back in his seat") { RoomEvent.Back(0) in log.events }
        guest.send(7)
        longer("his move after reconnecting") { host.match?.numbers == listOf(4, 7) }
        longer("comes back to him") { guest.match?.numbers == listOf(4, 7) }
        guest.leave()
        host.leave()
    }
}
