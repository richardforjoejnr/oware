package com.richardforjoe.oware

import com.richardforjoe.oware.ai.Difficulty
import com.richardforjoe.oware.engine.GameEndReason
import com.richardforjoe.oware.engine.GameOutcome
import com.richardforjoe.oware.engine.OwareMatch
import com.richardforjoe.oware.engine.Player
import com.richardforjoe.oware.engine.RuleSet
import com.richardforjoe.oware.game.GameMode
import com.richardforjoe.oware.game.GameSession
import com.richardforjoe.oware.game.GameStore
import com.richardforjoe.oware.game.SavedGame
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Resigning and agreeing to stop, from the in-game flag button. The twin of the iOS
 * `EndGameTests`; its last test (lessons and riddles cannot be ended) is in `EndGameScreenTest`,
 * because on Android the lesson and the riddles are screens of their own, not games.
 */
class EndGameTest {
    private val vsAI = GameMode.VersusAI(Difficulty.Beginner, humanPlays = Player.South)
    private fun session(mode: GameMode, rules: RuleSet, store: GameStore? = null) =
        GameSession(SavedGame(OwareMatch(rules = rules), mode, 7uL), onChange = { store?.save(it) })

    @Test
    fun `resigning against the computer gives it the game`() {
        val s = session(vsAI, RuleSet.namNam)
        assertTrue(s.canEndGame)
        s.resign()
        assertEquals(GameOutcome.Win(Player.North, GameEndReason.Agreement), s.state.outcome)
        assertFalse(s.canEndGame)
        assertEquals("You lose — by agreement", s.gameOverTitle)
    }

    @Test
    fun `either player can resign in Pass and Play`() {
        val s = session(GameMode.PassAndPlay, RuleSet.abapa)
        s.resign(Player.North)
        assertEquals(GameOutcome.Win(Player.South, GameEndReason.Agreement), s.state.outcome)

        // Nobody named: whoever is to move resigns.
        val other = session(GameMode.PassAndPlay, RuleSet.abapa)
        other.play(0)
        other.resign()
        assertEquals(GameOutcome.Win(Player.South, GameEndReason.Agreement), other.state.outcome)
    }

    @Test
    fun `stopping in Abapa ends the game on the scores`() {
        val s = session(GameMode.PassAndPlay, RuleSet.abapa)
        assertTrue(s.canAgreeToStop)
        s.agreeToStop()
        assertEquals(GameEndReason.Agreement, s.state.outcome?.reason)
        assertEquals(48, s.state.totalSeeds)
        assertTrue(s.state.houses.all { it == 0 }, "each side kept its own seeds")
        assertFalse(s.canAgreeToStop)
    }

    @Test
    fun `stopping in Nam-Nam ends only the round`() {
        val s = session(GameMode.PassAndPlay, RuleSet.namNam)
        s.agreeToStop()
        assertNull(s.state.outcome, "the game goes on")
        assertEquals(2, s.state.round)
        assertNotNull(s.roundMessage)
        assertEquals("Round 1: A 24, B 24 — houses stay as they were. A 6, B 6", s.roundMessage)
    }

    // region Not in the iOS tests: what Android keeps differently (a match and its stops, not every position)

    @Test
    fun `a resignation and a stop are saved, and the game comes back as it was left`() {
        val folder = TestSupport.folder()
        val store = GameStore(folder)

        val resigned = session(vsAI, RuleSet.abapa, store)
        resigned.play(2)
        resigned.resign()
        val back = GameSession(assertNotNull(store.load()))
        assertEquals(resigned.state.outcome, back.state.outcome)
        assertEquals(resigned.saved, back.saved)

        // Nam-Nam: a move, the round stopped, then two moves of the next round.
        val stopped = session(GameMode.PassAndPlay, RuleSet.namNam, store)
        stopped.play(0)
        stopped.agreeToStop()
        repeat(2) { assertNotNull(stopped.play(stopped.state.legalMoves().first().absoluteIndex)) }
        assertEquals(listOf(1), stopped.stops)
        val again = GameSession(assertNotNull(store.load()))
        assertEquals(stopped.state.fingerprint, again.state.fingerprint)
        assertEquals(2, again.state.round)
        assertEquals(stopped.saved, again.saved)

        // Abapa: stopped and counted.
        val counted = session(GameMode.PassAndPlay, RuleSet.abapa, store)
        counted.play(2)
        counted.agreeToStop()
        assertEquals(counted.state.outcome, assertNotNull(store.load()).state().outcome)
    }

    @Test
    fun `a saved game whose stops the rules do not allow is treated as no save`() {
        val folder = TestSupport.folder()
        val store = GameStore(folder)
        val s = session(GameMode.PassAndPlay, RuleSet.namNam, store)
        s.play(0)
        s.agreeToStop()
        s.play(s.state.legalMoves().first().absoluteIndex)
        val good = File(folder, "game.json").readText()
        assertTrue("\"stops\":[1]" in good, good)
        assertNotNull(store.load())
        for (stops in listOf("[9]", "[-1]", "[1,0]", "[\"1\"]", "[1.5]", (0..80).map { 1 }.toString().replace(" ", ""))) {
            File(folder, "game.json").writeText(good.replace("\"stops\":[1]", "\"stops\":$stops"))
            assertNull(store.load(), stops)
        }
        // An Abapa game that goes on after it was stopped and counted.
        val abapa = session(GameMode.PassAndPlay, RuleSet.abapa, store)
        abapa.play(0)
        abapa.agreeToStop()
        val ended = File(folder, "game.json").readText()
        assertNotNull(store.load())
        File(folder, "game.json").writeText(ended.replace("\"houses\":[0]", "\"houses\":[0,7]"))
        assertNull(store.load())
    }

    @Test
    fun `undo takes back a stop, and a resignation with the move before it`() {
        val s = session(GameMode.PassAndPlay, RuleSet.namNam)
        s.play(0)
        val before = s.state
        s.agreeToStop()
        assertEquals(2, s.state.round)
        s.undo()
        assertEquals(before.fingerprint, s.state.fingerprint)
        assertEquals(emptyList(), s.stops)
        assertEquals(listOf(0), s.match.houses)

        // As on iOS, a resignation is not a move of its own: undo goes back past the last move too.
        s.resign(Player.South)
        assertTrue(s.state.isOver)
        s.undo()
        assertFalse(s.state.isOver)
        assertNull(s.match.resignedBy)
        assertEquals(emptyList(), s.match.houses)

        // Nothing played, then resigned: nothing to take back.
        val fresh = session(GameMode.PassAndPlay, RuleSet.abapa)
        fresh.resign()
        assertFalse(fresh.canUndo)
    }

    @Test
    fun `a new game after a stop or a resignation starts clean`() {
        val s = session(GameMode.PassAndPlay, RuleSet.namNam)
        s.agreeToStop()
        s.resign(Player.South)
        s.playAgain()
        assertEquals(emptyList(), s.stops)
        assertNull(s.match.resignedBy)
        assertNull(s.roundMessage)
        assertEquals(1, s.state.round)
        assertTrue(s.canEndGame)
    }

    // endregion
}
