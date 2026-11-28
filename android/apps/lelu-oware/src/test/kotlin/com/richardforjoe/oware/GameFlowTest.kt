package com.richardforjoe.oware

import com.richardforjoe.oware.ai.Difficulty
import com.richardforjoe.oware.engine.GameState
import com.richardforjoe.oware.engine.OwareMatch
import com.richardforjoe.oware.engine.Player
import com.richardforjoe.oware.engine.RuleSet
import com.richardforjoe.oware.game.GameMode
import com.richardforjoe.oware.game.GameResults
import com.richardforjoe.oware.game.GameSession
import com.richardforjoe.oware.game.JourneyProgress
import com.richardforjoe.oware.game.KeptValues
import com.richardforjoe.oware.game.ReviewMoments
import com.richardforjoe.oware.game.SavedGame
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.test.fail

/**
 * The game keeps going whatever the player does mid-move. The twin of the iOS `GameFlowTests`:
 * the two tests about undo and the one about results are here; the two about a move still being
 * shown are in `GameFlowScreenTest`; undo of your move with the computer's reply is in
 * `ComputerGameTest`, and the end sounds in `SoundAndTouchTest`.
 */
class GameFlowTest {
    private fun GameSession.reply() = assertNotNull(playComputer(assertNotNull(assertNotNull(computerThinking(null))())))

    /**
     * Nam-Nam: the computer can move twice running (it opens the next round, or you have nothing
     * to sow). Undo must go back past both of its moves to your own turn, not stop on one where
     * it is to move. iOS stages the position; here real games are played until it happens.
     */
    @Test
    fun `undo skips every computer move in a row`() {
        for (seed in 1..40) {
            val session = GameSession(SavedGame(OwareMatch(rules = RuleSet.namNam), GameMode.VersusAI(Difficulty.Beginner), seed.toULong()))
            val random = Random(seed)
            // The position before each move, and who made it.
            val before = mutableListOf<GameState>()
            val movers = mutableListOf<Player>()
            while (!session.state.isOver) {
                before += session.state
                if (session.humanToMove) {
                    val legal = session.state.legalMoves()
                    session.play(legal[random.nextInt(legal.size)].absoluteIndex)
                    movers += Player.South
                } else {
                    movers += session.reply().move.player
                }
                val n = movers.size
                val twice = n >= 3 && movers[n - 1] == Player.North && movers[n - 2] == Player.North && movers[n - 3] == Player.South
                if (twice && session.humanToMove) {
                    session.undo()
                    assertEquals(before[n - 3].fingerprint, session.state.fingerprint, "back to your own turn")
                    assertEquals(n - 3, session.match.houses.size)
                    assertTrue(session.humanToMove)
                    return
                }
            }
        }
        fail("no game in which the computer moved twice running")
    }

    /**
     * Journey stars and the count towards a rating question are recorded by the session, not by a
     * screen, once per game: undoing past the end and finishing again is the same game.
     */
    @Test
    fun `a result is recorded once even without a screen`() {
        var finished = 0
        val journey = JourneyProgress(TestSupport.store())
        val results = GameResults(journey, ReviewMoments(KeptValues(TestSupport.folder(), KeptValues.REVIEW), "1.0.0"))
        val s = GameSession(SavedGame(OwareMatch(rules = RuleSet.abapa), GameMode.JourneyMatch(0, 0), 7uL), onFinished = {
            finished += 1
            results.finished(it)
        })
        s.play(2)
        s.reply()
        assertTrue(s.humanToMove && s.match.houses.size == 2)
        s.resign(Player.North) // the computer gives up: you win
        assertEquals(1, finished)
        assertTrue(journey.totalStars > 0, "Journey stars counted with no game screen open")
        assertEquals(1, results.review.wins)

        // Undoing past the end and finishing again is the same game.
        s.undo()
        assertFalse(s.state.isOver)
        s.resign(Player.North)
        assertEquals(1, finished)

        s.newGame(GameMode.PassAndPlay)
        s.resign(Player.South)
        assertEquals(2, finished, "a new game counts again")
        assertEquals(1, results.review.wins, "Pass & Play is nobody's win")
    }

    /** Not in the iOS tests: a finished game read back from disk was recorded when it was played. */
    @Test
    fun `a finished game read back is not recorded again`() {
        var finished = 0
        val played = GameSession(SavedGame(OwareMatch(rules = RuleSet.abapa)), onFinished = { finished += 1 })
        played.play(0)
        played.resign()
        assertEquals(1, finished)
        val back = GameSession(played.saved, onFinished = { finished += 1 })
        assertTrue(back.state.isOver)
        back.undo()
        back.resign()
        assertEquals(1, finished)
    }
}
