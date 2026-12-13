package com.richardforjoe.oware

import android.content.Intent
import android.os.Looper
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpRect
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.richardforjoe.oware.game.online.OnlineApp
import com.richardforjoe.oware.game.online.OnlineNetwork
import com.richardforjoe.oware.ui.TestTags
import java.time.Duration
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * The whole app on the JVM (Robolectric): the real `MainActivity`, started with the options a
 * test passes on a phone (intent extras, `LaunchOptions`) and driven by identifier, as the iOS
 * UI tests drive the iPhone app (`ios/apps/lelu-oware/OwareUITests`). Each class that extends this is
 * the twin of one of those files.
 *
 * | iOS file | Android twin |
 * |---|---|
 * | `HomeScreenUITests` | `WholeAppHomeTest` |
 * | `OnlineUITests` | `WholeAppOnlineTest` |
 * | `LandscapeUITests` | `WholeAppLandscapeTest` |
 * | `FeedbackUITests` | `WholeAppFeedbackTest` |
 * | `PrivacyConsentUITests` | `WholeAppPrivacyTest` |
 * | `AccessibilityAuditUITests` | `WholeAppAccessibilityTest` |
 * | `LaunchTimeUITests` | not on the JVM, where a launch takes no time worth measuring: `ios/apps/lelu-oware/.maestro/launch-time-android.sh` on the emulator |
 *
 * iOS UI tests with no twin, and why:
 * - `HomeScreenUITests.testTipJarOpensFromSettingsAndUnlocksNothing`, and all of
 *   `SupportMeUITests`: Android has no tips.
 * - `HomeScreenUITests.testTappingTheRiddleLineShowsTheWholeRiddle`: the iPhone opens a card
 *   with the riddle explained at length (`btn-riddle-info`). Android shows the riddle's one line
 *   and has no longer text.
 * - `PrivacyConsentUITests.testUsageStatsAreAskedOnceAfterTheFirstGame`: Android collects no
 *   usage stats, so nothing is asked.
 * - `OnlineUITests.testPlayOnlineLeadsMoreAndATestBuildsSwitchTakesItOff`, the second half:
 *   Android has no switch that takes Play online off.
 * - `NearbyUITests`, `NearbyAccessUITests`, `NearbyOnUITests`: nearby play is not on Android.
 * - `OnlineFilmUITests`: films a video; not a test.
 *
 * What a test may rely on:
 * - Every test has the app's folder to itself (Robolectric gives each test a new one), so tests
 *   pass in any order.
 * - [terminate] is the app being closed for good: the screen goes, and with it everything the
 *   process held (the one `OnlineApp`), as when Android ends the process. [launch] after it reads
 *   what was saved, as a start from the icon does.
 * - Time: what the app waits for with the phone's own clock (the demo player's two seconds of
 *   thought) is not waited for in real time; [wait] moves that clock on.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
abstract class WholeApp {
    private companion object {
        const val TICK_MS = 20L
    }

    @get:Rule
    val compose = createEmptyComposeRule()

    private var scenario: ActivityScenario<MainActivity>? = null

    // region Starting and closing the app

    /** The options every iOS UI test starts with: `--reset-state --fast-animations --rules=abapa`. */
    protected val clean = arrayOf<Pair<String, Any>>("resetState" to true, "fastAnimations" to true, "rules" to "abapa")

    /**
     * A relay address nothing answers at, on this machine. A launch at real speed (no
     * `fastAnimations`) asks the relay whether online play is there; a test must not ask the
     * real one.
     */
    protected val noRelay: Pair<String, Any> = "relayURL" to "ws://127.0.0.1:9"

    /** Starts the app as `adb shell am start` with these extras does. Values are text or true/false, as Maestro and Appium pass them. */
    protected fun launch(vararg options: Pair<String, Any>) {
        check(scenario == null) { "the app is already open: terminate() first" }
        val intent = Intent(ApplicationProvider.getApplicationContext(), MainActivity::class.java)
        for ((name, value) in options) {
            when (value) {
                is Boolean -> intent.putExtra(name, value)
                is Int -> intent.putExtra(name, value)
                else -> intent.putExtra(name, value.toString())
            }
        }
        scenario = ActivityScenario.launch(intent)
        compose.waitForIdle()
    }

    /** The app closed for good, as when it is swiped away and Android ends its process. */
    protected fun terminate() {
        scenario?.close()
        scenario = null
        forgetTheProcess()
    }

    protected fun <T> onActivity(block: (MainActivity) -> T): T {
        var result: Result<T>? = null
        checkNotNull(scenario) { "the app is not open" }.onActivity { result = runCatching { block(it) } }
        return result!!.getOrThrow()
    }

    /**
     * What dies with the process: the one `OnlineApp` (its connections, and the demo player). It
     * is private to the app, which has no reason to end it itself, so the test reaches in.
     */
    private fun forgetTheProcess() {
        val made = OnlineApp::class.java.getDeclaredField("made").apply { isAccessible = true }
        val app = made.get(null) as OnlineApp? ?: return
        val network = OnlineApp::class.java.getDeclaredField("network").apply { isAccessible = true }.get(app) as OnlineNetwork
        network.abandon()
        network.shutDown()
        app.scope.cancel()
        made.set(null, null)
        shadowOf(Looper.getMainLooper()).idle()
    }

