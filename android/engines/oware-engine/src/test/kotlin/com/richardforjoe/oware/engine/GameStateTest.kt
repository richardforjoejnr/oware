package com.richardforjoe.oware.engine

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.test.fail

/**
 * The Abapa rules by hand-checked position: the twin of the Swift `GameStateTests`, test for
 * test, with the same positions and numbers. Each test names the Swift one it twins.
 */
class GameStateTest {
    // region Setup & notation

    /** Swift: `SetupTests.initialPosition`. */
    @Test
    fun `initial position has 48 seeds, four in each of twelve houses, south to move`() {
        val state = GameState.initial()
        assertEquals(12, state.houses.size)
        assertEquals(48, state.seedsOnBoard)
        assertEquals(listOf(0, 0), state.stores)
        assertTrue(state.houses.all { it == 4 })
        assertEquals(Player.South, state.sideToMove)
        assertFalse(state.isOver)
        assertEquals(6, state.legalMoves().size)
    }

    /** Swift: `SetupTests.notation`. */
    @Test
    fun `notation round-trips`() {
        for (text in listOf("A1", "A6", "B1", "B6", "b3")) {
            val m = assertNotNull(Move.fromNotation(text), text)
            assertEquals(text.uppercase(), m.notation)
        }
    }

    /** Swift: `SetupTests.invalidNotation`. */
    @Test
    fun `invalid notation is rejected`() {
        for (text in listOf("A0", "A7", "C1", "AA", "", "A")) assertNull(Move.fromNotation(text), text)
    }

    /** Swift: `SetupTests.absoluteIndices`. */
    @Test
    fun `absolute indices - A1 is 0, A6 is 5, B1 is 6, B6 is 11`() {
        assertEquals(0, move("A1").absoluteIndex)
        assertEquals(5, move("A6").absoluteIndex)
        assertEquals(6, move("B1").absoluteIndex)
        assertEquals(11, move("B6").absoluteIndex)
    }

    // endregion
    // region Sowing

    /** Swift: `SowingTests.basicSow`. */
    @Test
    fun `A1 from the opening sows one seed into A2 to A5 and empties A1`() {
        val result = GameState.initial().applying(move("A1"))
        val state = result.state
        assertEquals(listOf(0, 5, 5, 5, 5, 4, 4, 4, 4, 4, 4, 4), state.houses)
        assertEquals(Player.North, state.sideToMove)
        assertEquals(1, state.moveNumber)
        assertEquals(MoveEvent.PickUp(house = 0, seeds = 4), result.events.first())
        assertEquals(4, result.events.count { it is MoveEvent.Sow })
    }

    /** Swift: `SowingTests.crossesSides`. */
    @Test
    fun `sowing crosses onto the opponent's side counter-clockwise`() {
        val state = GameState.initial().applying(move("A6")).state
        assertEquals(listOf(4, 4, 4, 4, 4, 0, 5, 5, 5, 5, 4, 4), state.houses)
    }

    /** Swift: `SowingTests.northWraps`. */
    @Test
    fun `north's sowing wraps from B6 to A1`() {
        val start = position(a = listOf(0, 0, 0, 0, 0, 0), b = listOf(0, 0, 0, 0, 0, 3), toMove = Player.North)
        assertEquals(listOf(1, 1, 1, 0, 0, 0, 0, 0, 0, 0, 0, 0), start.applying(move("B6")).state.houses)
    }

    /** Swift: `SowingTests.skipsOrigin`. */
    @Test
    fun `a house with 12 or more seeds skips its origin on every lap`() {
        val start = position(a = listOf(0, 0, 15, 0, 0, 0), b = listOf(3, 0, 0, 0, 0, 0))
        val result = start.applying(move("A3"))
        val state = result.state
        // 15 seeds: 11 fill the other houses, origin skipped, 4 more go into A4…B1 (B1 ends on 5: no capture).
        assertEquals(0, state.houses[2])
        assertEquals(listOf(1, 1, 0, 2, 2, 2, 5, 1, 1, 1, 1, 1), state.houses)
        assertTrue(MoveEvent.SkipOrigin(house = 2) in result.events)
        assertEquals(18, state.seedsOnBoard)
        assertEquals(0, state.store(Player.South))
    }

