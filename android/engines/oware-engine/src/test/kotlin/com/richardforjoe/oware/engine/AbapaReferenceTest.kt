package com.richardforjoe.oware.engine

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * A second, deliberately plain implementation of Abapa written straight from the rules, kept
 * apart from the engine. Thousands of random games are played through both; every position,
 * capture and result must agree. If the engine ever drifts from the rules, this fails.
 *
 * Ported line for line from `ReferenceAbapa` in the Swift `AbapaReferenceTests`, not from the
 * Kotlin engine, and it uses nothing of the engine's: plain numbers and lists only.
 */
private class ReferenceAbapa {
    val houses = MutableList(12) { 4 }
    val stores = mutableListOf(0, 0)
    var toMove = 0                     // 0 = south (houses 0–5), 1 = north (6–11)
    var over = false
    val seen = HashMap<String, Int>()

    init {
        seen[key] = 1
    }

    val key: String get() = houses.joinToString(",") + "|" + (if (toMove == 0) "A" else "B")
    fun side(p: Int): IntRange = if (p == 0) 0 until 6 else 6 until 12
    fun seedsOn(p: Int): Int = side(p).sumOf { houses[it] }

    /**
     * Sowing from `origin` drops a seed on the opponent's row when it has at least as many seeds
     * as there are houses left before that row.
     */
    fun feeds(origin: Int): Boolean = houses[origin] >= side(toMove).last + 1 - origin

    val legal: List<Int>
        get() {
            if (over) return emptyList()
            val mine = side(toMove).filter { houses[it] > 0 }
            if (seedsOn(1 - toMove) == 0) {
                val feeding = mine.filter(::feeds)
                if (feeding.isNotEmpty()) return feeding
            }
            return mine
        }

    fun sweep(p: Int) {
        for (h in side(p)) {
            stores[p] += houses[h]
            houses[h] = 0
        }
    }

    fun play(origin: Int) {
        val me = toMove
        val them = 1 - toMove
        // Feeding obligation: if the other row is empty and nothing can feed it, the mover keeps
        // their own seeds and the game ends.
        if (seedsOn(them) == 0 && !feeds(origin)) {
            sweep(me)
            over = true
            return
        }
        // Sow anticlockwise, skipping the origin on every lap.
        var seeds = houses[origin]
        houses[origin] = 0
        var i = origin
        while (seeds > 0) {
            i = (i + 1) % 12
            if (i == origin) continue
            houses[i] += 1
            seeds -= 1
        }
        // Capture backwards from the last house while on their row and holding 2 or 3.
        val taken = mutableListOf<Int>()
        var w = i
        while (w in side(them) && (houses[w] == 2 || houses[w] == 3)) {
            taken += w
            w -= 1
        }
        if (taken.isNotEmpty()) {
            val left = side(them).filter { it !in taken }.sumOf { houses[it] }
            if (left == 0) {
                // Grand slam: allowed, capture forfeited.
            } else {
                for (h in taken) {
                    stores[me] += houses[h]
                    houses[h] = 0
                }
            }
        }
        toMove = them
        if (stores[me] >= 25) {
            over = true
            return
        }
        if (houses.sum() == 0) {
            over = true
            return
        }
        if (legal.isEmpty()) {
            // Only reachable with feeding switched off; mirrors the engine: the last mover takes the rest.
            if (seedsOn(toMove) == 0) {
                sweep(me)
            } else {
                sweep(0)
                sweep(1)
            }
            over = true
            return
        }
        seen[key] = (seen[key] ?: 0) + 1
        if (seen.getValue(key) >= 3) {
            sweep(0)
            sweep(1)
            over = true
        }
    }
}

/** The twin of the Swift `AbapaReferenceTests`: the engine agrees with an independent Abapa. */
class AbapaReferenceTest {
    /**
     * Swift: `randomGamesAgree`, with seeds 1 to 4 and 500 games each. Swift picks each move with
     * its own `randomElement`, so these are other games than Swift plays, as many of them.
     */
    @Test
    fun `two thousand random games - identical positions, stores and results`() {
        for (seed in 1uL..4uL) {
            val rng = LCG(seed)
            var games = 0
            var plies = 0
            var captures = 0
            var forfeits = 0
            while (games < 500) {
                var engine = GameState.initial()
                val reference = ReferenceAbapa()
                while (!engine.isOver) {
                    val moves = engine.legalMoves()
                    val refMoves = reference.legal.map { it - reference.side(reference.toMove).first }.sorted()
                    assertEquals(refMoves, moves.map { it.house }.sorted(), "legal moves differ at ply $plies\n$engine")
                    val move = rng.pick(moves) ?: break
                    val result = engine.applying(move)
                    engine = result.state
                    reference.play(move.absoluteIndex)
                    captures += result.events.count { it is MoveEvent.Capture }
                    forfeits += result.events.count { it is MoveEvent.GrandSlamForfeited }
                    assertEquals(reference.houses, engine.houses, "houses differ after $move at ply $plies\n$engine")
                    assertEquals(reference.stores, engine.stores, "stores differ after $move at ply $plies\n$engine")
                    assertEquals(reference.over, engine.isOver, "game-over differs after $move at ply $plies\n$engine")
                    plies += 1
                }
                assertEquals(48, engine.totalSeeds)
                games += 1
            }
            // The random games must actually exercise the interesting rules.
            assertTrue(captures > 1_000, "seed $seed: $captures captures")
            assertTrue(forfeits > 0, "seed $seed: no grand slam was forfeited")
        }
    }

    /** Swift: `handChecked`. */
    @Test
    fun `hand-checked position - A6 with one seed captures B1 holding 2`() {
        val houses = MutableList(12) { 0 }
        houses[5] = 1        // A6
        houses[6] = 2        // B1 → becomes 3, captured
        houses[7] = 4        // B2 keeps north alive
        houses[0] = 3
        val s = GameState.of(houses).applying(Move.inRow(Player.South, 5)).state
        assertEquals(3, s.stores[0])
        assertEquals(0, s.houses[6])
        assertEquals(4, s.houses[7])
        assertEquals(Player.North, s.sideToMove)
    }
}
