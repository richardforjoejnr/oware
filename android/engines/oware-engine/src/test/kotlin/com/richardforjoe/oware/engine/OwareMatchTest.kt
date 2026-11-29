package com.richardforjoe.oware.engine

import java.util.UUID
import kotlin.math.max
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * A match played on two phones: the twin of the Swift `OwareMatchTests`, test for test. Where
 * Swift plays random games it picks moves with its own `randomElement`, so the games here are
 * other games; what is asked of them is the same.
 */
class OwareMatchTest {
    private val bothRules = listOf(RuleSet.abapa, RuleSet.namNam)

    /** A random game played to the end, as the houses played. */
    private fun randomGame(rules: RuleSet, seed: ULong): List<Int> {
        val rng = LCG(seed)
        var state = GameState.initial(rules = rules)
        val houses = mutableListOf<Int>()
        while (!state.isOver) {
            val move = rng.pick(state.legalMoves()) ?: break
            state = state.applying(move).state
            houses += move.absoluteIndex
        }
        return houses
    }

    private fun size(match: OwareMatch) = match.encoded().toByteArray(Charsets.UTF_8).size

    /** Swift: `roundTrip`. */
    @Test
    fun `a whole random game survives the round trip between phones and replays to the same position`() {
        for (rules in bothRules) {
            val rng = LCG(3uL)
            // Each message is replayed in full, so keep games short enough to stay fast.
            repeat(4) {
                var match = OwareMatch(rules = rules)
                var local = GameState.initial(rules = rules)
                var plies = 0
                while (!local.isOver && plies < 150) {
                    val move = rng.pick(local.legalMoves()) ?: break
                    match = OwareMatch.decode(match.playing(move.absoluteIndex).encoded())
                    local = local.applying(move).state
                    plies += 1
                }
                assertEquals(local, match.state())
                assertEquals(if (local.isOver) null else local.sideToMove, match.playerToMove())
                assertTrue(size(match) < OwareMatch.MAX_ENCODED_BYTES)
            }
        }
    }

    /** Swift: `illegalMovesRefused`. */
    @Test
    fun `illegal moves are refused when played and when received`() {
        val match = OwareMatch(rules = RuleSet.abapa)
        assertEquals(OwareMatch.Failure.IllegalMove(ply = 0, house = 6), refused { match.playing(6) })   // B1 on South's turn
        assertEquals(OwareMatch.Failure.IllegalMove(ply = 0, house = 12), refused { match.playing(12) })
        val tampered = OwareMatch(rules = RuleSet.abapa, houses = listOf(0, 0))   // A1 then A1 again, on North's turn
        assertEquals(OwareMatch.Failure.IllegalMove(ply = 1, house = 0), refused { OwareMatch.decode(tampered.encoded()) })
    }

    /** Swift: `newerFormatRefused`. */
    @Test
    fun `a match from a newer app version is refused, not misread`() {
        val future = OwareMatch(rules = RuleSet.namNam, version = OwareMatch.FORMAT_VERSION + 1)
        assertEquals(2, OwareMatch.FORMAT_VERSION)
        assertEquals(OwareMatch.Failure.NewerFormat(3), refused { OwareMatch.decode(future.encoded()) })
    }

    /**
     * Swift: `version1Decodes`. The rules are written out as Swift's encoder writes `RuleSet.abapa`.
     * (Swift also checks its old name, `OnlineMatch`, still works; Android never had that name.)
     */
    @Test
    fun `a version 1 match, from before nearby play, still decodes`() {
        val rules = """{"variant":"abapa","grandSlam":"forfeitCapture","mustFeed":true,"winningSeeds":25,"repetitionLimit":3,"maxRounds":20}"""
        val match = OwareMatch.decode("""{"version":1,"rules":$rules,"houses":[2,8]}""")
        assertEquals(listOf(2, 8), match.houses)
        assertEquals(Player.South, match.starter)
        assertEquals(1, match.game)
        assertEquals(Player.South, match.playerToMove())
        assertEquals(RuleSet.abapa, match.rules)
    }

    /** Swift: `resigning`. */
    @Test
    fun `resigning ends the match for the other player, and nothing can be played after`() {
        val match = OwareMatch(rules = RuleSet.namNam).playing(0).resigning(Player.North)
        assertEquals(GameOutcome.Win(Player.South, GameEndReason.Agreement), match.state().outcome)
        assertEquals(OwareMatch.Failure.GameIsOver, refused { match.playing(6) })
    }

