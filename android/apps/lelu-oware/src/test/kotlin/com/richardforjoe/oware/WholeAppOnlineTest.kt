package com.richardforjoe.oware

import androidx.compose.ui.test.performTextInput
import com.richardforjoe.oware.ui.TestTags
import com.richardforjoe.oware.ui.TestTags.Online
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The twin of the iOS `OnlineUITests`: play online against the demo player (`onlineDemo`), a
 * relay and a second phone inside the app, over the same transport, room messages and relay
 * messages as two real phones. Nothing leaves the machine. The same steps and checks as the iOS
 * tests, through the real `MainActivity`; each test names the one it matches.
 */
class WholeAppOnlineTest : WholeApp() {
    private val demo = clean + ("onlineDemo" to true)

    /** The iOS `openOnline()`. */
    private fun openOnline(vararg options: Pair<String, Any> = demo) {
        launch(*options)
        waitFor(TestTags.MORE)
        if (!exists(Online.OPEN)) tap(TestTags.MORE)
        waitFor(Online.OPEN)
        tap(Online.OPEN)
        waitFor(Online.TITLE)
        assertEquals("Play online", text(Online.TITLE))
    }

    private fun waitForAmaReady() = wait("for Ama's Ready to show here") { label(Online.PLAYER_OTHER) == "Ama, red side, Ready" }

    /** iOS `startAGameWithAma()`: invite, Ama joins, both Ready: the game is on and it is your turn. */
    private fun startAGameWithAma(vararg options: Pair<String, Any> = demo) {
        openOnline(*options)
        tap(Online.START)
        waitFor(Online.READY)
        waitForAmaReady()
        tap(Online.READY)
        waitFor(TestTags.TURN_INDICATOR)
        waitForTurn("Your turn")
    }

    /** iOS `play()`: sows your first house with seeds and waits until the turn has passed. */
    private fun play() {
        val house = (1..6).map { "house-A$it" }.firstOrNull { value(it) != "0 seeds" } ?: throw AssertionError("no seeds to sow")
        tap(house)
        wait("for the turn to pass to Ama") { text(TestTags.TURN_INDICATOR) != "Your turn" }
    }

    /** iOS `testStartAGameShareTheCodeAndPlay`. */
    @Test
    fun `start a game, share the code, and play`() {
        openOnline()
        assertFalse("no games nearby to look for online", exists("btn-look-nearby"))
        assertEquals("Invite a friend", label(Online.START))
        // The link is the way in; a code is the fallback, one tap away.
        assertFalse("the code box stays out of the way", exists(Online.CODE_FIELD))
        tap(Online.JOIN_WITH_CODE)
        waitFor(Online.CODE_FIELD)
        assertTrue("a pasted invitation is taken too", exists(Online.PASTE))
        tap(Online.START)

        // The code and Share show until Ama's phone joins (a second and a half).
        if (runCatching { waitFor(Online.CODE, seconds = 5.0) }.isSuccess && exists(Online.CODE)) {
            assertEquals("read out letter by letter", "Your code: K 7 M 2 Q D", label(Online.CODE))
            assertTrue("the invitation can be sent", exists(Online.SHARE) || exists(Online.READY))
            assertFalse("no QR code: the link does the job", exists("online-qr"))
        }
        waitFor(Online.READY)
        assertTrue(label(Online.PLAYER_OTHER), label(Online.PLAYER_OTHER).startsWith("Ama, red side"))
        waitForAmaReady()
        tap(Online.READY)

        waitFor(TestTags.TURN_INDICATOR)
        waitForTurn("Your turn")
        play()
        // Her move comes back through the relay: the turn passed to her, then returns.
        waitForTurn("Your turn")
    }

