package com.richardforjoe.oware.online

import com.richardforjoe.matchkit.Refusal
import com.richardforjoe.matchkit.RelayEvent
import com.richardforjoe.matchkit.RoomCode
import com.richardforjoe.matchkit.online.LocalRelay
import com.richardforjoe.oware.BuildConfig
import com.richardforjoe.oware.engine.OwareIntent
import com.richardforjoe.oware.engine.Player
import com.richardforjoe.oware.engine.RuleSet
import com.richardforjoe.oware.game.online.DemoPlayer
import com.richardforjoe.oware.game.online.OnlineConfig
import com.richardforjoe.oware.game.online.OnlineLobby
import com.richardforjoe.oware.game.online.OnlineNetwork
import com.richardforjoe.oware.game.online.OnlinePlay
import com.richardforjoe.oware.game.online.RemoteGame
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope

/**
 * Two phones playing online, each with its own lobby and session, through the relay in memory
 * (`LocalRelay`): the same `OnlineTransport`, room messages and relay messages as two real
 * phones through AWS (docs/ONLINE_PLAY.md §10, Testing). The twin of `OnlinePairTests.swift`.
 */
class OnlinePairTest {
    private fun refused(reason: String) = OnlineLobby.Phase.Refused(reason)

    // region Getting together

    @Test
    fun `starting a game gives a code to share`() = online {
        val relay = LocalRelay(listOf("K7M2QD"))
        val ama = Phone(this, relay, "ama").lobby
        ama.start("Ama", RuleSet.abapa)
        assertEquals(OnlineLobby.Phase.Waiting, ama.phase)
        assertNull(ama.roomCode, "not until the relay has made the room")
        until("the code") { ama.roomCode == "K7M2QD" }
        assertEquals("https://leluoware.com/lelu-oware/join?c=K7M2QD", OnlineConfig.joinLink("K7M2QD"))
        ama.cancel()
        until("the room closes when she cancels") { !relay.hasRoom("K7M2QD") }
        assertNull(ama.roomCode)
        assertEquals(OnlineLobby.Phase.Lobby, ama.phase)
    }

    @Test
    fun `a friend joins with the code and both see who and what`() = online {
        val p = phonesMet(RuleSet.namNam)
        assertEquals(OnlineLobby.Phase.Ready, p.kofi.lobby.phase)
        until("her name arrives with the game, not with the code") { p.kofi.lobby.opponent?.name == "Ama" }
        assertEquals("Nam-Nam · Ama starts", p.kofi.lobby.gameNote)
        assertEquals("Nam-Nam · You start", p.ama.lobby.gameNote)
        assertTrue(p.ama.lobby.canSayNotNow)
        assertFalse(p.kofi.lobby.canSayNotNow)
        assertTrue(p.ama.lobby.isCreator)
        assertFalse(p.kofi.lobby.isCreator)
    }

    @Test
    fun `the code can be typed in any case, with spaces`() = online {
        val relay = LocalRelay(listOf("K7M2QD"))
        val ama = Phone(this, relay, "ama").lobby
        val kofi = Phone(this, relay, "kofi").lobby
        ama.start("Ama", RuleSet.abapa)
        until("code") { ama.roomCode != null }
        assertTrue(kofi.join(" k7m 2qd ", "Kofi"))
        until("Ama sees Kofi") { ama.opponent?.name == "Kofi" }
    }

    @Test
    fun `both press Ready and the game is played on both phones`() = online {
        val p = phonesPlaying()
        assertEquals(RemoteGame(Player.South, "Kofi", RemoteGame.Via.Online), p.ama.session.remoteGame)
        assertEquals(RemoteGame(Player.North, "Ama", RemoteGame.Via.Online), p.kofi.session.remoteGame)
        assertTrue(p.ama.session.humanToMove, "whoever starts the game moves first")
        assertEquals(Player.South, p.ama.session.bottomSide)
        assertEquals(Player.North, p.kofi.session.bottomSide, "the joining player's board is turned round")

        p.ama.lobby.link?.send(OwareIntent.Play(2))
        until("Kofi sees her move") { p.kofi.houses == listOf(2) }
        p.kofi.lobby.link?.send(OwareIntent.Play(9))
        until("Ama sees his, and he sees it played") { p.ama.houses == listOf(2, 9) && p.kofi.houses == listOf(2, 9) }
        assertEquals(p.ama.lobby.link?.table?.stateHash, p.kofi.lobby.link?.table?.stateHash, "the same position on both phones")
    }

