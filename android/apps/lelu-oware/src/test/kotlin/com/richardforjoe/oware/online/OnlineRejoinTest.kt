package com.richardforjoe.oware.online

import com.richardforjoe.matchkit.ManualClock
import com.richardforjoe.matchkit.RelayEvent
import com.richardforjoe.matchkit.RoomTiming
import com.richardforjoe.matchkit.online.Dial
import com.richardforjoe.matchkit.online.LocalRelay
import com.richardforjoe.matchkit.online.RelaySocket
import com.richardforjoe.oware.ai.Difficulty
import com.richardforjoe.oware.engine.Player
import com.richardforjoe.oware.engine.RuleSet
import com.richardforjoe.oware.game.GameMode
import com.richardforjoe.oware.game.online.DemoPlayer
import com.richardforjoe.oware.game.online.MemorySecrets
import com.richardforjoe.oware.game.online.OnlineConfig
import com.richardforjoe.oware.game.online.OnlineLobby
import com.richardforjoe.oware.game.online.OnlineNetwork
import com.richardforjoe.oware.game.online.OnlinePlay
import com.richardforjoe.oware.game.online.OnlineSaves
import com.richardforjoe.oware.game.online.RemoteGame
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.ReceiveChannel

/**
 * A game that survives the app closing (docs/ONLINE_PLAY.md §5): what each phone saves, Rejoin
 * for either player and for both, what happens when the game has gone, and the ninety seconds
 * after which the player is asked. The twin of `OnlineRejoinTests.swift`.
 */
class OnlineRejoinTest {
    private fun saved(phone: Phone) = phone.saves.current?.table?.match?.houses

    private val failedEnded = OnlinePlay.Rejoining.Failed("That game has ended.")

    // region Saving

    @Test
    fun `nothing is saved before the game starts`() = online {
        val p = phonesMet()
        settle()
        assertNull(p.ama.saves.current)
        assertNull(p.kofi.saves.current)
        assertNull(p.ama.play.saved)
    }

    @Test
    fun `each phone saves the game after every snapshot`() = online {
        val p = phonesPlaying(relay = LocalRelay(listOf("K7M2QD")))
        until("both saved the opening") { p.ama.saves.current != null && p.kofi.saves.current != null }
        val hers = p.ama.saves.current!!
        val his = p.kofi.saves.current!!
        assertEquals("K7M2QD", hers.code)
        assertEquals("K7M2QD", his.code)
        assertEquals(0, hers.seat, "she made the game")
        assertEquals(1, his.seat)
        assertEquals("Kofi", hers.opponentName)
        assertEquals("Ama", his.opponentName)
        assertEquals(p.ama.network.transport?.seat?.token, hers.relay.token)
        assertTrue(his.relay.token.isNotEmpty())
        assertNotEquals(hers.relay.token, his.relay.token)

        play(2, p.ama, p.kofi)
        until("saved with her move") { saved(p.ama) == listOf(2) && saved(p.kofi) == listOf(2) }
        play(9, p.kofi, p.ama)
        until("and his") { saved(p.ama) == listOf(2, 9) && saved(p.kofi) == listOf(2, 9) }

        // It is in the folder and the secrets, not only in memory: another reader finds the same.
        assertEquals(p.kofi.saves.current, OnlineSaves(p.kofi.folder, p.kofi.secrets).current)
        assertEquals(p.ama.saves.current, OnlineSaves(p.ama.folder, p.ama.secrets).current)
    }

    @Test
    fun `the tokens are with the phone's secrets and nowhere else`() = online {
        val p = phonesPlaying()
        until("saved") { p.kofi.saves.current != null && p.ama.saves.current != null }
        for (phone in listOf(p.ama, p.kofi)) {
            val save = phone.saves.current!!
            val files = phone.folder.walkTopDown().filter { it.isFile }.toList()
            assertTrue(files.isNotEmpty())
            for (file in files) {
                val text = file.readText()
                assertFalse(save.relay.token in text, "the seat token is in ${file.name}")
                for (token in save.room.tokens.values) assertFalse(text.contains(token.toString(), ignoreCase = true), "a room token is in ${file.name}")
            }
            val kept = String(phone.secrets.read(OnlineSaves.SECRETS_KEY)!!, Charsets.UTF_8)
            assertTrue(save.relay.token in kept)
            // Without the secrets there is no game to come back to: the file alone is not enough.
            assertNull(OnlineSaves(phone.folder, MemorySecrets()).current)
        }
    }

