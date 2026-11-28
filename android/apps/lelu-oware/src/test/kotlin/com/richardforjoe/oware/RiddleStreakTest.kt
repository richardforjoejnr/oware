package com.richardforjoe.oware

import com.richardforjoe.oware.ai.Puzzle
import com.richardforjoe.oware.game.PuzzleLibrary
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** The daily-riddle streak. The twin of the iOS `RiddleStreakTests`. */
class RiddleStreakTest {
    private fun library(): PuzzleLibrary = TestSupport.library()
    private fun daily(lib: PuzzleLibrary, day: Long): Puzzle = assertNotNull(lib.puzzleSet.daily(day))

    /**
     * The day count is Gregorian whatever calendar the phone uses: the Japanese calendar calls
     * 2026 year 8 and the Buddhist one 2569.
     */
    @Test
    fun `day number ignores the device's calendar`() {
        val accra = ZoneId.of("Africa/Accra")
        val date = LocalDateTime.of(2026, 3, 15, 12, 0).atZone(accra).toInstant()
        assertEquals(73L, PuzzleLibrary.dayNumber(date, accra))
        val before = Locale.getDefault()
        try {
            for (tag in listOf("ja-JP-u-ca-japanese", "ar-SA-u-ca-islamic-umalqura", "th-TH-u-ca-buddhist", "fa-IR-u-ca-persian")) {
                Locale.setDefault(Locale.forLanguageTag(tag))
                assertEquals(73L, PuzzleLibrary.dayNumber(date, accra), tag)
            }
        } finally {
            Locale.setDefault(before)
        }
        assertTrue(PuzzleLibrary.dayNumber() >= 0)
    }

    @Test
    fun `the day starts at midnight where the phone is, and days before 2026 are negative`() {
        val accra = ZoneId.of("Africa/Accra")
        val tokyo = ZoneId.of("Asia/Tokyo")
        val lateOnNewYearsDay = LocalDateTime.of(2026, 1, 1, 23, 30).atZone(accra).toInstant()
        assertEquals(0L, PuzzleLibrary.dayNumber(lateOnNewYearsDay, accra))
        assertEquals(1L, PuzzleLibrary.dayNumber(lateOnNewYearsDay, tokyo))
        assertEquals(-1L, PuzzleLibrary.dayNumber(LocalDateTime.of(2025, 12, 31, 8, 0).atZone(accra).toInstant(), accra))
        assertEquals(365L, PuzzleLibrary.dayNumber(LocalDateTime.of(2027, 1, 1, 0, 0).atZone(accra).toInstant(), accra))
    }

    @Test
    fun `consecutive days build a streak`() {
        val lib = library()
        for (day in 100L..103L) lib.markSolved(daily(lib, day), today = day)
        assertEquals(4, lib.currentStreak(today = 103))
    }

    @Test
    fun `solving twice on one day counts once`() {
        val lib = library()
        lib.markSolved(daily(lib, 100), today = 100)
        lib.markSolved(daily(lib, 100), today = 100)
        assertEquals(1, lib.currentStreak(today = 100))
    }

    @Test
    fun `a missed day restarts the streak`() {
        val lib = library()
        lib.markSolved(daily(lib, 100), today = 100)
        lib.markSolved(daily(lib, 101), today = 101)
        assertEquals(2, lib.currentStreak(today = 102), "still alive until today is over")
        assertEquals(0, lib.currentStreak(today = 103), "a whole day missed")
        lib.markSolved(daily(lib, 103), today = 103)
        assertEquals(1, lib.currentStreak(today = 103))
    }

    @Test
    fun `other riddles do not count`() {
        val lib = library()
        val today = daily(lib, 100)
        val other = lib.puzzles.first { it.id != today.id }
        assertFalse(lib.isDaily(other, today = 100))
        lib.markSolved(other, today = 100)
        assertEquals(0, lib.currentStreak(today = 100))
    }

    @Test
    fun `the streak is still there when the app opens again`() {
        val store = TestSupport.store()
        val lib = TestSupport.library(store)
        lib.markSolved(daily(lib, 100), today = 100)
        lib.markSolved(daily(lib, 101), today = 101)

        val reopened = TestSupport.library(store)
        assertEquals(2, reopened.dailyStreak)
        assertEquals(2, reopened.currentStreak(today = 102))
        reopened.markSolved(daily(reopened, 102), today = 102)
        assertEquals(3, TestSupport.library(store).currentStreak(today = 102))
        assertEquals(0, TestSupport.library(store).currentStreak(today = 104))
    }
}