    /**
     * iOS `testNamNamRelaySowingIsPlayedOutOnline`: Nam-Nam online, on the real board at real
     * speed. The first move (A1) lands its last seed in a house with seeds, so it is scooped up
     * and sown on, four times, before the turn passes. The board must end where the rules say,
     * not where the first lap stopped.
     */
    @Test
    fun `Nam-Nam's sowing on is played out online`() {
        openOnline("resetState" to true, "rules" to "namnam", "onlineDemo" to true, noRelay)
        tap(Online.START)
        waitFor(Online.READY)
        assertTrue(text(Online.GAME_NOTE), text(Online.GAME_NOTE).startsWith("Nam-Nam"))
        assertTrue("the Ready screen says what Nam-Nam does", text(Online.RULES_HINT).contains("sow on"))
        waitForAmaReady()
        tap(Online.READY)
        waitFor(TestTags.TURN_INDICATOR)
        waitForTurn("Your turn")

        tap("house-A1")
        // Four seeds, then four relay laps. Where Nam-Nam leaves the board after A1 from the opening
        // (the engine's own answer; a single lap, as in Abapa, would leave A1 empty and A2 to A5
        // with five each).
        val expected = mapOf("A1" to 2, "A2" to 7, "A3" to 1, "A4" to 6, "A5" to 1, "A6" to 6, "B1" to 6, "B2" to 6, "B3" to 0)
        // On iOS the turn line changes when the last lap ends, and the test reads the board then.
        // On Android the line changes the moment the house is tapped, while the seeds are still
        // being sown (the same difference as `WholeAppHomeTest`'s ignored test), so this watches the
        // board itself come to that position. Ama's reply is shown only after it.
        wait("for the turn to pass", seconds = 60.0) { text(TestTags.TURN_INDICATOR) != "Your turn" }
        fun board() = expected.keys.sorted().associateWith { value("house-$it") }
        val wanted = expected.toSortedMap().mapValues { "${it.value} seeds" }
        var last = board()
        try {
            wait("for the last lap to end", seconds = 60.0) { board().also { last = it } == wanted }
        } catch (_: AssertionError) {
            assertEquals("the board never came to where Nam-Nam leaves it", wanted, last)
        }
    }

    /** iOS `testJoinIsOfferedOnlyForSomethingThatCouldBeACode`. */
    @Test
    fun `Join is offered only for something that could be a code`() {
        openOnline()
        tap(Online.JOIN_WITH_CODE)
        assertFalse(isEnabled(Online.JOIN))
        tag(Online.CODE_FIELD).performTextInput("K7M2Q")
        compose.waitForIdle()
        assertFalse("five characters", isEnabled(Online.JOIN))
        tag(Online.CODE_FIELD).performTextInput("D")
        compose.waitForIdle()
        assertTrue(isEnabled(Online.JOIN))
    }

    /** iOS `testAWrongCodeSaysSo`: a code nobody has gets a plain message, and Back to try again. */
    @Test
    fun `a wrong code says so`() {
        openOnline()
        tap(Online.JOIN_WITH_CODE)
        tag(Online.CODE_FIELD).performTextInput("ZZZZZZ")
        tap(Online.JOIN)
        waitFor(Online.REFUSED, seconds = 10.0)
        assertTrue(text(Online.REFUSED), text(Online.REFUSED).startsWith("No game has that code"))
        tap(Online.CANCEL)
        waitFor(Online.START, seconds = 5.0)
    }

    /**
     * iOS `testPlayOnlineLeadsMoreAndATestBuildsSwitchTakesItOff`, its first half: Play online is
     * on Home for everyone, first under More, with nothing passed in at launch. The second half
     * (a test build's switch in Settings that takes it off) has no twin: Android has no such
     * switch.
     */
    @Test
    fun `Play online leads the More list`() {
        launch("resetState" to true, "fastAnimations" to true)
        waitFor(TestTags.MORE)
        if (!exists(Online.OPEN)) tap(TestTags.MORE)
        waitFor(Online.OPEN)
        waitFor(TestTags.PASS_PLAY)
        assertTrue("Play online comes first", frame(Online.OPEN).top < frame(TestTags.PASS_PLAY).top)
        tap(TestTags.SETTINGS)
        waitFor("btn-settings-done")
        assertFalse("Android has no switch for online play", exists("setting-online-play"))
    }

    /**
     * iOS `testPlayOnlineSaysWhenTheRelayIsDown`: the relay cannot be reached as the app opens.
     * Play online is still listed, says so, and does not open. (iOS has `--relay-down`; here the
     * app is pointed at an address on this machine that nothing answers at.)
     */
    @Test
    fun `Play online says when the relay is down`() {
        launch("resetState" to true, "fastAnimations" to true, noRelay)
        waitFor(TestTags.MORE)
        if (!exists(Online.OPEN)) tap(TestTags.MORE)
        waitFor(Online.OPEN)
        wait("for Play online to say it can't be reached") { label(Online.OPEN).contains("can't be reached") }
        tap(Online.OPEN)
        pass(3.0)
        assertFalse("it does not open", exists(Online.TITLE))
        assertTrue(exists(Online.OPEN))
    }

