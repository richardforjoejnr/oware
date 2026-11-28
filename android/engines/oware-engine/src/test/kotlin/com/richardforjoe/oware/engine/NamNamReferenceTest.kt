package com.richardforjoe.oware.engine

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * A second, deliberately plain Nam-Nam written from the rules and kept apart from the engine.
 * Thousands of random games (from the opening and from shifted territories) are played through
 * both; every position, store, owner, round and result must agree.
 *
 * Ported line for line from `ReferenceNamNam` in the Swift `NamNamReferenceTests`, not from the
 * Kotlin engine. The one thing it takes from the engine is the relay backstop (500 laps), as the
 * Swift one does.
 *
 * The rules, as the app plays them:
 * - Sow anticlockwise from a house you own, skipping the house you lifted from.
 * - If the last seed lands in a house that already held seeds, lift them all and keep sowing.
 * - Whenever a house reaches four it is captured at once: by its owner, except that the sower
 *   takes a four made by their last seed on the other player's territory.
 * - When a capture leaves four seeds (on the board plus in hand), the capturer takes them too
 *   and the round ends.
 * - If the other player has no seeds you must feed them when you can; you move again when they
 *   are empty after your move. If nobody can be fed, the player to move keeps their side and the
 *   round ends. A position seen three times ends the round with each side keeping its own.
 * - After a round each player owns one house per four seeds won, counted from A1; a spare house
 *   goes to the player who won more seeds that round.
 *   Round 2 starts with North, round 3 with South, and so on. Owning all twelve houses wins;
 *   the round cap decides on houses.
 */
private class ReferenceNamNam(private val maxRounds: Int = 20) {
    var houses: List<Int> = List(12) { 4 }
    var stores: List<Int> = listOf(0, 0)
    var owner: List<Int> = List(12) { if (it < 6) 0 else 1 }
    var toMove = 0
    var round = 1
    var lastCapturer: Int? = null
    val history = mutableListOf<List<Int>>()   // south seeds, north seeds, south houses, north houses

    class Result(val winner: Int?, val reason: String)

    var result: Result? = null
    var seen = HashMap<String, Int>()

    init {
        seen[key] = 1
    }

    constructor(houses: List<Int>, stores: List<Int>, southHouses: Int, toMove: Int, maxRounds: Int = 20) : this(maxRounds) {
        this.houses = houses
        this.stores = stores
        this.owner = List(12) { if (it < southHouses) 0 else 1 }
        this.toMove = toMove
        seen = hashMapOf(key to 1)
    }

    val over: Boolean get() = result != null
    val key: String get() = houses.joinToString(",") + "|" + (if (toMove == 0) "A" else "B")
    fun mine(p: Int): List<Int> = (0 until 12).filter { owner[it] == p }
    fun seedsOf(p: Int): Int = mine(p).sumOf { houses[it] }

    class Sown(val houses: List<Int>, val stores: List<Int>, val dropsOn: Set<Int>, val lastCapturer: Int?, val settled: Boolean)

    fun sow(start: Int, me: Int): Sown {
        val h = houses.toMutableList()
        val st = stores.toMutableList()
        val drops = HashSet<Int>()
        var capturer = lastCapturer
        var hand = h[start]
        h[start] = 0
        var lapStart = start
        var pos = start
        var relays = 0
        val seenRelays = HashSet<List<Int>>()
        while (true) {
            var capturedLast = false
            var landedOnSeeds = false
            while (hand > 0) {
                pos = (pos + 1) % 12
                if (pos == lapStart) continue
                landedOnSeeds = h[pos] > 0
                h[pos] += 1
                hand -= 1
                drops += pos
                capturedLast = false
                if (h[pos] == 4) {
                    val taker = if (owner[pos] == me || hand == 0) me else owner[pos]
                    h[pos] = 0
                    st[taker] += 4
                    capturer = taker
                    capturedLast = true
                    val left = h.sum() + hand
                    if (left == 4) {
                        st[taker] += left
                        return Sown(List(12) { 0 }, st, drops, taker, settled = true)
                    }
                }
            }
            // The engine stops a relay chain after 500 laps (it cannot happen in real play).
            // A relay that returns to a position already seen would loop for ever: the turn ends.
            if (landedOnSeeds && !capturedLast && relays < GameState.MAX_RELAY_LAPS && seenRelays.add(h + pos)) {
                relays += 1
                hand = h[pos]
                h[pos] = 0
                lapStart = pos
            } else {
                return Sown(h, st, drops, capturer, settled = false)
            }
        }
    }