    @Test
    fun `Ready may be pressed in either order, and each phone sees the other's`() = online {
        val p = phonesMet()
        assertTrue(p.kofi.lobby.canPressReady, "the joining player at once")
        assertTrue(p.ama.lobby.canPressReady, "the creator once someone is there")
        p.ama.lobby.ready()
        assertTrue(p.ama.lobby.iAmReady)
        assertFalse(p.ama.lobby.canSayNotNow, "not after saying Ready")
        until("Kofi sees she is ready") { p.kofi.lobby.opponent?.isReady == true }
        assertEquals(OnlineLobby.Phase.Ready, p.kofi.lobby.phase, "not started on one Ready")
        p.kofi.lobby.ready()
        until("both playing") { p.ama.session.isStarted && p.kofi.session.isStarted }

        val q = phonesMet()
        q.kofi.lobby.ready()
        until("Ama sees he is ready") { q.ama.lobby.opponent?.isReady == true }
        assertFalse(q.ama.session.isStarted)
        q.ama.lobby.ready()
        until("both playing") { q.ama.session.isStarted && q.kofi.session.isStarted }
    }

    /**
     * A move sent again after a break arrived once Ama had answered, and was played as Kofi's
     * next move (found on iOS, 2026-11-19). Each move now says its turn.
     */
    @Test
    fun `a move sent twice is not played as the next move`() = online {
        val p = phonesPlaying()
        play(2, p.ama, p.kofi)
        play(9, p.kofi, p.ama)
        play(3, p.ama, p.kofi)
        // Kofi's first move again, as a late copy would arrive: for turn 1, now that it is turn 3.
        p.kofi.lobby.link?.send(OwareIntent.Play(10, ply = 1))
        settle()
        assertEquals(listOf(2, 9, 3), p.ama.houses, "not played")
        p.kofi.session.play(10)
        until("the move he does make is played") { p.ama.houses == listOf(2, 9, 3, 10) }
    }

    // endregion
    // region Which rules

    /** The game follows whoever starts it, and the Ready screen says so on both phones. */
    @Test
    fun `the game uses its creator's rules and both phones are told`() = online {
        val p = phonesMet(RuleSet.abapa)
        assertEquals(RuleSet.Variant.Abapa, p.ama.lobby.gameVariant)
        assertEquals(RuleSet.Variant.Abapa, p.kofi.lobby.gameVariant, "the joining phone has the game's rules, not its own")
        assertEquals(
            "Ama started this game with Abapa. Your own games use Nam-Nam.",
            OnlineLobby.rulesDiffer(RuleSet.Variant.Abapa, RuleSet.Variant.NamNam, "Ama", iAmCreator = false),
        )
        assertEquals(
            "You chose Abapa for this game. Your other games use Nam-Nam.",
            OnlineLobby.rulesDiffer(RuleSet.Variant.Abapa, RuleSet.Variant.NamNam, null, iAmCreator = true),
        )
        assertNull(OnlineLobby.rulesDiffer(RuleSet.Variant.Abapa, RuleSet.Variant.Abapa, "Ama", iAmCreator = false))
        assertTrue(OnlineLobby.rulesHint(RuleSet.Variant.Abapa).startsWith("Abapa: you sow once"))
        assertTrue(OnlineLobby.rulesHint(RuleSet.Variant.NamNam).startsWith("Nam-Nam: when your last seed lands"))
    }

    // endregion
    // region Links

    @Test
    fun `tapping the invitation link joins the game`() = online {
        val relay = LocalRelay()
        val ama = Phone(this, relay, "ama")
        val kofi = Phone(this, relay, "kofi")
        ama.lobby.start("Ama", RuleSet.abapa)
        until("a code") { ama.lobby.roomCode != null }
        assertTrue(kofi.play.open(OnlineConfig.joinLink(ama.lobby.roomCode!!), "Kofi"))
        assertEquals(OnlineLobby.Phase.Ready, kofi.lobby.phase, "straight to Ready to play")
        until("Ama sees Kofi") { ama.lobby.opponent?.name == "Kofi" }
    }

    @Test
    fun `the join page's button and the older link form open the game too`() = online {
        for (link in listOf("leluoware://join?c=K7M2QD", "https://leluoware.com/lelu-oware/join/K7M2QD")) {
            val relay = LocalRelay(listOf("K7M2QD"))
            val ama = Phone(this, relay, "ama")
            val kofi = Phone(this, relay, "kofi")
            ama.lobby.start("Ama", RuleSet.abapa)
            until("a code") { ama.lobby.roomCode != null }
            assertTrue(kofi.play.open(link, "Kofi"), link)
            until("Ama sees Kofi through $link") { ama.lobby.opponent?.name == "Kofi" }
        }
    }

