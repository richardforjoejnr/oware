package com.richardforjoe.oware.engine

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Nam-Nam: relay sowing, captures on fours, the last-four rule, rounds and territory. The twin of
 * the Swift `NamNamTests`, test for test, with the same positions and numbers.
 */
class NamNamTest {
    private fun state(
        houses: List<Int>,
        toMove: Player = Player.South,
        stores: List<Int> = listOf(0, 0),
        territory: List<Player> = GameState.defaultTerritory,
    ) = GameState.of(houses, stores = stores, sideToMove = toMove, rules = RuleSet.namNam, territory = territory)

    private fun captures(events: List<MoveEvent>) = events.filterIsInstance<MoveEvent.Capture>()
    private fun relays(events: List<MoveEvent>) = events.filterIsInstance<MoveEvent.Relay>().map { it.house }

    /** Swift: `endsOnEmptyHouse`. */
    @Test
    fun `landing in an empty house ends the turn`() {
        //                    A1 A2 A3 A4 A5 A6  B1 B2 B3 B4 B5 B6
        val result = state(listOf(2, 0, 0, 5, 5, 5, 5, 5, 5, 5, 5, 6)).applying(Move.inRow(Player.South, 0))
        assertTrue(relays(result.events).isEmpty())
        assertEquals(1, result.state.houses[1])
        assertEquals(1, result.state.houses[2])
        assertEquals(Player.North, result.state.sideToMove)
    }

    /** Swift: `relays`. */
    @Test
    fun `landing in a house that already holds seeds scoops it up and carries on`() {
        //                    A1 A2 A3 A4 A5 A6  B1 B2 B3 B4 B5 B6
        val result = state(listOf(2, 0, 5, 0, 0, 0, 8, 8, 8, 7, 8, 2)).applying(Move.inRow(Player.South, 0))
        assertEquals(2, relays(result.events).first(), "A1 → A2, A3; A3 held 5 and is scooped")
        assertEquals(48, result.state.totalSeeds)
    }

    /** Swift: `ownFourCapturedMidSowing`. */
    @Test
    fun `a four on your own territory is yours at any point in the sowing`() {
        //                    A1 A2 A3 A4 A5 A6  B1 B2 B3 B4 B5 B6
        val result = state(listOf(3, 3, 0, 0, 0, 0, 6, 6, 6, 6, 6, 6)).applying(Move.inRow(Player.South, 0))
        // A1(3) → A2 (3→4: captured by south), A3 (1), A4 (1). Last seed in empty A4: turn over.
        assertEquals(listOf(MoveEvent.Capture(house = 1, seeds = 4, by = Player.South)), captures(result.events))
        assertEquals(4, result.state.stores[0])
        assertEquals(0, result.state.houses[1])
        assertEquals(Player.North, result.state.sideToMove)
    }

    /** Swift: `opponentFourMidSowingGoesToOwner`. */
    @Test
    fun `a four made on the opponent's territory by a passing seed goes to the opponent`() {
        //                    A1 A2 A3 A4 A5 A6  B1 B2 B3 B4 B5 B6
        val result = state(listOf(0, 0, 0, 0, 0, 3, 3, 0, 0, 5, 5, 5)).applying(Move.inRow(Player.South, 5))
        // A6(3) → B1 (3→4: north's territory, not the last seed → north captures), B2 (1), B3 (1).
        val c = captures(result.events)
        assertEquals(1, c.size)
        assertEquals(6, c[0].house)
        assertEquals(Player.North, c[0].by)
        assertEquals(4, result.state.stores[1])
        assertEquals(0, result.state.stores[0])
    }

    /** Swift: `opponentFourWithLastSeedGoesToSower`. */
    @Test
    fun `a four made on the opponent's territory by the last seed goes to the sower`() {
        //                    A1 A2 A3 A4 A5 A6  B1 B2 B3 B4 B5 B6
        val result = state(listOf(0, 0, 0, 0, 0, 1, 3, 5, 5, 5, 5, 5)).applying(Move.inRow(Player.South, 5))   // A6 → B1 makes 4 with the last seed
        val c = captures(result.events)
        assertEquals(1, c.size)
        assertEquals(6, c[0].house)
        assertEquals(Player.South, c[0].by)
        assertEquals(4, result.state.stores[0])
        assertEquals(Player.North, result.state.sideToMove, "the captured house is empty, so the turn ends")
    }

    /** Swift: `noCaptureOnTwoOrThree`. */
    @Test
    fun `Abapa-style twos and threes are not captures in Nam-Nam`() {
        // B1 becomes 3, and was non-empty → relay from B1
        val s = state(listOf(0, 0, 0, 0, 0, 1, 2, 5, 5, 5, 5, 5)).applying(Move.inRow(Player.South, 5)).state
        assertEquals(listOf(0, 0), s.stores)
    }

    /** Swift: `relayLapSkipsOrigin`. */
    @Test
    fun `each relay lap skips the house it was scooped from`() {
        //                    A1 A2  A3 A4 A5 A6  B1 B2 B3 B4 B5 B6
        val result = state(listOf(1, 12, 3, 3, 3, 3, 3, 3, 3, 3, 3, 8)).applying(Move.inRow(Player.South, 0))
        assertTrue(MoveEvent.Relay(house = 1, seeds = 13) in result.events)
        assertTrue(MoveEvent.SkipOrigin(house = 1) in result.events)
        assertEquals(48, result.state.totalSeeds)
    }

