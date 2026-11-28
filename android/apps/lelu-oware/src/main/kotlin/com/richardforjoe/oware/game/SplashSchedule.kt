package com.richardforjoe.oware.game

import java.time.Instant
import java.time.ZoneId

/**
 * How long the opening plays: the whole carved-map moment on the first launch of the day, a short
 * one after that, so returning players reach the board fast. The twin of the iOS `SplashSchedule`.
 *
 * The full opening is shorter here than on iOS (2.8 s): Android shows its own splash first, so
 * docs/ANDROID.md §7 allows the carved map 1.2–1.8 s at most. The short one is the same second.
 */
object SplashSchedule {
    const val FULL_MS = 1400L
    const val SHORT_MS = 1000L
    const val KEY = "splashFullShownOn"

    /** The length for this launch; records today when it is the full one. */
    fun durationForThisLaunch(kept: KeptValues, now: Instant = Instant.now(), zone: ZoneId = ZoneId.systemDefault()): Long {
        val last = kept.long(KEY)?.let { Instant.ofEpochMilli(it) }
        if (last != null && last.atZone(zone).toLocalDate() == now.atZone(zone).toLocalDate()) return SHORT_MS
        kept[KEY] = now.toEpochMilli()
        return FULL_MS
    }
}