    @Test
    fun `where the secrets cannot be kept, nothing is saved`() = online {
        val relay = LocalRelay()
        val kofi = Phone(this, relay.dial, "kofi", secrets = MemorySecrets().also { it.refusesWrites = true })
        val p = phonesPlaying(relay = relay, kofi = kofi)
        play(2, p.ama, p.kofi)
        until("she has it") { saved(p.ama) == listOf(2) }
        assertNull(p.kofi.saves.current, "a game without its tokens cannot be gone back to")
        assertFalse(java.io.File(p.kofi.folder, OnlineSaves.FILE_NAME).exists())
    }

    @Test
    fun `the save is removed when the game ends, and a rematch is saved again`() = online {
        val p = phonesPlaying()
        until("saved") { p.ama.saves.current != null && p.kofi.saves.current != null }
        p.kofi.session.resign()
        until("over on both") { p.ama.session.state.isOver && p.kofi.session.state.isOver }
        until("nothing to come back to") { p.ama.saves.current == null && p.kofi.saves.current == null }
        assertNull(p.ama.secrets.read(OnlineSaves.SECRETS_KEY), "the tokens go with it")
        assertNull(OnlineSaves(p.ama.folder, p.ama.secrets).current)

        p.ama.session.requestRematch()
        p.kofi.session.requestRematch()
        until("the next game is saved") { p.ama.saves.current?.table?.match?.game == 2 && p.kofi.saves.current?.table?.match?.game == 2 }
    }

    @Test
    fun `the save is removed when a player leaves, on both phones`() = online {
        val p = phonesPlaying()
        until("saved") { p.ama.saves.current != null && p.kofi.saves.current != null }
        p.kofi.session.leaveNearbyGame()
        assertNull(p.kofi.saves.current, "he left")
        until("Ama is told he left") { p.ama.session.opponentLeft }
        assertNull(p.ama.saves.current, "nobody to carry on with")
    }

    @Test
    fun `the save is removed when the player carries on against the computer`() = online {
        val p = phonesPlaying()
        until("saved") { p.ama.saves.current != null }
        p.kofi.session.leaveNearbyGame()
        until("Ama may play the computer") { p.ama.session.offersComputer }
        p.ama.session.finishAgainstComputer(Difficulty.Beginner)
        assertNull(p.ama.saves.current)
    }

    @Test
    fun `starting another kind of game keeps the save`() = online {
        val p = phonesPlaying()
        until("saved") { p.kofi.saves.current != null }
        p.kofi.closeApp()
        val kofi = p.kofi.openApp()
        assertNotNull(kofi.play.saved)
        kofi.session.newGame(GameMode.PassAndPlay)
        assertNotNull(kofi.play.saved, "the online game is still there to come back to")
    }

    // endregion
    // region Coming back

    @Test
    fun `opening the app finds the saved game`() = online {
        val p = phonesPlaying(relay = LocalRelay(listOf("K7M2QD")))
        play(2, p.ama, p.kofi)
        until("saved") { saved(p.kofi) == listOf(2) }
        p.kofi.closeApp()

        val kofi = p.kofi.openApp()
        val save = assertNotNull(kofi.play.saved, "Home has a game to offer")
        assertEquals("Ama", save.opponentName)
        assertEquals("K7M2QD", save.code)
        assertEquals("Your game with Ama", OnlinePlay.rejoinTitle(save))
        assertEquals(OnlinePlay.Rejoining.No, kofi.play.rejoining)
        assertNull(kofi.session.link, "nothing is connected until Rejoin")
    }