    /** Swift: `SowingTests.skipsOriginTwice`. */
    @Test
    fun `23 or more seeds skip the origin twice`() {
        val start = position(a = listOf(25, 0, 0, 0, 0, 0), b = listOf(0, 0, 0, 0, 0, 0))
        val result = start.applying(move("A1"))
        assertEquals(0, result.state.houses[0])
        assertEquals(2, result.events.count { it == MoveEvent.SkipOrigin(house = 0) })
        assertEquals(25, result.state.seedsOnBoard)
    }

    /** Swift: `SowingTests.illegalBasics`. */
    @Test
    fun `cannot move from an empty house or out of turn or after the game ends`() {
        val state = position(a = listOf(0, 4, 4, 4, 4, 4), b = listOf(4, 4, 4, 4, 4, 4))
        assertEquals(MoveError.EmptyHouse, state.refusal(move("A1")))
        assertEquals(MoveError.NotYourTurn, state.refusal(move("B1")))
        val over = state.copy(outcome = GameOutcome.Draw(GameEndReason.Agreement))
        assertEquals(MoveError.GameIsOver, over.refusal(move("A2")))
        assertTrue(over.legalMoves().isEmpty())
    }

    // endregion
    // region Capturing

    /** Swift: `CaptureTests.captureTwo`. */
    @Test
    fun `last seed making an opponent house 2 captures it`() {
        val result = position(a = listOf(0, 0, 0, 0, 0, 1), b = listOf(1, 4, 4, 4, 4, 4)).applying(move("A6"))
        assertEquals(0, result.state.houses[6])
        assertEquals(2, result.state.store(Player.South))
        assertTrue(MoveEvent.Capture(house = 6, seeds = 2, by = Player.South) in result.events)
    }

    /** Swift: `CaptureTests.captureThree`. */
    @Test
    fun `last seed making an opponent house 3 captures it`() {
        val state = position(a = listOf(0, 0, 0, 0, 0, 1), b = listOf(2, 4, 4, 4, 4, 4)).applying(move("A6")).state
        assertEquals(3, state.store(Player.South))
    }

    /** Swift: `CaptureTests.noCaptureOnOneOrFour`. */
    @Test
    fun `last seed making 1 or 4 captures nothing`() {
        val s1 = position(a = listOf(0, 0, 0, 0, 0, 1), b = listOf(0, 4, 4, 4, 4, 4)).applying(move("A6")).state
        assertEquals(0, s1.store(Player.South))
        val s4 = position(a = listOf(0, 0, 0, 0, 0, 1), b = listOf(3, 4, 4, 4, 4, 4)).applying(move("A6")).state
        assertEquals(0, s4.store(Player.South))
    }

    /** Swift: `CaptureTests.multipleCapture`. */
    @Test
    fun `multiple captures walk backwards while houses are 2 or 3, and stop at the first that is not`() {
        // A6 has 4: sows B1..B4 → 2, 3, 2, 1. Last seed in B4 makes 1 → no capture at all.
        val s = position(a = listOf(0, 0, 0, 0, 0, 4), b = listOf(1, 2, 1, 0, 4, 4)).applying(move("A6")).state
        assertEquals(0, s.store(Player.South))

        // A6 has 4: sows B1..B4 → 2, 3, 5, 2. Last seed makes B4=2 → capture B4 only (B3 is 5).
        val t = position(a = listOf(0, 0, 0, 0, 0, 4), b = listOf(1, 2, 4, 1, 4, 4)).applying(move("A6")).state
        assertEquals(2, t.store(Player.South))
        assertEquals(0, t.houses[9])
        assertEquals(5, t.houses[8])

        // A6 has 4: sows B1..B4 → 2, 3, 3, 2. Chain captures B4, B3, B2, B1 = 10 seeds.
        val result = position(a = listOf(0, 0, 0, 0, 0, 4), b = listOf(1, 2, 2, 1, 4, 4)).applying(move("A6"))
        assertEquals(10, result.state.store(Player.South))
        assertEquals(listOf(0, 0, 0, 0), result.state.houses.subList(6, 10))
        assertEquals(listOf(9, 8, 7, 6), result.events.filterIsInstance<MoveEvent.Capture>().map { it.house })
    }

