package com.richardforjoe.oware

import com.richardforjoe.oware.game.KeptValues
import com.richardforjoe.oware.game.ReminderScheduling
import com.richardforjoe.oware.game.RiddleReminder
import java.io.File
import java.time.LocalDateTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking

/** Stands in for the phone: answers the permission question and lists what was scheduled. */
class FakeScheduler : ReminderScheduling {
    var allow = true
    var asked = 0
    val scheduled = mutableListOf<Triple<String, String, LocalDateTime>>()
    var cancelled = 0
    override suspend fun requestAuthorization(): Boolean {
        asked += 1
        return allow
    }
    override fun schedule(id: String, title: String, body: String, at: LocalDateTime) {
        scheduled += Triple(title, body, at)
    }
    override fun cancel(id: String) {
        cancelled += 1
    }
}

/**
 * The opt-in morning note: offered once, asks Android only when turned on, one note at a time.
 * The twin of the iOS `RiddleReminderTests`. What Android then does with the note (the permission
 * question, the alarm, the restart) is `AndroidReminderScheduling`, which only a phone can check.
 */
class RiddleReminderTest {
    private fun kept(folder: File = TestSupport.folder()) = KeptValues(folder, KeptValues.REMINDER)
    private fun date(hour: Int, day: Int = 5): LocalDateTime = LocalDateTime.of(2026, 10, day, hour, 30)

    @Test
    fun `off yet, and offered only after daily riddles on two days`() {
        val reminder = RiddleReminder(kept(), FakeScheduler(), testMode = false)
        assertFalse(reminder.isOn)
        reminder.dailySolved(day = 100)
        reminder.dailySolved(day = 100)
        assertFalse(reminder.shouldOffer, "one day is not enough")
        reminder.dailySolved(day = 101)
        assertTrue(reminder.shouldOffer)
        reminder.offerShown()
        assertFalse(reminder.shouldOffer, "offered once")
    }

    @Test
    fun `turning on asks Android then schedules one note`() = runBlocking {
        val fake = FakeScheduler()
        val reminder = RiddleReminder(kept(), fake, testMode = false)
        reminder.turnOn(solvedToday = false, streak = 3, now = date(7))
        assertEquals(1, fake.asked)
        assertTrue(reminder.isOn)
        assertEquals(1, fake.scheduled.size)
        assertEquals("Today's riddle is ready", fake.scheduled.first().first)
        assertEquals("Keep your 3-day streak going.", fake.scheduled.first().second)
        assertEquals(LocalDateTime.of(2026, 10, 5, 9, 0), fake.scheduled.first().third)
        reminder.turnOff()
        assertFalse(reminder.isOn)
        assertTrue(fake.cancelled > 0, "the waiting note is removed")
    }

    @Test
    fun `saying no in Android leaves it off and explains`() = runBlocking {
        val fake = FakeScheduler()
        fake.allow = false
        val reminder = RiddleReminder(kept(), fake, testMode = false)
        reminder.turnOn(solvedToday = false, streak = 0)
        assertFalse(reminder.isOn)
        assertTrue(reminder.denied)
        assertTrue(fake.scheduled.isEmpty())
    }

    @Test
    fun `nine today unless done or past, then nine tomorrow`() {
        fun at(time: LocalDateTime) = "${time.dayOfMonth} ${time.hour}:${time.minute}"
        assertEquals("5 9:0", at(RiddleReminder.nextReminder(after = date(7), solvedToday = false)))
        assertEquals("6 9:0", at(RiddleReminder.nextReminder(after = date(7), solvedToday = true)))
        assertEquals("6 9:0", at(RiddleReminder.nextReminder(after = date(14), solvedToday = false)))
        // Not in the iOS test: nine exactly is not ahead, and the month turns over.
        assertEquals("6 9:0", at(RiddleReminder.nextReminder(after = LocalDateTime.of(2026, 10, 5, 9, 0), solvedToday = false)))
        assertEquals(LocalDateTime.of(2026, 11, 1, 9, 0), RiddleReminder.nextReminder(after = date(14, day = 31), solvedToday = false))
    }

    @Test
    fun `test launches never ask or schedule`() = runBlocking {
        val fake = FakeScheduler()
        val reminder = RiddleReminder(kept(), fake, testMode = true)
        reminder.turnOn(solvedToday = false, streak = 0)
        reminder.reschedule(solvedToday = false, streak = 0)
        assertEquals(0, fake.asked)
        assertTrue(fake.scheduled.isEmpty())
        reminder.dailySolved(day = 1); reminder.dailySolved(day = 2)
        assertFalse(reminder.shouldOffer)
    }

    // region Not in the iOS tests

    @Test
    fun `the choice, the days and the offer are still there when the app opens again`() = runBlocking {
        val folder = TestSupport.folder()
        val first = RiddleReminder(kept(folder), FakeScheduler(), testMode = false)
        first.dailySolved(day = 7)
        first.dailySolved(day = 8)
        first.offerShown()
        first.turnOn(solvedToday = true, streak = 2, now = date(7))
        val again = RiddleReminder(kept(folder), FakeScheduler(), testMode = false)
        assertTrue(again.isOn)
        assertEquals(2, again.dailyDays)
        again.turnOff()
        assertFalse(RiddleReminder(kept(folder), FakeScheduler(), testMode = false).shouldOffer, "offered once, even after it is turned off")
    }

    @Test
    fun `each time the app opens the note is replaced by the next one, and while off nothing is scheduled`() = runBlocking {
        val fake = FakeScheduler()
        val reminder = RiddleReminder(kept(), fake, testMode = false)
        reminder.reschedule(solvedToday = false, streak = 0, now = date(7))
        assertTrue(fake.scheduled.isEmpty(), "off: nothing")
        reminder.turnOn(solvedToday = false, streak = 0, now = date(7))
        assertEquals("One position, one right answer.", fake.scheduled.last().second)
        // Solved today: the note moves to tomorrow, with the streak.
        reminder.reschedule(solvedToday = true, streak = 1, now = date(8))
        assertEquals(2, fake.scheduled.size)
        assertEquals(LocalDateTime.of(2026, 10, 6, 9, 0), fake.scheduled.last().third)
        assertEquals("Keep your 1-day streak going.", fake.scheduled.last().second)
        assertTrue(fake.cancelled >= 2, "the note before is taken away each time")
    }

    // endregion
}
