package com.richardforjoe.oware.engine

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Hand-checked Nam-Nam positions: territory across the row, feeding, the last four with seeds in
 * hand, and how each round turns seeds into houses (the "rings" on the board). The twin of the
 * Swift `NamNamRoundTests`, test for test, with the same positions and numbers.
 */
class NamNamRoundTest {
    private fun state(
        houses: List<Int>,
        toMove: Player = Player.South,
        stores: List<Int>,
        southHouses: Int = 6,
        rules: RuleSet = RuleSet.namNam,
    ) = GameState.of(houses, stores = stores, sideToMove = toMove, rules = rules, territory = territory(southHouses))

    private fun captures(events: List<MoveEvent>) = events.filterIsInstance<MoveEvent.Capture>()

    /** A ring marks a house held across the row: South holding B houses, North holding A houses. */
    private fun rings(s: GameState): Pair<Int, Int> =
        (6 until 12).count { s.territory[it] == Player.South } to (0 until 6).count { s.territory[it] == Player.North }

    /** Ends round 1 by agreement with the given seed totals (board empty, all seeds in stores). */
    private fun afterRound(south: Int, north: Int, southHouses: Int = 6): GameState =
        state(List(12) { 0 }, stores = listOf(south, north), southHouses = southHouses).endingByAgreement().first

    // region Seeds to houses

    /** Swift: `housesFromSeeds`. */
    @Test
    fun `each four seeds won is a house - a 28-20 round moves one house to the winner`() {
        for ((south, north, southHouses) in listOf(
            Triple(28, 20, 7), Triple(32, 16, 8), Triple(24, 24, 6), Triple(20, 28, 5), Triple(36, 12, 9), Triple(40, 8, 10), Triple(44, 4, 11),
        )) {
            val s = afterRound(south, north)
            assertEquals(southHouses, s.roundHistory.last().southHouses, "$south–$north")
            assertEquals(12 - southHouses, s.roundHistory.last().northHouses, "$south–$north")
            assertEquals(southHouses, s.housesOf(Player.South).size, "$south–$north")
        }
    }

    /** Swift: `spareHouseToRoundWinner`. */
    @Test
    fun `a spare house goes to the player who won more seeds that round`() {
        for ((south, north, southHouses) in listOf(
            Triple(25, 23, 7), Triple(26, 22, 7), Triple(27, 21, 7), Triple(23, 25, 5), Triple(22, 26, 5),
            Triple(21, 27, 5), Triple(29, 19, 8), Triple(19, 29, 4), Triple(47, 1, 12), Triple(1, 47, 0),
        )) {
            val last = afterRound(south, north).roundHistory.last()
            assertEquals(southHouses, last.southHouses, "$south–$north")
            assertEquals(12, last.southHouses + last.northHouses, "$south–$north")
        }
    }

    /** Swift: `fromTenHouses`. */
    @Test
    fun `from ten houses you need 41 seeds to gain one, 40 keeps ten, a smaller win loses houses`() {
        for ((southSeeds, expected) in listOf(40 to 10, 41 to 11, 44 to 11, 45 to 12, 36 to 9, 30 to 8)) {
            val s = afterRound(southSeeds, 48 - southSeeds, southHouses = 10)
            assertEquals(expected, s.roundHistory.last().southHouses, "$southSeeds–${48 - southSeeds} from ten houses")
        }
    }

    /** Swift: `roundWinnerNeverBehind`. */
    @Test
    fun `winning a round never leaves the winner with fewer houses than the loser`() {
        for (south in 0..48) {
            val r = afterRound(south, 48 - south).roundHistory.last()
            if (south > 24) assertTrue(r.southHouses > r.northHouses, "$south–${48 - south}")
            if (south < 24) assertTrue(r.southHouses < r.northHouses, "$south–${48 - south}")
            if (south == 24) assertEquals(6, r.southHouses)
        }
    }

    /**
     * Swift: `everySplit`. Every possible end of a round, worked out by hand: a house for each
     * four seeds won, the one spare house when both have three over going to whoever won more,
     * twelve in all.
     */
    @Test
    fun `every split of the 48 seeds gives the houses the rule says`() {
        for (south in 0..48) {
            val north = 48 - south
            var expectedSouth = south / 4
            var expectedNorth = north / 4
            if (expectedSouth + expectedNorth == 11) {
                if (south > north) expectedSouth += 1 else expectedNorth += 1
            }
            val r = afterRound(south, north).roundHistory.last()
            assertEquals(expectedSouth to expectedNorth, r.southHouses to r.northHouses, "$south–$north")
            assertEquals(12, r.southHouses + r.northHouses, "$south–$north")
            assertTrue(r.southHouses * 4 <= south + 3, "never more than the seeds pay for (plus the spare): $south–$north")
        }
    }