    @Test
    fun `a link that is not an invitation does nothing`() = online {
        val kofi = Phone(this, LocalRelay(), "kofi")
        assertFalse(kofi.play.open("https://leluoware.com/lelu-oware/privacy", "Kofi"))
        assertFalse(kofi.play.open("https://example.com/", "Kofi"))
        assertEquals(OnlineLobby.Phase.Lobby, kofi.lobby.phase)
    }

    /** Ama and Kofi are playing; Yaw has a game waiting. */
    private class Three(val relay: LocalRelay, val ama: Phone, val kofi: Phone, val yaw: Phone) {
        val yawsLink get() = OnlineConfig.joinLink(yaw.lobby.roomCode ?: "")
    }

    private suspend fun CoroutineScope.threePhones(): Three {
        val relay = LocalRelay(listOf("K7M2QD", "ABCDEF"))
        val p = phonesPlaying(relay = relay)
        val yaw = Phone(this, relay, "yaw")
        yaw.lobby.start("Yaw", RuleSet.abapa)
        until("another game") { yaw.lobby.roomCode != null }
        return Three(relay, p.ama, p.kofi, yaw)
    }

    /** A link tapped in the middle of a game does not end that game. */
    @Test
    fun `an invitation does not interrupt a game being played`() = online {
        val p = threePhones()
        assertTrue(p.kofi.play.interrupts(p.yawsLink))
        assertFalse(p.kofi.play.open(p.yawsLink, "Kofi"))
        assertEquals(OnlineLobby.Phase.Playing, p.kofi.lobby.phase)
        assertEquals("Ama", p.kofi.session.remoteGame?.opponentName)
    }

    /** Waiting on "Reconnecting to Ama…", with nobody there to play, the link is followed. */
    @Test
    fun `a link tapped while the other player is reconnecting leaves that game for the new one`() = online {
        val p = threePhones()
        p.ama.closeApp()
        until("Kofi sees her reconnecting") { p.kofi.session.isReconnecting }
        assertFalse(p.kofi.play.interrupts(p.yawsLink), "nobody is there to interrupt")
        assertTrue(p.kofi.play.open(p.yawsLink, "Kofi"))
        until("Yaw sees Kofi") { p.yaw.lobby.opponent?.name == "Kofi" }
        until("Kofi is in Yaw's game") { p.kofi.lobby.opponent?.name == "Yaw" }
        assertFalse(p.kofi.session.isReconnecting)
    }

    @Test
    fun `a link tapped after the other player left joins the new game`() = online {
        val p = threePhones()
        p.ama.session.leaveNearbyGame()
        until("Kofi sees she left") { p.kofi.session.opponentLeft }
        assertFalse(p.kofi.session.isReconnecting)
        assertTrue(p.kofi.play.open(p.yawsLink, "Kofi"))
        until("Yaw sees Kofi") { p.yaw.lobby.opponent?.name == "Kofi" }
    }

    /**
     * In the middle of a game with someone who is there, the link is not followed until the
     * player says so; then the other player is told Kofi left.
     */
    @Test
    fun `a link tapped mid-game is followed once the player agrees to leave`() = online {
        val p = threePhones()
        assertTrue(p.kofi.play.interrupts(p.yawsLink))
        assertFalse(p.kofi.play.open(p.yawsLink, "Kofi"))
        assertTrue(p.kofi.play.open(p.yawsLink, "Kofi", leaving = true))
        until("Ama is told he left") { p.ama.session.opponentLeft }
        until("Yaw sees Kofi") { p.yaw.lobby.opponent?.name == "Kofi" }
        assertFalse(p.kofi.play.interrupts("https://example.com/"), "not an invitation")
    }

    @Test
    fun `following a link from a finished game tells the other player`() = online {
        val p = threePhones()
        p.ama.session.resign()
        until("over") { p.kofi.session.state.isOver && p.ama.session.state.isOver }
        assertTrue(p.kofi.play.open(p.yawsLink, "Kofi"))
        until("Ama sees he has gone") { p.ama.session.opponentGone }
        assertFalse(p.ama.session.isReconnecting)
    }

