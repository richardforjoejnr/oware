package com.richardforjoe.oware

import android.content.Intent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import com.richardforjoe.matchkit.LoopbackTransport
import com.richardforjoe.matchkit.ManualClock
import com.richardforjoe.matchkit.RoomTiming
import com.richardforjoe.matchkit.online.LocalRelay
import com.richardforjoe.oware.engine.OwareMatch
import com.richardforjoe.oware.engine.RuleSet
import com.richardforjoe.oware.game.AppSettings
import com.richardforjoe.oware.game.GameMode
import com.richardforjoe.oware.game.GameSession
import com.richardforjoe.oware.game.online.MatchLink
import com.richardforjoe.oware.game.online.MemorySecrets
import com.richardforjoe.oware.game.online.OnlineLobby
import com.richardforjoe.oware.game.online.OnlineName
import com.richardforjoe.oware.game.online.OnlineNetwork
import com.richardforjoe.oware.game.online.OnlinePlay
import com.richardforjoe.oware.game.online.OnlineSaves
import com.richardforjoe.oware.ui.GameScreen
import com.richardforjoe.oware.ui.HomeScreen
import com.richardforjoe.oware.ui.OnlineScreen
import com.richardforjoe.oware.ui.RejoinCard
import com.richardforjoe.oware.ui.TestTags
import com.richardforjoe.oware.ui.invitationIntent
import com.richardforjoe.oware.ui.tileLabel
import java.nio.file.Files
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Play online on the screen, drawn and tapped on the JVM (Robolectric): Home's row and Rejoin
 * card, the lobby, and a game with someone on another phone. The identifiers and words are the
 * iOS app's; everything to tap is at least 48 dp.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
class OnlineScreensTest {
    @get:Rule
    val compose = createComposeRule()

