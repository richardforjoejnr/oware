package com.richardforjoe.oware

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import com.richardforjoe.oware.ai.Puzzle
import com.richardforjoe.oware.engine.OwareMatch
import com.richardforjoe.oware.engine.Player
import com.richardforjoe.oware.engine.RuleSet
import com.richardforjoe.oware.game.AppSettings
import com.richardforjoe.oware.game.GameMode
import com.richardforjoe.oware.game.GameSession
import com.richardforjoe.oware.game.GameStore
import com.richardforjoe.oware.game.HeritageContent
import com.richardforjoe.oware.game.Journey
import com.richardforjoe.oware.game.JourneyProgress
import com.richardforjoe.oware.game.ProgressStore
import com.richardforjoe.oware.game.PuzzleLibrary
import com.richardforjoe.oware.game.SavedGame
import com.richardforjoe.oware.game.Tutorial
import com.richardforjoe.oware.ui.GameScreen
import com.richardforjoe.oware.ui.HeritageScreen
import com.richardforjoe.oware.ui.JourneyScreen
import com.richardforjoe.oware.ui.LessonScreen
import com.richardforjoe.oware.ui.PuzzlesScreen
import com.richardforjoe.oware.ui.RiddleScreen
import com.richardforjoe.oware.ui.TestTags
import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The Journey, the riddles, the lesson and the heritage pages, drawn and tapped on the JVM, with
 * the iOS app's identifiers and words; and a Journey game from its first move to its stars.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
open class ContentScreensTest {
    @get:Rule
    val compose = createComposeRule()

    private val folder: File = Files.createTempDirectory("lelu-oware-content").toFile()
    private val settings = AppSettings(folder, testMode = true)
    private val progressStore = ProgressStore(folder)

    /** The riddles as the app ships them, read from the app's assets folder in the source tree. */
    private fun library(variant: RuleSet.Variant) = PuzzleLibrary(
        progressStore,
        PuzzleLibrary.folder(generateSequence(File("").absoluteFile) { it.parentFile }.map { File(it, "src/main/assets/puzzles") }.first { it.isDirectory }),
    ).also { it.variant = variant }

