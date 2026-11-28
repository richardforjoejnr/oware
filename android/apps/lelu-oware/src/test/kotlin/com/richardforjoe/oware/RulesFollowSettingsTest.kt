package com.richardforjoe.oware

import com.richardforjoe.oware.engine.GameState
import com.richardforjoe.oware.engine.MoveEvent
import com.richardforjoe.oware.engine.OwareMatch
import com.richardforjoe.oware.engine.Player
import com.richardforjoe.oware.engine.RuleSet
import com.richardforjoe.oware.game.GameMode
import com.richardforjoe.oware.game.GameSession
import com.richardforjoe.oware.game.SavedGame
import com.richardforjoe.oware.game.Tutorial
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * The lesson and the riddles follow the rules chosen in Settings, and each lesson teaches what
 * the engine actually does. The twin of the iOS `RulesFollowSettingsTests` (its Journey stars
 * test is in `JourneyTest`).
 */
class RulesFollowSettingsTest {
    private fun step(variant: RuleSet.Variant, title: String): Tutorial.Step =
        assertNotNull(Tutorial.steps(variant).firstOrNull { it.title == title }, title)

    private fun play(step: Tutorial.Step, variant: RuleSet.Variant): Pair<GameState, List<MoveEvent>> {
        val start = assertNotNull(step.position, step.title)
        assertEquals(variant, start.rules.variant, step.title)
        val notation = assertNotNull(step.requiredMove, step.title).notation
        val move = assertNotNull(start.legalMoves().firstOrNull { it.notation == notation }, "${step.title}: $notation must be legal")
        val result = start.applying(move)
        assertEquals(start.totalSeeds, result.state.totalSeeds, "${step.title}: no seed is lost or made")
        if (variant == RuleSet.Variant.NamNam) assertEquals(48, result.state.totalSeeds, step.title)
        return result.state to result.events
    }

    private fun captures(events: List<MoveEvent>): List<MoveEvent.Capture> = events.filterIsInstance<MoveEvent.Capture>()
    private fun relayed(events: List<MoveEvent>): Boolean = events.any { it is MoveEvent.Relay }

    @Test
    fun `every lesson position is a real one and the move it asks for is legal in it`() {
        for (variant in listOf(RuleSet.Variant.Abapa, RuleSet.Variant.NamNam)) {
            for (step in Tutorial.steps(variant)) {
                val start = Tutorial.position(step, variant)
                assertEquals(variant, start.rules.variant, "$variant · ${step.title}")
                // Nam-Nam counts every seed (a round ends on them), so its lessons are whole 48-seed
                // positions; the Abapa lessons show only the houses they are about, as on iOS.
                if (variant == RuleSet.Variant.NamNam || step.position == null) assertEquals(48, start.totalSeeds, "$variant · ${step.title}")
                assertEquals(Player.South, start.sideToMove, "$variant · ${step.title}: the learner plays A")
                val move = step.requiredMove
                if (move == null) {
                    assertEquals(null, step.afterText, "$variant · ${step.title}: nothing to play, nothing to say after")
                } else {
                    assertEquals(Player.South, move.player)
                    assertTrue(start.isLegal(move), "$variant · ${step.title}: ${move.notation} must be legal")
                    assertNotNull(step.afterText, "$variant · ${step.title}")
                }
            }
        }
    }

    @Test
    fun `Nam-Nam lesson moves do what the lesson says`() {
        val namNam = RuleSet.Variant.NamNam

        var (s, e) = play(step(namNam, "Sowing"), namNam)
        assertFalse(relayed(e)); assertTrue(captures(e).isEmpty()); assertEquals(Player.North, s.sideToMove)

        e = play(step(namNam, "Roaming"), namNam).second
        assertTrue(relayed(e)); assertTrue(captures(e).isEmpty())

        e = play(step(namNam, "Making four"), namNam).second
        assertEquals(listOf(1), captures(e).map { it.house }); assertEquals(Player.South, captures(e).first().by)

        e = play(step(namNam, "Four on their side"), namNam).second
        assertEquals(listOf(6), captures(e).map { it.house }); assertEquals(Player.South, captures(e).first().by)

        e = play(step(namNam, "Careful"), namNam).second
        assertEquals(listOf(6), captures(e).map { it.house }); assertEquals(Player.North, captures(e).first().by)

        val feeding = step(namNam, "Feeding")
        assertEquals(listOf("A6"), assertNotNull(feeding.position).legalMoves().map { it.notation }, "only the feeding move is legal")
        s = play(feeding, namNam).first
        assertTrue(s.houses.drop(6).sum() > 0)

        val last = play(step(namNam, "The last four"), namNam)
        assertTrue(last.second.any { it is MoveEvent.RoundOver })
        assertEquals(28, last.first.roundHistory.last().southSeeds)
        assertEquals(7, last.first.roundHistory.last().southHouses)
    }

