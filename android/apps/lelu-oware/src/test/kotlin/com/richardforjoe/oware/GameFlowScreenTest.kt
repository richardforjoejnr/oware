package com.richardforjoe.oware

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import com.richardforjoe.oware.engine.Player
import com.richardforjoe.oware.engine.RuleSet
import com.richardforjoe.oware.game.AppSettings
import com.richardforjoe.oware.game.GameMode
import com.richardforjoe.oware.game.GameSession
import com.richardforjoe.oware.ui.GameScreen
import com.richardforjoe.oware.ui.TestTags
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * A move being shown seed by seed, and what happens to it when the player leaves or starts again.
 * The twins of the iOS `GameFlowTests` about animations that never finish and of
 * `BoardSceneTimingTests`, with the test's own clock in place of a real one: the board is at real
 * speed (not a test run's Instant), and time passes only when the test says so.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
class GameFlowScreenTest {
    @get:Rule
    val compose = createComposeRule()

    /** The player's own settings, as in the app: moves are shown at the chosen speed. Silent, so no test makes a noise. */
    private fun settings(speed: AppSettings.AnimationSpeed = AppSettings.AnimationSpeed.Normal) = AppSettings(TestSupport.folder()).also {
        it.chooseAnimationSpeed(speed)
        it.chooseSound(false)
        it.chooseHaptics(false)
    }

    private fun state(description: String) = SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, description)
    /** A house says its name and its seeds together ("House A1, 4 seeds"). */
    private fun holds(house: Int, seeds: Int) = SemanticsMatcher.expectValue(
        SemanticsProperties.ContentDescription, listOf("House ${if (house < 6) "A" else "B"}${house % 6 + 1}, $seeds seeds"),
    )
    private fun board() = compose.onNodeWithTag(TestTags.BOARD)

    /** Lets `ms` go by on the test's clock, with what was just done taken in first and drawn after. */
    private fun pass(ms: Long) {
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(ms)
        compose.waitForIdle()
    }

    /**
     * Leaving the game mid-sowing takes the board away. The move is already played, so the game
     * is never left waiting for a move that will not finish: the next player can move, and the
     * board shows the position when the player comes back.
     */
    @Test
    fun `leaving the board mid-move ends the animation`() {
        val session = GameSession(RuleSet.abapa)
        val settings = settings()
        var showing by mutableStateOf(true)
        compose.mainClock.autoAdvance = false
        compose.setContent { if (showing) GameScreen(session, settings, onHome = {}) }
        pass(100)
        compose.onNodeWithTag(TestTags.house(0)).performClick()
        pass(400)
        board().assert(state("Sowing"))

        compose.runOnUiThread { showing = false } // what leaving the screen does to the board
        pass(100)
        board().assertDoesNotExist()
        assertTrue("and the next player can move", session.humanToMove)
        assertEquals(Player.North, session.state.sideToMove)

        compose.runOnUiThread { showing = true }
        pass(100)
        board().assert(state("Still"))
        compose.onNodeWithTag(TestTags.house(0)).assert(holds(0, 0))
        compose.onNodeWithTag(TestTags.TURN_INDICATOR).assertTextEquals("B to move")
    }

    /**
     * A new game started mid-move (Play again, the next opponent) replaces the position; the old
     * move's last picture must not paint over it, nor hold up the new game's first move.
     */
    @Test
    fun `a new game mid-move is not overwritten by the old animation`() {
        val session = GameSession(RuleSet.abapa)
        val settings = settings()
        compose.mainClock.autoAdvance = false
        compose.setContent { GameScreen(session, settings, onHome = {}) }
        pass(100)
        compose.onNodeWithTag(TestTags.house(0)).performClick()
        pass(400)
        board().assert(state("Sowing"))

        compose.runOnUiThread { session.newGame(GameMode.PassAndPlay) }
        pass(100)
        board().assert(state("Still"))
        compose.onNodeWithTag(TestTags.house(0)).assert(holds(0, 4))

        compose.onNodeWithTag(TestTags.house(5)).performClick()
        pass(400)
        board().assert(state("Sowing")) // the new game accepts a move at once
        pass(5_000)
        board().assert(state("Still"))
        compose.onNodeWithTag(TestTags.house(0)).assert(holds(0, 4)) // the abandoned move left no trace
        compose.onNodeWithTag(TestTags.house(5)).assert(holds(5, 0))
        assertEquals(listOf(5), session.match.houses)
    }

    /** The sowing must be seen: at normal speed a four-seed move takes well over a second on the board. */
    @Test
    fun `a four-seed sowing takes real time`() {
        val session = GameSession(RuleSet.abapa)
        val settings = settings()
        compose.mainClock.autoAdvance = false
        compose.setContent { GameScreen(session, settings, onHome = {}) }
        pass(100)
        compose.onNodeWithTag(TestTags.house(0)).performClick()
        pass(1_000)
        board().assert(state("Sowing")) // seeds are carried and dropped one at a time
        pass(1_000)
        board().assert(state("Still")) // but a short move does not hang
        compose.onNodeWithTag(TestTags.house(4)).assert(holds(4, 5))
    }

    @Test
    fun `instant speed skips the animation`() {
        val session = GameSession(RuleSet.abapa)
        val settings = settings(AppSettings.AnimationSpeed.Instant)
        compose.mainClock.autoAdvance = false
        compose.setContent { GameScreen(session, settings, onHome = {}) }
        pass(100)
        compose.onNodeWithTag(TestTags.house(0)).performClick()
        pass(200)
        board().assert(state("Still"))
        compose.onNodeWithTag(TestTags.house(0)).assert(holds(0, 0))
        compose.onNodeWithTag(TestTags.house(4)).assert(holds(4, 5))
    }
}
