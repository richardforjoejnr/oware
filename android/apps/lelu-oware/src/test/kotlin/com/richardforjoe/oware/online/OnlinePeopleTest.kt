package com.richardforjoe.oware.online

import com.richardforjoe.matchkit.RelayEvent
import com.richardforjoe.matchkit.RelayRequest
import com.richardforjoe.matchkit.online.LocalRelay
import com.richardforjoe.oware.engine.RuleSet
import com.richardforjoe.oware.game.online.DemoPlayer
import com.richardforjoe.oware.game.online.MemorySecrets
import com.richardforjoe.oware.game.online.OnlineHealth
import com.richardforjoe.oware.game.online.OnlineLobby
import com.richardforjoe.oware.game.online.OnlineName
import com.richardforjoe.oware.game.online.OnlineNetwork
import com.richardforjoe.oware.game.online.OnlinePlay
import com.richardforjoe.oware.game.online.PlayerIdentity
import com.richardforjoe.oware.game.online.RecentPlayers
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Is online play there? The twin of `OnlineHealthTests.swift`. */
class OnlineHealthTest {
    private fun health(relay: LocalRelay, now: () -> Double = { System.nanoTime() / 1e9 }) = OnlineHealth(relay.dial, wait = 10.0, now = now)   // a limit, not a pause: room for a busy machine

    @Test
    fun `nothing is held against online play before the first answer`() {
        val health = health(LocalRelay())
        assertEquals(OnlineHealth.State.Unknown, health.state)
        assertFalse(health.isDown)
        assertNull(health.note)
    }

    @Test
    fun `a relay that answers is up`() = phones {
        val relay = LocalRelay()
        val health = health(relay)
        assertEquals(OnlineHealth.State.Up, health.check())
        assertFalse(health.isDown)
        assertEquals(1, relay.received["health"])
    }

    @Test
    fun `a paused relay is resting and says so`() = phones {
        val relay = LocalRelay()
        relay.setPaused(true)
        val health = health(relay)
        health.check()
        assertEquals(OnlineHealth.State.Resting, health.state)
        assertTrue(health.isDown)
        assertEquals("resting just now · tap to check again", health.note)
    }

    @Test
    fun `a relay that cannot be reached is down, and comes back on the next check`() = phones {
        val relay = LocalRelay()
        relay.setReachable(false)
        val health = health(relay)
        health.check()
        assertEquals(OnlineHealth.State.Unreachable, health.state)
        assertTrue(health.isDown)
        assertEquals("can't be reached · tap to try again", health.note)

        relay.setReachable(true)
        health.check(force = true)
        assertEquals(OnlineHealth.State.Up, health.state)
        assertNull(health.note)
    }

    /** Coming to the front again and again does not ask the relay each time. */
    @Test
    fun `it asks at most every half minute unless the player asks`() = phones {
        val relay = LocalRelay()
        var time = 1_000.0
        val health = health(relay) { time }
        health.check()
        health.check()
        assertEquals(1, relay.received["health"])
        time += 31
        health.check()
        assertEquals(2, relay.received["health"])
        health.check(force = true)
        assertEquals(3, relay.received["health"])
    }

    /** An older relay answers every ping with a plain pong: it is there. */
    @Test
    fun `a plain pong counts as up`() {
        assertEquals(OnlineHealth.State.Up, OnlineHealth.reading(RelayEvent.Pong))
        assertEquals(OnlineHealth.State.Up, OnlineHealth.reading(RelayEvent.Health(open = true)))
        assertEquals(OnlineHealth.State.Resting, OnlineHealth.reading(RelayEvent.Health(open = false)))
        assertEquals(OnlineHealth.State.Up, OnlineHealth.reading(RelayEvent.Refused(RelayEvent.Refusal.Invalid)), "it answered")
        assertEquals(OnlineHealth.State.Resting, OnlineHealth.reading(RelayEvent.Refused(RelayEvent.Refusal.Paused)))
        assertEquals(OnlineHealth.State.Unreachable, OnlineHealth.reading(null))
    }

