package com.richardforjoe.oware.game

import com.richardforjoe.oware.engine.GameState

/**
 * What a finished game earns: Journey stars, and a high point worth asking for a rating at. The
 * part of the iOS `GameSession.recordResult` and `PlayerEvents` that is not analytics or Game
 * Center (Android has neither yet). `GameSession` tells it once per game, with or without a
 * screen showing.
 */
class GameResults(private val journey: JourneyProgress?, val review: ReviewMoments) {
    /** Pass as a session's `onFinished`. */
    fun finished(session: GameSession) {
        val mode = session.mode
        if (journey != null && mode is GameMode.JourneyMatch) {
            val recorded = journey.recordResult(session.state, mode.chapter, mode.opponent)
            if (recorded?.chapterCompleted != null) review.chapterCompleted()
        }
        gameFinished(mode, session.state)
    }

    /** A win against the computer or in the Journey counts towards the rating question; Pass & Play and two phones do not. */
    fun gameFinished(mode: GameMode, state: GameState) {
        val outcome = state.outcome ?: return
        val human = when (mode) {
            GameMode.PassAndPlay, is GameMode.Remote -> return
            is GameMode.VersusAI, is GameMode.JourneyMatch -> mode.aiSide?.opponent
        }
        if (outcome.winner != null && outcome.winner == human) review.gameWon()
    }
}