    @Test
    fun `the joining player closes the app and rejoins the same game`() = online {
        val p = phonesPlaying()
        play(2, p.ama, p.kofi)
        until("saved") { saved(p.kofi) == listOf(2) }
        p.kofi.closeApp()
        until("Ama sees him reconnecting") { p.ama.session.isReconnecting }
        assertFalse(p.ama.session.opponentLeft, "closing the app is not leaving")

        val kofi = p.kofi.openApp()
        var opened = false
        kofi.lobby.onStart = { opened = true }
        assertTrue(kofi.play.rejoin())
        assertEquals(OnlinePlay.Rejoining.Connecting, kofi.play.rejoining)
        assertFalse(kofi.play.rejoin(), "one Rejoin at a time")
        until("he is back in the game") { kofi.play.rejoining == OnlinePlay.Rejoining.No && kofi.session.link != null }
        assertTrue(opened, "the board opens")
        assertEquals(OnlineLobby.Phase.Playing, kofi.lobby.phase)
        assertEquals(RemoteGame(Player.North, "Ama", RemoteGame.Via.Online), kofi.session.remoteGame)
        assertEquals(p.ama.session.state, kofi.session.state, "the board as it was")
        until("both see each other") { !kofi.session.isReconnecting && !p.ama.session.isReconnecting }
        assertTrue(kofi.session.isStarted)
        assertEquals(1, p.relay.received["rejoin"], "with his seat token, not as a new player")
        assertNull(kofi.play.saved, "it is the game on the board now, not one to go back to")

        play(9, kofi, p.ama)
        play(3, p.ama, kofi)
        until("and it is saved as it goes") { saved(kofi) == listOf(2, 9, 3) }
    }

    @Test
    fun `a move played while the joining player was away is there when he rejoins`() = online {
        val p = phonesPlaying()
        play(2, p.ama, p.kofi)
        play(9, p.kofi, p.ama)
        until("saved") { saved(p.kofi) == listOf(2, 9) }
        p.kofi.closeApp()
        until("Ama sees him reconnecting") { p.ama.session.isReconnecting }
        // Her turn, but the board takes no move while he is away.
        assertFalse(p.ama.session.humanToMove)

        val kofi = p.kofi.openApp()
        assertTrue(kofi.play.rejoin())
        until("back") { kofi.session.link != null && !p.ama.session.isReconnecting }
        play(3, p.ama, kofi)
        assertEquals(listOf(2, 9, 3), kofi.houses)
    }

    @Test
    fun `the creator closes the app and is in charge again`() = online {
        val p = phonesPlaying()
        play(2, p.ama, p.kofi)
        until("saved") { saved(p.ama) == listOf(2) }
        p.ama.closeApp()
        until("Kofi sees her reconnecting") { p.kofi.session.isReconnecting }

        val ama = p.ama.openApp()
        assertEquals(0, ama.play.saved?.seat)
        assertTrue(ama.play.rejoin())
        until("she is back") { ama.session.link != null }
        assertEquals(true, ama.session.link?.isHost, "her phone is in charge again")
        assertEquals(RemoteGame(Player.South, "Kofi", RemoteGame.Via.Online), ama.session.remoteGame)
        assertEquals(p.kofi.session.state, ama.session.state, "from her saved match")
        until("both see each other") { !ama.session.isReconnecting && !p.kofi.session.isReconnecting }

        // His move goes to her new room, and hers comes back from it.
        play(9, p.kofi, ama)
        play(3, ama, p.kofi)
        assertEquals(listOf(2, 9, 3), ama.houses)
        until("the same position") { ama.session.link?.table?.stateHash == p.kofi.session.link?.table?.stateHash }
    }

    @Test
    fun `both close the app and the game goes on when both are back`() = online {
        val p = phonesPlaying()
        play(2, p.ama, p.kofi)
        until("saved") { saved(p.ama) == listOf(2) && saved(p.kofi) == listOf(2) }
        p.ama.closeApp()
        p.kofi.closeApp()

        // He is back first, and waits: her phone applies the moves.
        val kofi = p.kofi.openApp()
        assertTrue(kofi.play.rejoin())
        until("he is in, waiting for her") { kofi.session.link != null }
        assertTrue(kofi.session.isReconnecting)
        assertFalse(kofi.session.humanToMove, "no move until she is back")
        assertEquals(1, kofi.session.state.moveNumber, "his saved board meanwhile")

        val ama = p.ama.openApp()
        assertTrue(ama.play.rejoin())
        until("both back") { ama.session.link != null && !ama.session.isReconnecting && !kofi.session.isReconnecting }
        play(9, kofi, ama)
        play(3, ama, kofi)
    }