    /** Swift: `CaptureTests.noOwnSideCapture`. */
    @Test
    fun `captures never happen on the mover's own side`() {
        // A1 has 1: sows A2 → 2. Own side, so nothing captured.
        val s = position(a = listOf(1, 1, 0, 0, 0, 0), b = listOf(4, 4, 4, 4, 4, 4)).applying(move("A1")).state
        assertEquals(0, s.store(Player.South))
        assertEquals(2, s.houses[1])
    }

    /** Swift: `CaptureTests.walkStopsAtRowEdge`. */
    @Test
    fun `the backwards walk stops at the edge of the opponent's row`() {
        // North sows B6 (1 seed) into A1 making 2. Walking back from A1 would be B6 (own side): stop.
        val s = position(a = listOf(1, 0, 0, 3, 0, 0), b = listOf(0, 0, 0, 0, 2, 1), toMove = Player.North).applying(move("B6")).state
        assertEquals(2, s.store(Player.North))
        assertEquals(2, s.houses[10])
        assertEquals(0, s.houses[0])
    }

    /** Swift: `CaptureTests.passingIsNotCapture`. */
    @Test
    fun `a house made 2 or 3 in passing, not by the last seed, is not captured`() {
        // A5 has 3: sows A6, B1, B2 → B1 becomes 2 in passing, B2 becomes 5. No capture.
        val s = position(a = listOf(0, 0, 0, 0, 3, 0), b = listOf(1, 4, 4, 4, 4, 4)).applying(move("A5")).state
        assertEquals(0, s.store(Player.South))
        assertEquals(2, s.houses[6])
    }

    // endregion
    // region Grand slam

    /** A6 has 3: sows B1, B2, B3 → 2, 2, 3 which would take every seed north has. */
    private val grandSlamPosition = position(a = listOf(0, 0, 0, 0, 0, 3), b = listOf(1, 1, 2, 0, 0, 0))

    /** Swift: `GrandSlamTests.forfeit`. */
    @Test
    fun `default Abapa - the grand slam is legal but the capture is forfeited`() {
        val s = grandSlamPosition
        assertTrue(s.isLegal(move("A6")))
        val result = s.applying(move("A6"))
        assertEquals(0, result.state.store(Player.South))
        assertEquals(listOf(2, 2, 3), result.state.houses.subList(6, 9))
        assertTrue(MoveEvent.GrandSlamForfeited(by = Player.South, houses = listOf(8, 7, 6)) in result.events)
        assertFalse(result.state.isOver)
    }

    /** Swift: `GrandSlamTests.illegal`. */
    @Test
    fun `illegalMove variant - the grand slam is not offered and is rejected`() {
        val s = position(a = listOf(0, 0, 0, 0, 1, 3), b = listOf(1, 1, 2, 0, 0, 0), rules = RuleSet(grandSlam = RuleSet.GrandSlamRule.IllegalMove))
        assertFalse(move("A6") in s.legalMoves())
        assertTrue(move("A5") in s.legalMoves())
        assertEquals(MoveError.GrandSlamNotAllowed, s.refusal(move("A6")))
    }

    /** Swift: `GrandSlamTests.endsGame`. */
    @Test
    fun `captureEndsGame variant - capture stands, mover sweeps own side, game over`() {
        val s = position(a = listOf(0, 0, 5, 0, 0, 3), b = listOf(1, 1, 2, 0, 0, 0), rules = RuleSet(grandSlam = RuleSet.GrandSlamRule.CaptureEndsGame))
            .applying(move("A6")).state
        assertEquals(7 + 5, s.store(Player.South))
        assertTrue(s.isOver)
        assertEquals(GameOutcome.Win(Player.South, GameEndReason.GrandSlam), s.outcome)
    }

    /** Swift: `GrandSlamTests.partialIsFine`. */
    @Test
    fun `capturing some but not all opponent seeds is not a grand slam`() {
        val s = position(a = listOf(0, 0, 0, 0, 0, 3), b = listOf(1, 1, 2, 1, 0, 0)).applying(move("A6")).state
        assertEquals(7, s.store(Player.South))
    }

