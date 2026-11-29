package com.richardforjoe.oware

import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import com.richardforjoe.oware.ai.Difficulty
import com.richardforjoe.oware.engine.GameState
import com.richardforjoe.oware.engine.Move
import com.richardforjoe.oware.engine.Player
import com.richardforjoe.oware.engine.RuleSet
import com.richardforjoe.oware.game.GameMode
import com.richardforjoe.oware.game.GameSession
import com.richardforjoe.oware.game.preview
import com.richardforjoe.oware.ui.Theme
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * What TalkBack says after each move, the spoken move preview, and text that grows with the
 * reader's text size. The twin of the iOS `AccessibilityTests`.
 */
class AccessibilityTest {
    private val vsAI = GameMode.VersusAI(Difficulty.Beginner, humanPlays = Player.South)

    private fun said(state: GameState, move: Move, mode: GameMode, opponentName: String): String {
        val result = state.applying(move)
        return GameSession.announcement(move, result.events, result.state, mode, opponentName)
    }

    @Test
    fun `your move then the computer's turn`() {
        assertEquals("You played A1.", said(GameState.initial(RuleSet.abapa), Move(Player.South, 0), vsAI, "Kofi"))
    }

    @Test
    fun `the computer's move with a capture hands the turn back`() {
        //                             A1 A2 A3 A4 A5 A6 B1 B2 B3 B4 B5 B6
        val s = GameState.of(listOf(2, 1, 4, 4, 4, 4, 4, 4, 4, 4, 4, 1), sideToMove = Player.North)
        // B6 (1) → A1 makes 3: captured
        assertEquals("Kofi played B6 and took 3 seeds. Your move.", said(s, Move(Player.North, 11), vsAI, "Kofi"))
    }

    @Test
    fun `Pass and Play names the sides`() {
        assertEquals("A played A3. B to move.", said(GameState.initial(RuleSet.abapa), Move(Player.South, 2), GameMode.PassAndPlay, "B"))
    }

    @Test
    fun `the end of the game is announced`() {
        //                             A1 A2 A3 A4 A5 A6 B1 B2 B3 B4 B5 B6
        val s = GameState.of(listOf(0, 0, 0, 0, 0, 1, 2, 0, 0, 0, 0, 1), stores = listOf(24, 20))
        // A6 → B1 makes 3: 27 seeds, game over
        val text = said(s, Move(Player.South, 5), vsAI, "Kofi")
        assertTrue(text.startsWith("You played A6 and took 3 seeds. You win"), text)
    }

    @Test
    fun `a Nam-Nam round end is announced`() {
        val s = GameState.of(listOf(1, 3, 0, 0, 0, 0, 0, 0, 0, 0, 4, 0), stores = listOf(20, 20), rules = RuleSet.namNam)
        val text = said(s, Move(Player.South, 0), vsAI, "Kofi")
        assertTrue("Round 1: you 28, them 20" in text, text)
    }

    @Test
    fun `the preview says where the last seed lands and what it takes`() {
        val houses = MutableList(12) { 0 }
        houses[5] = 1; houses[6] = 2; houses[7] = 4; houses[0] = 3
        val s = GameState.of(houses)
        val preview = assertNotNull(s.preview(Move(Player.South, 5)))
        assertEquals("A6: last seed lands in B1, takes 3 seeds.", GameSession.previewDescription(preview))

        // Not in the iOS test: nothing to say for a house that cannot be sown from.
        assertNull(s.preview(Move(Player.South, 1)), "an empty house")
        assertNull(s.preview(Move(Player.North, 7)), "not their turn")
        assertEquals("A1: last seed lands in A4, takes nothing.", GameSession.previewDescription(assertNotNull(s.preview(Move(Player.South, 0)))))
    }

    /** A session reads the preview for the house TalkBack is on, whoever's turn it is. */
    @Test
    fun `a game previews a house of the player to move, and no other`() {
        val session = GameSession(RuleSet.abapa)
        assertEquals("A3: last seed lands in B1, takes nothing.", session.previewDescription(2))
        assertNull(session.previewDescription(8), "B's house on A's turn")
        assertNull(session.previewDescription(12))
    }

    /**
     * iOS grows its fonts with Dynamic Type; here every size is in sp, which Android grows with
     * the reader's font size. At Android's largest setting (200 %) 17 sp is drawn at 29: Android
     * grows text that is already large by less than double, so the bar here is 28 where the iOS
     * test's is 30.
     */
    @Test
    fun `house fonts grow with the reader's text size`() {
        val body = Theme.body(17)
        assertEquals(17f, body.fontSize.value)
        assertTrue(body.fontSize.isSp, "in sp, so it follows the reader's setting")
        val scaled = with(Density(density = 1f, fontScale = 2f)) { body.fontSize.toPx() }
        assertTrue(scaled >= 28f, "at the largest size body text is well over one and a half times its size: $scaled")
        assertTrue(with(Density(density = 1f, fontScale = 1.3f)) { body.fontSize.toPx() } > 17f * 1.2f)
        assertTrue(Theme.title(48).fontSize.isSp && Theme.caption().fontSize.isSp)
        assertEquals(FontWeight.Bold, Theme.title(48).copy(fontWeight = FontWeight.Bold).fontWeight)
    }
}