    /** Someone who named themselves "Me" or "You" would read as this phone's own player. */
    @Test
    fun `a name that reads as this player is shown as Friend`() {
        for (name in listOf("Me", "you", " YOU ", "I", "myself", "Yourself")) assertEquals("Friend", OnlineLobby.shown(name), name)
        assertEquals("Meera", OnlineLobby.shown("Meera"))
        assertEquals("Oware Player", OnlineLobby.myName(null))
        assertEquals("Oware Player", OnlineLobby.myName("   "))
        assertEquals("Kofi", OnlineLobby.myName(" Kofi "))
    }

    @Test
    fun `a pasted invitation joins like a code`() = online {
        val relay = LocalRelay(listOf("K7M2QD"))
        val ama = Phone(this, relay, "ama")
        val kofi = Phone(this, relay, "kofi")
        ama.lobby.start("Ama", RuleSet.abapa)
        until("a code") { ama.lobby.roomCode != null }
        val message = invitation("K7M2QD")
        assertTrue(kofi.lobby.join(message, "Kofi"))
        until("Ama sees Kofi") { ama.lobby.opponent?.name == "Kofi" }
    }

    private fun invitation(code: String) = OnlineConfig.invitation(code) + "\n" + OnlineConfig.joinLink(code)

    @Test
    fun `the invitation says the code, and the link is one the app opens`() {
        assertEquals("Play Oware with me in Lelu Oware. Tap the link to join, or enter the code K7M2QD under Play online.", OnlineConfig.invitation("K7M2QD"))
        assertEquals("K7M2QD", RoomCode.fromLink(OnlineConfig.joinLink("K7M2QD"))?.text)
        assertEquals("K7M2QD", RoomCode.fromPasted(invitation("K7M2QD"))?.text)
    }

    // endregion
    // region Which relay