    // endregion
    // region Feeding obligation

    /** Swift: `FeedingTests.mustFeed`. */
    @Test
    fun `when the opponent is empty, only moves that reach them are legal`() {
        // A1 (1 seed) cannot reach north; A6 (1 seed) can.
        val s = position(a = listOf(1, 0, 0, 0, 0, 1), b = listOf(0, 0, 0, 0, 0, 0))
        assertEquals(listOf(move("A6")), s.legalMoves())
        assertEquals(MoveError.MustFeedOpponent, s.refusal(move("A1")))
        val next = s.applying(move("A6")).state
        assertEquals(1, next.houses[6])
        assertEquals(Player.North, next.sideToMove)
    }

    /** Swift: `FeedingTests.cannotFeed`. */
    @Test
    fun `if no move can feed, the mover keeps their side and the game ends`() {
        val result = position(a = listOf(1, 1, 0, 0, 0, 0), b = listOf(0, 0, 0, 0, 0, 0), stores = listOf(20, 26)).applying(move("A1"))
        val s = result.state
        assertTrue(s.isOver)
        assertEquals(22, s.store(Player.South))
        assertEquals(GameOutcome.Win(Player.North, GameEndReason.OpponentCouldNotBeFed), s.outcome)
        assertTrue(MoveEvent.Sweep(player = Player.South, seeds = 2) in result.events)
    }

    /** Swift: `FeedingTests.ruleOff`. */
    @Test
    fun `with the feeding rule off, a stuck opponent ends the game and the mover takes the rest`() {
        val start = position(a = listOf(1, 0, 0, 0, 0, 1), b = listOf(0, 0, 0, 0, 0, 0), stores = listOf(20, 26), rules = RuleSet(mustFeed = false))
        assertEquals(2, start.legalMoves().size)
        val s = start.applying(move("A1")).state
        assertEquals(GameOutcome.Win(Player.North, GameEndReason.NoLegalMoves), s.outcome)
        assertEquals(22, s.store(Player.South))
        assertEquals(0, s.seedsOnBoard)
    }

    // endregion
    // region Game end

    /** Swift: `EndTests.winAt25`. */
    @Test
    fun `reaching 25 wins immediately`() {
        val s = position(a = listOf(0, 0, 0, 0, 0, 1), b = listOf(1, 4, 4, 4, 4, 4), stores = listOf(23, 0)).applying(move("A6")).state
        assertEquals(GameOutcome.Win(Player.South, GameEndReason.ReachedWinningSeeds), s.outcome)
        assertTrue(s.legalMoves().isEmpty())
    }

    /** Swift: `EndTests.draw`. */
    @Test
    fun `24-24 is a draw, here reached when the last seed cannot feed`() {
        val s = position(a = listOf(1, 0, 0, 0, 0, 0), b = listOf(0, 0, 0, 0, 0, 0), stores = listOf(23, 24)).applying(move("A1")).state
        assertEquals(GameOutcome.Draw(GameEndReason.OpponentCouldNotBeFed), s.outcome)
        assertEquals(listOf(24, 24), s.stores)
        assertEquals(48, s.totalSeeds)
    }

    /** Swift: `EndTests.grandSlamEndsGame`. */
    @Test
    fun `a grand slam that takes the last seeds ends the game under captureEndsGame`() {
        val s = position(
            a = listOf(0, 0, 0, 0, 0, 1), b = listOf(1, 0, 0, 0, 0, 0), stores = listOf(22, 24),
            rules = RuleSet(grandSlam = RuleSet.GrandSlamRule.CaptureEndsGame),
        ).applying(move("A6")).state
        assertEquals(0, s.seedsOnBoard)
        assertEquals(GameOutcome.Draw(GameEndReason.GrandSlam), s.outcome)
    }

