package com.richardforjoe.oware

import android.content.Intent
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import com.richardforjoe.oware.ui.TestTags
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.GraphicsMode

/**
 * The twin of the iOS `LandscapeUITests`: the board and the menu must work sideways too. The
 * phone is turned after the app has started, as there. (The iOS tests also keep screenshots; the
 * JVM draws none, and the Maestro flow `rotation.yaml` keeps them from the emulator.)
 */
class WholeAppLandscapeTest : WholeApp() {
    private fun turnSideways() {
        RuntimeEnvironment.setQualifiers("w891dp-h411dp-land-xxhdpi")
        compose.waitForIdle()
        assertTrue("the screen is now wider than it is tall", onActivity { it.resources.configuration.screenWidthDp > it.resources.configuration.screenHeightDp })
    }

    /**
     * iOS `testBoardInLandscapeHasAllHousesAndBothStores`. The iPhone test starts in a game with
     * twelve seeds in each store (`--start-game --demo-stores=12`, for its screenshot); Android
     * has no such options, so this starts a game from Home.
     */
    @Test
    fun `the board on its side has every house and both stores`() {
        launch("resetState" to true, "fastAnimations" to true)
        openMore()
        tap(TestTags.PASS_PLAY)
        waitFor("house-A1")
        turnSideways()
        waitFor("house-A1", seconds = 5.0)
        for (notation in listOf("A1", "A6", "B1", "B6")) {
            assertTrue("house $notation missing in landscape", exists("house-$notation"))
            assertTrue("house $notation too small to tap in landscape", frame("house-$notation").width > 44.dp)
        }
        for (store in listOf("store-A", "store-B")) {
            assertTrue("$store missing in landscape", exists(store))
            assertTrue("$store collapsed in landscape", frame(store).height > 80.dp)
        }
        // The two rows sit inside the screen, one above the other.
        val a1 = frame("house-A1")
        val b6 = frame("house-B6")
        assertTrue("south row should be below the north row in landscape", (a1.top + a1.bottom) / 2 > (b6.top + b6.bottom) / 2)
        assertTrue("the south row is inside the screen", a1.bottom <= 411.dp)
    }

    /**
     * iOS `testMenuInLandscapeShowsTitleAndAllTiles`. On the iPhone the title and the four tiles
     * are all on the screen at once when it is turned. Android's Home is one column that scrolls,
     * so on its side the lower tiles are reached by scrolling: each is checked to be there, to be
     * tall enough, and to come onto the screen when scrolled to.
     */
    @Test
    fun `the menu on its side shows the title and every tile`() {
        launch("resetState" to true, "fastAnimations" to true)
        turnSideways()
        waitFor(TestTags.HOME_TITLE, seconds = 5.0)
        assertTrue("title scrolled off screen in landscape", isHittable(TestTags.HOME_TITLE))
        for (id in listOf(TestTags.PLAY_AI, TestTags.JOURNEY, TestTags.LEARN, TestTags.MORE)) {
            assertTrue("$id missing in landscape", exists(id))
            scrollTo(id)
            assertTrue("$id not visible in landscape", isHittable(id))
            assertTrue("$id shorter than 56 dp", frame(id).height >= 56.dp)
        }
    }

    /** iOS `testPortraitMenuScrollsOverThePinnedPhoto`. */
    @Test
    fun `the upright menu scrolls, and the title with it`() {
        launch("resetState" to true, "fastAnimations" to true)
        waitFor(TestTags.HOME_TITLE, seconds = 5.0)
        tap(TestTags.MORE)   // make the menu long enough to scroll
        val before = frame(TestTags.HOME_TITLE).top
        compose.onRoot().performTouchInput { swipeUp() }
        compose.waitForIdle()
        assertTrue("the title scrolls with the menu", frame(TestTags.HOME_TITLE).top < before)
    }
}

/**
 * The twin of the iOS `FeedbackUITests`: Home offers Feedback ("Rate Lelu Oware") and not Support
 * me, and Settings has no tip jar: nothing in the app can be bought.
 */
class WholeAppFeedbackTest : WholeApp() {
    /**
     * iOS `testHomeOffersFeedbackNotSupportMe`. On the iPhone the row is on Home as it opens; on
     * Android it is under More.
     */
    @Test
    fun `Home offers Feedback, not Support me`() {
        launch("resetState" to true, "fastAnimations" to true)
        waitFor(TestTags.HOME_TITLE)
        assertFalse("no tip jar on the home screen", exists("btn-support"))
        openMore()
        waitFor("btn-feedback", seconds = 10.0)
        assertFalse("nor under More", exists("btn-support"))
        // And it goes somewhere: a page is opened outside the app.
        tap("btn-feedback")
        val opened = onActivity { shadowOf(it).nextStartedActivity }
        assertEquals(Intent.ACTION_VIEW, opened.action)
        assertTrue(opened.dataString, !opened.dataString.isNullOrEmpty())
    }

    /** iOS `testSettingsHasNoTipJarOrGameCenter`. */
    @Test
    fun `Settings has no tip jar and no Game Center`() {
        launch("resetState" to true, "fastAnimations" to true)
        openMore()
        tap(TestTags.SETTINGS)
        waitFor("btn-settings-done")
        scrollTo("link-support")
        assertTrue("scrolled to the end of Settings", isHittable("link-support"))
        assertFalse("no tip jar in Settings", exists("btn-tip-jar"))
        assertFalse("no Game Center", exists("btn-game-center"))
    }
}

