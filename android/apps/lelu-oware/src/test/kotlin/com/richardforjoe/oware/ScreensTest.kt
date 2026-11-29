package com.richardforjoe.oware

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import com.richardforjoe.oware.ai.Difficulty
import com.richardforjoe.oware.engine.OwareMatch
import com.richardforjoe.oware.engine.RuleSet
import com.richardforjoe.oware.game.AppSettings
import com.richardforjoe.oware.game.GameMode
import com.richardforjoe.oware.game.GameSession
import com.richardforjoe.oware.game.SavedGame
import com.richardforjoe.oware.ui.GameScreen
import com.richardforjoe.oware.ui.HomeScreen
import com.richardforjoe.oware.ui.SettingsScreen
import com.richardforjoe.oware.ui.TestTags
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The screens themselves, drawn and tapped on the JVM (Robolectric), with the identifiers,
 * names and values the end-to-end tests and TalkBack rely on. A phone upright; `LargeTextTest`
 * repeats the essentials at the largest text size.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
open class ScreensTest {
    @get:Rule
    val compose = createComposeRule()

    private fun settings(test: Boolean = true) = AppSettings(Files.createTempDirectory("lelu-oware-screens").toFile(), testMode = test)

    private fun state(description: String) = SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, description)
    private fun named(description: String) = SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf(description))

    // region Home

    @Test
    fun `Home offers Play against the chosen level, the levels, and under More two players and Settings`() {
        val chosen = mutableListOf<Difficulty>()
        var played = 0
        var passed = 0
        var opened = 0
        val settings = settings()
        compose.setContent {
            HomeScreen(
                settings.variant, settings.difficulty, continueTitle = null, versionLine = "Test build",
                onContinue = {}, onPlayComputer = { played += 1 }, onPassPlay = { passed += 1 }, onSettings = { opened += 1 },
                onDifficulty = { chosen += it; settings.chooseDifficulty(it) },
            )
        }
        compose.onNodeWithTag(TestTags.HOME_TITLE).assertTextEquals("Lelu Oware")
        compose.onNodeWithTag(TestTags.PLAY_AI).assertIsDisplayed().assertHeightIsAtLeast(48.dp)
        compose.onNodeWithTag(TestTags.CONTINUE).assertDoesNotExist()
        compose.onNodeWithTag(TestTags.PASS_PLAY).assertDoesNotExist()

        compose.onNodeWithTag(TestTags.LEVEL).assert(named("Opponent level, Novice")).performClick()
        compose.onNodeWithTag(TestTags.level("Novice")).assertIsSelected().assertHeightIsAtLeast(48.dp)
        compose.onNodeWithTag(TestTags.level("Strategist")).performClick()
        assertEquals(listOf(Difficulty.Strong), chosen)
        compose.onNodeWithTag(TestTags.LEVEL).assert(named("Opponent level, Strategist"))
        compose.onNodeWithTag(TestTags.level("Novice")).assertDoesNotExist()

        compose.onNodeWithTag(TestTags.PLAY_AI).performClick()
        compose.onNodeWithTag(TestTags.MORE).performScrollTo().performClick()
        compose.onNodeWithTag(TestTags.PASS_PLAY).performScrollTo().performClick()
        compose.onNodeWithTag(TestTags.SETTINGS).performScrollTo().performClick()
        assertEquals(listOf(1, 1, 1), listOf(played, passed, opened))
    }

    @Test
    fun `Home with a game to go back to leads with Continue and says which game`() {
        var continued = 0
        compose.setContent {
            HomeScreen(
                RuleSet.Variant.Abapa, Difficulty.Beginner, continueTitle = "vs Novice", versionLine = "Test build",
                onContinue = { continued += 1 }, onPlayComputer = {}, onPassPlay = {}, onSettings = {}, onDifficulty = {},
            )
        }
        compose.onNodeWithTag(TestTags.CONTINUE).assertIsDisplayed().performClick()
        compose.onNodeWithTag(TestTags.PLAY_AI).assertIsDisplayed()
        assertEquals(1, continued)
    }

    // endregion
    // region The game

    @Test
    fun `two players take turns, and every house and store says its name and its seeds`() {
        val session = GameSession(RuleSet.abapa)
        compose.setContent { GameScreen(session, settings(), onHome = {}) }
        compose.onNodeWithTag(TestTags.TURN_INDICATOR).assertTextEquals("A to move")
        compose.onNodeWithTag(TestTags.BOARD).assert(state("Still"))
        for (house in 0 until 12) {
            val name = "House ${if (house < 6) "A" else "B"}${house % 6 + 1}"
            compose.onNodeWithTag(TestTags.house(house)).assert(named("$name, 4 seeds"))
                .assertHeightIsAtLeast(48.dp).assertWidthIsAtLeast(48.dp)
        }
        compose.onNodeWithTag(TestTags.store("A")).assert(named("Store A, 0 seeds"))
        compose.onNodeWithTag(TestTags.UNDO).assertIsNotEnabled()

        compose.onNodeWithTag(TestTags.house(0)).performClick()
        compose.onNodeWithTag(TestTags.TURN_INDICATOR).assertTextEquals("B to move")
        compose.onNodeWithTag(TestTags.house(0)).assert(named("House A1, 0 seeds"))
        compose.onNodeWithTag(TestTags.house(1)).assert(named("House A2, 5 seeds"))

        // A house that is not yours says why, and nothing moves.
        compose.onNodeWithTag(TestTags.house(1)).performClick()
        compose.onNodeWithTag(TestTags.HINT).assertTextEquals("Not your house")
        compose.onNodeWithTag(TestTags.TURN_INDICATOR).assertTextEquals("B to move")

        compose.onNodeWithTag(TestTags.UNDO).assertHeightIsAtLeast(48.dp).performClick()
        compose.onNodeWithTag(TestTags.TURN_INDICATOR).assertTextEquals("A to move")
        compose.onNodeWithTag(TestTags.house(0)).assert(named("House A1, 4 seeds"))
    }

    @Test
    fun `against the computer you move, it replies, and the strip opens the levels`() {
        val session = GameSession(SavedGame(OwareMatch(rules = RuleSet.abapa), GameMode.VersusAI(Difficulty.Learner), 5uL))
        compose.setContent { GameScreen(session, settings(), onHome = {}) }
        compose.onNodeWithTag(TestTags.TURN_INDICATOR).assertTextEquals("Your move")
        compose.onNodeWithTag(TestTags.house(2)).performClick()
        // Let the screen take in your move (the computer's turn starts from there), then wait for its reply.
        compose.waitForIdle()
        compose.waitUntil(60_000) { session.match.houses.size == 2 && !session.isThinking }
        compose.onNodeWithTag(TestTags.TURN_INDICATOR).assertTextEquals("Your move")
        assertTrue(session.humanToMove)

        compose.onNodeWithTag(TestTags.MODE_TITLE_BUTTON).assert(named("Opponent level, vs Intermediate. Tap to change")).performClick()
        compose.onNodeWithTag(TestTags.gameLevel("Intermediate")).assertIsSelected()
        compose.onNodeWithTag(TestTags.gameLevel("Grandmaster")).performClick()
        compose.onNodeWithTag(TestTags.HINT).assertTextEquals("Now playing against Grandmaster")
        assertEquals("vs Grandmaster", session.mode.title)

        // Undo takes back the computer's reply with your move.
        compose.onNodeWithTag(TestTags.UNDO).performClick()
        assertEquals(0, session.match.houses.size)
    }

    @Test
    fun `a hint lights a house you can play`() {
        val session = GameSession(SavedGame(OwareMatch(rules = RuleSet.abapa), GameMode.VersusAI(Difficulty.Beginner), 5uL))
        compose.setContent { GameScreen(session, settings(), onHome = {}) }
        compose.onNodeWithTag(TestTags.HINT_BUTTON).assertHeightIsAtLeast(48.dp).performClick()
        compose.waitUntil(60_000) { session.hintHouse != null }
        assertTrue(session.state.legalMoves().any { it.absoluteIndex == session.hintHouse })
    }

    @Test
    fun `a finished game shows who won, the score, Play again and Home`() {
        val session = GameSession(RuleSet(repetitionLimit = 2))
        var home = 0
        compose.setContent { GameScreen(session, settings(), onHome = { home += 1 }) }
        val random = kotlin.random.Random(3)
        while (!session.state.isOver) {
            val legal = session.state.legalMoves()
            compose.runOnIdle { session.play(legal[random.nextInt(legal.size)].absoluteIndex) }
        }
        compose.onNodeWithTag(TestTags.GAME_OVER_TITLE).assertTextEquals(session.gameOverTitle!!)
        compose.onNodeWithTag(TestTags.GAME_OVER_SCORE).assertTextEquals(session.gameOverScore)
        compose.onNodeWithTag(TestTags.HOME_OVERLAY).performClick()
        assertEquals(1, home)
        compose.onNodeWithTag(TestTags.PLAY_AGAIN).performClick()
        compose.onNodeWithTag(TestTags.GAME_OVER_TITLE).assertDoesNotExist()
        compose.onNodeWithTag(TestTags.TURN_INDICATOR).assertTextEquals("B to move")
    }

    @Test
    fun `under Nam-Nam the game says the round and who holds how many houses`() {
        val session = GameSession(RuleSet.namNam)
        compose.setContent { GameScreen(session, settings(), onHome = {}) }
        compose.onNodeWithTag(TestTags.HINT).assertTextEquals("Round 1 · A holds 6, B holds 6")
    }

    // endregion
    // region Settings

    @Test
    fun `Settings shows each choice as it is and changes it when tapped`() {
        val settings = settings(test = false)
        var closed = 0
        val links = mutableListOf<String>()
        compose.setContent { SettingsScreen(settings, animationsRemoved = true, versionLine = "Test build 0.1.0 (1)", onLink = { links += it }, onClose = { closed += 1 }) }

        compose.onNodeWithTag("setting-rules-nam-nam").assertIsSelected()
        compose.onNodeWithTag("setting-rules-abapa").performClick()
        assertEquals(RuleSet.Variant.Abapa, settings.variant)

        compose.onNodeWithTag("setting-speed-normal").assertIsSelected()
        compose.onNodeWithTag("setting-speed-fast").performClick()
        assertEquals(AppSettings.AnimationSpeed.Fast, settings.animationSpeed)
        compose.onNodeWithTag("setting-speed-note").assertIsDisplayed()

        compose.onNodeWithTag("setting-sound").assertIsOn().assertHeightIsAtLeast(48.dp).performClick()
        compose.onNodeWithTag("setting-sound").assertIsOff()
        compose.onNodeWithTag("setting-haptics").performScrollTo().assertIsOn().performClick()
        compose.onNodeWithTag("setting-house-labels").performScrollTo().assertIsOff().performClick()
        assertEquals(listOf(false, false, true), listOf(settings.soundEnabled, settings.hapticsEnabled, settings.showHouseLabels))

        compose.onNodeWithTag("app-version").performScrollTo().assertTextEquals("Test build 0.1.0 (1)")
        compose.onNodeWithTag("link-privacy").performScrollTo().performClick()
        compose.onNodeWithTag("link-support").performScrollTo().performClick()
        assertEquals(listOf("https://leluoware.com/lelu-oware/privacy", "https://leluoware.com/lelu-oware/support"), links)
        compose.onNodeWithTag("btn-settings-done").performScrollTo().performClick()
        assertEquals(1, closed)
    }

    // endregion
}

/** Everything in `ScreensTest` again on a small phone at the largest text size: nothing may be lost. */
@Config(sdk = [35], qualifiers = "w360dp-h640dp-xhdpi", fontScale = 2.0f)
class LargeTextSmallPhoneTest : ScreensTest()

/** And with the phone turned on its side. */
@Config(sdk = [35], qualifiers = "w891dp-h411dp-land-xxhdpi")
class LandscapeTest : ScreensTest()