    @Test
    fun `the invitation link for the saved game rejoins it`() = online {
        val p = phonesPlaying(relay = LocalRelay(listOf("K7M2QD")))
        play(2, p.ama, p.kofi)
        until("saved") { saved(p.kofi) == listOf(2) }
        p.kofi.closeApp()

        val kofi = p.kofi.openApp()
        assertFalse(kofi.play.rejoins(OnlineConfig.joinLink("ZZZZZZ")), "another game's link is an invitation as before")
        assertTrue(kofi.play.rejoins(OnlineConfig.joinLink("K7M2QD")))
        assertTrue(kofi.play.rejoins("leluoware://join?c=K7M2QD"))
        assertTrue(kofi.play.open(OnlineConfig.joinLink("K7M2QD"), "Kofi"))
        until("back in the same game, in his own seat") { kofi.session.link != null && !kofi.session.isReconnecting }
        assertEquals(Player.North, kofi.session.remoteGame?.mySide)
        assertEquals(1, kofi.session.state.moveNumber)
        assertFalse(kofi.play.rejoins(OnlineConfig.joinLink("K7M2QD")), "already in it")
    }

    // endregion
    // region When it cannot be rejoined

    @Test
    fun `a game that has gone says so and the save is removed`() = online {
        val p = phonesPlaying()
        until("saved") { p.kofi.saves.current != null }
        p.kofi.closeApp()
        // The game closed while he was away (a day went by, or she left): the relay knows no such game.
        val kofi = p.kofi.openApp(LocalRelay().dial)
        var opened = false
        kofi.lobby.onStart = { opened = true }
        assertTrue(kofi.play.rejoin())
        until("told") { kofi.play.rejoining == failedEnded }
        assertEquals("That game has ended.", OnlinePlay.GAME_ENDED)
        assertNull(kofi.saves.current)
        assertNull(kofi.play.saved)
        assertNull(kofi.secrets.read(OnlineSaves.SECRETS_KEY))
        assertFalse(opened)
        assertNull(kofi.session.link)
        kofi.play.dismissRejoinProblem()
        assertEquals(OnlinePlay.Rejoining.No, kofi.play.rejoining)
    }

    /** A relay connection that answers whatever is sent with one refusal. */
    private class Refusing(private val reason: String) : RelaySocket {
        private val out = Channel<String>(Channel.UNLIMITED)
        override val incoming: ReceiveChannel<String> get() = out

        override suspend fun send(text: String) {
            out.trySend("""{"type":"refused","reason":"$reason"}""")
        }

        override fun close() {
            out.close()
        }
    }

    private fun refusing(reason: String): Dial = { Refusing(reason) }

    @Test
    fun `a reason the app does not know also ends the game`() = online {
        val p = phonesPlaying()
        until("saved") { p.kofi.saves.current != null }
        p.kofi.closeApp()
        val kofi = p.kofi.openApp(refusing("somethingFromANewerRelay"))
        assertTrue(kofi.play.rejoin())
        until("told") { kofi.play.rejoining == failedEnded }
        assertNull(kofi.saves.current)
    }

    @Test
    fun `while online play is resting the game is kept for later`() = online {
        val p = phonesPlaying()
        until("saved") { p.kofi.saves.current != null }
        p.kofi.closeApp()
        val kofi = p.kofi.openApp(refusing("paused"))
        assertTrue(kofi.play.rejoin())
        until("told") { kofi.play.rejoining == OnlinePlay.Rejoining.Failed("Online play is resting. Try again later.") }
        assertNotNull(kofi.saves.current, "it may still be there when online play is back")
        assertNotNull(kofi.play.saved, "and Rejoin is still offered")
    }

    @Test
    fun `every refusal to rejoin has plain words`() {
        for (reason in RelayEvent.Refusal.entries) {
            val answer = OnlinePlay.rejoinRefused(reason)
            assertTrue(answer.message.isNotEmpty())
            for (word in listOf("relay", "server", "room", "host", "client", "lobby", "token")) assertFalse(word in answer.message.lowercase(), answer.message)
        }
        assertTrue(OnlinePlay.rejoinRefused(RelayEvent.Refusal.NotFound).ended)
        assertTrue(OnlinePlay.rejoinRefused(RelayEvent.Refusal.Ended).ended)
        assertTrue(OnlinePlay.rejoinRefused(RelayEvent.Refusal.Other).ended)
        assertFalse(OnlinePlay.rejoinRefused(RelayEvent.Refusal.Paused).ended)
        assertFalse(OnlinePlay.rejoinRefused(RelayEvent.Refusal.TooMany).ended)
    }