    // endregion
    // region Rings (houses held across the row)

    /** Swift: `oneRingAfterOneHouse`. */
    @Test
    fun `winning round one by a house puts exactly one ring on B1, in South's hands`() {
        val s = afterRound(28, 20)
        assertEquals(1 to 0, rings(s))
        assertEquals(Player.South, s.territory[6])
    }

    /** Swift: `twoRingsAfterTwoHouses`. */
    @Test
    fun `winning by two houses adds two rings, not one`() {
        assertEquals(2 to 0, rings(afterRound(32, 16)))
    }

    /** Swift: `winningCanStillCostAHouse`. */
    @Test
    fun `holding eight houses and winning the next round 26-22 drops to seven - a ring goes, though the round was won`() {
        val s = afterRound(26, 22, southHouses = 8)
        assertEquals(7, s.roundHistory.last().southHouses)
        assertEquals(1, rings(s).first)
    }

    /** Swift: `losingPutsRingsOnYourRow`. */
    @Test
    fun `losing a round moves rings to your own row, in the other player's colour`() {
        val s = afterRound(16, 32)
        assertEquals(0 to 2, rings(s))
        assertEquals(Player.North, s.territory[4])
        assertEquals(Player.North, s.territory[5])
        assertEquals(Player.South, s.territory[3])
    }

    /** Swift: `territoryShape`. */
    @Test
    fun `territory is always contiguous from A1 and the houses always add up to twelve`() {
        for (south in 0..48) {
            val s = afterRound(south, 48 - south)
            if (s.isOver) continue
            val k = s.housesOf(Player.South).size
            assertEquals(territory(k), s.territory)
            assertEquals(List(12) { 4 }, s.houses)
            assertEquals(listOf(0, 0), s.stores)
            assertEquals(48, s.totalSeeds)
        }
    }

    // endregion
    // region Territory across the row

    /** Swift: `ownHouseAcrossTheRow`. */
    @Test
    fun `a house you own on the other row is yours - a four made there in passing is yours`() {
        //                    A1 A2 A3 A4 A5 A6  B1 B2 B3 B4 B5 B6
        val start = state(listOf(1, 2, 1, 2, 1, 2, 3, 0, 5, 5, 5, 5), stores = listOf(8, 8), southHouses = 7)
        // A6(2) → B1 (3→4: South owns B1, so South takes it), B2 (0→1, empty: turn ends).
        val result = start.applying(Move(Player.South, 5))
        val c = captures(result.events)
        assertEquals(1, c.size)
        assertEquals(6, c[0].house)
        assertEquals(Player.South, c[0].by)
        assertEquals(listOf(12, 8), result.state.stores)
    }

    /** Swift: `sameFourDefaultTerritory`. */
    @Test
    fun `the same passing four on B1 goes to North when North owns it`() {
        val result = state(listOf(1, 2, 1, 2, 1, 2, 3, 0, 5, 5, 5, 5), stores = listOf(8, 8)).applying(Move(Player.South, 5))
        assertEquals(listOf(Player.North), captures(result.events).map { it.by })
        assertEquals(listOf(8, 12), result.state.stores)
    }

    /** Swift: `movesFollowOwnership`. */
    @Test
    fun `you may sow from your houses on the other row - the other player may not`() {
        val s = state(listOf(1, 2, 1, 2, 1, 2, 3, 1, 5, 5, 5, 5), stores = listOf(8, 7), southHouses = 7)
        assertTrue(6 in s.legalMoves().map { it.absoluteIndex })
        val north = s.copy(sideToMove = Player.North)
        assertFalse(6 in north.legalMoves().map { it.absoluteIndex })
        assertEquals(MoveError.NotYourHouse, north.refusal(Move(Player.North, 6)))
        assertEquals(MoveError.NotYourHouse, s.refusal(Move(Player.South, 7)))
    }

    // endregion
    // region Feeding

