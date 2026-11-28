package com.richardforjoe.oware.game

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * When to ask for a rating: only at a high point, after a finished game, never mid-game. A high
 * point is the 3rd, 10th or 25th win, or a finished Journey chapter. At most once per app version
 * and two weeks apart. The twin of the iOS `ReviewMoments`, under the same names.
 *
 * iOS then shows Apple's own rating prompt. Google's in-app review needs the Play library, which
 * this app does not have, so the game-over card offers "Rate Lelu Oware" instead, which opens the
 * app's page on Google Play.
 */
class ReviewMoments(
    private val kept: KeptValues,
    private val version: String,
    private val now: () -> Long = System::currentTimeMillis,
) {
    /** Set at a high point; the game-over screen takes it and asks. */
    var pending: Boolean by mutableStateOf(false)
        private set

    val wins: Int get() = kept.int("review.wins")

    fun gameWon() {
        val wins = wins + 1
        kept["review.wins"] = wins
        if (wins in WIN_MILESTONES) highPoint()
    }

    fun chapterCompleted() = highPoint()

    /** True once per high point; the caller then asks and calls [asked]. */
    fun takePending(): Boolean {
        if (!pending) return false
        pending = false
        return true
    }

    /** The question was shown: no more this version, and none for two weeks. */
    fun asked() {
        kept["review.askedVersion"] = version
        kept["review.askedAt"] = now()
    }

    private fun highPoint() {
        if (kept.string("review.askedVersion") == version) return
        val last = kept.long("review.askedAt")
        if (last != null && now() - last < MINIMUM_GAP_MS) return
        pending = true
    }

    companion object {
        val WIN_MILESTONES: Set<Int> = setOf(3, 10, 25)
        const val MINIMUM_GAP_MS: Long = 14L * 24 * 3600 * 1000
    }
}
