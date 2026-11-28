package com.richardforjoe.oware.ai

import com.richardforjoe.oware.engine.GameState
import com.richardforjoe.oware.engine.Move
import com.richardforjoe.oware.engine.Player
import com.richardforjoe.oware.engine.RuleSet
import com.richardforjoe.oware.engine.Vectors
import com.richardforjoe.oware.engine.Vectors.at
import com.richardforjoe.oware.engine.Vectors.list
import com.richardforjoe.oware.engine.Vectors.number
import com.richardforjoe.oware.engine.Vectors.numbers
import com.richardforjoe.oware.engine.Vectors.text
import kotlin.math.abs
import kotlin.math.max
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * The computer player: against shared/vectors/oware/ai.json (the Swift search's answers), against
 * a plain search with no table, and against a simulated casual player for the level ladder. The
 * twins of the Swift `RulesVectorTests` (ai), `SearchTests`, `BalanceTests` and `AIPlayerTests`.
 */
class ComputerPlayerTest {
    // region ai.json

    @Test
    fun `the search gives the house, score and count of positions the file says`() {
        val file = Vectors.read("ai.json")
        val weights = file.at("weights").jsonObject.mapValues { (_, w) ->
            EvaluationWeights(w.number("store"), w.number("material"), w.number("mobility"), w.number("vulnerability"), w.number("kroo"), w.number("emptyHouses"))
        }
        assertEquals(Personality.all.associate { it.name to it.weights }, weights, "the styles of play are the Swift engine's")
        val cases = file.list("cases")
        assertTrue(cases.size >= 20)
        for (entry in cases) {
            val name = entry.text("name")
            val state = Vectors.state(entry.at("state"), Vectors.rules(entry.at("rules")))
            for ((style, score) in entry.at("evaluation").jsonObject) {
                assertEquals(score.jsonPrimitive.int, Evaluation.score(state, state.sideToMove, weights.getValue(style)), "$name: $style evaluation")
            }
            for (search in entry.list("searches")) {
                val depth = search.number("depth")
                val what = "$name, ${search.text("weights")}, depth $depth"
                val found = assertNotNull(AIPlayer.analyse(state, depth, null, weights.getValue(search.text("weights"))), what)
                assertEquals(search.number("house"), found.move.absoluteIndex, "$what: the house")
                assertEquals(search.number("score"), found.score, "$what: the score")
                assertEquals(search.number("reached"), found.depth, "$what: the depth reached")
                assertEquals(search.number("nodes"), found.nodes, "$what: positions looked at")
                assertEquals(search.numbers("line"), found.principalVariation.map { it.absoluteIndex }, "$what: the line")
            }
        }
    }

    @Test
    fun `the seeded generator gives the numbers the file says`() {
        val entries = Vectors.read("ai.json").list("seededGenerator")
        assertEquals(5, entries.size)
        for (entry in entries) {
            val generator = SeededGenerator(entry.text("seed").toULong())
            assertEquals(entry.list("next").map { it.jsonPrimitive.content }, List(5) { generator.next().toString() }, "seed ${entry.text("seed")}")
        }
    }

    // endregion
    // region The search against a plain one

    /** Plain negamax: no pruning, no table, the same scoring as the search. */
    private fun plain(state: GameState, depth: Int, ply: Int = 0): Int {
        val weights = EvaluationWeights.balanced
        if (state.isOver || depth == 0) return Evaluation.score(state, state.sideToMove, weights, ply)
        var best = Int.MIN_VALUE
        for (move in state.legalMoves()) {
            val next = state.applying(move).state
            val score = when {
                next.isOver -> Evaluation.score(next, state.sideToMove, weights, ply + 1)
                next.sideToMove == state.sideToMove -> plain(next, depth - 1, ply + 1)
                else -> -plain(next, depth - 1, ply + 1)
            }
            best = max(best, score)
        }
        return if (best == Int.MIN_VALUE) Evaluation.score(state, state.sideToMove, weights, ply) else best
    }

    private fun positions(): List<GameState> {
        val random = SeededGenerator(2026uL)
        val out = mutableListOf<GameState>()
        for (rules in listOf(RuleSet.abapa, RuleSet.namNam)) {
            repeat(5) {
                var state = GameState.initial(rules = rules)
                repeat(10 + random.below(30)) {
                    val legal = state.legalMoves()
                    if (legal.isNotEmpty()) state = state.applying(legal[random.below(legal.size)]).state
                }
                if (!state.isOver) out += state
            }
        }
        return out
    }

    @Test
    fun `the search with its table values a position exactly as a plain search does`() {
        val cases = positions()
        assertTrue(cases.size >= 8)
        for (state in cases) {
            for (depth in 1..4) {
                // Positions where a repetition is in reach are scored by the path taken, which a
                // plain search does not share; the Swift test leaves them out the same way.
                if (state.positionCounts.values.any { it > 1 }) continue
                assertEquals(plain(state, depth), AIPlayer.valueOf(state, depth), "depth $depth\n$state")
            }
        }
    }

    // endregion
    // region The player

    @Test
    fun `it finds a capture in one at every level that does not slip`() {
        // South's A6 sows two seeds onto B1 and B2, making a three and a two: five seeds.
        val state = GameState.of(listOf(1, 0, 0, 0, 0, 2, 1, 2, 0, 0, 4, 0), stores = listOf(14, 24))
        for (depth in 1..5) assertEquals(5, AIPlayer.analyse(state, depth)?.move?.absoluteIndex, "depth $depth")
        assertEquals(Move(Player.South, 5), AIPlayer(Difficulty.Grandmaster).chooseMove(state, 7uL))
    }

    @Test
    fun `one legal move is played at once, and a finished game has no move`() {
        val forced = GameState.of(listOf(0, 0, 0, 0, 0, 1, 2, 2, 2, 2, 2, 2), stores = listOf(18, 17))
        assertEquals(listOf(5), forced.legalMoves().map { it.absoluteIndex })
        for (level in Difficulty.entries) assertEquals(5, AIPlayer(level).chooseMove(forced, 3uL)?.absoluteIndex)
        val over = GameState.of(listOf(1, 0, 0, 0, 0, 2, 1, 2, 0, 0, 4, 0), stores = listOf(20, 18)).applying(Move(Player.South, 5)).state
        assertTrue(over.isOver)
        assertNull(AIPlayer().chooseMove(over))
        assertNull(AIPlayer.analyse(over, 3))
    }

    @Test
    fun `the same seed and position give the same move, and every move chosen is legal`() {
        val random = SeededGenerator(99uL)
        for (rules in listOf(RuleSet.abapa, RuleSet.namNam)) {
            var state = GameState.initial(rules = rules)
            var plies = 0
            while (!state.isOver && plies < 60) {
                val level = Difficulty.entries[plies % 5]   // not Grandmaster: its clock would make this slow
                val seed = random.next()
                val move = assertNotNull(AIPlayer(level, Personality.all[plies % 5]).chooseMove(state, SeededGenerator(seed), null))
                assertEquals(move, AIPlayer(level, Personality.all[plies % 5]).chooseMove(state, SeededGenerator(seed), null))
                assertTrue(state.isLegal(move), "$move is legal\n$state")
                state = state.applying(move).state
                plies += 1
            }
        }
    }

    @Test
    fun `the top level answers inside its time budget`() {
        val state = GameState.initial()
        val started = System.nanoTime()
        val move = assertNotNull(AIPlayer(Difficulty.Grandmaster).chooseMove(state, 1uL))
        val millis = (System.nanoTime() - started) / 1_000_000
        assertTrue(state.isLegal(move))
        // Three seconds to think. This guards against the search ignoring its clock (twelve moves
        // ahead with no limit takes far longer), not its speed: a busy machine may be seconds late.
        assertTrue(millis < Difficulty.Grandmaster.timeBudgetMs + 20_000, "took $millis ms")
        // How far it sees in three seconds depends on the machine, so only that it got somewhere.
        val found = assertNotNull(AIPlayer(Difficulty.Grandmaster).analyse(state))
        assertTrue(found.depth >= 1, "it finished at least one depth: ${found.depth}")
    }

    @Test
    fun `the levels a player can pick are the four the iOS app names`() {
        assertEquals(listOf("Novice", "Intermediate", "Strategist", "Grandmaster"), Difficulty.menuLevels.map { it.displayName })
        assertEquals("Intermediate", Difficulty.Player.menuLevel.displayName)
        assertEquals("Strategist", Difficulty.Master.menuLevel.displayName)
        assertEquals(listOf(0, 1, 2, 3, 4, 5), Difficulty.entries.map { it.rawValue })
    }

    // endregion
    // region The ladder of levels

    /** A casual player's score (win 1, draw ½) against `level`: they take the biggest capture they see and look no further. */
    private fun casualScore(level: Difficulty, rules: RuleSet, games: Int = 200): Double {
        val ai = AIPlayer(level)
        var total = 0.0
        for (g in 0 until games) {
            val random = SeededGenerator(0xBA1A0000uL + g.toULong() * 7919uL + level.rawValue.toULong())
            var state = GameState.initial(rules = rules)
            val human = if (g % 2 == 0) Player.South else Player.North
            var plies = 0
            while (!state.isOver && plies < 3000) {
                val move = if (state.sideToMove == human) {
                    AIPlayer.analyse(state, 1)?.move ?: state.legalMoves()[0]
                } else {
                    ai.chooseMove(state, random, null)!!
                }
                state = state.applying(move).state
                plies += 1
            }
            val winner = state.outcome?.winner
            total += if (winner == null) 0.5 else if (winner == human) 1.0 else 0.0
        }
        return total / games
    }

    @Test
    fun `a casual player usually beats Novice and Intermediate and rarely Strategist, under both rules`() {
        for (rules in listOf(RuleSet.namNam, RuleSet.abapa)) {
            val novice = casualScore(Difficulty.Beginner, rules)
            val intermediate = casualScore(Difficulty.Learner, rules)
            val strategist = casualScore(Difficulty.Strong, rules)
            val master = casualScore(Difficulty.Master, rules)
            println("Balance ${rules.variant}: casual wins Novice $novice, Intermediate $intermediate, Strategist $strategist, master $master")
            assertTrue(novice >= 0.75, "Novice should be easy: $novice")
            assertTrue(intermediate >= 0.5, "Intermediate should be winnable: $intermediate")
            assertTrue(strategist <= 0.6, "Strategist should be a challenge: $strategist")
            assertTrue(novice >= intermediate && intermediate >= strategist && strategist >= master, "each level is harder than the one before")
            assertTrue(abs(novice - master) > 0.3, "the ladder has height")
        }
    }

    // endregion
}