    @Test
    fun `Leave game on the card removes the save and tells the other player`() = online {
        val p = phonesPlaying()
        until("saved") { p.kofi.saves.current != null }
        p.kofi.closeApp()
        until("Ama sees him reconnecting") { p.ama.session.isReconnecting }

        val kofi = p.kofi.openApp()
        kofi.play.leaveSaved()
        assertNull(kofi.play.saved, "gone from Home at once")
        assertNull(kofi.saves.current)
        until("Ama is told he left") { p.ama.session.opponentLeft }
        assertNull(p.ama.saves.current)
    }

    @Test
    fun `a game whose other player left while the app was closed has ended`() = online {
        val p = phonesPlaying(relay = LocalRelay(listOf("K7M2QD")))
        until("saved") { p.kofi.saves.current != null }
        p.kofi.closeApp()
        p.ama.session.leaveNearbyGame()   // she made the game: it closes with her
        until("closed") { !p.relay.hasRoom("K7M2QD") }

        val kofi = p.kofi.openApp()
        assertTrue(kofi.play.rejoin())
        until("told") { kofi.play.rejoining == failedEnded }
        assertNull(kofi.saves.current)
    }

    @Test
    fun `the creator leaves from the Rejoin card and the friend still in the game is told`() = online {
        val p = phonesPlaying(relay = LocalRelay(listOf("K7M2QD")))
        play(2, p.ama, p.kofi)
        until("saved") { p.ama.saves.current != null }
        p.ama.closeApp()
        until("Kofi sees her reconnecting") { p.kofi.session.isReconnecting }
        p.ama.openApp().play.leaveSaved()
        until("Kofi is told she left") { p.kofi.session.opponentLeft }
        assertNull(p.kofi.saves.current)
        assertTrue(p.kofi.session.offersComputer)
    }

    // endregion
    // region Ninety seconds

    private val clock = ManualClock()

    /** Two sessions with online timing and a clock the test moves. */
    private suspend fun kotlinx.coroutines.CoroutineScope.onlinePair() = pair(clock, names = "Ama" to "Kofi", timing = RoomTiming.online)

    @Test
    fun `ninety seconds of silence asks the player but keeps the game`() = phones {
        val p = onlinePair()
        p.host.play(2)
        until("Kofi sees the move") { p.guest.state.moveNumber == 1 }
        p.guestTransport.isQuiet = true

        clock.advance(24.0)
        p.hostLink.tick()
        assertFalse(p.host.isReconnecting, "24 s: nothing said yet")
        clock.advance(6.0)
        p.hostLink.tick()
        assertTrue(p.host.isReconnecting, "after 25 s")
        assertFalse(p.host.offersComputer)
        clock.advance(59.0)
        p.hostLink.tick()
        assertFalse(p.host.offersComputer, "89 s")
        clock.advance(2.0)
        p.hostLink.tick()
        assertTrue(p.host.offersComputer, "the player is asked: wait, the computer, or leave")
        assertTrue(p.host.keepsSeatWhileWaiting, "and may keep waiting")
        assertTrue(p.host.canKeepWaiting)
        assertNotNull(p.host.link, "the game is still on")
        assertEquals("Kofi", p.host.link?.room?.seats?.get(1)?.name, "his seat is kept")

        p.host.keepWaiting()
        assertFalse(p.host.offersComputer)
        assertTrue(p.host.isReconnecting, "still waiting, and saying so")
        assertFalse(p.host.humanToMove)

        // Minutes later he is back, and they play on.
        clock.advance(240.0)
        p.guestTransport.isQuiet = false
        p.guestLink.tick()
        until("Kofi is back") { !p.host.isReconnecting }
        assertFalse(p.host.offersComputer)
        assertFalse(p.host.opponentGone)
        p.guestLink.tick()
        p.hostLink.tick()
        until("he sees her again too") { !p.guest.isReconnecting }
        p.guest.play(9)
        until("the game goes on") { p.host.state.moveNumber == 2 && p.guest.state.moveNumber == 2 }
    }

    @Test
    fun `the player who keeps waiting is asked again later`() = phones {
        val p = onlinePair()
        p.guestTransport.isQuiet = true
        clock.advance(91.0)
        p.hostLink.tick()
        p.host.keepWaiting()
        clock.advance(60.0)
        p.hostLink.tick()
        assertFalse(p.host.offersComputer, "not yet")
        clock.advance(31.0)
        p.hostLink.tick()
        assertTrue(p.host.offersComputer, "another ninety seconds: asked again")
    }

