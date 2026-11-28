package com.richardforjoe.oware.ai

import com.richardforjoe.oware.engine.GameState
import com.richardforjoe.oware.engine.Move
import com.richardforjoe.oware.engine.OwareMatch
import com.richardforjoe.oware.engine.Player
import com.richardforjoe.oware.engine.RuleSet
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.test.fail

/**
 * Seeded whole-game fuzzing: random movers and low-depth computer players play complete games
 * under every rule combination, and every ply is checked. The twin of the Swift `FuzzTests`.
 * (`RuleInvariantTest` has an older test of the same kind with random movers only.)
 */
class FuzzTest {
    private val ruleSets: List<RuleSet> = buildList {
        for (mustFeed in listOf(true, false)) {
            for (grandSlam in RuleSet.GrandSlamRule.entries) {
                add(RuleSet(variant = RuleSet.Variant.Abapa, grandSlam = grandSlam, mustFeed = mustFeed))
            }
            add(RuleSet(variant = RuleSet.Variant.NamNam, mustFeed = mustFeed))
        }
        add(RuleSet(repetitionLimit = 2))
        add(RuleSet(variant = RuleSet.Variant.NamNam, repetitionLimit = 2, maxRounds = 5))
    }

    private sealed interface Mover {
        data object Random : Mover
        data class Analyse(val depth: Int) : Mover
        data class Computer(val ai: AIPlayer) : Mover
    }

    /**
     * Swift: `wholeGames`, over the same ten rule sets, the same five movers in every pairing, and
     * the same seed for each rule set. Which move a random mover or a slip picks is this engine's
     * own, so the games are other games than Swift plays. Where Swift saves the state as JSON every
     * fifty moves and reads it back, this saves the match, which is what Android saves.
     */
    @Test
    fun `random and AI players finish every game legally, with all 48 seeds`() {
        for (rules in ruleSets) {
            // A stable seed per rule set, the one Swift makes from the same name.
            val name = "${rules.variant.rawValue}/${rules.grandSlam.rawValue}/${rules.mustFeed}/${rules.repetitionLimit}/${rules.maxRounds}"
            val rng = SeededGenerator(name.toByteArray(Charsets.UTF_8).fold(0xF022uL) { hash, byte -> (hash xor (byte.toULong() and 0xFFuL)) * 0x100000001B3uL })
            val movers = listOf(
                Mover.Random, Mover.Analyse(1), Mover.Analyse(2), Mover.Computer(AIPlayer(Difficulty.Beginner)),
                Mover.Computer(AIPlayer(Difficulty.Learner, Personality.trickster)),
            )
            // Plenty for any real game: Abapa ends by repetition long before, Nam-Nam rounds are capped.
            val plyLimit = if (rules.variant == RuleSet.Variant.Abapa) 2_000 else 5_000 * rules.maxRounds
            for (game in 0 until 40) {   // covers every south/north pairing of the five movers
                val south = movers[game % movers.size]
                val north = movers[(game / movers.size + game) % movers.size]
                var state = GameState.initial(rules = rules)
                val played = mutableListOf<Int>()
                while (!state.isOver) {
                    val legal = state.legalMoves()
                    assertTrue(legal.isNotEmpty(), "a game that is not over must have a move\n$state")
                    val move: Move? = when (val mover = if (state.sideToMove == Player.South) south else north) {
                        Mover.Random -> legal[rng.below(legal.size)]
                        is Mover.Analyse -> AIPlayer.analyse(state, mover.depth)?.move
                        is Mover.Computer -> mover.ai.chooseMove(state, rng.next())
                    }
                    val chosen = assertNotNull(move, "$name: no move chosen\n$state")
                    assertTrue(chosen in legal, "$chosen is not legal\n$state")
                    val result = state.applying(chosen)
                    played += chosen.absoluteIndex
                    assertEquals(48, result.state.totalSeeds, "$chosen\n$state")
                    assertTrue(result.state.houses.all { it >= 0 } && result.state.stores.all { it >= 0 })
                    assertTrue(result.events.isNotEmpty())
                    state = result.state
                    if (played.size % 50 == 0) {
                        assertEquals(state, OwareMatch.decode(OwareMatch(rules = rules, houses = played.toList()).encoded()).state())
                    }
                    if (played.size > plyLimit) fail("$name: game did not finish\n$state")
                }
                assertTrue(state.legalMoves().isEmpty())
                assertEquals(48, state.totalSeeds)
            }
        }
    }
}
