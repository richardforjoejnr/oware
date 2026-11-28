package com.richardforjoe.oware

import com.richardforjoe.oware.ai.Difficulty
import com.richardforjoe.oware.engine.GameEndReason
import com.richardforjoe.oware.engine.GameOutcome
import com.richardforjoe.oware.engine.GameState
import com.richardforjoe.oware.engine.Player
import com.richardforjoe.oware.engine.RuleSet
import com.richardforjoe.oware.game.GameMode
import com.richardforjoe.oware.game.GameResults
import com.richardforjoe.oware.game.KeptValues
import com.richardforjoe.oware.game.ReviewMoments
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * The rating question only at a high point, once per version, two weeks apart. The twin of the
 * iOS `ReviewMomentsTests`.
 */
class ReviewMomentsTest {
    private var clock = 1_790_000_000_000L
    private val day = 24L * 3600 * 1000

    private fun moments(folder: File, version: String = "1.0.0") = ReviewMoments(KeptValues(folder, KeptValues.REVIEW), version, now = { clock })

    @Test
    fun `the third win is a high point, the first two are not`() {
        val review = moments(TestSupport.folder())
        review.gameWon(); review.gameWon()
        assertFalse(review.takePending())
        review.gameWon()
        assertTrue(review.takePending())
        assertFalse(review.takePending(), "taken once")
    }

    @Test
    fun `once per version and two weeks apart`() {
        val folder = TestSupport.folder()
        val review = moments(folder)
        review.chapterCompleted()
        assertTrue(review.takePending())
        review.asked()
        review.chapterCompleted()
        assertFalse(review.takePending(), "not again in this version")

        clock += 3 * day
        val update = moments(folder, version = "1.1.0")
        update.chapterCompleted()
        assertFalse(update.takePending(), "a new version, but only three days later")
        clock += 14 * day
        update.chapterCompleted()
        assertTrue(update.takePending())
    }

    @Test
    fun `a question that never showed does not count`() {
        val review = moments(TestSupport.folder())
        review.chapterCompleted()
        assertTrue(review.takePending())
        // The player left the result screen before the question appeared: asked() was never called.
        review.chapterCompleted()
        assertTrue(review.takePending())
    }

    @Test
    fun `wins against the computer count but Pass and Play does not`() {
        val results = GameResults(journey = null, review = moments(TestSupport.folder()))
        val won = GameState.initial(RuleSet.abapa).copy(outcome = GameOutcome.Win(Player.South, GameEndReason.ReachedWinningSeeds))
        repeat(3) { results.gameFinished(GameMode.PassAndPlay, won) }
        assertEquals(0, results.review.wins)
        repeat(3) { results.gameFinished(GameMode.VersusAI(Difficulty.Beginner, humanPlays = Player.South), won) }
        assertEquals(3, results.review.wins)
        assertTrue(results.review.takePending())
    }

    // region Not in the iOS tests

    @Test
    fun `a loss, a draw and an unfinished game are not wins, and the wins are counted across launches`() {
        val folder = TestSupport.folder()
        val results = GameResults(journey = null, review = moments(folder))
        val vsAI = GameMode.VersusAI(Difficulty.Beginner, humanPlays = Player.North)
        val start = GameState.initial(RuleSet.abapa)
        results.gameFinished(vsAI, start)
        results.gameFinished(vsAI, start.copy(outcome = GameOutcome.Win(Player.South, GameEndReason.ReachedWinningSeeds)))
        results.gameFinished(vsAI, start.copy(outcome = GameOutcome.Draw(GameEndReason.Repetition)))
        assertEquals(0, results.review.wins)
        results.gameFinished(vsAI, start.copy(outcome = GameOutcome.Win(Player.North, GameEndReason.ReachedWinningSeeds)))
        results.gameFinished(GameMode.JourneyMatch(0, 0), start.copy(outcome = GameOutcome.Win(Player.South, GameEndReason.ReachedWinningSeeds)))
        assertEquals(2, results.review.wins)
        assertEquals(2, moments(folder).wins)
    }

    @Test
    fun `the tenth and twenty-fifth wins are high points too`() {
        val review = moments(TestSupport.folder())
        val high = (1..30).filter {
            review.gameWon()
            review.takePending()
        }
        assertEquals(listOf(3, 10, 25), high)
    }

    // endregion
}