/**
 * The twin of the iOS `PrivacyConsentUITests`. Android collects no usage stats, so there is no
 * question to ask after the first game and no switch for it; the privacy policy and support are
 * reachable inside the app, as on iOS.
 */
class WholeAppPrivacyTest : WholeApp() {
    /** iOS `testSettingsLinkThePrivacyPolicyAndSupport`. */
    @Test
    fun `Settings links the privacy policy and support`() {
        launch(*clean)
        openMore()
        tap(TestTags.SETTINGS)
        waitFor("btn-settings-done")
        assertFalse("Android has no usage stats to switch on", exists("setting-usage-stats"))
        scrollTo("link-privacy")
        assertTrue("privacy policy reachable in the app", isHittable("link-privacy"))
        assertTrue(exists("link-support"))
        // And each opens its page.
        for ((link, address) in listOf("link-privacy" to "https://leluoware.com/lelu-oware/privacy", "link-support" to "https://leluoware.com/lelu-oware/support")) {
            tap(link)
            val opened = onActivity { shadowOf(it).nextStartedActivity }
            assertEquals(Intent.ACTION_VIEW, opened.action)
            assertEquals(address, opened.dataString)
        }
    }
}

/**
 * The twin of the iOS `AccessibilityAuditUITests`, which runs Apple's audit on the main screens.
 * Android has no such audit on the JVM, so this checks the two things it can, on the same
 * screens reached the way a player reaches them: everything that can be tapped says what it is,
 * and is at least 48 dp each way. Text is measured as a phone measures it (Robolectric's native
 * graphics), or a button would be as narrow as its made-up letters.
 */
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class WholeAppAccessibilityTest : WholeApp() {
    private val tappable = SemanticsMatcher("can be tapped") { SemanticsActions.OnClick in it.config && SemanticsProperties.Disabled !in it.config }

    /**
     * Found by this audit and not yet put right (the screens are not this test's to change): the
     * boxes to type a name and a code in. Each is drawn 52 dp tall, but only the line of text
     * inside it (about 23 dp) takes the tap. Take them off this list when the whole box does.
     */
    private val knownTooSmall = setOf(TestTags.Online.NAME_FIELD, TestTags.Online.CODE_FIELD)

    private fun audit(screen: String) {
        compose.waitForIdle()
        val nodes = compose.onAllNodes(tappable).fetchSemanticsNodes()
        assertTrue("nothing to tap on $screen", nodes.isNotEmpty())
        for (node in nodes) {
            val id = node.config.getOrNull(SemanticsProperties.TestTag) ?: "(no identifier)"
            val said = node.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() + node.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text }
            assertTrue("$screen: $id says nothing to a screen reader", said.any { it.isNotBlank() })
            val size = with(node.layoutInfo.density) { node.size.width.toDp() to node.size.height.toDp() }
            if (id in knownTooSmall) {
                assertTrue("$screen: $id is no longer too small: take it off the list", size.second < 48.dp)
                continue
            }
            assertTrue("$screen: $id is ${size.first} by ${size.second}, smaller than 48 dp", size.first >= 48.dp && size.second >= 48.dp)
        }
    }

    /** iOS `testHome`. */
    @Test
    fun `Home, and Home with More open`() {
        launch(*clean)
        waitFor(TestTags.HOME_TITLE)
        audit("Home")
        tap(TestTags.LEVEL)
        openMore()
        audit("Home with More open")
    }

    /** iOS `testGame`. */
    @Test
    fun `a game against the computer, and one for two players`() {
        launch(*clean)
        tap(TestTags.PLAY_AI)
        waitFor("house-A1")
        audit("the game")
        tap(TestTags.MODE_TITLE_BUTTON)
        audit("the game with the levels open")
        tap(TestTags.HOME)
        openMore()
        tap(TestTags.PASS_PLAY)
        waitFor("house-A1")
        audit("Pass & Play")
    }

    /** iOS `testSettingsAndTipJar`, less the tip jar. */
    @Test
    fun `Settings`() {
        launch(*clean)
        openMore()
        tap(TestTags.SETTINGS)
        waitFor("btn-settings-done")
        audit("Settings")
    }

    /** iOS `testRiddlesJourneyAndRules`, and the screens behind them. */
    @Test
    fun `riddles, the Journey, the rules and the lesson`() {
        launch(*clean)
        tap(TestTags.PUZZLES)
        waitFor("puzzles-title")
        audit("the riddles")
        tap("btn-daily")
        waitFor("puzzle-goal")
        audit("a riddle")
        tap(TestTags.BACK)
        tap(TestTags.BACK)
        tap(TestTags.JOURNEY)
        waitFor("journey-title")
        audit("the Journey")
        tap(TestTags.BACK)
        openMore()
        tap(TestTags.HERITAGE)
        waitFor("heritage-text")
        audit("the rules")
        tap(TestTags.BACK)
        tap(TestTags.LEARN)
        waitFor("lesson-prompt")
        audit("the lesson")
    }

    /** Not on iOS's list (its audit predates online play): the lobby and the Ready screen. */
    @Test
    fun `Play online`() {
        launch(*clean, "onlineDemo" to true)
        openMore()
        tap(TestTags.Online.OPEN)
        waitFor(TestTags.Online.TITLE)
        tap(TestTags.Online.JOIN_WITH_CODE)
        audit("Play online")
        tap(TestTags.Online.START)
        waitFor(TestTags.Online.READY)
        audit("Ready to play")
    }
}