    /** Swift: `mustFeed`. */
    @Test
    fun `when the other side is empty only a feeding move is allowed`() {
        val s = state(listOf(1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 0, 0), stores = listOf(23, 23))
        assertEquals(listOf("A6"), s.legalMoves().map { it.notation })
        assertEquals(MoveError.MustFeedOpponent, s.refusal(Move(Player.South, 0)))
        val next = s.applying(Move(Player.South, 5)).state
        assertEquals(1, next.houses[6])
        assertEquals(Player.North, next.sideToMove)
    }

    /** Swift: `moveAgainToFeed`. */
    @Test
    fun `emptying the other side by a capture means you move again, and must feed`() {
        //                    A1 A2 A3 A4 A5 A6  B1 B2 B3 B4 B5 B6
        val start = state(listOf(2, 0, 0, 3, 0, 1, 3, 0, 0, 0, 0, 0), stores = listOf(20, 19))
        val s = start.applying(Move(Player.South, 5)).state   // A6 → B1 makes four with the last seed
        assertEquals(24, s.stores[0])
        assertEquals(Player.South, s.sideToMove, "North has nothing, so South goes again")
        assertEquals(listOf("A4"), s.legalMoves().map { it.notation }, "only A4 reaches North")
        assertFalse(s.isOver)
        assertEquals(1, s.round)
    }

    /** Swift: `nobodyCanBeFed`. */
    @Test
    fun `if nobody can be fed the mover keeps their side and the round ends`() {
        //                    A1 A2 A3 A4 A5 A6  B1 B2 B3 B4 B5 B6
        val start = state(listOf(2, 0, 0, 0, 0, 1, 3, 0, 0, 0, 0, 0), stores = listOf(20, 22))
        val s = start.applying(Move(Player.South, 5)).state   // takes B1; North empty; A1 cannot reach
        assertEquals(2, s.round)
        assertEquals(RoundResult(round = 1, southSeeds = 26, northSeeds = 22, southHouses = 7, northHouses = 5), s.roundHistory.last())
    }

    /** Swift: `alreadyStuck`. */
    @Test
    fun `a position with the other side already empty and no way to feed ends the round on the first move`() {
        val s = state(listOf(1, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0), stores = listOf(24, 23)).applying(Move(Player.South, 0)).state
        assertEquals(RoundResult(round = 1, southSeeds = 25, northSeeds = 23, southHouses = 7, northHouses = 5), s.roundHistory.last())
    }

    // endregion
    // region The last four

    /** Swift: `lastFourWithSeedsInHand`. */
    @Test
    fun `the last four includes seeds still in hand`() {
        //                    A1 A2 A3 A4 A5 A6  B1 B2 B3 B4 B5 B6
        val start = state(listOf(2, 3, 0, 0, 0, 0, 0, 0, 3, 0, 0, 0), stores = listOf(20, 20))
        // A1(2): A2 3→4 (South's), one seed still in hand; B3's three + that seed are the last four.
        val result = start.applying(Move(Player.South, 0))
        assertEquals(listOf(1, 8), captures(result.events).map { it.house })
        assertEquals(RoundResult(round = 1, southSeeds = 28, northSeeds = 20, southHouses = 7, northHouses = 5), result.state.roundHistory.last())
        assertEquals(48, result.state.totalSeeds)
    }

    /** Swift: `lastFourGoesToWhoeverTookThePenultimate`. */
    @Test
    fun `a passing four that goes to the other player still triggers the last four for them`() {
        //                    A1 A2 A3 A4 A5 A6  B1 B2 B3 B4 B5 B6
        val start = state(listOf(0, 0, 0, 0, 0, 2, 3, 0, 0, 3, 0, 0), stores = listOf(20, 20))
        // A6(2): B1 3→4 in passing → North's; left: B4's 3 + one in hand = 4 → North takes them.
        val result = start.applying(Move(Player.South, 5))
        assertTrue(captures(result.events).all { it.by == Player.North })
        assertEquals(28, result.state.roundHistory.last().northSeeds)
    }

    // endregion
    // region Endless relays

