package com.richardforjoe.oware

import com.richardforjoe.oware.ai.Difficulty
import com.richardforjoe.oware.ai.Personality
import com.richardforjoe.oware.engine.GameEndReason
import com.richardforjoe.oware.engine.GameOutcome
import com.richardforjoe.oware.engine.OwareMatch
import com.richardforjoe.oware.engine.Player
import com.richardforjoe.oware.engine.RuleSet
import com.richardforjoe.oware.game.GameMode
import com.richardforjoe.oware.game.GameSession
import com.richardforjoe.oware.game.GameStore
import com.richardforjoe.oware.game.SavedGame
import java.nio.file.Files
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** A game against the computer: whose turn it is, its replies, undo, hints, levels, saving. */
class ComputerGameTest {
    private fun session(level: Difficulty = Difficulty.Strong, rules: RuleSet = RuleSet.abapa, human: Player = Player.South, seed: ULong = 7uL) =
        GameSession(SavedGame(OwareMatch(rules = rules), GameMode.VersusAI(level, humanPlays = human), seed))

    /** The computer's reply, with no clock so the test plays the same on any machine. */
    private fun GameSession.reply() = assertNotNull(playComputer(assertNotNull(assertNotNull(computerThinking(null))())))

    @Test
    fun `you move, then the computer, and the words say whose turn it is`() {
        val session = session()
        assertEquals("vs Strategist", session.mode.title)
        assertEquals("Your move", session.turnText)
        assertTrue(session.humanToMove)
        assertNull(session.computerThinking(null), "the computer does not think on your turn")
        assertNotNull(session.play(2))
        assertEquals("…", session.turnText)
        assertTrue(session.computerToMove)
        session.isThinking = true
        assertEquals("Thinking…", session.turnText)
        session.isThinking = false
        assertNull(session.play(3), "you cannot move for the computer")
        assertNull(session.message)
        val reply = session.reply()
        assertEquals(Player.North, reply.move.player)
        assertEquals("Your move", session.turnText)
        assertEquals(2, session.match.houses.size)
    }

    @Test
    fun `the computer's answer is not played into a position it was not chosen for`() {
        val session = session()
        session.play(2)
        val thinking = assertNotNull(session.computerThinking(null))
        session.undo()
        val late = assertNotNull(thinking())
        assertNull(session.playComputer(late), "it is your turn again")
        assertEquals(emptyList(), session.match.houses)
    }

    @Test
    fun `undo takes back the computer's reply and your move together`() {
        val session = session()
        assertFalse(session.canUndo)
        session.play(2)
        assertTrue(session.canUndo, "your own move can be taken back while the computer thinks")
        session.reply()
        session.play(0)
        session.reply()
        assertEquals(4, session.match.houses.size)
        session.undo()
        assertEquals(2, session.match.houses.size)
        assertTrue(session.humanToMove)
        session.undo()
        assertEquals(0, session.match.houses.size)
        assertFalse(session.canUndo)
    }

    @Test
    fun `when the computer opens, there is nothing to undo until you have moved, and undo gives it the opening again`() {
        val session = session(human = Player.North)
        // South, the computer, opens.
        assertTrue(session.computerToMove)
        assertFalse(session.canUndo)
        session.reply()
        assertFalse(session.canUndo, "only the computer has moved")
        session.play(session.state.legalMoves().first().absoluteIndex)
        assertTrue(session.canUndo)
        session.undo()
        assertEquals(1, session.match.houses.size, "back to your first turn, the computer's opening kept")
        assertTrue(session.humanToMove)
    }

    @Test
    fun `whole games against every level end, under both rules, and say who won`() {
        for (rules in listOf(RuleSet.abapa, RuleSet.namNam)) {
            for (level in listOf(Difficulty.Beginner, Difficulty.Learner, Difficulty.Strong)) {
                val session = session(level, rules, seed = 11uL + level.rawValue.toULong())
                val random = Random(level.rawValue)
                var turns = 0
                while (!session.state.isOver) {
                    if (session.humanToMove) {
                        val legal = session.state.legalMoves()
                        assertNotNull(session.play(legal[random.nextInt(legal.size)].absoluteIndex))
                    } else {
                        session.reply()
                    }
                    turns += 1
                    assertTrue(turns < 20_000, "the game ends")
                }
                val title = assertNotNull(session.gameOverTitle)
                assertTrue(title.startsWith("You win") || title.startsWith("You lose") || title.startsWith("Draw"), title)
                assertNull(session.computerThinking(null))
                assertFalse(session.canHint)
            }
        }
    }

    @Test
    fun `the words for the end of a game against the computer are the iOS app's`() {
        val mode = GameMode.VersusAI(Difficulty.Beginner, humanPlays = Player.North)
        assertEquals("You win", GameSession.describe(GameOutcome.Win(Player.North, GameEndReason.ReachedWinningSeeds), mode))
        assertEquals("You lose — no moves left", GameSession.describe(GameOutcome.Win(Player.South, GameEndReason.NoLegalMoves), mode))
        assertEquals("Draw — on houses held after the last round", GameSession.describe(GameOutcome.Draw(GameEndReason.RoundLimit), mode))
    }

    @Test
    fun `a hint is a legal move, offered only on your turn, and shown only for the position it was found for`() {
        val session = session()
        assertTrue(session.canHint)
        val position = session.state
        val move = assertNotNull(assertNotNull(session.hintThinking())())
        assertTrue(position.isLegal(move))
        session.showHint(move, position)
        assertEquals(move.absoluteIndex, session.hintHouse)
        session.play(move.absoluteIndex)
        assertNull(session.hintHouse, "a move clears the hint")
        assertFalse(session.canHint)
        assertNull(session.hintThinking())
        session.showHint(move, position)
        assertNull(session.hintHouse, "a hint for an old position is not shown")
    }

    @Test
    fun `the level can be changed in the middle of a game and the position is kept`() {
        val session = session(Difficulty.Beginner)
        session.play(2)
        session.reply()
        val before = session.state
        assertTrue(session.canChangeDifficulty)
        session.changeDifficulty(Difficulty.Grandmaster)
        assertEquals(before, session.state)
        assertEquals("vs Grandmaster", session.mode.title)
        assertEquals("Now playing against Grandmaster", session.message)
        assertFalse(GameSession(RuleSet.abapa).canChangeDifficulty, "not in Pass & Play")
    }

    @Test
    fun `play again keeps the level and you still open`() {
        val session = session(Difficulty.Learner)
        val random = Random(1)
        while (!session.state.isOver) {
            if (session.humanToMove) session.play(session.state.legalMoves().let { it[random.nextInt(it.size)] }.absoluteIndex) else session.reply()
        }
        val seed = session.aiSeed
        session.playAgain()
        assertEquals(GameMode.VersusAI(Difficulty.Learner), session.mode)
        assertTrue(session.humanToMove)
        assertEquals("Your move", session.turnText)
        assertTrue(session.aiSeed != seed, "a new game rolls the computer's slips afresh")
    }

    @Test
    fun `a game against the computer is saved with its level, style and side, and comes back the same`() {
        val store = GameStore(Files.createTempDirectory("lelu-oware-test").toFile())
        val mode = GameMode.VersusAI(Difficulty.Master, Personality.trickster, Player.North)
        val session = GameSession(SavedGame(OwareMatch(rules = RuleSet.namNam), mode, ULong.MAX_VALUE - 5uL), store::save)
        session.reply()
        val loaded = assertNotNull(store.load())
        assertEquals(session.saved, loaded)
        assertEquals(mode, loaded.mode)
        assertEquals("vs Strategist", GameSession(loaded).mode.title)
    }
}
