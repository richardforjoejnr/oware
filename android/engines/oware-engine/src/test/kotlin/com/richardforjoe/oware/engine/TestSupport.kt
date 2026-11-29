package com.richardforjoe.oware.engine

import kotlin.test.assertFailsWith

// What the hand-written twins of the Swift engine tests share. The Swift helpers of the same
// names are at the top of `GameStateTests.swift`.

/** A position from south's and north's houses in notation order (A1…A6, B1…B6). */
fun position(
    a: List<Int>,
    b: List<Int>,
    stores: List<Int> = listOf(0, 0),
    toMove: Player = Player.South,
    rules: RuleSet = RuleSet.abapa,
): GameState {
    require(a.size == 6 && b.size == 6)
    return GameState.of(a + b, stores = stores, sideToMove = toMove, rules = rules)
}

fun move(notation: String): Move = Move.fromNotation(notation) ?: error("not a move: $notation")

/** Why the rules refuse `move` here. Fails if they do not. */
fun GameState.refusal(move: Move): MoveError = assertFailsWith<MoveException>("$move should be refused") { applying(move) }.error

/** Why a match or a request is refused. Fails if it is not. */
fun refused(block: () -> Unit): OwareMatch.Failure = assertFailsWith<OwareMatch.Refused> { block() }.failure

/** South owns the first `southHouses` houses from A1, North the rest. */
fun territory(southHouses: Int): List<Player> = List(GameState.HOUSE_COUNT) { if (it < southHouses) Player.South else Player.North }

/** Tiny deterministic generator (SplitMix64), the twin of the Swift tests' `SplitMix64`: the same numbers. */
class SplitMix64(seed: ULong) {
    private var state = seed

    fun next(): ULong {
        state += 0x9E3779B97F4A7C15uL
        var z = state
        z = (z xor (z shr 30)) * 0xBF58476D1CE4E5B9uL
        z = (z xor (z shr 27)) * 0x94D049BB133111EBuL
        return z xor (z shr 31)
    }
}

/**
 * The Swift tests' `LCG`: the same numbers from `next()`. Swift then picks with its own
 * `randomElement(using:)` and `Int.random(in:using:)`, which another language cannot be held to,
 * so the games played here are other games than the Swift tests play: as many, as random, and the
 * same on every run. [pick] and [intIn] use the high bits, the good ones of a generator like this.
 */
class LCG(seed: ULong) {
    private var s = seed

    fun next(): ULong {
        s = s * 6364136223846793005uL + 1442695040888963407uL
        return s
    }

    fun below(count: Int): Int = ((next() shr 33) % count.toULong()).toInt()

    fun <T> pick(items: List<T>): T? = if (items.isEmpty()) null else items[below(items.size)]

    fun intIn(range: IntRange): Int = range.first + below(range.last - range.first + 1)
}