    fun feeds(house: Int, p: Int): Boolean = sow(house, p).dropsOn.any { owner[it] != p }

    fun legal(p: Int): List<Int> {
        if (over) return emptyList()
        val options = mine(p).filter { houses[it] > 0 }
        if (seedsOf(1 - p) == 0) {
            val feeding = options.filter { feeds(it, p) }
            if (feeding.isNotEmpty()) return feeding
        }
        return options
    }

    val legal: List<Int> get() = legal(toMove)

    fun keepOwn(p: Int) {
        val kept = mine(p)
        stores = stores.mapIndexed { index, seeds -> if (index == p) seeds + kept.sumOf { houses[it] } else seeds }
        houses = houses.mapIndexed { house, seeds -> if (house in kept) 0 else seeds }
    }

    fun play(house: Int) {
        val me = toMove
        val them = 1 - toMove
        if (seedsOf(them) == 0 && !feeds(house, me)) {
            keepOwn(me)
            settleRound()
            return
        }
        val s = sow(house, me)
        houses = s.houses
        stores = s.stores
        lastCapturer = s.lastCapturer
        if (houses.sum() == 0) {
            settleRound()
            return
        }
        toMove = if (seedsOf(them) == 0) me else them
        val options = legal
        if (options.isEmpty() || (seedsOf(them) == 0 && options.none { feeds(it, toMove) })) {
            keepOwn(toMove)
            settleRound()
            return
        }
        seen[key] = (seen[key] ?: 0) + 1
        if (seen.getValue(key) >= 3) {
            keepOwn(0)
            keepOwn(1)
            settleRound()
        }
    }

    fun agree() {
        if (over) return
        keepOwn(0)
        keepOwn(1)
        settleRound()
    }

    fun settleRound() {
        val s = stores[0]
        val n = stores[1]
        var sh = s / 4
        var nh = n / 4
        if (sh + nh == 11) {
            check(s != n) { "a spare house needs uneven remainders, so the totals differ" }
            if (s > n) sh += 1 else nh += 1
        }
        history += listOf(s, n, sh, nh)
        if (sh == 12 || nh == 12) {
            result = Result(if (sh == 12) 0 else 1, "territory")
            return
        }
        if (round >= maxRounds) {
            result = Result(if (sh == nh) null else if (sh > nh) 0 else 1, "roundLimit")
            return
        }
        owner = List(12) { if (it < sh) 0 else 1 }
        houses = List(12) { 4 }
        stores = listOf(0, 0)
        round += 1
        lastCapturer = null
        toMove = if (round % 2 == 1) 0 else 1
        seen = hashMapOf(key to 1)
    }
}

/**
 * The twin of the Swift `NamNamReferenceTests`: the engine agrees with an independent Nam-Nam.
 * Swift picks moves and scatters seeds with its own random functions, so these are other games
 * than Swift plays, as many of them and the same on every run.
 */
class NamNamReferenceTest {
    private fun expectSame(engine: GameState, ref: ReferenceNamNam, context: String) {
        assertEquals(ref.houses, engine.houses, "houses differ $context\n$engine")
        assertEquals(ref.stores, engine.stores, "stores differ $context\n$engine")
        assertEquals(ref.owner, engine.territory.map { it.rawValue }, "territory differs $context\n$engine")
        assertEquals(ref.round, engine.round, "round differs $context")
        assertEquals(ref.over, engine.isOver, "game-over differs $context\n$engine")
        if (!engine.isOver) assertEquals(ref.toMove, engine.sideToMove.rawValue, "side to move differs $context\n$engine")
        assertEquals(ref.history.size, engine.roundHistory.size, "round count differs $context")
        val a = engine.roundHistory.lastOrNull()
        val b = ref.history.lastOrNull()
        if (a != null && b != null) {
            assertEquals(b, listOf(a.southSeeds, a.northSeeds, a.southHouses, a.northHouses), "round result differs $context")
        }
        val outcome = engine.outcome
        val r = ref.result
        if (outcome != null && r != null) {
            assertEquals(r.winner, outcome.winner?.rawValue, "winner differs $context")
            assertEquals(r.reason, outcome.reason.rawValue, "end reason differs $context")
        }
    }