    /** Swift: `turns`. */
    @Test
    fun `turns follow the rules, including Nam-Nam's extra move to feed`() {
        assertEquals(Player.North, OwareMatch(rules = RuleSet.abapa).playing(0).playerToMove())

        // Find a Nam-Nam game where a move empties the opponent's side, so the mover goes again,
        // then check the match data agrees.
        val rng = LCG(11uL)
        var played: List<Int>? = null
        var games = 0
        while (played == null && games < 200) {
            games += 1
            var local = GameState.initial(rules = RuleSet.namNam)
            val houses = mutableListOf<Int>()
            while (!local.isOver) {
                val move = rng.pick(local.legalMoves()) ?: break
                val round = local.round
                local = local.applying(move).state
                houses += move.absoluteIndex
                if (!local.isOver && local.round == round && local.sideToMove == move.player) {
                    played = houses
                    break
                }
            }
        }
        val houses = assertNotNull(played, "some random game should need an extra move to feed")
        val online = OwareMatch.decode(OwareMatch(rules = RuleSet.namNam, houses = houses).encoded())
        val state = online.state()
        val mover = assertNotNull(state.lastMove?.player)
        assertEquals(mover, online.playerToMove(), "the mover sows again to feed")
        assertTrue(state.sideIsEmpty(mover.opponent))
    }

    // region Intents: what a phone asks the host to do

    /** Swift: `northStarts`. */
    @Test
    fun `North can start, and South then waits`() {
        val match = OwareMatch(rules = RuleSet.abapa, starter = Player.North)
        assertEquals(Player.North, match.playerToMove())
        assertEquals(OwareMatch.Failure.NotYourTurn, refused { match.applying(OwareIntent.Play(house = 0), from = Player.South) })
        val next = match.applying(OwareIntent.Play(house = 6), from = Player.North)
        assertEquals(listOf(6), next.houses)
        assertEquals(Player.South, next.playerToMove())
        assertEquals(next, OwareMatch.decode(next.encoded()))
    }

    /** Swift: `wrongTurn`. */
    @Test
    fun `a move on the other player's turn is refused`() {
        val match = OwareMatch(rules = RuleSet.abapa)
        assertEquals(OwareMatch.Failure.NotYourTurn, refused { match.applying(OwareIntent.Play(house = 6), from = Player.North) })
    }

    /** Swift: `emptyHouse`. */
    @Test
    fun `a move from an empty house is refused`() {
        val match = OwareMatch(rules = RuleSet.abapa).playing(0).playing(6)   // A1 is empty now
        assertEquals(
            OwareMatch.Failure.IllegalMove(ply = 2, house = 0),
            refused { match.applying(OwareIntent.Play(house = 0), from = Player.South) },
        )
    }

    /** Swift: `feedingRule`. */
    @Test
    fun `a move that leaves the other player with nothing, when they could be fed, is refused`() {
        // Play random games until a player must feed the other, then try a move that would not.
        val rng = LCG(5uL)
        var found = false
        var games = 0
        while (!found && games < 300) {
            games += 1
            var m = OwareMatch(rules = RuleSet.abapa)
            while (true) {
                val s = m.state()
                if (s.isOver) break
                val mover = s.sideToMove
                val starving = if (s.sideIsEmpty(mover.opponent)) {
                    mover.houseRange.firstOrNull { s.houses[it] > 0 && !s.isLegal(Move(mover, it)) }
                } else {
                    null
                }
                if (starving != null) {
                    val match = m
                    assertEquals(
                        OwareMatch.Failure.IllegalMove(ply = match.houses.size, house = starving),
                        refused { match.applying(OwareIntent.Play(house = starving), from = mover) },
                    )
                    found = true
                    break
                }
                val move = rng.pick(s.legalMoves()) ?: break
                m = m.applying(OwareIntent.Play(house = move.absoluteIndex), from = mover)
            }
        }
        assertTrue(found, "some random Abapa game should reach a position where a player must be fed")
    }

    /** Swift: `resignIntent`. */
    @Test
    fun `resigning, from either player on either turn, ends it for the other side`() {
        val match = OwareMatch(rules = RuleSet.abapa).playing(0)
        val resigned = match.applying(OwareIntent.Resign, from = Player.South)   // North to move; South resigns anyway
        assertEquals(GameOutcome.Win(Player.North, GameEndReason.Agreement), resigned.state().outcome)
        assertNull(resigned.playerToMove())
        assertEquals(OwareMatch.Failure.GameIsOver, refused { resigned.applying(OwareIntent.Resign, from = Player.North) })
    }

