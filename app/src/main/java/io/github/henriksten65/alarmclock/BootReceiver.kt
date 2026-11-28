package io.github.henriksten65.alarmclock

import android.annotation.SuppressLint
import android.app.AlarmManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * AlarmManager forgets everything on reboot, and wall-clock alarms need re-computing when
 * the time or time zone changes, so re-register all enabled alarms on those events.
 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_LOCALE_CHANGED) {
            // Channel names are shown in the phone's settings: rename them in the new language.
            AlarmService.createNotificationChannel(context)
            return
        }
        if (intent.action !in HANDLED_ACTIONS) return
        // After a time or time zone change our alarms are still registered (AlarmManager itself
        // fires those that are now in the past); otherwise they were lost, maybe while one was due.
        val catchUpMissed = intent.action != Intent.ACTION_TIME_CHANGED && intent.action != Intent.ACTION_TIMEZONE_CHANGED
        if (intent.action == AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED) {
            AlarmScheduler.rescheduleAll(context, catchUpMissed)
        } else {
            restoreSchedules(context, catchUpMissed)
        }
    }

    private companion object {
        // The exact-alarm action is API 31+, but it's only a string we compare; older phones never send it.
        @SuppressLint("InlinedApi")
        val HANDLED_ACTIONS = setOf(
            // Delivered right after boot, before the user unlocks (we're directBootAware);
            // BOOT_COMPLETED follows after the first unlock.
            Intent.ACTION_LOCKED_BOOT_COMPLETED,
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
            AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED,
        )
    }
}

/**
 * Registers all alarms and timers with AlarmManager again and refreshes their notifications.
 * Safe to repeat. Besides the [BootReceiver] events, the app calls it when it starts: a force stop
 * (by the user or a battery manager) or restoring a backup on a new phone leaves alarms switched
 * on that AlarmManager doesn't know about, and nothing else would notice until the next reboot.
 * With [catchUpMissed], one that was due meanwhile rings late or gets a "Missed alarm" notification.
 */
fun restoreSchedules(context: Context, catchUpMissed: Boolean) {
    cancelUntaggedNotifications(context, ringingId = AlarmService.NOTIFICATION_ID)
    AlarmScheduler.rescheduleAll(context, catchUpMissed)
    Timer.restore(context)
    Stopwatch.restore(context)
}
