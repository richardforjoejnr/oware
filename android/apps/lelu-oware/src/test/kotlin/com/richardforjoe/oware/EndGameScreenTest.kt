package com.richardforjoe.oware

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import com.richardforjoe.oware.ai.Difficulty
import com.richardforjoe.oware.engine.OwareMatch
import com.richardforjoe.oware.engine.Player
import com.richardforjoe.oware.engine.RuleSet
import com.richardforjoe.oware.game.AppSettings
import com.richardforjoe.oware.game.GameMode
import com.richardforjoe.oware.game.GameSession
import com.richardforjoe.oware.game.KeptValues
import com.richardforjoe.oware.game.PuzzleLibrary
import com.richardforjoe.oware.game.ReviewMoments
import com.richardforjoe.oware.game.RiddleReminder
import com.richardforjoe.oware.game.SavedGame
import com.richardforjoe.oware.ui.EndGameTags
import com.richardforjoe.oware.ui.GameScreen
import com.richardforjoe.oware.ui.HomeScreen
import com.richardforjoe.oware.ui.LessonScreen
import com.richardforjoe.oware.ui.RiddleScreen
import com.richardforjoe.oware.ui.SettingsScreen
import com.richardforjoe.oware.ui.TestTags
import java.time.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * On the screens: the End game flag and its question, the words after a Nam-Nam round, the
 * riddle reminder's switch and its one-time offer, and Rate Lelu Oware. Drawn and tapped on the
 * JVM, a phone upright; the two classes below repeat it at the largest text and on its side.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
open class EndGameScreenTest {
    @get:Rule
    val compose = createComposeRule()