    /** Plays one game through both, move for move. Returns the end of the game and the plies played. */
    private fun playBoth(start: GameState, ref: ReferenceNamNam, rng: LCG, label: String): Pair<GameState, Int> {
        var engine = start
        var plies = 0
        while (!engine.isOver && plies < 5_000) {
            val moves = engine.legalMoves()
            assertEquals(ref.legal.sorted(), moves.map { it.absoluteIndex }.sorted(), "legal moves differ $label ply $plies\n$engine")
            val move = rng.pick(moves) ?: break
            engine = engine.applying(move).state
            ref.play(move.absoluteIndex)
            expectSame(engine, ref, "$label after $move at ply $plies")
            assertEquals(48, engine.totalSeeds)
            plies += 1
        }
        assertTrue(engine.isOver, "$label did not finish")
        return engine to plies
    }

    /** Swift: `randomGamesAgree`, with seeds 21 to 24 and 60 games each. */
    @Test
    fun `random games from the opening - identical positions, stores, territory and results`() {
        for (seed in 21uL..24uL) {
            val rng = LCG(seed)
            var rounds = 0
            var plies = 0
            for (game in 0 until 60) {
                val (end, played) = playBoth(GameState.initial(rules = RuleSet.namNam), ReferenceNamNam(), rng, "seed $seed game $game")
                plies += played
                rounds += end.roundHistory.size
            }
            assertTrue(rounds > 60, "games should run several rounds")
            assertTrue(plies > 1_000)
        }
    }

    /** Swift: `shiftedTerritoryAgrees`, with seeds 31 to 33 and 150 starts each. */
    @Test
    fun `random mid-game positions with shifted territory agree too`() {
        for (seed in 31uL..33uL) {
            val rng = LCG(seed)
            var played = 0
            for (game in 0 until 150) {
                val southHouses = rng.intIn(1..11)
                // Scatter 48 seeds: some already won (in fours), the rest on the board.
                val won = rng.intIn(0..6) * 4
                val houses = MutableList(12) { 0 }
                repeat(48 - won) { houses[rng.intIn(0 until 12)] += 1 }
                val southWon = rng.intIn(0..(won / 4)) * 4
                val stores = listOf(southWon, won - southWon)
                val toMove = rng.intIn(0..1)
                val engine = GameState.of(
                    houses, stores = stores, sideToMove = if (toMove == 0) Player.South else Player.North,
                    rules = RuleSet.namNam, territory = territory(southHouses),
                )
                val ref = ReferenceNamNam(houses, stores, southHouses, toMove)
                // A random scatter can leave the side to move with nothing to sow; skip those.
                if (engine.legalMoves().isEmpty()) continue
                playBoth(engine, ref, rng, "seed $seed start $game")
                played += 1
            }
            assertTrue(played > 100, "seed $seed: most scattered positions can be played ($played)")
        }
    }

    /** Swift: `roundCapAgrees`, with seeds 41 and 42 and 40 games each. */
    @Test
    fun `a short round cap ends games on houses in both implementations`() {
        for (seed in 41uL..42uL) {
            val rng = LCG(seed)
            for (game in 0 until 40) {
                val start = GameState.initial(rules = RuleSet(variant = RuleSet.Variant.NamNam, maxRounds = 2))
                val (end, _) = playBoth(start, ReferenceNamNam(maxRounds = 2), rng, "cap game $game")
                assertTrue(end.round <= 2)
            }
        }
    }

    /** Swift: `agreementAgrees`. */
    @Test
    fun `agreeing to stop settles the round the same way`() {
        val rng = LCG(51uL)
        for (game in 0 until 100) {
            var engine = GameState.initial(rules = RuleSet.namNam)
            val ref = ReferenceNamNam()
            val stopAt = rng.intIn(1..40)
            var plies = 0
            while (!engine.isOver && plies < stopAt) {
                val move = rng.pick(engine.legalMoves()) ?: break
                engine = engine.applying(move).state
                ref.play(move.absoluteIndex)
                plies += 1
            }
            engine = engine.endingByAgreement().first
            ref.agree()
            expectSame(engine, ref, "agreement in game $game")
        }
    }
}
