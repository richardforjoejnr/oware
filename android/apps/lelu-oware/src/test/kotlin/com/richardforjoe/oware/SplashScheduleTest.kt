package com.richardforjoe.oware

import com.richardforjoe.oware.game.KeptValues
import com.richardforjoe.oware.game.SplashSchedule
import com.richardforjoe.oware.ui.SPLASH_MS
import java.io.File
import java.time.Instant
import java.time.ZoneOffset
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The full opening once a day; after that a short one, so returning players reach the board fast. The twin of the iOS `SplashScheduleTests`. */
class SplashScheduleTest {
    @Test
    fun `full on the first launch of the day, then short`() {
        val folder = TestSupport.folder()
        val kept = KeptValues(folder, KeptValues.SPLASH)
        val morning = Instant.ofEpochSecond(1_790_000_000)
        assertEquals(SplashSchedule.FULL_MS, SplashSchedule.durationForThisLaunch(kept, morning, ZoneOffset.UTC))
        val later = morning.plusSeconds(3 * 3600)
        assertEquals(SplashSchedule.SHORT_MS, SplashSchedule.durationForThisLaunch(kept, later, ZoneOffset.UTC))
        // Remembered when the app is opened again.
        assertEquals(SplashSchedule.SHORT_MS, SplashSchedule.durationForThisLaunch(KeptValues(folder, KeptValues.SPLASH), later, ZoneOffset.UTC))
        val tomorrow = morning.plusSeconds(26 * 3600)
        assertEquals(SplashSchedule.FULL_MS, SplashSchedule.durationForThisLaunch(kept, tomorrow, ZoneOffset.UTC))
    }

    @Test
    fun `the short opening is well inside three seconds`() {
        assertTrue(SplashSchedule.SHORT_MS <= 1000)
        // Android shows its own splash first, so the full one is held to the 1.2–1.8 s of docs/ANDROID.md.
        assertTrue(SplashSchedule.FULL_MS in 1200..1800)
        assertEquals(SplashSchedule.FULL_MS, SPLASH_MS)
    }

    /** Not in the iOS tests: `resetState` forgets the day, and a damaged file is no file. */
    @Test
    fun `reset forgets everything kept, and a damaged file starts again`() {
        val folder = TestSupport.folder()
        val now = Instant.ofEpochSecond(1_790_000_000)
        SplashSchedule.durationForThisLaunch(KeptValues(folder, KeptValues.SPLASH), now, ZoneOffset.UTC)
        KeptValues.reset(folder)
        assertFalse(File(folder, KeptValues.SPLASH).exists())
        for (text in listOf("", "{", "[]", """{"splashFullShownOn":"today"}""")) {
            File(folder, KeptValues.SPLASH).writeText(text)
            assertEquals(SplashSchedule.FULL_MS, SplashSchedule.durationForThisLaunch(KeptValues(folder, KeptValues.SPLASH), now, ZoneOffset.UTC), text)
        }
    }
}