    private fun settings(test: Boolean = true) = AppSettings(TestSupport.folder(), testMode = test).also {
        if (!test) {
            it.chooseSound(false)
            it.chooseHaptics(false)
        }
    }
    private fun named(description: String) = SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf(description))
    private val endGame get() = compose.onNodeWithTag(TestTags.Online.END_GAME)

    /** Lets `ms` go by on the test's clock, with what was just done taken in first and drawn after. */
    private fun pass(ms: Long) {
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(ms)
        compose.waitForIdle()
    }

    // region Ending a game

    @Test
    fun `in Pass and Play the flag asks, either player can resign, and Keep playing changes nothing`() {
        val session = GameSession(RuleSet.abapa)
        val settings = settings()
        compose.setContent { GameScreen(session, settings, onHome = {}) }
        endGame.assert(named("End game")).assertIsDisplayed().assertHeightIsAtLeast(48.dp).assertWidthIsAtLeast(48.dp).performClick()
        compose.onNodeWithText("End the game?").assertIsDisplayed()
        compose.onNodeWithTag(TestTags.Online.CONFIRM_MESSAGE).assertTextEquals(
            "Resigning gives the game to the other side. Stopping here: each player keeps the seeds on their own side and the scores decide.",
        )
        compose.onNodeWithTag(EndGameTags.RESIGN_A).assertTextEquals("A resigns (B wins)")
        compose.onNodeWithTag(EndGameTags.STOP).assertTextEquals("Stop here and count")
        compose.onNodeWithTag(EndGameTags.RESIGN).assertDoesNotExist()
        compose.onNodeWithTag(TestTags.Online.CONFIRM_NO).assertTextEquals("Keep playing").performScrollTo().performClick()
        compose.onNodeWithTag(TestTags.Online.CONFIRM).assertDoesNotExist()
        assertFalse(session.state.isOver)

        endGame.performClick()
        compose.onNodeWithTag(EndGameTags.RESIGN_B).assertTextEquals("B resigns (A wins)").performScrollTo().performClick()
        compose.onNodeWithTag(TestTags.GAME_OVER_TITLE).assertTextEquals("A wins — by agreement")
        compose.onNodeWithTag(TestTags.Online.CONFIRM).assertDoesNotExist()
        endGame.assertDoesNotExist()
    }

    @Test
    fun `against the computer you resign to it by name, and stopping in Abapa counts the seeds`() {
        val session = GameSession(SavedGame(OwareMatch(rules = RuleSet.abapa), GameMode.VersusAI(Difficulty.Beginner), 5uL))
        val settings = settings()
        compose.setContent { GameScreen(session, settings, onHome = {}) }
        endGame.performClick()
        compose.onNodeWithTag(EndGameTags.RESIGN).assertTextEquals("Resign (Novice wins)")
        compose.onNodeWithTag(EndGameTags.RESIGN_A).assertDoesNotExist()
        compose.onNodeWithTag(EndGameTags.STOP).performScrollTo().performClick()
        compose.onNodeWithTag(TestTags.GAME_OVER_TITLE).assertTextEquals("Draw — by agreement")
        compose.onNodeWithTag(TestTags.GAME_OVER_SCORE).assertTextEquals("24 – 24")

        // Play again, then resign.
        compose.onNodeWithTag(TestTags.PLAY_AGAIN).performClick()
        endGame.performClick()
        compose.onNodeWithTag(EndGameTags.RESIGN).performScrollTo().performClick()
        compose.onNodeWithTag(TestTags.GAME_OVER_TITLE).assertTextEquals("You lose — by agreement")
    }

    @Test
    fun `in Nam-Nam the round can be ended, and the game says what the round did for six seconds`() {
        val session = GameSession(RuleSet.namNam)
        val settings = settings()
        compose.mainClock.autoAdvance = false
        compose.setContent { GameScreen(session, settings, onHome = {}) }
        pass(100)
        compose.onNodeWithTag(TestTags.HINT).assertTextEquals("Round 1 · A holds 6, B holds 6")
        endGame.performClick()
        pass(100)
        compose.onNodeWithText("End the game or the round?").assertIsDisplayed()
        compose.onNodeWithTag(TestTags.Online.CONFIRM_MESSAGE).assertTextEquals(
            "Resigning gives the game to the other side. Ending the round: each player keeps the seeds on their own side and houses are shared out.",
        )
        compose.onNodeWithTag(EndGameTags.STOP).assertTextEquals("End this round").performScrollTo().performClick()
        pass(100)
        assertEquals(2, session.state.round)
        compose.onNodeWithTag(TestTags.GAME_OVER_TITLE).assertDoesNotExist()
        compose.onNodeWithTag(TestTags.HINT).assertTextEquals("Round 1: A 24, B 24 — houses stay as they were. A 6, B 6")
        pass(5_000)
        compose.onNodeWithTag(TestTags.HINT).assertTextEquals("Round 1: A 24, B 24 — houses stay as they were. A 6, B 6")
        pass(1_500)
        compose.onNodeWithTag(TestTags.HINT).assertTextEquals("Round 2 · A holds 6, B holds 6")
    }

    /** The iOS `testLessonsAndRiddlesCannotBeEnded`: here the lesson and a riddle are screens with no flag. */
    @Test
    fun `lessons and riddles cannot be ended`() {
        var lesson by mutableStateOf(true)
        val library = TestSupport.library()
        val settings = settings()
        compose.setContent {
            if (lesson) LessonScreen(RuleSet.Variant.Abapa, settings, onPlay = {}, onBack = {}) else RiddleScreen(library.puzzles.first(), library, settings, onNext = {}, onAll = {})
        }
        compose.onNodeWithTag("lesson-prompt").assertExists()
        endGame.assertDoesNotExist()
        lesson = false
        compose.onNodeWithTag("puzzle-goal").assertExists()
        endGame.assertDoesNotExist()
    }

    // endregion
    // region The riddle reminder

    @Test
    fun `Settings turns the riddle reminder on by asking Android, and says where to look after a no`() {
        val fake = FakeScheduler()
        val reminder = RiddleReminder(KeptValues(TestSupport.folder(), KeptValues.REMINDER), fake, testMode = false)
        val settings = settings()
        compose.setContent {
            SettingsScreen(settings, animationsRemoved = false, versionLine = "Version 0.1.0 (1)", onLink = {}, onClose = {}, reminder = reminder, riddleToday = { true to 4 })
        }
        compose.onNodeWithText("A note at 9 am when today's riddle is ready, skipped once you've solved it.").assertExists()
        compose.onNodeWithTag("setting-riddle-reminder").performScrollTo().assertIsOff().assertHeightIsAtLeast(48.dp).performClick()
        compose.onNodeWithTag("setting-riddle-reminder").assertIsOn()
        assertEquals(1, fake.asked)
        assertEquals("Keep your 4-day streak going.", fake.scheduled.single().second)
        assertTrue("solved today: tomorrow's note", fake.scheduled.single().third.isAfter(LocalDateTime.now()))

        compose.onNodeWithTag("setting-riddle-reminder").performClick()
        compose.onNodeWithTag("setting-riddle-reminder").assertIsOff()
        fake.allow = false
        compose.onNodeWithTag("setting-riddle-reminder").performClick()
        compose.onNodeWithTag("setting-riddle-reminder").assertIsOff()
        compose.onNodeWithText("Notifications are off for Lelu Oware. Turn them on in the phone's Settings app, under Notifications.").assertExists()
        assertEquals(1, fake.scheduled.size)
    }

    @Test
    fun `Settings without a reminder has no switch for one`() {
        val settings = settings()
        compose.setContent { SettingsScreen(settings, animationsRemoved = false, versionLine = "Version 0.1.0 (1)", onLink = {}, onClose = {}) }
        compose.onNodeWithTag("setting-house-labels").assertExists()
        compose.onNodeWithTag("setting-riddle-reminder").assertDoesNotExist()
    }

    @Test
    fun `after daily riddles on two days the reminder is offered once, under the solved riddle`() {
        val folder = TestSupport.folder()
        val fake = FakeScheduler()
        val reminder = RiddleReminder(KeptValues(folder, KeptValues.REMINDER), fake, testMode = false)
        val library = TestSupport.library()
        val daily = library.daily!!
        reminder.dailySolved(PuzzleLibrary.dayNumber() - 1)
        val settings = settings()
        compose.setContent { RiddleScreen(daily, library, settings, onNext = {}, onAll = {}, reminder = reminder) }
        compose.onNodeWithTag("btn-riddle-reminder").assertDoesNotExist()

        compose.onNodeWithTag(TestTags.house(daily.solution.absoluteIndex)).performClick()
        compose.onNodeWithTag(TestTags.TURN_INDICATOR).assertTextEquals("Ayekoo — well done")
        assertEquals(2, reminder.dailyDays)
        compose.onNodeWithTag("btn-riddle-reminder").assertTextEquals("Remind me each morning").assertHeightIsAtLeast(48.dp).performClick()
        compose.waitForIdle()
        assertEquals(1, fake.asked)
        assertTrue(reminder.isOn)
        assertEquals("Today's riddle is ready", fake.scheduled.single().first)
        assertEquals(9, fake.scheduled.single().third.hour)
        compose.onNodeWithTag("btn-riddle-reminder").assertDoesNotExist()
        assertFalse("offered once", RiddleReminder(KeptValues(folder, KeptValues.REMINDER), FakeScheduler(), testMode = false).also { it.turnOff() }.shouldOffer)
    }

    @Test
    fun `on the first day a daily riddle is solved there is no offer`() {
        val fake = FakeScheduler()
        val reminder = RiddleReminder(KeptValues(TestSupport.folder(), KeptValues.REMINDER), fake, testMode = false)
        val library = TestSupport.library()
        val daily = library.daily!!
        val settings = settings()
        compose.setContent { RiddleScreen(daily, library, settings, onNext = {}, onAll = {}, reminder = reminder) }
        compose.onNodeWithTag(TestTags.house(daily.solution.absoluteIndex)).performClick()
        compose.onNodeWithTag(TestTags.TURN_INDICATOR).assertTextEquals("Ayekoo — well done")
        assertEquals(1, reminder.dailyDays)
        compose.onNodeWithTag("btn-riddle-reminder").assertDoesNotExist()
        assertEquals(0, fake.asked)
    }

    // endregion
    // region Rating

    private fun wonGame() = GameSession(SavedGame(OwareMatch(rules = RuleSet.abapa, resignedBy = Player.North), GameMode.VersusAI(Difficulty.Beginner), 5uL))
    private fun highPoint() = ReviewMoments(KeptValues(TestSupport.folder(), KeptValues.REVIEW), "1.0.0").also { it.chapterCompleted() }

    @Test
    fun `at a high point the result offers Rate Lelu Oware once it has sunk in, and that counts as asked`() {
        val review = highPoint()
        var rated = 0
        val session = wonGame()
        val settings = settings(test = false)
        compose.mainClock.autoAdvance = false
        compose.setContent { GameScreen(session, settings, onHome = {}, review = review, onRate = { rated += 1 }) }
        pass(1_000)
        compose.onNodeWithTag(TestTags.GAME_OVER_TITLE).assertTextEquals("You win — by agreement")
        compose.onNodeWithTag("btn-rate").assertDoesNotExist()
        pass(1_000)
        compose.onNodeWithTag("btn-rate").performScrollTo().assertIsDisplayed().performClick()
        assertEquals(1, rated)
        review.chapterCompleted()
        assertFalse("not again in this version", review.takePending())
    }

    @Test
    fun `no rating is asked for in a test run, without a Play listing, or when it is not a high point`() {
        val review = highPoint()
        compose.mainClock.autoAdvance = false
        var test by mutableIntStateOf(0)
        val session = wonGame()
        val testRun = settings(test = true)
        val ordinary = settings(test = false)
        val noHighPoint = ReviewMoments(KeptValues(TestSupport.folder(), KeptValues.REVIEW), "1.0.0")
        compose.setContent {
            when (test) {
                0 -> GameScreen(session, testRun, onHome = {}, review = review, onRate = {})
                1 -> GameScreen(session, ordinary, onHome = {}, review = review, onRate = null)
                else -> GameScreen(session, ordinary, onHome = {}, review = noHighPoint, onRate = {})
            }
        }
        for (case in 0..2) {
            test = case
            pass(3_000)
            compose.onNodeWithTag(TestTags.GAME_OVER_TITLE).assertExists()
            compose.onNodeWithTag("btn-rate").assertDoesNotExist()
        }
        assertTrue("the high point is kept for a launch that can ask", review.takePending())
    }

    @Test
    fun `Home has Rate Lelu Oware under More when it is given somewhere to go`() {
        var opened = 0
        val settings = settings()
        compose.setContent {
            HomeScreen(settings.variant, settings.difficulty, null, "Version 0.1.0 (1)", {}, {}, {}, {}, onFeedback = { opened += 1 }, onDifficulty = {})
        }
        compose.onNodeWithTag("btn-feedback").assertDoesNotExist()
        compose.onNodeWithTag(TestTags.MORE).performScrollTo().performClick()
        compose.onNodeWithTag("btn-feedback").performScrollTo().assertHeightIsAtLeast(48.dp).performClick()
        assertEquals(1, opened)
    }

    // endregion
}

/** Everything in `EndGameScreenTest` again on a small phone at the largest text size: nothing may be lost. */
@Config(sdk = [35], qualifiers = "w360dp-h640dp-xhdpi", fontScale = 2.0f)
class EndGameLargeTextSmallPhoneTest : EndGameScreenTest()

/** And with the phone turned on its side. */
@Config(sdk = [35], qualifiers = "w891dp-h411dp-land-xxhdpi")
class EndGameLandscapeTest : EndGameScreenTest()
