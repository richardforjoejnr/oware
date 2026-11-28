package com.richardforjoe.oware.game

import com.richardforjoe.oware.ai.AIPlayer
import com.richardforjoe.oware.ai.Difficulty
import com.richardforjoe.oware.ai.Personality
import com.richardforjoe.oware.engine.Player

/** Who is playing whom. The twin of the iOS `GameMode`, for the ways of playing Android has so far. */
sealed interface GameMode {
    /** Two players taking turns on one phone. */
    data object PassAndPlay : GameMode

    /** Against the computer. */
    data class VersusAI(
        val difficulty: Difficulty,
        val personality: Personality = Personality.balanced,
        val humanPlays: Player = Player.South,
    ) : GameMode

    /** A Journey match against `Journey.chapters[chapter].opponents[opponent]`; you are south. */
    data class JourneyMatch(val chapter: Int, val opponent: Int) : GameMode

    val journeyOpponent: Journey.Opponent? get() = (this as? JourneyMatch)?.let { Journey.opponent(it.chapter, it.opponent) }

    /** The side the computer moves, if any. */
    val aiSide: Player?
        get() = when (this) {
            PassAndPlay -> null
            is VersusAI -> humanPlays.opponent
            is JourneyMatch -> Player.North
        }

    /** The side the person on this phone plays against the computer. */
    val humanSide: Player? get() = aiSide?.opponent

    val aiPlayer: AIPlayer?
        get() = when (this) {
            PassAndPlay -> null
            is VersusAI -> AIPlayer(difficulty, personality)
            is JourneyMatch -> journeyOpponent?.aiPlayer
        }

    /** The line under Continue on Home and at the top of the game. */
    val title: String
        get() = when (this) {
            PassAndPlay -> "Pass & Play"
            is VersusAI -> "vs ${difficulty.displayName}"
            is JourneyMatch -> journeyOpponent?.let { "${it.name} · ${it.role}" } ?: "Journey"
        }
}
