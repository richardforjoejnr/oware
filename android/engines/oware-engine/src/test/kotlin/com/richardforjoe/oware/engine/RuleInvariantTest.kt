package com.richardforjoe.oware.engine

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.test.fail

/**
 * What must hold in every game whatever the moves, checked over seeded random games under every
 * rule combination. Unlike `RulesVectorTest` these games are made here, so they reach positions
 * the shared vectors do not. (The twin of the Swift engine's `FuzzTests` and part of
 * `RuleInvariantTests`.)
 */
class RuleInvariantTest {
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

    @Test
    fun `random games finish legally with all 48 seeds under every rule set`() {
        for ((index, rules) in ruleSets.withIndex()) {
            val random = Random(0xF022 + index)
            // Plenty for any real game: Abapa ends by repetition long before, Nam-Nam rounds are capped.
            val plyLimit = if (rules.variant == RuleSet.Variant.Abapa) 2_000 else 5_000 * rules.maxRounds
            repeat(40) { game ->
                var state = GameState.initial(rules = rules, sideToMove = if (game % 2 == 0) Player.South else Player.North)
                var plies = 0
                while (!state.isOver) {
                    val legal = state.legalMoves()
                    assertTrue(legal.isNotEmpty(), "a game that is not over has a move\n$state")
                    assertTrue(legal.all { it.player == state.sideToMove && state.owner(it.absoluteIndex) == it.player }, "legal moves are the mover's own houses")
                    val result = state.applying(legal[random.nextInt(legal.size)])
                    assertTrue(result.events.isNotEmpty(), "a move has events")
                    val next = result.state
                    assertEquals(GameState.TOTAL_SEEDS, next.totalSeeds, "48 seeds after ${result.move}\n$state")
                    assertTrue(next.houses.all { it >= 0 } && next.stores.all { it >= 0 }, "no negative seeds")
                    assertEquals(16, next.fingerprint.length)
                    assertNotEquals(state.fingerprint, next.fingerprint, "a move changes the fingerprint")
                    if (rules.variant == RuleSet.Variant.Abapa) assertEquals(GameState.defaultTerritory, next.territory, "Abapa rows never change hands")
                    state = next
                    plies += 1
                    if (plies > plyLimit) fail("the game did not finish\n$state")
                }
                assertTrue(state.legalMoves().isEmpty(), "nothing is legal once the game is over")
                val over = assertFailsWith<MoveException> { state.applying(Move(state.sideToMove, 0)) }
                assertEquals(MoveError.GameIsOver, over.error)
            }
        }
    }

    @Test
    fun `a move is refused for the reason the rules give`() {
        val opening = GameState.initial()
        assertEquals(MoveError.NotYourTurn, assertFailsWith<MoveException> { opening.applying(Move(Player.North, 7)) }.error)
        assertEquals(MoveError.NotYourHouse, assertFailsWith<MoveException> { opening.applying(Move(Player.South, 7)) }.error)
        val emptied = opening.applying(Move(Player.South, 2)).state.applying(Move(Player.North, 9)).state
        assertEquals(MoveError.EmptyHouse, assertFailsWith<MoveException> { emptied.applying(Move(Player.South, 2)) }.error)
        assertFailsWith<IllegalArgumentException> { Move(Player.South, 12) }
    }

    @Test
    fun `a state does not change when a move is played from it`() {
        val opening = GameState.initial(rules = RuleSet.namNam)
        val copy = opening.copy()
        opening.applying(Move(Player.South, 3))
        assertEquals(copy, opening)
        assertEquals(mapOf(opening.positionKey to 1), opening.positionCounts)
    }

    /** Pinned in the Swift engine too (`FingerprintTests`): two apps compare these to check a game. */
    @Test
    fun `the fingerprint of the opening is pinned`() {
        assertEquals("2de35c20d63699b4", GameState.initial(rules = RuleSet.abapa).fingerprint)
        assertNotEquals(GameState.initial(rules = RuleSet.abapa).fingerprint, GameState.initial(rules = RuleSet.namNam).fingerprint)
    }

    @Test
    fun `notation names the house`() {
        assertEquals("A1", Move(Player.South, 0).notation)
        assertEquals("B6", Move(Player.North, 11).notation)
        assertEquals(Move(Player.North, 8), Move.fromNotation(" b3 "))
        assertNull(Move.fromNotation("A7"))
        assertNull(Move.fromNotation("C1"))
        assertNull(Move.fromNotation("A"))
    }

    @Test
    fun `text that is not a match is refused, not crashed on`() {
        for (text in listOf("", "not json", "[]", "{}", """{"version":2,"rules":{},"houses":[]}""",
            """{"version":2,"rules":{"grandSlam":"forfeitCapture","mustFeed":true,"winningSeeds":25,"repetitionLimit":3},"houses":["2"]}""")) {
            val refused = assertFailsWith<OwareMatch.Refused>(text) { OwareMatch.decode(text) }
            assertTrue(refused.failure is OwareMatch.Failure.Unreadable, "$text: ${refused.failure}")
        }
        // Older matches have no variant, maxRounds, starter, matchID or game.
        val old = OwareMatch.decode("""{"version":1,"rules":{"grandSlam":"forfeitCapture","mustFeed":true,"winningSeeds":25,"repetitionLimit":3},"houses":[2]}""")
        assertEquals(RuleSet.abapa, old.rules)
        assertEquals(Player.South, old.starter)
        assertEquals(1, old.game)
    }

    @Test
    fun `a match written and read back is the same match`() {
        val match = OwareMatch(rules = RuleSet.namNam, starter = Player.North, game = 3, houses = listOf(7, 2), resignedBy = Player.South)
        assertEquals(match, OwareMatch.decode(match.encoded()))
    }
}