    private fun named(description: String) = SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf(description))

    // region Journey

    @Test
    fun `the Journey shows the first chapter's opponents with their stars, and the stars won in all`() {
        val progress = JourneyProgress(progressStore)
        val first = Journey.chapters[0].opponents[0]
        progress.record(2, first)
        val started = mutableListOf<Pair<Int, Int>>()
        compose.setContent { JourneyScreen(progress, onBack = {}) { chapter, opponent -> started += chapter to opponent } }
        compose.onNodeWithTag("journey-title").assertTextEquals("Journey")
        compose.onNodeWithTag("journey-stars").assertTextEquals("2 ★")
        compose.onNodeWithTag("opponent-${first.id}").assert(named("${first.name}, ${first.role}, 2 stars")).assertHeightIsAtLeast(48.dp).performClick()
        assertEquals(listOf(0 to 0), started)
        // A chapter not reached yet shows no opponents to tap.
        val locked = Journey.chapters.indices.first { !progress.isReached(it) }
        compose.onNodeWithTag("opponent-${Journey.chapters[locked].opponents[0].id}").assertDoesNotExist()
    }

    @Test
    fun `a Journey game earns its stars once, is saved as a Journey game, and offers the next opponent after a win`() {
        val progress = JourneyProgress(progressStore)
        val store = GameStore(folder)
        var finished = 0
        val mode = GameMode.JourneyMatch(0, 0)
        val session = GameSession(SavedGame(OwareMatch(rules = RuleSet.abapa), mode, 3uL), store::save) {
            finished += 1
            progress.recordResult(it.state, mode.chapter, mode.opponent)
        }
        val opponent = assertNotNull(mode.journeyOpponent).let { mode.journeyOpponent!! }
        assertEquals("${opponent.name} · ${opponent.role}", session.mode.title)
        assertEquals(Player.North, session.mode.aiSide)
        assertNull(session.journeyStars)

        // You play the strong engine's move each turn; the first opponent is the gentlest.
        while (!session.state.isOver) {
            if (session.humanToMove) {
                session.play(com.richardforjoe.oware.ai.AIPlayer.analyse(session.state, 4)!!.move.absoluteIndex)
            } else {
                session.playComputer(session.computerThinking(null)!!()!!)
            }
        }
        assertEquals(1, finished)
        val stars = assertNotNull(session.journeyStars).let { session.journeyStars!! }
        assertEquals(Journey.stars(session.state), stars)
        assertEquals(stars, progress.stars(opponent))
        assertEquals(mode, store.load()!!.mode)
        // Reading the finished game back does not earn the stars again.
        GameSession(store.load()!!, store::save) { finished += 1 }
        assertEquals(1, finished)

        compose.setContent {
            GameScreen(session, settings, onHome = {}, nextJourneyMatch = { GameMode.JourneyMatch(it.chapter, it.opponent + 1).takeIf { next -> next.journeyOpponent != null } })
        }
        compose.onNodeWithTag("journey-result-stars").assert(named("$stars stars"))
        compose.onNodeWithTag("btn-journey-overlay").assertExists()
        if (stars > 0) {
            compose.onNodeWithTag("btn-next-opponent").performClick()
            assertEquals(GameMode.JourneyMatch(0, 1), session.mode)
            assertFalse(session.state.isOver)
            assertEquals(0, session.match.houses.size)
        } else {
            compose.onNodeWithTag("btn-next-opponent").assertDoesNotExist()
        }
    }

    // endregion
    // region Riddles

    @Test
    fun `the riddles page offers today's riddle and every riddle by kind`() {
        val library = library(RuleSet.Variant.Abapa)
        val opened = mutableListOf<Puzzle>()
        compose.setContent { PuzzlesScreen(library, onBack = {}) { opened += it } }
        compose.onNodeWithTag("puzzles-title").assertTextEquals("Ananse's riddles")
        compose.onNodeWithTag("btn-daily").performClick()
        val first = library.puzzles(Puzzle.Kind.CaptureInOne).first()
        compose.onNodeWithTag("puzzle-${first.id}").performScrollTo().assert(named("Capture in one 1")).assertHeightIsAtLeast(48.dp).performClick()
        assertEquals(listOf(library.daily, first), opened)
    }

    @Test
    fun `a wrong answer is shown and can be reset, the right one is praised, kept, and leads to the next riddle`() {
        val library = library(RuleSet.Variant.Abapa)
        val puzzle = library.puzzles(Puzzle.Kind.CaptureInOne).first()
        val wrong = puzzle.state.legalMoves().first { it != puzzle.solution }
        val next = mutableListOf<Puzzle>()
        compose.setContent { RiddleScreen(puzzle, library, settings, onNext = { next += it }, onAll = {}) }
        compose.onNodeWithTag(TestTags.TURN_INDICATOR).assertTextEquals(puzzle.kind.instruction)
        compose.onNodeWithTag("puzzle-goal").assertTextEquals("Goal: ${puzzle.target} seeds")

        compose.onNodeWithTag(TestTags.house(wrong.absoluteIndex)).performClick()
        compose.onNodeWithTag(TestTags.TURN_INDICATOR).assertTextEquals("Not that one. Try again.")
        assertFalse(library.isSolved(puzzle))
        compose.onNodeWithTag("btn-retry").performClick()
        compose.onNodeWithTag(TestTags.TURN_INDICATOR).assertTextEquals(puzzle.kind.instruction)

        compose.onNodeWithTag(TestTags.house(puzzle.solution.absoluteIndex)).performClick()
        compose.onNodeWithTag(TestTags.TURN_INDICATOR).assertTextEquals("Ayekoo — well done")
        assertTrue(library.isSolved(puzzle))
        compose.onNodeWithTag("puzzle-goal").assertDoesNotExist()
        compose.onNodeWithTag("btn-all-puzzles").assertExists()
        compose.onNodeWithTag("btn-next-puzzle").performClick()
        assertEquals(listOf(library.next(puzzle)), next)
    }

    // endregion
    // region The lesson

    private fun boardBounds() = compose.onNodeWithTag(TestTags.BOARD).getBoundsInRoot()

    private fun walkTheLesson(variant: RuleSet.Variant, atFirstStep: () -> Unit = {}) {
        val steps = Tutorial.steps(variant)
        var played = 0
        compose.setContent { LessonScreen(variant, settings, onPlay = { played += 1 }, onBack = {}) }
        atFirstStep()
        // The board never changes size: not from step to step, not when the words change after a move.
        val board = boardBounds()
        steps.forEachIndexed { index, step ->
            compose.onNodeWithTag("tutorial-progress").assert(named("Step ${index + 1} of ${steps.size}"))
            assertEquals("step ${index + 1}: the board keeps its size", board, boardBounds())
            val move = step.requiredMove
            if (move != null) {
                compose.onNodeWithTag("lesson-prompt").assertTextEquals(step.prompt)
                compose.onNodeWithTag("btn-next-step").assertDoesNotExist()
                // Another house of yours with seeds is refused, and the lesson says which to tap.
                val position = Tutorial.position(step, variant)
                val other = position.housesOf(position.sideToMove).firstOrNull { it != move.absoluteIndex && position.houses[it] > 0 }
                if (other != null) {
                    compose.onNodeWithTag(TestTags.house(other)).performClick()
                    compose.onNodeWithTag(TestTags.HINT).assertExists()
                }
                compose.onNodeWithTag(TestTags.house(move.absoluteIndex)).performClick()
            }
            step.afterText?.let { compose.onNodeWithTag("tutorial-after").assertTextEquals(it) }
            assertEquals("step ${index + 1}, after the move: the board keeps its size", board, boardBounds())
            if (index + 1 < steps.size) compose.onNodeWithTag("btn-next-step").performClick() else compose.onNodeWithTag("btn-tutorial-play").performClick()
        }
        assertEquals(1, played)
    }

    @Test
    fun `the Nam-Nam lesson can be walked from the first step to Play`() = walkTheLesson(RuleSet.Variant.NamNam)

    @Test
    fun `the Abapa lesson can be walked from the first step to Play`() = walkTheLesson(RuleSet.Variant.Abapa)

    @Test
    @Config(qualifiers = "w891dp-h411dp-xxhdpi")
    fun `on a phone held on its side the lesson's words sit beside the board, which keeps the height`() {
        walkTheLesson(RuleSet.Variant.Abapa) {
            val board = boardBounds()
            val words = compose.onNodeWithTag("lesson-prompt").getBoundsInRoot()
            assertTrue("the words are to the right of the board", words.left >= board.right)
            assertTrue("the board has most of the height: ${board.bottom - board.top}", board.bottom - board.top > 300.dp)
        }
    }

    @Test
    fun `the lesson carries on at the same step when the screen is made again`() {
        val restore = StateRestorationTester(compose)
        restore.setContent { LessonScreen(RuleSet.Variant.Abapa, settings, onPlay = {}, onBack = {}) }
        compose.onNodeWithTag("btn-next-step").performClick()
        compose.onNodeWithTag("tutorial-progress").assert(named("Step 2 of 7"))
        restore.emulateSavedInstanceStateRestore()
        compose.onNodeWithTag("tutorial-progress").assert(named("Step 2 of 7"))
        compose.onNodeWithTag("lesson-prompt").assertTextEquals(Tutorial.steps(RuleSet.Variant.Abapa)[1].prompt)
    }

    // endregion
    // region Rules and heritage

    @Test
    fun `rules and heritage show the rules for the chosen game, then the heritage text`() {
        compose.setContent { HeritageScreen(RuleSet.Variant.NamNam, onBack = {}) }
        compose.onNodeWithTag("tab-rules").assertIsSelected()
        val rule = HeritageContent.rules(RuleSet.Variant.NamNam).first { it is HeritageContent.Block.Para }
        compose.onNodeWithText(rule.text).assertExists()
        compose.onNodeWithTag("tab-heritage").assertHeightIsAtLeast(48.dp).performClick()
        val words = HeritageContent.heritage.first { it is HeritageContent.Block.Para }
        compose.onNodeWithText(words.text).assertExists()
        compose.onNodeWithText(rule.text).assertDoesNotExist()
    }

    // endregion
}

/** The same on a small phone at the largest text size. */
@Config(sdk = [35], qualifiers = "w360dp-h640dp-xhdpi", fontScale = 2.0f)
class ContentLargeTextTest : ContentScreensTest()
