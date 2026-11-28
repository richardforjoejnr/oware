package com.richardforjoe.oware.game

import com.richardforjoe.oware.ai.AIPlayer
import com.richardforjoe.oware.ai.Difficulty
import com.richardforjoe.oware.ai.Personality
import com.richardforjoe.oware.engine.Player
import com.richardforjoe.oware.game.online.RemoteGame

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

    /** A game on two phones; the other phone's player moves `remoteSide`. */
    data class Remote(val game: RemoteGame) : GameMode

    val journeyOpponent: Journey.Opponent? get() = (this as? JourneyMatch)?.let { Journey.opponent(it.chapter, it.opponent) }

    /** The side the computer moves, if any. */
    val aiSide: Player?
        get() = when (this) {
            PassAndPlay, is Remote -> null
            is VersusAI -> humanPlays.opponent
            is JourneyMatch -> Player.North
        }

    val remoteGame: RemoteGame? get() = (this as? Remote)?.game

    /** The side the other phone's player moves. */
    val remoteSide: Player? get() = remoteGame?.mySide?.opponent

    /** The side nobody on this phone moves: the computer's or the other phone's. */
    val otherSide: Player? get() = aiSide ?: remoteSide

    /** Ordinary games worth saving and going back to. A game on two phones is kept its own way (`OnlineSaves`). */
    val isResumable: Boolean get() = this !is Remote

    /** The side the person on this phone plays against the computer. */
    val humanSide: Player? get() = aiSide?.opponent

    val aiPlayer: AIPlayer?
        get() = when (this) {
            PassAndPlay, is Remote -> null
            is VersusAI -> AIPlayer(difficulty, personality)
            is JourneyMatch -> journeyOpponent?.aiPlayer
        }

    /** The line under Continue on Home and at the top of the game. */
    val title: String
        get() = when (this) {
            PassAndPlay -> "Pass & Play"
            is VersusAI -> "vs ${difficulty.displayName}"
            is JourneyMatch -> journeyOpponent?.let { "${it.name} · ${it.role}" } ?: "Journey"
            is Remote -> "vs ${game.opponentName}"
        }
}