    /** Not in the iOS tests: the same check for the Abapa lesson. */
    @Test
    fun `Abapa lesson moves do what the lesson says`() {
        val abapa = RuleSet.Variant.Abapa

        val sowing = step(abapa, "Sowing")
        val sown = Tutorial.position(sowing, abapa).applying(assertNotNull(sowing.requiredMove))
        assertEquals(listOf(4, 4, 0, 5, 5, 5, 5, 4, 4, 4, 4, 4), sown.state.houses, "into A4, A5, A6 and B1")

        play(step(abapa, "Capturing"), abapa).let { (state, events) ->
            assertEquals(listOf(6), captures(events).map { it.house })
            assertEquals(3, state.store(Player.South))
        }

        play(step(abapa, "Chains"), abapa).let { (state, events) ->
            assertEquals(listOf(9, 8, 7, 6), captures(events).map { it.house }, "captures walk backwards")
            assertEquals(10, state.store(Player.South), "ten seeds in one move")
        }

        play(step(abapa, "Not everything"), abapa).let { (state, events) ->
            assertTrue(events.any { it is MoveEvent.GrandSlamForfeited })
            assertTrue(captures(events).isEmpty())
            assertEquals(0, state.store(Player.South), "the seeds stayed")
        }

        val feeding = step(abapa, "Feeding")
        assertEquals(listOf("A6"), assertNotNull(feeding.position).legalMoves().map { it.notation }, "only the feeding move is legal")
        assertTrue(play(feeding, abapa).first.houses.drop(6).sum() > 0)
    }

    /** On iOS this asks `GameSession.startTutorial`; here the lesson's own rules answer. */
    @Test
    fun `lesson follows the chosen rules`() {
        val namNam = Tutorial.steps(RuleSet.Variant.NamNam)
        assertEquals(Tutorial.namNamSteps, namNam)
        assertEquals(9, namNam.size)
        assertEquals(RuleSet.namNam, Tutorial.position(namNam[0], RuleSet.Variant.NamNam).rules)
        assertEquals(GameState.initial(RuleSet.namNam), Tutorial.position(namNam[0], RuleSet.Variant.NamNam))

        val abapa = Tutorial.steps(RuleSet.Variant.Abapa)
        assertEquals(Tutorial.steps, abapa)
        assertEquals(7, abapa.size)
        assertEquals(GameState.initial(RuleSet.abapa), Tutorial.position(abapa[0], RuleSet.Variant.Abapa))
    }

    @Test
    fun `Play again and the next opponent keep the rules`() {
        val session = GameSession(SavedGame(OwareMatch(rules = RuleSet.namNam), GameMode.JourneyMatch(chapter = 0, opponent = 0), 1uL))
        assertEquals(RuleSet.Variant.NamNam, session.state.rules.variant)
        session.playAgain() // Play again
        assertEquals(RuleSet.Variant.NamNam, session.state.rules.variant)
        assertEquals(GameMode.JourneyMatch(0, 0), session.mode)
        session.newGame(GameMode.JourneyMatch(chapter = 0, opponent = 1)) // Next opponent
        assertEquals(RuleSet.Variant.NamNam, session.state.rules.variant)
        val abapa = GameSession(RuleSet.abapa)
        abapa.playAgain()
        assertEquals(RuleSet.Variant.Abapa, abapa.state.rules.variant)
        abapa.newGame(GameMode.PassAndPlay)
        assertEquals(RuleSet.abapa, abapa.rules)
    }

    @Test
    fun `riddles follow the chosen rules`() {
        val library = TestSupport.library(variant = RuleSet.Variant.NamNam)
        assertTrue(library.puzzles.isNotEmpty())
        assertTrue(library.puzzles.all { it.state.rules.variant == RuleSet.Variant.NamNam && it.id.startsWith("namNam-") })
        library.variant = RuleSet.Variant.Abapa
        assertTrue(library.puzzles.isNotEmpty())
        assertTrue(library.puzzles.all { it.state.rules.variant == RuleSet.Variant.Abapa })
    }
}
