package io.github.henriksten65.alarmclock

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.edit

/**
 * The "Upcoming alarm" notification: shown from [LEAD_MILLIS] before an alarm rings until it
 * rings, with a Dismiss button that skips that one ring. A second AlarmManager alarm per alarm
 * posts it; [AlarmScheduler] keeps that in step whenever it schedules or cancels the alarm.
 */
object UpcomingAlarm {

    const val LEAD_MILLIS = 2 * 60 * 60_000L

    /** Called by [AlarmScheduler.schedule]: the alarm will ring at [triggerAtMillis]. */
    fun schedule(context: Context, alarm: Alarm, triggerAtMillis: Long) {
        val now = System.currentTimeMillis()
        val alarmManager = context.getSystemService(AlarmManager::class.java)
        val reminder = reminderIntent(context, alarm.id)
        alarmManager.cancel(reminder)
        val showAt = triggerAtMillis - LEAD_MILLIS
        when {
            triggerAtMillis <= now -> hide(context, alarm.id) // Rings right away.
            showAt <= now -> show(context, alarm, triggerAtMillis)
            else -> {
                hide(context, alarm.id)
                // Without exact alarms, a few minutes late is fine for a reminder.
                alarmManager.setExactOrInexact(AlarmManager.RTC_WAKEUP, showAt, reminder)
            }
        }
    }

    /** Called by [AlarmScheduler.cancel]: nothing is scheduled for the alarm any more. */
    fun cancel(context: Context, alarmId: Int) {
        context.getSystemService(AlarmManager::class.java).cancel(reminderIntent(context, alarmId))
        hide(context, alarmId)
        swiped(context).edit { remove(alarmId.toString()) }
    }

    /** The user swiped the notification away: don't show it again for the ring at [ringAt]. */
    fun onSwiped(context: Context, alarmId: Int, ringAt: Long) {
        swiped(context).edit { putLong(alarmId.toString(), ringAt) }
    }

    /** Which ring each alarm's notification was swiped away for, by alarm id. */
    private fun swiped(context: Context) = deviceProtectedPrefs(context, "upcoming_swiped")

    /** The reminder alarm went off: show the notification if the alarm is still coming up. */
    fun onReminderDue(context: Context, alarmId: Int) {
        val alarm = AlarmRepository.getInstance(context).get(alarmId)?.takeIf { it.enabled } ?: return
        val now = System.currentTimeMillis()
        val ringAt = alarm.nextRingMillis(now)
        // A minute's grace, in case AlarmManager delivered the reminder a little early.
        if (ringAt - now <= LEAD_MILLIS + 60_000L) show(context, alarm, ringAt)
    }

    fun hide(context: Context, alarmId: Int) {
        cancelNotification(context, NotificationTag.UPCOMING, alarmId)
    }

    private fun show(context: Context, alarm: Alarm, ringAt: Long) {
        // Swiped away for this ring: opening the app (which schedules everything again) mustn't bring it back.
        if (swiped(context).getLong(alarm.id.toString(), 0L) == ringAt) return
        val now = System.currentTimeMillis()
        val snoozed = alarm.isSnoozed(now)
        // Within two hours it can still be after midnight: "tomorrow 00:30" then, just "07:30" today.
        val time = if (isSameDay(ringAt, now)) formatTime(context, ringAt) else dayAndTimeText(context, ringAt, now)
        val text = joinNonBlank(if (snoozed) context.getString(R.string.snoozed_until, time) else time, alarm.label)
        val dismiss = PendingIntent.getBroadcast(
            context,
            alarm.id,
            Intent(context, AlarmReceiver::class.java)
                .setAction(AlarmReceiver.ACTION_DISMISS_UPCOMING)
                .putExtra(EXTRA_ALARM_ID, alarm.id),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val swipe = PendingIntent.getBroadcast(
            context,
            alarm.id,
            Intent(context, AlarmReceiver::class.java)
                .setAction(AlarmReceiver.ACTION_UPCOMING_SWIPED)
                .putExtra(EXTRA_ALARM_ID, alarm.id)
                .putExtra(AlarmReceiver.EXTRA_RING_AT, ringAt),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        createNotificationChannel(context)
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_alarm)
            .setContentTitle(context.getString(R.string.upcoming_alarm))
            .setContentText(text)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setShowWhen(false)
            .setOnlyAlertOnce(true)
            .setContentIntent(openAppIntent(context))
            // Gone by itself when the alarm rings (the ringing notification takes over).
            .setTimeoutAfter(ringAt - now)
            .addAction(0, context.getString(R.string.dismiss), dismiss)
            .setDeleteIntent(swipe)
            .build()
        notifyIfAllowed(context, NotificationTag.UPCOMING, alarm.id, notification)
    }

    private fun isSameDay(a: Long, b: Long): Boolean {
        val zone = java.time.ZoneId.systemDefault()
        return java.time.Instant.ofEpochMilli(a).atZone(zone).toLocalDate() == java.time.Instant.ofEpochMilli(b).atZone(zone).toLocalDate()
    }

    fun createNotificationChannel(context: Context) =
        createSilentChannel(context, CHANNEL_ID, context.getString(R.string.upcoming_channel_name))

    private fun reminderIntent(context: Context, alarmId: Int): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            alarmId,
            Intent(context, AlarmReceiver::class.java)
                .setAction(AlarmReceiver.ACTION_UPCOMING)
                .putExtra(EXTRA_ALARM_ID, alarmId),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

    const val CHANNEL_ID = "upcoming"
}