    /** Swift: `rematch`. */
    @Test
    fun `a rematch is a fresh match with the other starter and a new id`() {
        val match = OwareMatch(rules = RuleSet.namNam, starter = Player.South)
        assertEquals(OwareMatch.Failure.GameNotOver, refused { match.applying(OwareIntent.Rematch, from = Player.North) })
        val over = match.playing(0).resigning(Player.North)
        val next = over.applying(OwareIntent.Rematch, from = Player.North)
        assertEquals(Player.North, next.starter)
        assertNotEquals(over.matchID, next.matchID)
        assertEquals(over.game + 1, next.game)
        assertTrue(next.houses.isEmpty())
        assertNull(next.resignedBy)
        assertEquals(RuleSet.namNam, next.rules)
        assertEquals(Player.North, next.playerToMove())
        val again = next.resigning(Player.South).applying(OwareIntent.Rematch, from = Player.South)
        assertEquals(Player.South, again.starter)
    }

    // endregion

    /** Swift: `namNamMatchesRecord`. */
    @Test
    fun `a whole Nam-Nam game replays to the same position as the game record`() {
        val houses = randomGame(RuleSet.namNam, seed = 21uL)
        val match = OwareMatch(rules = RuleSet.namNam, houses = houses)
        val moves = mutableListOf<Move>()
        var replay = GameState.initial(rules = RuleSet.namNam)
        for (house in houses) {
            val move = Move(replay.sideToMove, house)
            moves += move
            replay = replay.applying(move).state
        }
        val record = GameRecord(rules = RuleSet.namNam, moves = moves)
        val state = match.state()
        assertTrue(state.isOver)
        assertEquals(state, record.replay())
        assertEquals(state, replay)
    }

    /** Swift: `longestGameFits`. */
    @Test
    fun `even the longest game fits in one message`() {
        for (rules in bothRules) {
            var longest = emptyList<Int>()
            for (seed in 1uL..6uL) {
                val houses = randomGame(rules, seed)
                if (houses.size > longest.size) longest = houses
            }
            // Pad to far more moves than any real game, as the worst case for size.
            val worst = List(max(longest.size, 4_000)) { 11 }
            assertTrue(size(OwareMatch(rules = rules, houses = worst)) < OwareMatch.MAX_ENCODED_BYTES)
            assertTrue(size(OwareMatch(rules = rules, houses = longest)) < OwareMatch.MAX_ENCODED_BYTES)
        }
    }

    // region Snapshots: what the host sends back

    /** Swift: `snapshotsMoveForward`. */
    @Test
    fun `a snapshot is taken only if it carries on the match the phone already has`() {
        val start = OwareMatch(rules = RuleSet.abapa)
        val one = start.playing(2)
        val two = one.playing(8)
        assertTrue(two.supersedes(one))
        assertTrue(two.supersedes(start))
        assertFalse(one.supersedes(two), "a stale snapshot is ignored")
        assertFalse(one.supersedes(one), "a repeat is ignored")

        val resigned = one.resigning(Player.South)
        assertTrue(resigned.supersedes(one))
        assertFalse(one.supersedes(resigned))

        // A different game at the same point does not carry on this one.
        val other = start.playing(3)
        assertFalse(other.supersedes(one))
        val foreign = OwareMatch(rules = RuleSet.abapa, houses = listOf(2, 8, 3), matchID = UUID.randomUUID())
        assertFalse(foreign.supersedes(one))

        // A rematch replaces the finished game, but an old game never replaces the rematch.
        val rematch = resigned.applying(OwareIntent.Rematch, from = Player.North)
        assertTrue(rematch.supersedes(resigned))
        assertFalse(two.supersedes(rematch))
    }

    /**
     * Swift: `aMoveForATurnAlreadyPlayedIsRefused`. A move says which turn it is for. On a bad
     * connection a move can be sent twice; the copy that arrives after the other player has
     * answered is for a turn already played, and is refused rather than played as a move nobody made.
     */
    @Test
    fun `a move for a turn already played is refused`() {
        var match = OwareMatch(rules = RuleSet.abapa, starter = Player.South)
        match = match.applying(OwareIntent.Play(house = 2, ply = 0), from = Player.South)
        match = match.applying(OwareIntent.Play(house = 9, ply = 1), from = Player.North)
        match = match.applying(OwareIntent.Play(house = 3, ply = 2), from = Player.South)
        // North's first move again, late. House 10 has seeds and it is North's turn: without the
        // turn it would be played.
        val late = match
        assertEquals(
            OwareMatch.Failure.NotThisTurn(expected = 3, got = 1),
            refused { late.applying(OwareIntent.Play(house = 10, ply = 1), from = Player.North) },
        )
        assertEquals(listOf(2, 9, 3), match.houses)
        // An older app says no turn: taken as before.
        match = match.applying(OwareIntent.Play(house = 10), from = Player.North)
        assertEquals(listOf(2, 9, 3, 10), match.houses)
    }

    // endregion
}
