package com.richardforjoe.oware.game

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.time.LocalDateTime

/**
 * The parts of the phone the reminder uses, so tests can stand in for it. On a phone this is
 * `AndroidReminderScheduling`: the notification permission and one alarm.
 */
interface ReminderScheduling {
    /** Asks the player to allow notifications (Android's own question), if they have not answered yet. */
    suspend fun requestAuthorization(): Boolean

    /** One note at `at`, by the phone's own clock, in place of any note already waiting under `id`. */
    fun schedule(id: String, title: String, body: String, at: LocalDateTime)
    fun cancel(id: String)
}

/**
 * An opt-in morning note when today's riddle is ready: off unless the player turns it on (in
 * Settings, or from a one-time offer after they have solved daily riddles on two different days).
 * One note at a time, scheduled again whenever the app opens or the daily riddle is solved: it
 * skips a day already done, and goes quiet if the player stops coming back. Nothing leaves the
 * phone. The twin of the iOS `RiddleReminder`, under the same names.
 */
class RiddleReminder(
    private val kept: KeptValues,
    private val scheduler: ReminderScheduling,
    private val testMode: Boolean,
) {
    var isOn: Boolean by mutableStateOf(kept.bool("riddleReminder.on"))
        private set

    /** The player said no to notifications; Settings explains where to change it. */
    var denied: Boolean by mutableStateOf(false)
        private set

    /** Bumped when something kept changes, so a screen showing the offer looks again. */
    private var changes by mutableIntStateOf(0)

    /** Distinct days on which the daily riddle was solved (for the offer). */
    val dailyDays: Int get() = kept.int("riddleReminder.dailyDays")

    /** The one-time offer under a solved daily riddle. */
    val shouldOffer: Boolean get() = changes >= 0 && !isOn && !testMode && dailyDays >= 2 && !kept.bool("riddleReminder.offered")

    fun offerShown() {
        kept["riddleReminder.offered"] = true
        changes += 1
    }

    fun dailySolved(day: Long) {
        if (kept.long("riddleReminder.lastDay") == day) return
        kept["riddleReminder.lastDay"] = day
        kept["riddleReminder.dailyDays"] = dailyDays + 1
        changes += 1
    }

    /** Asks for permission (Android's own question), then schedules the next note. */
    suspend fun turnOn(solvedToday: Boolean, streak: Int, now: LocalDateTime = LocalDateTime.now()) {
        if (testMode) return
        val allowed = scheduler.requestAuthorization()
        denied = !allowed
        keep(allowed)
        if (allowed) reschedule(solvedToday, streak, now)
    }

    fun turnOff() {
        keep(false)
        scheduler.cancel(ID)
    }

    /** Replaces the waiting note with the next one. */
    fun reschedule(solvedToday: Boolean, streak: Int, now: LocalDateTime = LocalDateTime.now()) {
        scheduler.cancel(ID)
        if (!isOn || testMode) return
        val body = if (streak > 0) "Keep your $streak-day streak going." else "One position, one right answer."
        scheduler.schedule(ID, "Today's riddle is ready", body, nextReminder(now, solvedToday))
    }

    private fun keep(on: Boolean) {
        isOn = on
        kept["riddleReminder.on"] = on
    }

    companion object {
        const val HOUR = 9
        const val ID = "daily-riddle"

        /** 9 am today if that is still ahead and today's riddle is not done; otherwise 9 am tomorrow. */
        fun nextReminder(after: LocalDateTime, solvedToday: Boolean): LocalDateTime {
            val todayAtNine = after.toLocalDate().atTime(HOUR, 0)
            return if (!solvedToday && todayAtNine.isAfter(after)) todayAtNine else todayAtNine.plusDays(1)
        }
    }
}