    /** Test launches and the demo never ask: they must not depend on the internet. */
    @Test
    fun `switched off it is always up and asks nobody`() = phones {
        val relay = LocalRelay()
        relay.setReachable(false)
        val health = OnlineHealth(relay.dial, wait = 0.2, fixed = OnlineHealth.State.Up)
        health.check()
        assertEquals(OnlineHealth.State.Up, health.state)
        val down = OnlineHealth(relay.dial, wait = 0.2, fixed = OnlineHealth.State.Unreachable)
        down.check(force = true)
        assertTrue(down.isDown)
    }
}

/** The people played online, kept on the phone. The twin of `RecentPlayersTests.swift`. */
class RecentPlayersTest {
    private val ama = "a".repeat(32)
    private val kofi = "b".repeat(32)
    private var time = 1_000L

    private fun recent(folder: java.io.File = folder()) = RecentPlayers(folder) { time++ }

    @Test
    fun `the last played is first`() {
        val recent = recent()
        recent.played(ama, "Ama")
        recent.played(kofi, "Kofi")
        assertEquals(listOf("Kofi", "Ama"), recent.players.map { it.name })
        assertTrue(recent.players[0].lastPlayed > recent.players[1].lastPlayed)
    }

    @Test
    fun `playing someone again moves them up and keeps one row with their new name`() {
        val recent = recent()
        recent.played(ama, "Ama")
        recent.played(kofi, "Kofi")
        recent.played(ama, "Ama A.")
        assertEquals(listOf("Ama A.", "Kofi"), recent.players.map { it.name })
        assertEquals(listOf(ama, kofi), recent.players.map { it.id })
    }

    @Test
    fun `only the latest five are kept`() {
        val recent = recent()
        for (n in 0..6) recent.played("%032x".format(n), "Player $n")
        assertEquals(RecentPlayers.LIMIT, recent.players.size)
        assertEquals(listOf("Player 6", "Player 5", "Player 4", "Player 3", "Player 2"), recent.players.map { it.name })
    }

    @Test
    fun `the list is there the next time the app opens`() {
        val folder = folder()
        recent(folder).also {
            it.played(ama, "Ama")
            it.played(kofi, "Kofi")
            it.block(kofi)
        }
        val again = recent(folder)
        assertEquals(listOf("Ama"), again.players.map { it.name })
        assertEquals(listOf(RecentPlayers.Blocked(kofi, "Kofi")), again.blocked)
    }

    @Test
    fun `a player can be removed`() {
        val recent = recent()
        recent.played(ama, "Ama")
        recent.played(kofi, "Kofi")
        recent.remove(ama)
        assertEquals(listOf("Kofi"), recent.players.map { it.name })
        recent.played(ama, "Ama")
        assertEquals(listOf("Ama", "Kofi"), recent.players.map { it.name }, "removed is not blocked: another game lists them again")
    }

    @Test
    fun `a blocked player leaves the list and does not come back`() {
        val recent = recent()
        recent.played(ama, "Ama")
        recent.block(ama)
        assertTrue(recent.players.isEmpty())
        assertTrue(recent.isBlocked(ama))
        recent.played(ama, "Ama")
        assertTrue(recent.players.isEmpty(), "not listed again after another game")
        recent.unblock(ama)
        recent.played(ama, "Ama")
        assertEquals(listOf("Ama"), recent.players.map { it.name })
    }

    @Test
    fun `something that is not a player number is not listed`() {
        val recent = recent()
        for (id in listOf("", "kofi", "A".repeat(32), "a".repeat(31), "a".repeat(33), "g".repeat(32))) recent.played(id, "Someone")
        assertTrue(recent.players.isEmpty())
        assertTrue(RecentPlayers.isPlayerNumber("0123456789abcdef0123456789abcdef"))
    }

    @Test
    fun `a name is trimmed and a blank one is shown as A friend`() {
        val recent = recent()
        recent.played(ama, "  Ama  ")
        recent.played(kofi, "   ")
        assertEquals(listOf("A friend", "Ama"), recent.players.map { it.name })
    }