    @Test
    fun `after ninety seconds the player may still choose the computer or leave`() = phones {
        val p = onlinePair()
        p.guestTransport.isQuiet = true
        clock.advance(91.0)
        p.hostLink.tick()
        p.host.finishAgainstComputer(Difficulty.Beginner)
        assertEquals(GameMode.VersusAI(Difficulty.Beginner, humanPlays = Player.South), p.host.mode)
        assertNull(p.host.link)

        val q = onlinePair()
        q.guestTransport.isQuiet = true
        clock.advance(91.0)
        q.guestLink.tick()
        assertTrue(q.guest.offersComputer, "the joining phone is asked too")
        q.guest.leaveNearbyGame()
        assertNull(q.guest.link)
    }

    // endregion
    // region Who this phone is

    @Test
    fun `the install ID is made once and kept with the phone's secrets`() {
        val secrets = MemorySecrets()
        val plain = MemorySecrets()
        val id = OnlineConfig.installID(secrets, plain)
        assertEquals(32, id.length)
        assertEquals(id, OnlineConfig.installID(secrets, plain), "the same every time")
        assertEquals(id, secrets.read(OnlineConfig.INSTALL_KEY)?.let { String(it, Charsets.UTF_8) })
        assertNull(plain.read(OnlineConfig.INSTALL_KEY), "not in a plain file")
        assertNotEquals(id, OnlineConfig.installID(MemorySecrets(), MemorySecrets()), "another phone, another ID")
    }

    /** If the secrets cannot be written, the phone is still one phone: the ID is kept plainly, and moves when it can. */
    @Test
    fun `an install ID is not lost when the secrets cannot be written`() {
        val secrets = MemorySecrets().also { it.refusesWrites = true }
        val plain = MemorySecrets()
        val id = OnlineConfig.installID(secrets, plain)
        assertEquals(id, OnlineConfig.installID(secrets, plain))
        assertEquals(id, plain.read(OnlineConfig.INSTALL_KEY)?.let { String(it, Charsets.UTF_8) })
        secrets.refusesWrites = false
        assertEquals(id, OnlineConfig.installID(secrets, plain), "moved unchanged")
        assertNull(plain.read(OnlineConfig.INSTALL_KEY), "moved, not copied")
    }

    // endregion
    // region The demo player

    /**
     * `onlineDemo`: the relay inside the app is new each launch, so the saved game's room is made
     * again and Ama comes back to it, as a friend still in the game would be.
     */
    @Test
    fun `in the demo Ama is still there after the app is closed`() = phones {
        val script = DemoPlayer.Script(thinkTime = 0.01, joinDelay = 0.01)
        val folder = folder()
        val secrets = MemorySecrets()
        val firstNetwork = OnlineNetwork.demo(home, script)
        val first = OnlinePlay(session(), firstNetwork, home, OnlineSaves(folder, secrets))
        first.lobby.start("Kofi", RuleSet.abapa)
        until("Ama is ready") { first.lobby.opponent?.isReady == true }
        first.lobby.ready()
        until("the game starts") { first.lobby.session.isStarted }
        first.lobby.session.play(2)
        until("Ama answers") { first.lobby.session.state.moveNumber >= 2 && first.lobby.session.humanToMove }
        until("saved") { first.saves?.current?.table?.match?.houses?.size == 2 }
        firstNetwork.abandon()
        first.lobby.session.link?.stop()
        firstNetwork.shutDown()

        val againNetwork = OnlineNetwork.demo(home, script)
        val again = OnlinePlay(session(), againNetwork, home, OnlineSaves(folder, secrets))
        try {
            assertEquals("Ama", again.saved?.opponentName)
            assertTrue(again.rejoin())
            until("back in the game") { again.lobby.session.link != null }
            assertEquals(2, again.lobby.session.state.moveNumber)
            until("Ama is there") { !again.lobby.session.isReconnecting }
            until("my turn") { again.lobby.session.humanToMove }
            again.lobby.session.play(again.lobby.session.state.legalMoves().first().absoluteIndex)
            until("and she answers") { again.lobby.session.state.moveNumber >= 4 }
        } finally {
            again.lobby.session.leaveNearbyGame()
            againNetwork.shutDown()
        }
    }

    // endregion
}