    /**
     * iOS `testAGameIsStillThereAfterTheAppIsClosed`: the app is closed in the middle of a game
     * and opened again. Home offers the game, Rejoin goes back to the same board, and play
     * carries on. Then Leave game takes the card away.
     */
    @Test
    fun `a game is still there after the app is closed`() {
        startAGameWithAma()
        play()
        waitForTurn("Your turn")
        assertEquals("A1 was sown", "0 seeds", value("house-A1"))
        terminate()

        // Opened again from the icon: nothing is reset.
        val again = arrayOf<Pair<String, Any>>("fastAnimations" to true, "rules" to "abapa", "onlineDemo" to true)
        launch(*again)
        waitFor(Online.REJOIN, seconds = 10.0)
        assertTrue(label(Online.REJOIN), label(Online.REJOIN).contains("Your game with Ama"))
        assertTrue(exists(Online.LEAVE_SAVED))
        tap(Online.REJOIN)

        waitFor(TestTags.TURN_INDICATOR, seconds = 15.0)
        assertEquals("the game as it was, not a new one", "0 seeds", value("house-A1"))
        waitForTurn("Your turn")
        play()
        waitForTurn("Your turn")   // Ama is there and answers

        // Closed again, and this time the game is left for good.
        terminate()
        launch(*again)
        waitFor(Online.REJOIN, seconds = 10.0)
        tap(Online.LEAVE_SAVED)
        // Asked first: the question's own Leave game, not the one on the card.
        waitFor(Online.CONFIRM_YES, seconds = 5.0)
        assertEquals("Leave game", label(Online.CONFIRM_YES))
        tap(Online.CONFIRM_YES)
        waitUntilGone(Online.REJOIN, seconds = 5.0)
        terminate()
        launch(*again)
        waitFor(TestTags.MORE, seconds = 10.0)
        assertFalse("and it stays gone", exists(Online.REJOIN))
    }

    /**
     * iOS `testSomeonePlayedIsListedAndPlayAgainAsksThem`: after a game with Ama she is under
     * Recent players, and Play again asks her to a new game with no link sent. Remove takes her
     * off the list. (Not on Android: the "invitations" switch, since this phone cannot be asked
     * yet; and Remove is a button of its own here, where iOS has it in a menu.)
     */
    @Test
    fun `someone played is listed, and Play again asks them`() {
        openOnline()
        assertTrue("nobody played yet", exists(Online.RECENT_EMPTY))
        tap(Online.START)
        waitFor(Online.READY)
        tap(Online.READY)
        waitFor(TestTags.TURN_INDICATOR, seconds = 15.0)
        waitForTurn("Your turn")
        terminate()

        // Opened again: the game is left, and Ama is remembered.
        launch("fastAnimations" to true, "rules" to "abapa", "onlineDemo" to true)
        waitFor(Online.LEAVE_SAVED, seconds = 10.0)
        tap(Online.LEAVE_SAVED)
        waitFor(Online.CONFIRM_YES, seconds = 5.0)
        tap(Online.CONFIRM_YES)
        waitUntilGone(Online.LEAVE_SAVED, seconds = 5.0)

        if (!exists(Online.OPEN)) tap(TestTags.MORE)
        waitFor(Online.OPEN)
        tap(Online.OPEN)
        val again = Online.playAgain("Ama")
        waitFor(again, seconds = 5.0)
        assertEquals("Play Ama again", label(again))
        assertFalse(exists(Online.RECENT_EMPTY))
        tap(again)
        waitFor(Online.READY, seconds = 15.0)
        assertTrue(label(Online.PLAYER_OTHER), label(Online.PLAYER_OTHER).startsWith("Ama, red side"))

        // Back out, and take her off the list.
        tap(Online.CANCEL)
        val remove = Online.recentRemove("Ama")
        waitFor(remove, seconds = 5.0)
        tap(remove)
        waitUntilGone(again, seconds = 5.0)
        assertTrue(exists(Online.RECENT_EMPTY))
    }

    /**
     * iOS `testNotNowToARematchAndAskingLater`: Ama asks for a rematch. You see who asked, and can
     * say Not now. She does not ask again; you may ask later, and then the next game starts.
     */
    @Test
    fun `Not now to a rematch, and asking later`() {
        startAGameWithAma(*demo, "demoResignAfter" to 1)
        play()
        waitForTurn("Your turn")
        play()   // Ama resigns on her second turn

        waitFor(TestTags.GAME_OVER_TITLE, seconds = 15.0)
        waitFor(Online.REMATCH_REQUEST, seconds = 10.0)
        assertEquals("Ama wants a rematch", text(Online.REMATCH_REQUEST))
        assertTrue(exists(Online.REMATCH))
        assertEquals("Not now", label(Online.REMATCH_NOT_NOW))
        tap(Online.REMATCH_NOT_NOW)

        waitUntilGone(Online.REMATCH_REQUEST, seconds = 5.0)
        assertFalse("nothing left to answer", exists(Online.REMATCH_NOT_NOW))
        // Longer than she takes to think: she does not ask again, and no game starts by itself.
        pass(4.0)
        assertFalse("Ama asked again after Not now", exists(Online.REMATCH_REQUEST))
        assertTrue("the finished game is still showing", exists(TestTags.GAME_OVER_TITLE))

        assertTrue("you may ask later", exists(Online.REMATCH))
        tap(Online.REMATCH)
        waitUntilGone(TestTags.GAME_OVER_TITLE, seconds = 10.0)
    }
}