    @Test
    fun `my own number is never listed`() {
        val recent = recent()
        recent.me = ama
        recent.played(ama, "Me again")
        assertTrue(recent.players.isEmpty())
    }
}

/**
 * Who a phone is to the phones it plays, and asking one of them for another game. The twin of
 * the parts of `InvitationsTests.swift` that Android has: its player number, Recent players and
 * the asking side of Play again. Being asked (notifications) is not on Android yet.
 */
class InvitationsTest {
    @Test
    fun `the player number is made once and kept with the phone's secrets`() {
        val secrets = MemorySecrets()
        val mine = assertNotNull(PlayerIdentity.mine(secrets))
        assertEquals(32, mine.id.length, "128 bits, as hex")
        assertEquals(64, mine.secret.length, "256 bits, as hex")
        assertTrue(RecentPlayers.isPlayerNumber(mine.id))
        assertEquals(mine, PlayerIdentity.mine(secrets), "the same every time")
        assertNotNull(secrets.read(PlayerIdentity.KEY))
        assertNotEquals(mine, PlayerIdentity.mine(MemorySecrets()), "another phone, another number")
        assertNotEquals(PlayerIdentity.new().secret, PlayerIdentity.new().secret)
        assertEquals("oware", mine.forRelay.game)
    }

    @Test
    fun `without somewhere safe to keep it there is no player number`() {
        val secrets = MemorySecrets().also { it.refusesWrites = true }
        assertNull(PlayerIdentity.mine(secrets), "a secret goes nowhere less safe")
    }

    @Test
    fun `playing someone online puts them in Recent players on both phones`() = online {
        val relay = LocalRelay()
        val ama = Phone(this, relay, "ama", numbered = true)
        val kofi = Phone(this, relay, "kofi", numbered = true)
        val p = phonesMet(relay = relay, ama = ama, kofi = kofi)
        settle()
        assertTrue(ama.recent.players.isEmpty(), "not until the game starts")
        p.kofi.lobby.ready()
        p.ama.lobby.ready()
        until("each lists the other") { ama.recent.players.map { it.name } == listOf("Kofi") && kofi.recent.players.map { it.name } == listOf("Ama") }
        assertEquals(kofi.identity?.id, ama.recent.players[0].id)
        assertEquals(ama.identity?.id, kofi.recent.players[0].id)
    }

    @Test
    fun `someone who only joined and left before the game is not listed`() = online {
        val relay = LocalRelay()
        val ama = Phone(this, relay, "ama", numbered = true)
        val kofi = Phone(this, relay, "kofi", numbered = true)
        phonesMet(relay = relay, ama = ama, kofi = kofi)
        kofi.lobby.cancel()
        until("Ama is waiting again") { ama.lobby.phase == OnlineLobby.Phase.Waiting }
        assertTrue(ama.recent.players.isEmpty())
        assertTrue(kofi.recent.players.isEmpty())
    }

    @Test
    fun `a phone with no player number lists nobody and is not listed`() = online {
        val relay = LocalRelay()
        val ama = Phone(this, relay, "ama", numbered = true)
        val kofi = Phone(this, relay, "kofi", numbered = false)
        phonesPlaying(relay = relay, ama = ama, kofi = kofi)
        settle()
        assertNull(kofi.play.recent, "nothing to offer")
        assertTrue(kofi.recent.players.isEmpty())
        assertTrue(ama.recent.players.isEmpty(), "he gave no number")
    }