    private fun folder() = Files.createTempDirectory("lelu-oware-online-screens").toFile()
    private fun settings() = AppSettings(folder(), testMode = true)
    private fun session() = GameSession(RuleSet.abapa)
    private fun named(description: String) = SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf(description))
    private fun tag(name: String) = compose.onNodeWithTag(name)
    private fun shows(name: String) = compose.onAllNodes(androidx.compose.ui.test.hasTestTag(name)).fetchSemanticsNodes().isNotEmpty()
    private var drawn = false

    private fun show(content: @androidx.compose.runtime.Composable () -> Unit) {
        compose.setContent(content)
        drawn = true
    }

    /**
     * Waits for `condition`, letting the phones get on meanwhile: their work waits its turn on
     * the main thread (which the test holds), and the relay's connections run on threads of their own.
     */
    private fun wait(what: () -> String = { "" }, condition: () -> Boolean) {
        // Long enough for a slow CI machine running other tests beside this one; it only costs time when something is wrong.
        val end = System.nanoTime() + 30_000_000_000
        while (true) {
            org.robolectric.shadows.ShadowLooper.idleMainLooper()
            if (drawn) compose.waitForIdle()
            if (condition()) return
            if (System.nanoTime() > end) throw AssertionError("timed out waiting 30 s. ${what()}")
            Thread.sleep(5)
        }
    }

    private fun waitFor(name: String) = wait { shows(name) }

    /** The phones of a test live on the main thread, as in the app; what the test asks of them is done at once. */
    private val main = Dispatchers.Main.immediate
    private val opened = mutableListOf<OnlineNetwork>()
    private val relay = LocalRelay(listOf("K7M2QD", "ABCDEF"))

    private fun play(install: String, saves: OnlineSaves? = null): OnlinePlay {
        val network = OnlineNetwork(relay.dial, install, main, retryDelays = listOf(0.01, 0.01, 0.02)).also { opened += it }
        return OnlinePlay(session(), network, main, saves).also { it.lobby.onStart = {} }
    }

    @After
    fun closeEverything() {
        opened.forEach {
            it.abandon()
            it.shutDown()
        }
    }

    // region Home

    @Test
    fun `Play online is first under More, and says so when it cannot be used`() {
        var opens = 0
        var note by mutableStateOf<String?>(null)
        val settings = settings()
        show {
            HomeScreen(
                settings.variant, settings.difficulty, continueTitle = null, versionLine = "Test build",
                onContinue = {}, onPlayComputer = {}, onPassPlay = {}, onSettings = {},
                onOnline = { opens += 1 }, onlineNote = note, onDifficulty = {},
            )
        }
        tag(TestTags.Online.OPEN).assertDoesNotExist()
        tag(TestTags.MORE).performScrollTo().assertTextEquals("More", "online, two players, rules").performClick()
        tag(TestTags.Online.OPEN).performScrollTo().assertIsDisplayed().assertTextEquals("Play online", "a friend, anywhere").assertHeightIsAtLeast(48.dp)
        val rows = listOf(TestTags.Online.OPEN, TestTags.PASS_PLAY).map { tag(it).fetchSemanticsNode().boundsInRoot.top }
        assertTrue("Play online leads the More list", rows[0] < rows[1])
        tag(TestTags.Online.OPEN).performClick()
        assertEquals(1, opens)

        note = "resting just now · tap to check again"
        tag(TestTags.Online.OPEN).assertTextEquals("Play online", "resting just now · tap to check again").performClick()
        assertEquals("a tap asks again", 2, opens)
    }

    @Test
    fun `Home without online play is as it was`() {
        val settings = settings()
        show {
            HomeScreen(settings.variant, settings.difficulty, null, "Test build", {}, {}, {}, {}, onDifficulty = {})
        }
        tag(TestTags.MORE).performScrollTo().assertTextEquals("More", "two players, the rules, settings").performClick()
        tag(TestTags.Online.OPEN).assertDoesNotExist()
        tag(TestTags.Online.REJOIN).assertDoesNotExist()
    }

    /** Ama and Kofi play a move, then Kofi's app is closed: what his phone kept. */
    private fun savedGame(): Triple<OnlinePlay, java.io.File, MemorySecrets> {
        val folder = folder()
        val secrets = MemorySecrets()
        val ama = play("ama")
        val kofi = play("kofi", OnlineSaves(folder, secrets))
        ama.lobby.start("Ama", RuleSet.abapa)
        wait { ama.lobby.roomCode != null }
        assertTrue(kofi.lobby.join("K7M2QD", "Kofi"))
        wait { ama.lobby.opponent != null && kofi.lobby.link?.table != null }
        runBlocking {
            kofi.lobby.ready()
            ama.lobby.ready()
        }
        wait { ama.lobby.session.isStarted && kofi.lobby.session.isStarted }
        ama.lobby.session.play(2)
        wait { kofi.saves?.current?.table?.match?.houses == listOf(2) }
        opened.last().abandon()
        kofi.lobby.session.link?.stop()
        return Triple(ama, folder, secrets)
    }

    @Test
    fun `the Rejoin card goes back to the game, or leaves it once asked`() {
        val (ama, folder, secrets) = savedGame()
        val kofi = play("kofi", OnlineSaves(folder, secrets))
        var started = 0
        kofi.lobby.onStart = { started += 1 }
        show { RejoinCard(kofi, pace = 100.0) }
        tag(TestTags.Online.REJOIN).assertTextEquals("Rejoin", "Your game with Ama").assertHeightIsAtLeast(48.dp)
        tag(TestTags.Online.LEAVE_SAVED).assertTextEquals("Leave game").assertHeightIsAtLeast(48.dp).assertWidthIsAtLeast(48.dp).performClick()
        tag(TestTags.Online.CONFIRM_MESSAGE).assertTextEquals("Ama will see that you have left. The game can't be picked up again.")
        tag(TestTags.Online.CONFIRM_NO).assertTextEquals("Keep it").assertHeightIsAtLeast(48.dp).performClick()
        tag(TestTags.Online.CONFIRM_MESSAGE).assertDoesNotExist()
        assertTrue(kofi.saved != null)

        tag(TestTags.Online.REJOIN).performClick()
        wait({ "Rejoining is ${kofi.rejoining}, the lobby at ${kofi.lobby.phase} with link ${kofi.lobby.link != null}, started $started; the relay heard ${relay.received}" }) { started == 1 }
        assertEquals(1, kofi.lobby.session.state.moveNumber)
        compose.waitForIdle()
        tag(TestTags.Online.REJOIN).assertDoesNotExist()
        assertFalse(ama.lobby.session.opponentLeft)
    }

    @Test
    fun `Leave game on the card takes the game off Home and tells the other player`() {
        val (ama, folder, secrets) = savedGame()
        val kofi = play("kofi", OnlineSaves(folder, secrets))
        show { RejoinCard(kofi, pace = 100.0) }
        tag(TestTags.Online.LEAVE_SAVED).performClick()
        tag(TestTags.Online.CONFIRM_YES).assertTextEquals("Leave game").performClick()
        tag(TestTags.Online.REJOIN).assertDoesNotExist()
        assertNull(kofi.saved)
        wait { ama.lobby.session.opponentLeft }
    }

    @Test
    fun `a game that has gone says so on Home, with OK`() {
        val (_, folder, secrets) = savedGame()
        // Another relay: it knows no such game.
        val network = OnlineNetwork(LocalRelay().dial, "kofi", main, retryDelays = listOf(0.01)).also { opened += it }
        val kofi = OnlinePlay(session(), network, main, OnlineSaves(folder, secrets))
        show { RejoinCard(kofi, pace = 100.0) }
        tag(TestTags.Online.REJOIN).performClick()
        waitFor(TestTags.Online.REJOIN_PROBLEM)
        tag(TestTags.Online.REJOIN_PROBLEM).assertTextEquals("That game has ended.")
        tag(TestTags.Online.REJOIN).assertDoesNotExist()
        tag(TestTags.Online.REJOIN_PROBLEM_OK).assertTextEquals("OK").assertHeightIsAtLeast(48.dp).assertWidthIsAtLeast(48.dp).performClick()
        tag(TestTags.Online.REJOIN_PROBLEM).assertDoesNotExist()
    }

    // endregion
    // region The lobby

    @Test
    fun `Invite a friend makes the game, shows its code and opens the share sheet once`() {
        val ama = play("ama")
        val shared = mutableListOf<String>()
        var backs = 0
        show { OnlineScreen(ama, settings(), OnlineName(folder()), onShare = { shared += it }, onBack = { backs += 1 }) }
        tag(TestTags.Online.TITLE).assertTextEquals("Play online")
        tag(TestTags.Online.NAME_FIELD).assert(named("Your name"))
        tag(TestTags.Online.RULES).assertIsDisplayed()
        tag(TestTags.Online.JOIN_WITH_CODE).assertTextEquals("Join with code").assertHeightIsAtLeast(48.dp)
        tag(TestTags.Online.START).assertTextEquals("Invite a friend").assertHeightIsAtLeast(48.dp).performClick()

        waitFor(TestTags.Online.CODE)
        tag(TestTags.Online.TITLE).assertTextEquals("Your game is ready")
        tag(TestTags.Online.CODE).assertTextEquals("K7M2QD").assert(named("Your code: K 7 M 2 Q D"))
        tag(TestTags.Online.WAITING).assertTextEquals("Waiting for your friend to join…")
        wait { shared == listOf("K7M2QD") }
        tag(TestTags.Online.SHARE).assertTextEquals("Send the invitation").assertHeightIsAtLeast(48.dp).performClick()
        assertEquals("the sheet opened by itself once, and again when asked", listOf("K7M2QD", "K7M2QD"), shared)

        tag(TestTags.Online.CANCEL).performScrollTo().assertTextEquals("Cancel").assertHeightIsAtLeast(48.dp).performClick()
        tag(TestTags.Online.TITLE).assertTextEquals("Play online")
        wait { !relay.hasRoom("K7M2QD") }
        tag(TestTags.BACK).assert(named("Back")).assertHeightIsAtLeast(48.dp).assertWidthIsAtLeast(48.dp).performClick()
        assertEquals(1, backs)
    }

    @Test
    fun `what the share sheet is handed is the iOS app's words and link`() {
        val chooser = invitationIntent("K7M2QD")
        assertEquals(Intent.ACTION_CHOOSER, chooser.action)
        @Suppress("DEPRECATION")
        val send = chooser.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)!!
        assertEquals(Intent.ACTION_SEND, send.action)
        assertEquals("text/plain", send.type)
        assertEquals(
            "Play Oware with me in Lelu Oware. Tap the link to join, or enter the code K7M2QD under Play online.\nhttps://leluoware.com/lelu-oware/join?c=K7M2QD",
            send.getStringExtra(Intent.EXTRA_TEXT),
        )
    }

    @Test
    fun `Join with code takes a code, and a wrong one is answered in plain words with Back`() {
        val kofi = play("kofi")
        show { OnlineScreen(kofi, settings(), OnlineName(folder()), onShare = {}, onBack = {}) }
        tag(TestTags.Online.JOIN_WITH_CODE).performClick()
        tag(TestTags.Online.CODE_FIELD).assert(named("Their code, six letters and numbers"))
        tag(TestTags.Online.PASTE).assertTextEquals("Paste").assertHeightIsAtLeast(48.dp)
        tag(TestTags.Online.JOIN).assertTextEquals("Join game").assertIsNotEnabled().assertHeightIsAtLeast(48.dp)
        tag(TestTags.Online.CODE_FIELD).performTextInput("zzz zzz")
        tag(TestTags.Online.JOIN).assertIsEnabled().performClick()

        wait({ "The lobby is at ${kofi.lobby.phase}, the relay heard ${relay.received}" }) { shows(TestTags.Online.REFUSED) }
        tag(TestTags.Online.REFUSED).assertTextEquals("No game has that code. Check it with your friend, or ask them to start a new game.")
        tag(TestTags.Online.CANCEL).assertTextEquals("Back").assertHeightIsAtLeast(48.dp).performClick()
        tag(TestTags.Online.TITLE).assertTextEquals("Play online")
    }

    @Test
    fun `Ready to play shows both players in their colours, the game's rules, Ready and Not now`() {
        val ama = play("ama")
        val kofi = play("kofi")
        val settings = settings()   // this phone's own games are Nam-Nam
        var screen by mutableStateOf(ama)
        show { OnlineScreen(screen, settings, OnlineName(folder()).also { it.save(if (screen === ama) "Ama" else "Kofi") }, onShare = {}, onBack = {}) }
        ama.lobby.start("Ama", RuleSet.abapa)
        wait { ama.lobby.roomCode != null }
        assertTrue(kofi.lobby.join("K7M2QD", "Kofi"))
        wait { ama.lobby.phase == OnlineLobby.Phase.Ready && kofi.lobby.opponent?.name == "Ama" }

        // The creator's phone.
        tag(TestTags.Online.TITLE).assertTextEquals("Ready to play")
        tag(TestTags.Online.PLAYER_ME).assert(named("You, Ama, gold side, Connected"))
        tag(TestTags.Online.PLAYER_OTHER).assert(named("Kofi, red side, Wants to play"))
        tag(TestTags.Online.GAME_NOTE).assertTextEquals("Abapa · You start")
        tag(TestTags.Online.RULES_HINT).assertTextEquals(OnlineLobby.rulesHint(RuleSet.Variant.Abapa))
        tag(TestTags.Online.RULES_DIFFER).assertTextEquals("You chose Abapa for this game. Your other games use Nam-Nam.")
        tag(TestTags.Online.NOT_NOW).performScrollTo().assertTextEquals("Not now").assert(named("Not now, Kofi")).assertHeightIsAtLeast(48.dp)
        tag(TestTags.Online.CANCEL).assertHeightIsAtLeast(48.dp)

        // The joining phone.
        screen = kofi
        compose.waitForIdle()
        tag(TestTags.Online.PLAYER_ME).assert(named("You, Kofi, red side, Connected"))
        tag(TestTags.Online.PLAYER_OTHER).assert(named("Ama, gold side, Connected"))
        tag(TestTags.Online.GAME_NOTE).assertTextEquals("Abapa · Ama starts")
        tag(TestTags.Online.RULES_DIFFER).assertTextEquals("Ama started this game with Abapa. Your own games use Nam-Nam.")
        tag(TestTags.Online.NOT_NOW).assertDoesNotExist()
        tag(TestTags.Online.READY).performScrollTo().assertTextEquals("Ready").assertIsEnabled().assertHeightIsAtLeast(48.dp).performClick()
        wait { ama.lobby.opponent?.isReady == true }
        tag(TestTags.Online.PLAYER_ME).assert(named("You, Kofi, red side, Ready"))
        tag(TestTags.Online.READY).assertIsNotEnabled()

        screen = ama
        compose.waitForIdle()
        tag(TestTags.Online.PLAYER_OTHER).assert(named("Kofi, red side, Ready"))
        tag(TestTags.Online.READY).performScrollTo().performClick()
        wait { ama.lobby.session.isStarted && kofi.lobby.session.isStarted }
        assertEquals("You, Ama, gold side, Ready", tileLabel("Ama", com.richardforjoe.oware.engine.Player.South, "Ready", isMe = true))
    }

    // endregion
    // region The game

    private class Two(val host: GameSession, val guest: GameSession, val hostLink: MatchLink, val guestLink: MatchLink, val guestTransport: LoopbackTransport)

    private val clock = ManualClock()

    /**
     * Ama (who made the game, gold) and Kofi (red), joined directly and both ready. Everything
     * happens at once, on the test's thread; both sow at Instant, so the board shows a move at once.
     */
    private fun two(): Two {
        val context = Dispatchers.Unconfined
        val host = session()
        val guest = session()
        val hostTransport = LoopbackTransport()
        val guestTransport = LoopbackTransport()
        val hostLink = MatchLink.hosting(OwareMatch(rules = RuleSet.abapa), "Ama", hostTransport, context, 100.0, clock, RoomTiming.online)
        val guestLink = MatchLink.joining("Kofi", guestTransport, context, 100.0, clock, RoomTiming.online)
        host.startRemote(hostLink)
        guest.startRemote(guestLink)
        hostTransport.connect(guestTransport)
        runBlocking {
            hostLink.accept(hostLink.joinRequests[0].peer)
            hostLink.ready()
            guestLink.ready()
        }
        assertTrue(host.isStarted && guest.isStarted)
        return Two(host, guest, hostLink, guestLink, guestTransport)
    }

    private fun tick(link: MatchLink) = runBlocking { link.tick() }

    @Test
    fun `a game on two phones says whose turn it is, has Resign and no Hint or Undo, and asks before leaving`() {
        val p = two()
        var homes = 0
        show { GameScreen(p.guest, settings(), onHome = { homes += 1 }) }
        tag(TestTags.TURN_INDICATOR).assertTextEquals("Ama's turn")
        tag(TestTags.MODE_TITLE).assertIsDisplayed()
        tag(TestTags.UNDO).assertDoesNotExist()
        tag(TestTags.HINT_BUTTON).assertDoesNotExist()
        tag(TestTags.Online.END_GAME).assert(named("End game")).assertHeightIsAtLeast(48.dp).assertWidthIsAtLeast(48.dp)

        p.host.play(2)
        wait { p.guest.state.moveNumber == 1 && !p.guest.isBehind }
        tag(TestTags.TURN_INDICATOR).assertTextEquals("Your turn")
        tag(TestTags.house(8)).performClick()
        wait { p.host.state.moveNumber == 2 }
        tag(TestTags.TURN_INDICATOR).assertTextEquals("Ama's turn")

        // Home, in the middle of a game: asked first.
        tag(TestTags.HOME).performClick()
        tag(TestTags.Online.CONFIRM_MESSAGE).assertTextEquals("Ama will see that you have left. A game on two phones can't be picked up again later.")
        tag(TestTags.Online.CONFIRM_NO).assertTextEquals("Keep playing").assertHeightIsAtLeast(48.dp).performClick()
        assertEquals(0, homes)
        assertFalse(p.host.opponentLeft)
        tag(TestTags.HOME).performClick()
        tag(TestTags.Online.CONFIRM_YES).assertTextEquals("Leave").assertHeightIsAtLeast(48.dp).performClick()
        assertEquals(1, homes)
        assertTrue("the other player is told", p.host.opponentLeft)
    }

    @Test
    fun `resigning is asked first, and the card after the game offers Rematch, Not now and what became of a request`() {
        val p = two()
        show { GameScreen(p.guest, settings(), onHome = {}) }
        tag(TestTags.Online.END_GAME).performClick()
        tag(TestTags.Online.CONFIRM).assertIsDisplayed()
        tag(TestTags.Online.CONFIRM_MESSAGE).assertTextEquals("Resigning gives the game to Ama.")
        tag(TestTags.Online.CONFIRM_YES).assertTextEquals("Resign (Ama wins)").performClick()
        wait { p.guest.state.isOver && p.host.state.isOver }
        compose.waitForIdle()
        tag(TestTags.GAME_OVER_TITLE).assertTextEquals("You lose — by agreement")
        tag(TestTags.PLAY_AGAIN).assertDoesNotExist()
        tag(TestTags.HOME_OVERLAY).assertTextEquals("Home").assertHeightIsAtLeast(48.dp)

        // He asks; she says not now.
        tag(TestTags.Online.REMATCH).assertTextEquals("Rematch").assertHeightIsAtLeast(48.dp).performClick()
        wait { p.host.canAnswerRematch }
        compose.waitForIdle()
        tag(TestTags.Online.REMATCH_STATUS).assertTextEquals("Waiting for Ama…")
        tag(TestTags.Online.REMATCH).assertDoesNotExist()
        p.host.declineRematch()
        compose.waitForIdle()
        tag(TestTags.Online.REMATCH_NOTE).assertTextEquals("Ama said not now")
        tag(TestTags.Online.REMATCH).assertIsDisplayed()

        // She asks; he may say Rematch or Not now.
        p.host.requestRematch()
        compose.waitForIdle()
        tag(TestTags.Online.REMATCH_REQUEST).assertTextEquals("Ama wants a rematch")
        tag(TestTags.Online.REMATCH_NOT_NOW).assertTextEquals("Not now").assertHeightIsAtLeast(48.dp).performClick()
        compose.waitForIdle()
        assertEquals("Kofi said not now", p.host.rematchNote)
        tag(TestTags.Online.REMATCH_REQUEST).assertDoesNotExist()

        // Asked again and agreed: the next game, and he starts it.
        p.host.requestRematch()
        compose.waitForIdle()
        tag(TestTags.Online.REMATCH).performClick()
        wait { !p.guest.state.isOver }
        compose.waitForIdle()
        tag(TestTags.GAME_OVER_TITLE).assertDoesNotExist()
        tag(TestTags.TURN_INDICATOR).assertTextEquals("Your turn")

        // The other player leaves after a game: no rematch to ask for.
        p.guest.resign()
        wait { p.guest.state.isOver }
        p.host.leaveNearbyGame()
        compose.waitForIdle()
        tag(TestTags.Online.REMATCH_STATUS).assertTextEquals("Ama has left")
        tag(TestTags.Online.REMATCH).assertDoesNotExist()
    }

    @Test
    fun `a quiet phone shows Reconnecting with Leave, then asks to keep waiting, play the computer or leave`() {
        val p = two()
        var homes = 0
        show { GameScreen(p.host, settings(), onHome = { homes += 1 }) }
        tag(TestTags.Online.RECONNECT_BANNER).assertDoesNotExist()
        p.guestTransport.isQuiet = true
        clock.advance(26.0)
        tick(p.hostLink)
        compose.waitForIdle()
        tag(TestTags.Online.RECONNECT_BANNER).assertTextEquals("Reconnecting to Kofi…")
        tag(TestTags.Online.LEAVE_RECONNECTING).assert(named("Leave the game")).assertHeightIsAtLeast(48.dp).assertWidthIsAtLeast(48.dp).performClick()
        tag(TestTags.Online.CONFIRM_NO).performClick()
        tag(TestTags.house(2)).performClick()
        assertEquals("no move while the other phone is away", 0, p.host.state.moveNumber)

        clock.advance(65.0)
        tick(p.hostLink)
        compose.waitForIdle()
        tag(TestTags.Online.GONE).assertTextEquals("Connection lost")
        tag(TestTags.Online.GONE_DETAIL).assertTextEquals("Still trying to reach Kofi. Your game is kept, even if you close the app.")
        tag(TestTags.Online.FINISH_COMPUTER).assertTextEquals("Play the computer").assertHeightIsAtLeast(48.dp)
        tag(TestTags.Online.LEAVE).assertTextEquals("Leave").assertHeightIsAtLeast(48.dp)
        tag(TestTags.Online.KEEP_WAITING).assertTextEquals("Keep waiting").assertHeightIsAtLeast(48.dp).performClick()
        tag(TestTags.Online.GONE).assertDoesNotExist()
        tag(TestTags.Online.RECONNECT_BANNER).assertIsDisplayed()

        // He is back.
        p.guestTransport.isQuiet = false
        tick(p.guestLink)
        compose.waitForIdle()
        tag(TestTags.Online.RECONNECT_BANNER).assertDoesNotExist()
        assertEquals(0, homes)
    }

    @Test
    fun `when the other player leaves the card says so, and Play the computer carries the game on`() {
        val p = two()
        var homes = 0
        show { GameScreen(p.host, settings(), onHome = { homes += 1 }) }
        p.guest.leaveNearbyGame()
        compose.waitForIdle()
        tag(TestTags.Online.GONE).assertTextEquals("Kofi left the game")
        tag(TestTags.Online.GONE_DETAIL).assertTextEquals("Carry on against the computer from here.")
        tag(TestTags.Online.KEEP_WAITING).assertDoesNotExist()
        tag(TestTags.Online.FINISH_COMPUTER).performClick()
        compose.waitForIdle()
        tag(TestTags.Online.GONE).assertDoesNotExist()
        assertTrue(p.host.mode is GameMode.VersusAI)
        tag(TestTags.UNDO).assertIsDisplayed()
        // An ordinary game now: it has the End game flag every ordinary game has, as on iOS.
        tag(TestTags.Online.END_GAME).assert(named("End game")).assertIsDisplayed()

        val q = two()
        compose.runOnUiThread { }
        q.host.leaveNearbyGame()
        assertTrue(q.guest.opponentLeft)
        assertEquals(0, homes)
    }

    @Test
    fun `Leave on the card says goodbye and goes Home`() {
        val p = two()
        var homes = 0
        show { GameScreen(p.guest, settings(), onHome = { homes += 1 }) }
        p.host.leaveNearbyGame()
        compose.waitForIdle()
        tag(TestTags.Online.GONE).assertTextEquals("Ama left the game")
        tag(TestTags.Online.LEAVE).performClick()
        assertEquals(1, homes)
        assertNull(p.guest.link)
    }

    // endregion
}
