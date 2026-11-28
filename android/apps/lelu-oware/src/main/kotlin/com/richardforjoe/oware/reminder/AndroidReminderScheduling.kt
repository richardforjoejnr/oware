package com.richardforjoe.oware.reminder

import android.Manifest
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import com.richardforjoe.oware.R
import com.richardforjoe.oware.game.KeptValues
import com.richardforjoe.oware.game.ReminderScheduling
import java.time.LocalDateTime
import java.time.ZoneId
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine

/**
 * The riddle reminder on a phone: Android's notification permission, and one alarm that shows one
 * note. What iOS does with a calendar notification (`SystemReminderScheduling`).
 *
 * An alarm (`AlarmManager`), not WorkManager: the note is for a time on the clock, 9 am, which an
 * alarm is for and a background job is not (a job runs when Android next finds it convenient),
 * and an alarm needs no library the app does not already have. It is not an exact alarm, which
 * would need a permission of its own: Android may show the note a few minutes after nine.
 *
 * Android forgets alarms when the phone restarts, so the waiting note is also written to a small
 * file, and [ReminderReceiver] sets the alarm again from it once the phone is back on.
 *
 * Make it while the activity is being created: that is when Android lets a screen say it will ask
 * for a permission.
 */
class AndroidReminderScheduling(private val activity: ComponentActivity) : ReminderScheduling {
    private var answer: ((Boolean) -> Unit)? = null
    private val ask = activity.registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        answer?.invoke(granted)
        answer = null
    }

    /**
     * Android 13 and later ask the player, once; after a no, Android does not ask again and the
     * answer here is no (Settings then says where to change it). Before Android 13 notifications
     * are allowed unless the player has turned them off for the app.
     */
    override suspend fun requestAuthorization(): Boolean {
        val notifications = activity.getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return notifications.areNotificationsEnabled()
        if (activity.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) {
            return notifications.areNotificationsEnabled()
        }
        return suspendCancellableCoroutine { waiting ->
            answer = { granted -> if (waiting.isActive) waiting.resume(granted) }
            ask.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    override fun schedule(id: String, title: String, body: String, at: LocalDateTime) {
        val context = activity.applicationContext
        val time = at.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        WaitingNote(id, title, body, time).keep(context)
        setAlarm(context, id, time)
    }

    override fun cancel(id: String) {
        val context = activity.applicationContext
        context.getSystemService(AlarmManager::class.java).cancel(alarmIntent(context, id))
        WaitingNote.forget(context)
    }

    companion object {
        /** Notes are grouped under this name in the phone's Settings, where the player can silence them. */
        const val CHANNEL = "daily-riddle"
        const val ACTION_SHOW = "com.richardforjoe.oware.reminder.SHOW"
        const val NOTE_FILE = KeptValues.REMINDER_NOTE
        private const val NOTIFICATION = 9

        internal fun alarmIntent(context: Context, id: String): PendingIntent = PendingIntent.getBroadcast(
            context, 0,
            Intent(context, ReminderReceiver::class.java).setAction(ACTION_SHOW).putExtra("id", id),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        /** Wakes the phone for the note, and is let through when the phone is dozing; not to the minute. */
        internal fun setAlarm(context: Context, id: String, time: Long) {
            context.getSystemService(AlarmManager::class.java).setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, time, alarmIntent(context, id))
        }

        internal fun show(context: Context, note: WaitingNote) {
            val notifications = context.getSystemService(NotificationManager::class.java)
            if (!notifications.areNotificationsEnabled()) return
            notifications.createNotificationChannel(NotificationChannel(CHANNEL, "Daily riddle", NotificationManager.IMPORTANCE_DEFAULT))
            // Tapping the note opens the app.
            val open = context.packageManager.getLaunchIntentForPackage(context.packageName)?.let {
                PendingIntent.getActivity(context, 0, it, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            }
            val shown = Notification.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_launcher_monochrome)
                .setContentTitle(note.title)
                .setContentText(note.body)
                .setContentIntent(open)
                .setAutoCancel(true)
                .build()
            notifications.notify(NOTIFICATION, shown)
        }
    }
}

/** The note that is waiting for its time, kept so it survives the phone restarting. */
internal data class WaitingNote(val id: String, val title: String, val body: String, val time: Long) {
    fun keep(context: Context) {
        val kept = KeptValues(context.filesDir, AndroidReminderScheduling.NOTE_FILE)
        kept["id"] = id
        kept["title"] = title
        kept["body"] = body
        kept["time"] = time
    }

    companion object {
        fun waiting(context: Context): WaitingNote? {
            val kept = KeptValues(context.filesDir, AndroidReminderScheduling.NOTE_FILE)
            return WaitingNote(kept.string("id") ?: return null, kept.string("title") ?: return null, kept.string("body") ?: return null, kept.long("time") ?: return null)
        }

        fun forget(context: Context) {
            java.io.File(context.filesDir, AndroidReminderScheduling.NOTE_FILE).delete()
        }
    }
}

/**
 * Shows the waiting note when its alarm goes off, and sets the alarm again after the phone has
 * restarted (Android forgets alarms then) or the app has been updated.
 */
class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val note = WaitingNote.waiting(context) ?: return
        when (intent.action) {
            AndroidReminderScheduling.ACTION_SHOW -> {
                WaitingNote.forget(context)
                AndroidReminderScheduling.show(context, note)
            }
            // A note whose time passed while the phone was off is shown as soon as it is back on.
            Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED -> AndroidReminderScheduling.setAlarm(context, note.id, note.time)
        }
    }
}