    /** project.yml's RELAY_URL_DEV and RELAY_URL_PROD, the same two stages the iOS app uses. */
    @Test
    fun `the build carries its relay's address, dev for a debug build`() {
        val project = com.richardforjoe.oware.TestSupport.ios("project.yml").readText()
        fun stage(name: String) = Regex("""$name: "(wss://[^"]+)"""").find(project)?.groupValues?.get(1)
        assertEquals(stage("RELAY_URL_DEV"), BuildConfig.RELAY_URL_DEV)
        assertEquals(stage("RELAY_URL_PROD"), BuildConfig.RELAY_URL_PROD)
        assertTrue(BuildConfig.DEBUG, "the unit tests run the debug build")
        assertEquals(BuildConfig.RELAY_URL_DEV, BuildConfig.RELAY_URL, "a debug build plays through the dev stage")
        assertEquals(BuildConfig.RELAY_URL_DEV, OnlineConfig.relayURL(launch = null, build = BuildConfig.RELAY_URL))
        assertTrue(BuildConfig.RELAY_URL_DEV != BuildConfig.RELAY_URL_PROD)
    }

    @Test
    fun `a launch option names another relay, and an address that is none is passed over`() {
        assertEquals("ws://10.0.2.2:8787", OnlineConfig.relayURL(launch = "ws://10.0.2.2:8787", build = "wss://example.com/prod"))
        assertEquals("wss://example.com/prod", OnlineConfig.relayURL(launch = null, build = "wss://example.com/prod"))
        assertEquals("wss://example.com/prod", OnlineConfig.relayURL(launch = "https://not-a-relay.example", build = "wss://example.com/prod"))
        assertEquals("wss://play.leluoware.com", OnlineConfig.relay("\$(RELAY_URL)"), "nothing usable in the build: the planned address")
        assertEquals("wss://play.leluoware.com", OnlineConfig.relay(null))
        assertEquals(com.richardforjoe.matchkit.RelayRequest.Game("oware", 2, 2), OnlineConfig.game)
    }

    // endregion
    // region When it cannot be joined

    @Test
    fun `something that is not a code is not sent`() = online {
        val relay = LocalRelay()
        val kofi = Phone(this, relay, "kofi")
        for (typed in listOf("", "K7M2Q", "K7M2QDX", "K7M2Q0", "hello there")) assertFalse(kofi.lobby.join(typed, "Kofi"), typed)
        assertEquals(OnlineLobby.Phase.Lobby, kofi.lobby.phase)
        settle()
        assertNull(relay.received["join"])
    }

    @Test
    fun `a wrong code says so and goes back`() = online {
        val kofi = Phone(this, LocalRelay(), "kofi")
        assertTrue(kofi.lobby.join("ZZZZZZ", "Kofi"))
        until("told") { kofi.lobby.phase == refused("No game has that code. Check it with your friend, or ask them to start a new game.") }
        assertNull(kofi.lobby.link)
        kofi.lobby.cancel()
        assertEquals(OnlineLobby.Phase.Lobby, kofi.lobby.phase)
    }

    @Test
    fun `a code whose game was taken down says the game has ended`() = online {
        val relay = LocalRelay(listOf("K7M2QD"))
        val ama = Phone(this, relay, "ama")
        val kofi = Phone(this, relay, "kofi")
        ama.lobby.start("Ama", RuleSet.abapa)
        until("a code") { ama.lobby.roomCode != null }
        ama.lobby.cancel()
        until("gone") { !relay.hasRoom("K7M2QD") }
        assertTrue(kofi.lobby.join("K7M2QD", "Kofi"))
        until("told") { kofi.lobby.phase == refused("That game has ended. Ask your friend to start a new one.") }
    }

    @Test
    fun `a third phone finds the game full`() = online {
        val p = phonesMet()
        val yaw = Phone(this, p.relay, "yaw")
        assertTrue(yaw.lobby.join(p.ama.lobby.roomCode!!, "Yaw"))
        until("told") { yaw.lobby.phase == refused("That game already has two players.") }
        assertEquals("Kofi", p.ama.lobby.opponent?.name)
    }

    @Test
    fun `with no internet, starting a game says so`() = online {
        val relay = LocalRelay()
        relay.setReachable(false)
        val ama = Phone(this, relay, "ama")
        ama.lobby.start("Ama", RuleSet.abapa)
        until("told") { ama.lobby.phase == refused("Could not reach online play. Check your internet connection and try again.") }
        assertNull(ama.lobby.roomCode)
    }

    @Test
    fun `when online play is resting it says so`() = online {
        val relay = LocalRelay()
        relay.setPaused(true)
        val ama = Phone(this, relay, "ama")
        ama.lobby.start("Ama", RuleSet.abapa)
        until("told") { ama.lobby.phase == refused("Online play is resting. Try again later.") }
    }

    @Test
    fun `every refusal has words for the player, and none of the machinery's`() {
        val said = RelayEvent.Refusal.entries.map { OnlineNetwork.explain(it) } +
            listOf(Refusal.RoomFull, Refusal.Declined, Refusal.NeedsUpdate(1), Refusal.NeedsUpdate(99)).map { OnlineLobby.explain(it) } +
            OnlineNetwork.UNREACHABLE
        for (words in said) {
            assertTrue(words.isNotEmpty())
            for (word in listOf("relay", "server", "room", "host", "client", "lobby", "token")) assertFalse(word in words.lowercase(), words)
        }
        assertEquals("That game has already started.", OnlineLobby.explain(Refusal.RoomFull))
        assertEquals("They said not this time.", OnlineLobby.explain(Refusal.Declined))
        assertEquals("Update Lelu Oware to join this game.", OnlineLobby.explain(Refusal.NeedsUpdate(99)))
        assertEquals("Their Lelu Oware needs updating to play with yours.", OnlineLobby.explain(Refusal.NeedsUpdate(1)))
        assertEquals("You and your friend need the same version of Lelu Oware. Update it on both phones.", OnlineNetwork.explain(RelayEvent.Refusal.NeedsUpdate))
        assertEquals("Too many tries. Wait a few minutes, then try again.", OnlineNetwork.explain(RelayEvent.Refusal.TooMany))
        assertEquals("Starting an online game is not unlocked on this phone.", OnlineNetwork.explain(RelayEvent.Refusal.NeedsUnlock))
        assertEquals("Online play could not start. Try again.", OnlineNetwork.explain(RelayEvent.Refusal.Other))
        assertEquals("They could not be reached. Send them the link instead.", OnlineNetwork.explain(RelayEvent.Refusal.Unreachable))
    }

    @Test
    fun `Not now sends the friend away and keeps the code`() = online {
        val p = phonesMet()
        val code = p.ama.lobby.roomCode
        p.ama.lobby.notNow()
        assertEquals(OnlineLobby.Phase.Waiting, p.ama.lobby.phase)
        assertNull(p.ama.lobby.opponent)
        until("Kofi is told") { p.kofi.lobby.phase == refused("They said not this time.") }
        assertEquals(code, p.ama.lobby.roomCode, "the same invitation stands for someone else")
        // Kofi is told before his goodbye reaches the relay (it is sent as his connection closes),
        // and until then his seat is still taken: someone joining in that moment is told the game
        // has started. Wait for the seat, as a friend tapping the link a moment later would.
        until("Kofi's seat is free") { p.relay.seatsTaken(code!!) == 1 }

        val yaw = Phone(this, p.relay, "yaw")
        assertTrue(yaw.lobby.join(code!!, "Yaw"))
        until("Yaw is in") { p.ama.lobby.opponent?.name == "Yaw" && yaw.lobby.opponent?.isConnected == true }
        p.ama.lobby.ready()
        yaw.lobby.ready()
        until("they play") { p.ama.session.isStarted && yaw.session.isStarted }
        assertEquals("Yaw", p.ama.session.remoteGame?.opponentName)
    }

    @Test
    fun `a friend who leaves before the game is no longer shown, and can come straight back`() = online {
        val p = phonesMet()
        val code = p.ama.lobby.roomCode!!
        for (visit in 1..2) {
            p.kofi.lobby.cancel()
            until("visit $visit: Ama is waiting again") { p.ama.lobby.phase == OnlineLobby.Phase.Waiting && p.ama.lobby.opponent == null }
            assertEquals(code, p.ama.lobby.roomCode, "the same invitation still stands")
            // His goodbye may still be on its way to the relay; until it lands his old seat is taken.
            until("visit $visit: his old seat is free") { p.relay.seatsTaken(code) == 1 }
            assertTrue(p.kofi.lobby.join(code, "Kofi"))
            until("visit $visit: Ama sees Kofi") { p.ama.lobby.phase == OnlineLobby.Phase.Ready && p.ama.lobby.opponent?.name == "Kofi" }
            until("visit $visit: Kofi is in") { p.kofi.lobby.opponent?.isConnected == true }
        }
    }

    @Test
    fun `when the creator takes the game down the friend is told she has gone`() = online {
        val p = phonesMet()
        until("he knows her name") { p.kofi.lobby.opponent?.name == "Ama" }
        p.ama.lobby.cancel()
        until("Kofi is told") { p.kofi.lobby.phase == refused("Ama has gone.") }
    }

    @Test
    fun `a game already being played cannot be joined`() = online {
        val p = phonesPlaying()
        val yaw = Phone(this, p.relay, "yaw")
        assertTrue(yaw.lobby.join(p.ama.lobby.roomCode!!, "Yaw"))
        until("told") { yaw.lobby.phase == refused("That game already has two players.") }
        assertTrue(p.ama.session.isStarted && p.kofi.session.isStarted)
    }

    // endregion
    // region Connections that break

    /**
     * Both lose signal mid-game. Each phone takes its seat back by itself, and the move made
     * with no signal is played once both are back.
     */
    @Test
    fun `a connection that breaks mid-game comes back to the same game`() = online {
        val p = phonesPlaying()
        play(2, p.ama, p.kofi)

        p.relay.setReachable(false, cutting = true)
        until("Ama sees Kofi reconnecting") { p.ama.session.isReconnecting }
        until("Kofi sees it too") { p.kofi.session.isReconnecting }
        assertFalse(p.ama.session.humanToMove || p.kofi.session.humanToMove, "no move while the other is unreachable")
        p.kofi.lobby.link?.send(OwareIntent.Play(9))   // played with no signal
        settle()
        assertEquals(listOf(2), p.ama.houses, "nothing arrives while the link is down")

        p.relay.setReachable(true)
        until("his move arrives once both are back") { p.ama.houses == listOf(2, 9) }
        until("and he sees it played") { p.kofi.houses == listOf(2, 9) }
        until("nobody is reconnecting") { !p.ama.session.isReconnecting && !p.kofi.session.isReconnecting }
        assertTrue((p.relay.received["rejoin"] ?: 0) >= 2, "each phone took its seat back with its token")
        assertEquals(p.ama.session.state, p.kofi.session.state)
    }

    /** Kofi's connection breaks again and again in one game; each time his phone takes its seat back. */
    @Test
    fun `a connection that keeps breaking still finishes the game`() = online {
        val p = phonesPlaying(RuleSet.namNam, LocalRelay(listOf("K7M2QD")))
        val random = Random(9)
        var breaks = 0
        for (ply in 1..28) {
            val mover = if (p.ama.session.state.sideToMove == Player.South) p.ama else p.kofi
            if (mover.session.state.isOver) break
            until("move $ply: the mover's turn", 15_000) { mover.session.humanToMove && !p.ama.session.isReconnecting && !p.kofi.session.isReconnecting }
            val legal = mover.session.state.legalMoves()
            mover.session.play(legal[random.nextInt(legal.size)].absoluteIndex)
            if (ply % 7 == 0) {
                breaks += 1
                // Odd breaks are Kofi's, even ones Ama's, some while the move is still on its way.
                p.relay.cut(com.richardforjoe.matchkit.PeerID(if (breaks % 2 == 1) "p1" else "p0"), "K7M2QD")
            }
            until("move $ply on both phones", 15_000) { p.ama.houses?.size == ply && p.ama.session.state == p.kofi.session.state }
        }
        assertEquals(4, breaks)
        until("nobody left reconnecting") { !p.ama.session.isReconnecting && !p.kofi.session.isReconnecting }
        assertTrue((p.relay.received["rejoin"] ?: 0) >= breaks)
        assertFalse(p.ama.session.opponentGone || p.kofi.session.opponentGone)
    }

    @Test
    fun `when the other player leaves the game says so, and the computer can take over`() = online {
        val p = phonesPlaying(relay = LocalRelay(listOf("K7M2QD")))
        play(2, p.ama, p.kofi)
        val position = p.ama.session.state
        p.kofi.session.leaveNearbyGame()
        until("Ama is told") { p.ama.session.opponentLeft && p.ama.session.offersComputer }
        assertFalse(p.ama.session.isReconnecting)
        assertFalse(p.ama.session.canKeepWaiting, "nobody to wait for")
        assertNull(p.kofi.session.link)

        p.ama.session.finishAgainstComputer()
        assertEquals(position, p.ama.session.state, "the same position, now against the computer")
        assertNull(p.ama.session.remoteGame)
        until("her game is closed at the relay") { !p.relay.hasRoom("K7M2QD") }
    }

    /** The player who left taps the old invitation again: he is told, not left at "Connecting…". */
    @Test
    fun `coming back to a game you left is answered, not left hanging`() = online {
        val p = phonesPlaying()
        play(2, p.ama, p.kofi)
        val link = OnlineConfig.joinLink(p.ama.lobby.roomCode!!)
        p.kofi.session.leaveNearbyGame()
        until("Ama is told") { p.ama.session.opponentLeft }
        assertTrue(p.kofi.play.open(link, "Kofi"))
        until("Kofi gets an answer") { p.kofi.lobby.phase == refused("That game has already started.") }
        assertTrue(p.ama.session.offersComputer, "Ama's choice is still hers to make")
    }

    @Test
    fun `when the creator leaves the friend is told and the invitation is dead`() = online {
        val p = phonesPlaying(relay = LocalRelay(listOf("K7M2QD")))
        play(2, p.ama, p.kofi)
        p.ama.session.leaveNearbyGame()
        until("Kofi is told") { p.kofi.session.opponentLeft && p.kofi.session.offersComputer }
        until("the game is gone from the relay") { !p.relay.hasRoom("K7M2QD") }
        p.kofi.session.finishAgainstComputer()
        assertNull(p.kofi.session.remoteGame)
        assertEquals(Player.South, p.kofi.session.mode.aiSide, "he keeps his side; the computer takes hers")
    }

    /** Through the relay two messages sent close together can swap places; nothing is lost. */
    @Test
    fun `messages arriving out of order lose nothing`() = online {
        val relay = LocalRelay()
        relay.setDisorder(true)
        val p = phonesPlaying(RuleSet.namNam, relay)
        until("both speeds known, though the speed and Ready went close together") { p.ama.session.sharedPace != null && p.kofi.session.sharedPace != null }
        val random = Random(5)
        for (ply in 1..20) {
            val mover = if (p.ama.session.state.sideToMove == Player.South) p.ama else p.kofi
            if (mover.session.state.isOver) break
            until("move $ply: the mover's turn") { mover.session.humanToMove }
            val legal = mover.session.state.legalMoves()
            mover.session.play(legal[random.nextInt(legal.size)].absoluteIndex)
            until("move $ply on both phones") { p.ama.houses?.size == ply && p.kofi.houses?.size == ply && p.ama.session.state == p.kofi.session.state }
        }
    }

    // endregion
    // region Whole games

    /** Whole games to the end in each rule set: the same result on both phones, seen from each side. */
    @Test
    fun `games played to the end are won and lost the same on both phones`() = online {
        for (rules in listOf(RuleSet.abapa, RuleSet.namNam)) {
            val p = phonesPlaying(rules)
            val random = Random(21)
            var ply = 0
            while (!p.ama.session.state.isOver && ply < 600) {
                val mover = if (p.ama.session.state.sideToMove == Player.South) p.ama else p.kofi
                until("${rules.variant} move ${ply + 1}: the mover's turn") { mover.session.humanToMove }
                val legal = mover.session.state.legalMoves()
                mover.session.play(legal[random.nextInt(legal.size)].absoluteIndex)
                ply += 1
                until("${rules.variant} move $ply on both phones") {
                    p.ama.session.state == p.kofi.session.state && (p.ama.houses?.size == ply || p.ama.session.state.isOver)
                }
            }
            // A game of random moves can go on and on: after 600 moves whoever is to move gives up.
            if (!p.ama.session.state.isOver) (if (p.ama.session.humanToMove) p.ama else p.kofi).session.resign()
            until("${rules.variant}: the game ended") { p.ama.session.state.isOver }
            until("over on Kofi's too") { p.kofi.session.state.isOver }
            assertEquals(p.ama.session.state.outcome, p.kofi.session.state.outcome)
            val hers = p.ama.session.gameOverTitle!!
            val his = p.kofi.session.gameOverTitle!!
            if (hers.startsWith("You win")) assertTrue(his.startsWith("You lose"), "$hers / $his")
            if (hers.startsWith("You lose")) assertTrue(his.startsWith("You win"), "$hers / $his")
            assertEquals(p.ama.session.gameOverScore, p.kofi.session.gameOverScore)
        }
    }

    @Test
    fun `rematches swap who starts, and resigning gives the other player the win`() = online {
        val p = phonesPlaying()
        p.kofi.session.resign()
        until("over") { p.ama.session.state.isOver && p.kofi.session.state.isOver }
        assertTrue(p.ama.session.gameOverTitle!!.startsWith("You win"))
        assertTrue(p.kofi.session.gameOverTitle!!.startsWith("You lose"))

        p.ama.session.requestRematch()
        until("Kofi is asked") { p.kofi.session.rematchRequest == "Ama wants a rematch" }
        p.kofi.session.requestRematch()
        until("game 2") { p.ama.session.match.game == 2 && p.kofi.session.match.game == 2 }
        assertTrue(p.kofi.session.humanToMove, "the other player starts the rematch")
        assertFalse(p.ama.session.humanToMove)
        play(8, p.kofi, p.ama)
        play(2, p.ama, p.kofi)

        p.ama.session.resign()
        until("over again") { p.kofi.session.state.isOver }
        p.kofi.session.requestRematch()
        p.ama.session.requestRematch()
        until("game 3") { p.ama.session.match.game == 3 && p.kofi.session.match.game == 3 }
        assertTrue(p.ama.session.humanToMove, "and back again")
    }

    @Test
    fun `asking for a rematch when the other has gone says they left`() = online {
        val p = phonesPlaying()
        p.ama.session.resign()
        until("over") { p.kofi.session.state.isOver }
        p.ama.session.leaveNearbyGame()
        until("Kofi sees she has gone") { p.kofi.session.opponentGone }
        assertFalse(p.kofi.session.canAskRematch)
        assertFalse(p.kofi.session.offersComputer, "the game is over: nothing to carry on")
    }

    // endregion
    // region The demo player

    @Test
    fun `in the demo Ama joins, readies and plays`() = phones {
        val network = OnlineNetwork.demo(home, DemoPlayer.Script(thinkTime = 0.01, joinDelay = 0.01))
        val play = OnlinePlay(session(), network, home)
        val lobby = play.lobby
        try {
            assertTrue(lobby.isDemo)
            lobby.start("Kofi", RuleSet.abapa)
            until("Ama is there and ready") { lobby.opponent?.name == "Ama" && lobby.opponent?.isReady == true }
            lobby.ready()
            until("the game starts") { lobby.session.isStarted }
            assertEquals("vs Ama", lobby.session.mode.title)
            lobby.session.play(2)
            until("Ama answers") { lobby.session.state.moveNumber >= 2 && lobby.session.humanToMove }
            lobby.session.resign()
            until("over") { lobby.session.state.isOver }
            until("she asks for another") { lobby.session.rematchRequest == "Ama wants a rematch" }
            lobby.session.requestRematch()
            until("the next game") { lobby.session.match.game == 2 }
        } finally {
            lobby.session.leaveNearbyGame()
            network.shutDown()
        }
    }

    // endregion
}
