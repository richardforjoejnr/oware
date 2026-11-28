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

    /** The side the computer moves, if any. */
    val aiSide: Player? get() = (this as? VersusAI)?.humanPlays?.opponent

    val aiPlayer: AIPlayer? get() = (this as? VersusAI)?.let { AIPlayer(it.difficulty, it.personality) }

    /** The line under Continue on Home and at the top of the game. */
    val title: String
        get() = when (this) {
            PassAndPlay -> "Pass & Play"
            is VersusAI -> "vs ${difficulty.displayName}"
        }
}
