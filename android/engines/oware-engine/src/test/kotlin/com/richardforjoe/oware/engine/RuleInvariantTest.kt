package com.richardforjoe.oware.engine

import kotlin.math.abs
import kotlin.math.max
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.test.fail

/**
 * What must hold in every game whatever the moves, checked over seeded random games under every
 * rule combination. Unlike `RulesVectorTest` these games are made here, so they reach positions
 * the shared vectors do not.
 *
 * The second half is the twin of the Swift `RuleInvariantTests`, test for test: each property is
 * checked at every move of many random games under Abapa with each grand-slam rule and under
 * Nam-Nam. Swift picks moves with its own `randomElement`, so these are other games than Swift
 * plays: as many of them, and the same on every run. The first half is older and this engine's
 * own; its random games go with `FuzzTest`, the twin of the Swift `FuzzTests`.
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

    // region The twins of the Swift RuleInvariantTests

    /** The Swift `RuleInvariantTests.ruleSets`. */
    private val swiftRuleSets: List<RuleSet> = listOf(
        RuleSet.abapa,
        RuleSet(grandSlam = RuleSet.GrandSlamRule.IllegalMove),
        RuleSet(grandSlam = RuleSet.GrandSlamRule.CaptureEndsGame),
        RuleSet.namNam,
    )

    private fun name(r: RuleSet) = "${r.variant.rawValue}/${r.grandSlam.rawValue}"

    /** Plays `games` random games and hands each (before, move, events, after) to `check`. */
    private fun forEachMove(rules: RuleSet, seed: ULong, games: Int, check: (GameState, Move, List<MoveEvent>, GameState) -> Unit) {
        val rng = LCG(seed)
        repeat(games) {
            var s = GameState.initial(rules = rules)
            var plies = 0
            while (!s.isOver && plies < 5_000) {
                val move = rng.pick(s.legalMoves()) ?: break
                val result = s.applying(move)
                check(s, move, result.events, result.state)
                s = result.state
                plies += 1
            }
            assertTrue(s.isOver, "${name(rules)}: a random game must finish")
        }
    }

    /** Swift: `seedsAreConserved`. */
    @Test
    fun `48 seeds, never negative, never more than 48 in a store`() {
        for (rules in swiftRuleSets) {
            forEachMove(rules, seed = 1uL, games = 80) { _, move, _, after ->
                assertEquals(48, after.totalSeeds, "${name(rules)} after $move\n$after")
                assertTrue(after.houses.all { it >= 0 } && after.stores.all { it in 0..48 })
            }
        }
    }

    /** Swift: `eventsAccountForEverySeed`. */
    @Test
    fun `every seed that moves is accounted for by the events`() {
        for (rules in swiftRuleSets) {
            forEachMove(rules, seed = 2uL, games = 80) { before, move, events, after ->
                var lifted = 0
                var sown = 0
                val won = intArrayOf(0, 0)
                var roundResult: RoundResult? = null
                for (e in events) {
                    when (e) {
                        is MoveEvent.PickUp -> lifted += e.seeds
                        is MoveEvent.Relay -> lifted += e.seeds
                        is MoveEvent.Sow -> sown += 1
                        is MoveEvent.Capture -> won[e.by.rawValue] += e.seeds
                        is MoveEvent.Sweep -> won[e.player.rawValue] += e.seeds
                        is MoveEvent.RoundOver -> roundResult = e.result
                        else -> Unit
                    }
                }
                // Seeds lifted but not sown were still in hand when the last four were taken.
                val inHand = lifted - sown
                assertTrue(inHand >= 0)
                if (inHand > 0) {
                    assertTrue(rules.variant == RuleSet.Variant.NamNam && roundResult != null, "only the last four can bank seeds from the hand")
                }
                // Store gains: compare with the round's totals when the round ended (stores are reset).
                val endStores = roundResult?.let { listOf(it.southSeeds, it.northSeeds) } ?: after.stores
                val gained = listOf(endStores[0] - before.stores[0], endStores[1] - before.stores[1])
                val lastFourTaker = events.filterIsInstance<MoveEvent.Capture>().lastOrNull()?.by
                val expected = won.toMutableList()
                if (inHand > 0 && lastFourTaker != null) expected[lastFourTaker.rawValue] += inHand
                assertEquals(expected, gained, "${name(rules)} $move: stores gained $gained, events say $expected\n$before")
            }
        }
    }

    /** Swift: `legalityIsExact`. (A refused move cannot change a Kotlin state: nothing can.) */
    @Test
    fun `legal moves play and everything else is refused with the right reason`() {
        for (rules in swiftRuleSets) {
            forEachMove(rules, seed = 3uL, games = 40) { before, _, _, _ ->
                val legal = before.legalMoves().toSet()
                for (house in 0 until 12) {
                    for (player in Player.entries) {
                        val move = Move(player, house)
                        if (move in legal) {
                            before.applying(move)
                            continue
                        }
                        val error = try {
                            before.applying(move)
                            null
                        } catch (refused: MoveException) {
                            refused.error
                        }
                        when (error) {
                            null -> fail("${name(rules)}: $move was not offered but played\n$before")
                            MoveError.NotYourTurn -> assertNotEquals(before.sideToMove, player)
                            MoveError.NotYourHouse -> assertNotEquals(player, before.territory[house])
                            MoveError.EmptyHouse -> assertEquals(0, before.houses[house])
                            MoveError.MustFeedOpponent -> assertTrue(before.sideIsEmpty(player.opponent))
                            MoveError.GrandSlamNotAllowed -> assertEquals(RuleSet.GrandSlamRule.IllegalMove, rules.grandSlam)
                            MoveError.GameIsOver -> fail("game was not over")
                        }
                    }
                }
            }
        }
    }

    /** Swift: `alwaysAMove`. */
    @Test
    fun `a game that is not over always has a move, and only from the mover's own houses`() {
        for (rules in swiftRuleSets) {
            forEachMove(rules, seed = 4uL, games = 80) { _, _, _, after ->
                val moves = after.legalMoves()
                if (after.isOver) {
                    assertTrue(moves.isEmpty())
                } else {
                    assertTrue(moves.isNotEmpty(), "${name(rules)}: stuck position\n$after")
                    assertTrue(moves.all { it.player == after.sideToMove && after.territory[it.absoluteIndex] == it.player && after.houses[it.absoluteIndex] > 0 })
                }
            }
        }
    }

    /** Swift: `previewMatchesPlay`. */
    @Test
    fun `the preview of a move matches what the move does`() {
        for (rules in swiftRuleSets) {
            forEachMove(rules, seed = 5uL, games = 60) { before, move, events, after ->
                val preview = assertNotNull(before.preview(move))
                val captured = events.sumOf { if (it is MoveEvent.Capture && it.by == move.player) it.seeds else 0 }
                val sweptOrRound = events.any { it is MoveEvent.Sweep || it is MoveEvent.RoundOver }
                if (!sweptOrRound) {
                    assertEquals(events.count { it is MoveEvent.Sow }, preview.path.size)
                    assertEquals(after.houses, preview.resultingHouses, "${name(rules)} $move\n$before")
                    assertEquals(captured, preview.capturedSeeds)
                }
                assertEquals(preview, before.preview(move), "previewing must not change the position")
            }
        }
    }

    /**
     * Swift: `applyingIsPure`, which checks that Swift's `applying` (a copy) agrees with `apply`
     * (in place). Kotlin has only `applying`; what is left to check is that playing a move leaves
     * the position it was played from as it was, and gives the same answer when asked again.
     */
    @Test
    fun `applying leaves the original untouched and gives the same answer twice`() {
        for (rules in swiftRuleSets) {
            forEachMove(rules, seed = 6uL, games = 40) { before, move, events, after ->
                val kept = before.copy(
                    houses = before.houses.toList(), stores = before.stores.toList(), territory = before.territory.toList(),
                    positionCounts = before.positionCounts.toMap(), roundHistory = before.roundHistory.toList(),
                )
                val result = before.applying(move)
                assertEquals(after, result.state)
                assertEquals(events, result.events)
                assertEquals(kept, before)
            }
        }
    }

    /** Swift: `deterministic`. */
    @Test
    fun `the same moves from the same start always give the same game`() {
        for (rules in swiftRuleSets) {
            val rng = LCG(7uL)
            repeat(30) {
                var s = GameState.initial(rules = rules)
                val moves = mutableListOf<Move>()
                while (!s.isOver) {
                    val m = rng.pick(s.legalMoves()) ?: break
                    s = s.applying(m).state
                    moves += m
                }
                var replay = GameState.initial(rules = rules)
                for (m in moves) replay = replay.applying(m).state
                assertEquals(s, replay)
            }
        }
    }

    /**
     * Swift: `savesResume`, which writes a `GameState` as JSON. Android saves the match (the
     * houses played) and replays it, so that is what is saved and read back here.
     */
    @Test
    fun `a game saved at any point resumes exactly`() {
        for (rules in swiftRuleSets) {
            val rng = LCG(8uL)
            repeat(20) {
                var s = GameState.initial(rules = rules)
                val played = mutableListOf<Int>()
                while (!s.isOver) {
                    val m = rng.pick(s.legalMoves()) ?: break
                    if (played.size % 5 == 0) {
                        val restored = OwareMatch.decode(OwareMatch(rules = rules, houses = played.toList()).encoded()).state()
                        assertEquals(s, restored)
                        assertEquals(s.legalMoves(), restored.legalMoves())
                        assertEquals(s.applying(m), restored.applying(m))
                    }
                    s = s.applying(m).state
                    played += m.absoluteIndex
                }
            }
        }
    }

    /** Swift: `resultsMatchScores`. */
    @Test
    fun `results match the scores`() {
        for (rules in swiftRuleSets) {
            forEachMove(rules, seed = 9uL, games = 80) { before, _, events, after ->
                val outcome = after.outcome ?: return@forEachMove
                assertEquals(MoveEvent.GameOver(outcome), events.last(), "the last event announces the result")
                if (rules.variant == RuleSet.Variant.Abapa) {
                    val a = after.stores[0]
                    val b = after.stores[1]
                    assertEquals(if (a == b) null else if (a > b) Player.South else Player.North, outcome.winner)
                    assertTrue(max(before.stores[0], before.stores[1]) < rules.winningSeeds, "the game would already have been over")
                    when (outcome.reason) {
                        GameEndReason.ReachedWinningSeeds -> assertTrue(max(a, b) >= rules.winningSeeds)
                        GameEndReason.GrandSlam -> {
                            assertEquals(RuleSet.GrandSlamRule.CaptureEndsGame, rules.grandSlam)
                            assertEquals(0, after.seedsOnBoard, "the mover keeps their own side")
                        }
                        GameEndReason.Repetition, GameEndReason.OpponentCouldNotBeFed, GameEndReason.NoLegalMoves ->
                            assertEquals(0, after.seedsOnBoard, "every seed left is swept into a store")
                        else -> fail("unexpected Abapa ending $outcome")
                    }
                } else {
                    val last = after.roundHistory.last()
                    assertEquals(12, last.southHouses + last.northHouses)
                    when (outcome.reason) {
                        GameEndReason.Territory -> assertEquals(12, max(last.southHouses, last.northHouses))
                        GameEndReason.RoundLimit -> {
                            assertEquals(rules.maxRounds, after.round)
                            val expected = if (last.southHouses == last.northHouses) null else if (last.southHouses > last.northHouses) Player.South else Player.North
                            assertEquals(expected, outcome.winner)
                        }
                        else -> fail("unexpected Nam-Nam ending $outcome")
                    }
                }
            }
        }
    }

    /** Swift: `namNamRoundInvariants`. */
    @Test
    fun `Nam-Nam rounds - territory from A1, houses match the seeds won, fresh board, alternating starter`() {
        forEachMove(RuleSet.namNam, seed = 10uL, games = 80) { before, _, events, after ->
            for (r in events.filterIsInstance<MoveEvent.RoundOver>().map { it.result }) {
                assertEquals(48, r.southSeeds + r.northSeeds)
                assertEquals(12, r.southHouses + r.northHouses)
                assertTrue(abs(r.southHouses * 4 - r.southSeeds) < 4, "houses are the seeds won, in fours")
                if (r.southSeeds > r.northSeeds) assertTrue(r.southHouses >= r.northHouses)
                if (r.northSeeds > r.southSeeds) assertTrue(r.northHouses >= r.southHouses)
                assertEquals(before.round, r.round)
                if (!after.isOver) {
                    assertEquals(before.round + 1, after.round)
                    assertEquals(territory(r.southHouses), after.territory)
                    assertEquals(List(12) { 4 }, after.houses)
                    assertEquals(listOf(0, 0), after.stores)
                    assertEquals(if (after.round % 2 == 1) Player.South else Player.North, after.sideToMove)
                }
            }
            if (events.none { it is MoveEvent.RoundOver }) {
                assertEquals(before.territory, after.territory, "territory only changes between rounds")
                assertEquals(before.round, after.round)
            }
        }
    }

    /** Swift: `abapaCaptureShape`. */
    @Test
    fun `Abapa - captures only on the other row, only 2s and 3s, only by the last seed and the houses before it`() {
        forEachMove(RuleSet.abapa, seed = 11uL, games = 150) { _, move, events, _ ->
            val taken = events.filterIsInstance<MoveEvent.Capture>()
            if (taken.isEmpty()) return@forEachMove
            val landing = events.filterIsInstance<MoveEvent.Sow>().last().house
            assertEquals((landing downTo landing - taken.size + 1).toList(), taken.map { it.house }, "a contiguous run back from the landing house")
            assertTrue(taken.all { !move.player.owns(it.house) && (it.seeds == 2 || it.seeds == 3) })
        }
    }

    // endregion
}
