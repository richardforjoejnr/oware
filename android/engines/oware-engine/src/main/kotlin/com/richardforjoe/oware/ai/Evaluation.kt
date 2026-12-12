package com.richardforjoe.oware.ai

import com.richardforjoe.oware.engine.GameOutcome
import com.richardforjoe.oware.engine.GameState
import com.richardforjoe.oware.engine.Player
import com.richardforjoe.oware.engine.RuleSet

// The twin of ios/packages/OwareEngine/Sources/OwareAI. Held to shared/vectors/oware/ai.json: the
// same house, score and number of positions looked at as the Swift search, at a fixed depth.

/** Weights for the static evaluation. Personalities are just different weight sets. */
data class EvaluationWeights(
    /** Per captured-seed difference. Everything else is relative to this. */
    val store: Int = 100,
    /** Per seed on own side minus opponent's side (Abapa; under Nam-Nam these count as `store`). */
    val material: Int = 2,
    /** Per non-empty house difference (a proxy for mobility). */
    val mobility: Int = 4,
    /** Per opponent house holding 1 or 2 seeds (capturable targets) minus own such houses. */
    val vulnerability: Int = 8,
    /** Per house with 12+ seeds (an accumulating "kroo") difference. */
    val kroo: Int = 12,
    /** Per empty house on the opponent's side minus own side. */
    val emptyHouses: Int = 3,
) {
    companion object {
        val balanced = EvaluationWeights()
    }
}

/** A named play style. Journey opponents each have one. */
data class Personality(val name: String, val weights: EvaluationWeights) {
    companion object {
        val balanced = Personality("Balanced", EvaluationWeights.balanced)

        /** Chases captures and targets weak houses. */
        val aggressive = Personality("Aggressive", EvaluationWeights(store = 110, material = 1, mobility = 2, vulnerability = 16, kroo = 6, emptyHouses = 2))

        /** Builds a big house and waits. */
        val hoarder = Personality("Hoarder", EvaluationWeights(store = 90, material = 5, mobility = 2, vulnerability = 5, kroo = 30, emptyHouses = 1))

        /** Keeps its own houses safe above all. */
        val cautious = Personality("Cautious", EvaluationWeights(store = 100, material = 3, mobility = 6, vulnerability = 4, kroo = 8, emptyHouses = 6))

        /** Values options and tempo. */
        val trickster = Personality("Trickster", EvaluationWeights(store = 95, material = 1, mobility = 12, vulnerability = 10, kroo = 4, emptyHouses = 8))

        val all: List<Personality> = listOf(balanced, aggressive, hoarder, cautious, trickster)
    }
}

object Evaluation {
    const val WIN_SCORE = 100_000

    /** Score of `state` from `player`'s point of view. Terminal positions are exact. */
    fun score(state: GameState, player: Player, weights: EvaluationWeights, ply: Int = 0): Int {
        when (val outcome = state.outcome) {
            is GameOutcome.Win -> return if (outcome.player == player) WIN_SCORE - ply else -WIN_SCORE + ply
            is GameOutcome.Draw -> return 0
            null -> Unit
        }
        val opponent = player.opponent
        var score = weights.store * (state.store(player) - state.store(opponent))

        var material = 0
        var mobility = 0
        var vulnerability = 0
        var kroo = 0
        var empty = 0
        for (house in 0 until GameState.HOUSE_COUNT) {
            val n = state.houses[house]
            if (state.territory[house] == player) {
                material += n
                if (n > 0) mobility += 1 else empty -= 1
                if (n == 1 || n == 2) vulnerability -= 1
                if (n >= 12) kroo += 1
            } else {
                material -= n
                if (n > 0) mobility -= 1 else empty += 1
                if (n == 1 || n == 2) vulnerability += 1
                if (n >= 12) kroo -= 1
            }
        }
        // Nam-Nam: a round ends with every seed in a store, then the seeds won become next
        // round's houses. Valuing seeds on your territory like stored seeds keeps the score
        // steady across that reset, so a player who is ahead is glad to finish the round.
        score += (if (state.rules.variant == RuleSet.Variant.NamNam) weights.store else weights.material) * material
        score += weights.mobility * mobility
        score += weights.vulnerability * vulnerability
        score += weights.kroo * kroo
        score += weights.emptyHouses * empty
        return score
    }
}

/**
 * AI strength levels: a ladder of even steps from "a first-timer usually wins" to a real
 * challenge. The numbers are the Swift engine's (`Difficulty.swift`), tuned there on 2026-10-03.
 */
enum class Difficulty(
    val rawValue: Int,
    /** Maximum search depth in plies. */
    val maxDepth: Int,
    /** Thinking time budget, in milliseconds. */
    val timeBudgetMs: Long,
    /** Probability of playing a random legal move instead of the best one. */
    val blunderRate: Double,
    val displayName: String,
) {
    Beginner(0, 1, 100, 0.65, "Novice"),
    Learner(1, 1, 100, 0.40, "Intermediate"),
    Player(2, 2, 200, 0.50, "Intermediate"),
    Strong(3, 3, 300, 0.40, "Strategist"),
    Master(4, 4, 400, 0.25, "Strategist"),
    Grandmaster(5, 12, 3000, 0.0, "Grandmaster");

    /** The picker level this one is shown as (the two in between are used by Journey opponents). */
    val menuLevel: Difficulty
        get() = when (this) {
            Beginner -> Beginner
            Learner, Player -> Learner
            Strong, Master -> Strong
            Grandmaster -> Grandmaster
        }

    companion object {
        /** The levels a player can pick: Novice, Intermediate, Strategist, Grandmaster. */
        val menuLevels: List<Difficulty> = listOf(Beginner, Learner, Strong, Grandmaster)

        fun fromRawValue(value: Int): Difficulty? = entries.firstOrNull { it.rawValue == value }
    }
}

/** Deterministic seeded random numbers (SplitMix64), the same numbers as the Swift `SeededGenerator`. */
class SeededGenerator(seed: ULong) {
    private var state: ULong = seed

    fun next(): ULong {
        state += 0x9E3779B97F4A7C15uL
        var z = state
        z = (z xor (z shr 30)) * 0xBF58476D1CE4E5B9uL
        z = (z xor (z shr 27)) * 0x94D049BB133111EBuL
        return z xor (z shr 31)
    }

    /** A number from 0 up to, not including, 1. */
    fun nextUnit(): Double = (next() shr 11).toDouble() / (1L shl 53).toDouble()

    /** A number from 0 up to, not including, `count`. */
    fun below(count: Int): Int = (next() % count.toULong()).toInt()
}