    /** Swift: `endlessRelayStops`. */
    @Test
    fun `a relay chain that would go round for ever stops when it repeats itself`() {
        // Found by random play: round 2, South holds A1–A2, North to move B6. Without the cycle
        // check the seeds circle the board for ever.
        //                    A1 A2 A3 A4 A5 A6  B1 B2 B3 B4 B5 B6
        val s = state(listOf(0, 1, 0, 2, 1, 0, 2, 1, 0, 2, 1, 2), toMove = Player.North, stores = listOf(16, 20), southHouses = 2)
        val sim = s.simulateNamNam(Move(Player.North, 11))
        val relays = sim.steps.count { it is GameState.SowStep.Relayed }
        assertTrue(relays < GameState.MAX_RELAY_LAPS, "stopped by the cycle check, not the backstop")
        assertTrue(relays > 20, "this position really does loop")
        assertEquals(48, s.applying(Move(Player.North, 11)).state.totalSeeds)
    }

    // endregion
    // region Rounds and the end of the game

    /** Swift: `starterAlternates`. */
    @Test
    fun `rounds alternate who starts - North in round 2, South in round 3`() {
        val two = afterRound(24, 24)
        assertEquals(2, two.round)
        assertEquals(Player.North, two.sideToMove)
        val three = two.endingByAgreement().first   // board refilled with 4s: each side keeps its 24
        assertEquals(3, three.round)
        assertEquals(Player.South, three.sideToMove)
    }

    /** Swift: `roundCap`. */
    @Test
    fun `the round cap ends the game on houses`() {
        for ((south, north, winner) in listOf(Triple(28, 20, Player.South), Triple(20, 28, Player.North), Triple(24, 24, null))) {
            val s = state(List(12) { 0 }, stores = listOf(south, north), rules = RuleSet(variant = RuleSet.Variant.NamNam, maxRounds = 1))
                .endingByAgreement().first
            assertEquals(GameEndReason.RoundLimit, s.outcome?.reason, "$south–$north")
            assertEquals(winner, s.outcome?.winner, "$south–$north")
        }
    }

    /** Swift: `allTwelve`. */
    @Test
    fun `holding all twelve houses wins, and a player left with none has lost`() {
        val s = afterRound(48, 0)
        assertEquals(GameOutcome.Win(Player.South, GameEndReason.Territory), s.outcome)
        assertTrue(s.legalMoves().isEmpty())
        assertEquals(GameOutcome.Win(Player.North, GameEndReason.Territory), afterRound(1, 47).outcome)
    }

    /** Swift: `noMovesAfterEnd`. */
    @Test
    fun `moves after the game has ended are refused`() {
        assertEquals(MoveError.GameIsOver, afterRound(48, 0).refusal(Move(Player.South, 0)))
    }

    // endregion
    // region Saves

    /**
     * Swift: `codableMidRound`, which writes a `GameState` as JSON. Android saves the match (the
     * houses played) and replays it, so this plays a real game into round 2, saves it, and checks
     * that what comes back has its territory, round and history.
     */
    @Test
    fun `a Nam-Nam game saved mid-round resumes with its territory, round and history`() {
        val rng = LCG(1uL)
        var s = GameState.initial(rules = RuleSet.namNam)
        val played = mutableListOf<Int>()
        fun play(move: Move) {
            s = s.applying(move).state
            played += move.absoluteIndex
        }
        while (s.round == 1 && !s.isOver) play(rng.pick(s.legalMoves()) ?: break)
        play(s.legalMoves()[0])
        val back = OwareMatch.decode(OwareMatch(rules = RuleSet.namNam, houses = played).encoded()).state()
        assertEquals(s, back)
        assertEquals(s.territory, back.territory)
        assertEquals(2, back.round)
        assertEquals(1, back.roundHistory.size)
    }

    /**
     * Swift: `oldSavesLoadAsAbapa`, for a `GameState` saved before Nam-Nam. The Android twin is a
     * match from before Nam-Nam: no `variant`, no `maxRounds`.
     */
    @Test
    fun `saves from before Nam-Nam load as Abapa with the usual rows`() {
        val old = """{"version":1,"rules":{"grandSlam":"forfeitCapture","mustFeed":true,"winningSeeds":25,"repetitionLimit":3},"houses":[2,8]}"""
        val back = OwareMatch.decode(old)
        assertEquals(RuleSet.Variant.Abapa, back.rules.variant)
        assertEquals(RuleSet.abapa, back.rules)
        assertEquals(GameState.defaultTerritory, back.state().territory)
        assertEquals(1, back.state().round)
    }

    // endregion
}