    /** Swift: `lastFourRule`. */
    @Test
    fun `when a capture leaves four seeds on the board, the capturer takes them and the round ends`() {
        // A1(1) → A2 holding 3 makes 4 on south's territory.
        //                    A1 A2 A3 A4 A5 A6  B1 B2 B3 B4 B5 B6
        val result = state(listOf(1, 3, 0, 0, 0, 0, 0, 0, 0, 0, 4, 0), stores = listOf(20, 20)).applying(Move.inRow(Player.South, 0))
        val c = captures(result.events)
        assertEquals(listOf(1, 10), c.map { it.house }, "A2 (the penultimate four) then B5 (the last four)")
        assertTrue(c.all { it.by == Player.South })
        assertTrue(result.events.any { it is MoveEvent.RoundOver })
        assertEquals(2, result.state.round)
        assertEquals(RoundResult(round = 1, southSeeds = 28, northSeeds = 20, southHouses = 7, northHouses = 5), result.state.roundHistory.last())
    }

    /** Swift: `territoryAfterRound`. */
    @Test
    fun `territory after a round is contiguous from A1 and the board is refilled`() {
        val s = state(listOf(1, 3, 0, 0, 0, 0, 0, 0, 0, 0, 4, 0), stores = listOf(20, 20)).applying(Move.inRow(Player.South, 0)).state
        assertEquals(territory(southHouses = 7), s.territory)
        assertEquals(List(12) { 4 }, s.houses)
        assertEquals(listOf(0, 0), s.stores)
        assertEquals(Player.North, s.sideToMove, "the other player starts the next round")
        assertEquals(7, s.housesOf(Player.South).size)
        // South may now play from B1 (house 6), which is theirs.
        assertFalse(s.legalMoves().isEmpty())
        val t = s.copy(sideToMove = Player.South)
        assertTrue(6 in t.legalMoves().map { it.absoluteIndex })
    }

    /** Swift: `spareHouse`. */
    @Test
    fun `a spare house from equal remainders goes to the player with more seeds`() {
        // Agreement sweeps both sides: 20 + 6 = 26 for south, 22 for north → 6 r2 and 5 r2.
        val s = state(listOf(1, 1, 1, 1, 1, 1, 0, 0, 0, 0, 0, 0), stores = listOf(20, 22)).endingByAgreement().first
        assertEquals(RoundResult(round = 1, southSeeds = 26, northSeeds = 22, southHouses = 7, northHouses = 5), s.roundHistory.last())
        assertFalse(s.isOver)
    }

    /** Swift: `gameEndsWhenAllHousesOwned`. */
    @Test
    fun `owning all twelve houses wins the game`() {
        // South owns eleven houses. A1 → A2 makes four (south's), leaving four in B6: last-four rule.
        val houses = MutableList(12) { 0 }
        houses[0] = 1; houses[1] = 3; houses[11] = 4
        val s = state(houses, stores = listOf(40, 0), territory = territory(southHouses = 11)).applying(Move(Player.South, 0)).state
        assertEquals(48, s.stores[0])
        assertEquals(GameOutcome.Win(Player.South, GameEndReason.Territory), s.outcome)
    }

    /** Swift: `feedingTurnPassesBack`. */
    @Test
    fun `a player with no seeds is fed and then moves`() {
        //                    A1 A2 A3 A4 A5 A6  B1 B2 B3 B4 B5 B6
        val start = state(listOf(0, 0, 0, 0, 0, 2, 0, 0, 0, 0, 0, 0), stores = listOf(24, 22))
        // South must feed: A6(2) → B1 (1), B2 (1). Now north has seeds and moves.
        val s = start.applying(Move.inRow(Player.South, 5)).state
        assertEquals(Player.North, s.sideToMove)
        assertEquals(1, s.houses[6])
        assertEquals(1, s.houses[7])
    }

    /** Swift: `abapaUnchanged`. */
    @Test
    fun `Abapa is untouched - the default variant still stops after one lap`() {
        val s = GameState.of(listOf(2, 0, 5, 0, 0, 0, 8, 8, 8, 7, 8, 2)).applying(Move.inRow(Player.South, 0)).state
        assertEquals(6, s.houses[2], "Abapa leaves the six seeds in A3")
        assertEquals(RuleSet.Variant.Abapa, s.rules.variant)
    }

    /**
     * Swift: `randomGames`, with seeds 11, 12 and 13. Swift picks each move with its own
     * `randomElement`, so these are other games than Swift plays; what is asked of them is the same.
     */
    @Test
    fun `random Nam-Nam games conserve 48 seeds, change territory and finish`() {
        for (seed in listOf(11uL, 12uL, 13uL)) {
            val rng = LCG(seed)
            var relayed = 0
            var captured = 0
            var rounds = 0
            var territoryChanged = 0
            repeat(60) {
                var s = GameState.initial(rules = RuleSet.namNam)
                var plies = 0
                while (!s.isOver && plies < 4_000) {
                    val moves = s.legalMoves()
                    assertTrue(moves.all { s.territory[it.absoluteIndex] == s.sideToMove })
                    val move = rng.pick(moves) ?: break
                    val result = s.applying(move)
                    s = result.state
                    relayed += result.events.count { it is MoveEvent.Relay }
                    captured += result.events.count { it is MoveEvent.Capture }
                    if (result.events.any { it is MoveEvent.RoundOver }) {
                        rounds += 1
                        if (s.housesOf(Player.South).size != 6) territoryChanged += 1
                    }
                    assertEquals(48, s.totalSeeds, "$s")
                    plies += 1
                }
                assertTrue(s.isOver, "a Nam-Nam game should reach a result within the round cap")
            }
            assertTrue(relayed > 1_000, "seed $seed: $relayed relays")
            assertTrue(captured > 1_000, "seed $seed: $captured captures")
            assertTrue(rounds > 60, "seed $seed: $rounds rounds")
            assertTrue(territoryChanged > 20, "seed $seed: territory changed $territoryChanged times")
        }
    }
}