    @After
    fun closeTheApp() = terminate()

    // endregion
    // region Finding things, as XCUITest does

    protected fun tag(id: String): SemanticsNodeInteraction = compose.onNodeWithTag(id)

    /** `element.exists`. */
    protected fun exists(id: String): Boolean = compose.onAllNodes(hasTestTag(id)).fetchSemanticsNodes().isNotEmpty()

    protected fun exists(matcher: SemanticsMatcher): Boolean = compose.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty()

    private fun node(id: String): SemanticsNode = tag(id).fetchSemanticsNode()

    /** What is written on it. */
    protected fun text(id: String): String = node(id).config.getOrNull(SemanticsProperties.Text)?.joinToString(" ") { it.text } ?: ""

    /** `element.label`: what a screen reader says it is. On Android the content description, or else what is written on it. */
    protected fun label(id: String): String =
        node(id).config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString(" ")?.takeIf { it.isNotEmpty() } ?: text(id)

    /** `element.value`: "4 seeds" for a house. On Android the state description. */
    /**
     * What a control holds: a board says "Sowing" or "Still" as its state; a house or a store says
     * its seeds at the end of its name ("House A1, 4 seeds"), which is what Appium reads too.
     */
    protected fun value(id: String): String = node(id).config.let { config ->
        config.getOrNull(SemanticsProperties.StateDescription)
            ?: config.getOrNull(SemanticsProperties.ContentDescription)?.lastOrNull()?.substringAfterLast(", ")
            ?: ""
    }

    protected fun seeds(id: String): Int = value(id).substringBefore(" ").toInt()

    /** `element.isEnabled`. */
    protected fun isEnabled(id: String): Boolean = node(id).config.let { SemanticsProperties.Disabled !in it && SemanticsActions.OnClick in it }

    /** `element.isHittable`: on the screen where a finger can reach it. */
    protected fun isHittable(id: String): Boolean = exists(id) && runCatching { tag(id).assertIsDisplayed() }.isSuccess

    /** `element.frame`, in dp. */
    protected fun frame(id: String): DpRect {
        val node = node(id)
        val density: Density = node.layoutInfo.density
        return with(density) { node.boundsInRoot.let { DpRect(it.left.toDp(), it.top.toDp(), it.right.toDp(), it.bottom.toDp()) } }
    }

    /** `element.tap()`: XCUITest scrolls to what it taps, so this does. */
    protected fun tap(id: String) {
        runCatching { tag(id).performScrollTo() }
        tag(id).performClick()
        compose.waitForIdle()
    }

    /** Brings it onto the screen, as a finger would by scrolling. */
    protected fun scrollTo(id: String) {
        tag(id).performScrollTo()
        compose.waitForIdle()
    }

    // endregion
    // region Waiting

    /**
     * The app's time moves on by a fiftieth of a second: the screen's clock (the board's pauses
     * between seeds) and the phone's (the demo player's pauses) together. Threads off the main
     * one (the computer thinking, the relay's connections) get a moment of real time.
     */
    private fun tick() {
        compose.mainClock.advanceTimeBy(TICK_MS)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(TICK_MS))
        Thread.sleep(2)
    }

    /**
     * Time stands still except where `block` moves it on with [tick], so that everything read
     * between two ticks is one moment of the screen (reading a node otherwise lets the screen's
     * clock run on, and two houses read one after the other would be from different moments).
     */
    private fun <T> steppingTime(block: () -> T): T {
        val before = compose.mainClock.autoAdvance
        compose.mainClock.autoAdvance = false
        try {
            return block()
        } finally {
            compose.mainClock.autoAdvance = before
        }
    }

    /** `XCTWaiter`: waits until `condition` holds, the app's time moving on meanwhile. `seconds` is real time. */
    protected fun wait(what: String, seconds: Double = 20.0, condition: () -> Boolean) {
        compose.waitForIdle()
        steppingTime {
            val end = System.nanoTime() + (seconds * 1e9).toLong()
            while (!condition()) {
                if (System.nanoTime() > end) throw AssertionError("timed out waiting: $what")
                tick()
            }
        }
        compose.waitForIdle()
    }

    /** `waitForExistence`. */
    protected fun waitFor(id: String, seconds: Double = 20.0) = wait("for $id", seconds) { exists(id) }

    /** `waitForNonExistence`. */
    protected fun waitUntilGone(id: String, seconds: Double = 20.0) = wait("for $id to go", seconds) { !exists(id) }

    /** Lets the app run for this long by its own clocks, to see that something does not happen. */
    protected fun pass(seconds: Double) {
        steppingTime { repeat((seconds * 1000 / TICK_MS).toInt()) { tick() } }
        compose.waitForIdle()
    }

    protected fun waitForTurn(text: String, seconds: Double = 20.0) =
        wait("for the turn line to read \"$text\"", seconds) { exists(TestTags.TURN_INDICATOR) && text(TestTags.TURN_INDICATOR) == text }

    // endregion
    // region Steps the iOS tests share

    /** The iOS `openMore()`: Home shows one thing to do; the rest is behind More. */
    protected fun openMore() {
        waitFor(TestTags.MORE)
        if (!exists(TestTags.SETTINGS)) tap(TestTags.MORE)
        assertTrue("More did not open", exists(TestTags.SETTINGS))
    }

    // endregion
}