    /** Swift: `EndTests.repetition`. */
    @Test
    fun `a position repeated three times ends the game with each side keeping its seeds`() {
        // One seed each at A6/B6: the seeds chase each other round the board, every house only
        // ever reaches 1, and the feeding rule always forces the same reply, so play cycles.
        var s = position(a = listOf(0, 0, 0, 0, 0, 1), b = listOf(0, 0, 0, 0, 0, 1), stores = listOf(23, 23))
        var guardCount = 0
        while (!s.isOver) {
            s = s.applying(s.legalMoves()[0]).state
            guardCount += 1
            assertTrue(guardCount < 500)
        }
        assertEquals(48, s.totalSeeds)
        assertEquals(0, s.seedsOnBoard)
        assertEquals(GameOutcome.Draw(GameEndReason.Repetition), s.outcome)
    }

    /** Swift: `EndTests.agreement`. */
    @Test
    fun `ending by agreement sweeps both sides`() {
        val s = position(a = listOf(1, 0, 0, 0, 0, 0), b = listOf(0, 0, 0, 0, 0, 3), stores = listOf(22, 22)).endingByAgreement().first
        assertEquals(GameOutcome.Win(Player.North, GameEndReason.Agreement), s.outcome)
        assertEquals(listOf(23, 25), s.stores)
    }

    // endregion
    // region Records & invariants

    /** Swift: `RecordTests.replay`. */
    @Test
    fun `a record replays to the same state and round-trips notation`() {
        val record = assertNotNull(GameRecord.fromNotation("A1 B1 A6 B6"))
        val state = record.replay()
        assertEquals(4, state.moveNumber)
        assertEquals("A1 B1 A6 B6", record.notation)
        assertEquals(5, record.states().size)
        assertNull(GameRecord.fromNotation("A1 Z9"))
        // More than the Swift test asks: the record's other parts, which nothing else here reaches.
        assertEquals(state, record.states().last())
        assertEquals(GameState.initial().applying(move("A1")).state, record.replay(upTo = 1))
        assertEquals(GameEndReason.Agreement, record.copy(endedByAgreement = true).replay().outcome?.reason)
        assertFalse(record.copy(endedByAgreement = true).replay(upTo = 3).isOver, "a game stopped part-way has not been agreed yet")
    }

    /**
     * Swift: `RecordTests.codable`, which writes a `GameState` as JSON and reads it back. Android
     * never writes a state: it saves the match (the houses played) and replays it. So this checks
     * the same promise the way Android keeps it: the game saved and read back is the same position.
     */
    @Test
    fun `a game saved and read back is the same position`() {
        val s = GameState.initial().applying(move("A3")).state
        val saved = OwareMatch(rules = RuleSet.abapa).playing(move("A3").absoluteIndex).encoded()
        assertEquals(s, OwareMatch.decode(saved).state())
    }

    /** Swift: `RecordTests.randomPlayouts`. The same generator and the same pick, so the same 300 games. */
    @Test
    fun `random playouts always conserve 48 seeds and terminate`() {
        val rng = SplitMix64(0xC0FFEEuL)
        repeat(300) {
            var s = GameState.initial()
            var plies = 0
            while (!s.isOver) {
                val moves = s.legalMoves()
                assertTrue(moves.isNotEmpty())
                s = s.applying(moves[(rng.next() % moves.size.toULong()).toInt()]).state
                plies += 1
                assertEquals(48, s.totalSeeds)
                assertTrue(s.houses.all { it >= 0 })
                if (plies > 2000) fail("playout did not terminate")
            }
            assertNotNull(s.outcome)
        }
    }

    /** Swift: `RecordTests.variantsTerminate`. The same generator and the same pick, so the same games. */
    @Test
    fun `every rule variant also terminates under random play`() {
        val rng = SplitMix64(42uL)
        for (variant in RuleSet.GrandSlamRule.entries) {
            for (mustFeed in listOf(true, false)) {
                val rules = RuleSet(grandSlam = variant, mustFeed = mustFeed)
                repeat(30) {
                    var s = GameState.initial(rules = rules)
                    var plies = 0
                    while (!s.isOver && plies < 2000) {
                        val moves = s.legalMoves()
                        if (moves.isEmpty()) break
                        s = s.applying(moves[(rng.next() % moves.size.toULong()).toInt()]).state
                        plies += 1
                    }
                    assertEquals(48, s.totalSeeds)
                    assertTrue(s.isOver, "variant $variant mustFeed=$mustFeed did not end")
                }
            }
        }
    }

    // endregion
}