    /** Play again: a new game, and the relay is asked to notify them. This phone has no notification token of its own. */
    @Test
    fun `Play again starts a game and asks them, and says only what is known`() = online {
        val relay = LocalRelay(listOf("K7M2QD", "ABCDEF"))
        val kofisNumber = "c".repeat(32)
        relay.know(kofisNumber, "kofis-secret", RelayRequest.Push("9f1c2a7b3d4e5f60", RelayRequest.Push.Env.Production))
        val ama = Phone(this, relay, "ama", numbered = true)
        ama.play.playAgain(RecentPlayers.Entry(kofisNumber, "Kofi", 0), "Ama", RuleSet.abapa)
        assertNull(ama.play.askedNote, "not until the game has its code")
        until("asked") { ama.play.askedNote == "Kofi has been asked. The game starts when they join." }
        assertEquals(OnlineLobby.Phase.Waiting, ama.lobby.phase, "the game waits like any other, so its link can be sent")
        assertEquals(listOf(LocalRelay.Invitation("K7M2QD", ama.identity!!.id, "Ama", kofisNumber)), relay.invitations)
        assertEquals(1, relay.received["register"], "the relay is told who asks first")

        // He says Not now on his phone.
        com.richardforjoe.matchkit.online.RelayCall.tell(RelayRequest.Decline("K7M2QD", kofisNumber), relay.dial)
        until("told") { ama.play.askedNote == "Kofi said not now." }
        ama.lobby.cancel()
        assertNull(ama.play.askedNote)
    }

    @Test
    fun `someone who cannot be notified cannot be reached, and the link is offered instead`() = online {
        val relay = LocalRelay()
        val ama = Phone(this, relay, "ama", numbered = true)
        ama.play.playAgain(RecentPlayers.Entry("d".repeat(32), "Yaw", 0), "Ama", RuleSet.abapa)
        until("told") { ama.play.askedNote == "Yaw could not be reached. Send them the link instead." }
        assertTrue(relay.invitations.isEmpty())
        assertNotNull(ama.lobby.roomCode, "the game is still there to send by link")
    }

    @Test
    fun `what is said about someone asked is honest about what is known`() {
        fun note(state: OnlinePlay.Asked.State) = OnlinePlay.note(OnlinePlay.Asked("x", "Kofi", "K7M2QD", state))
        assertEquals("Asking Kofi…", note(OnlinePlay.Asked.State.Asking))
        assertEquals("Kofi has been asked. The game starts when they join.", note(OnlinePlay.Asked.State.Sent))
        assertEquals("Kofi could not be reached. Send them the link instead.", note(OnlinePlay.Asked.State.Unreachable))
        assertEquals("Kofi said not now.", note(OnlinePlay.Asked.State.Declined))
        assertEquals("Kofi could not be asked just now. Send them the link instead.", note(OnlinePlay.Asked.State.Failed))
    }

    @Test
    fun `in the demo Ama is a recent player who can be asked again`() = phones {
        val network = OnlineNetwork.demo(home, DemoPlayer.Script(thinkTime = 0.01, joinDelay = 0.01))
        val recent = RecentPlayers(folder())
        val play = OnlinePlay(session(), network, home, identity = PlayerIdentity.mine(MemorySecrets()), recent = recent)
        try {
            play.lobby.start("Kofi", RuleSet.abapa)
            until("Ama is ready") { play.lobby.opponent?.isReady == true }
            play.lobby.ready()
            until("listed") { recent.players.map { it.name } == listOf("Ama") }
            assertEquals(DemoPlayer.PLAYER_NUMBER, recent.players[0].id)
            play.lobby.session.leaveNearbyGame()
            play.lobby.prepare()

            play.playAgain(recent.players[0], "Kofi", RuleSet.abapa)
            until("asked") { play.askedNote == "Ama has been asked. The game starts when they join." || play.lobby.phase == OnlineLobby.Phase.Ready }
        } finally {
            play.lobby.cancel()
            network.shutDown()
        }
    }
}

/** The name this phone plays under. */
class OnlineNameTest {
    @Test
    fun `the name is trimmed, kept to 24 characters, and there the next time`() {
        val folder = folder()
        val name = OnlineName(folder)
        assertNull(name.saved)
        assertEquals("Oware Player", name.mine)
        name.save("  Kofi  ")
        assertEquals("Kofi", name.mine)
        name.save("   ")
        assertEquals("Kofi", name.mine, "a blank name is not a name")
        name.save("K".repeat(40))
        assertEquals(24, name.mine.length)
        assertEquals(name.mine, OnlineName(folder).mine)
    }
}
