package io.github.henriksten65.alarmclock

import android.content.Context
import androidx.core.app.NotificationCompat

/**
 * The "Missed …" notifications: an alarm or timer that couldn't ring, was taken over, stopped by
 * itself, or was due while the phone was off; and "Alarm sound not found".
 */
object MissedNotice {

    const val CHANNEL_ID = "missed_alarms"

    /** A "Missed …" notification for [ringing], with [text] saying why. */
    fun ring(context: Context, ringing: Ringing, text: String) {
        when (ringing) {
            is Ringing.Alarm -> AlarmRepository.getInstance(context).get(ringing.alarmId)?.let { alarm(context, it, text) }
            is Ringing.Timer -> {
                val timerId = ringing.timerId
                // "Missed timer: Eggs", or by its set time: "Missed timer: 5:00".
                val timer = Timer.get(context, timerId)
                val title = when {
                    timer == null -> context.getString(R.string.missed_timer_unnamed)
                    else -> context.getString(R.string.missed_timer, timer.label.ifBlank { formatDuration(timer.durationMillis) })
                }
                post(context, NotificationTag.MISSED_TIMER, timerId, R.drawable.ic_timer, title, text)
            }
        }
    }

    /** "Missed alarm: 06:15 · Work" with [text] saying why. */
    fun alarm(context: Context, alarm: Alarm, text: String) {
        val what = joinNonBlank(formatTime(context, alarm.hour, alarm.minute), alarm.label)
        post(context, NotificationTag.MISSED_ALARM, alarm.id, R.drawable.ic_alarm, context.getString(R.string.missed_alarm, what), text)
    }

    /** "Alarm sound not found": see [AlarmSound.resetUnreadable]. */
    fun soundsReset(context: Context) {
        post(
            context, NotificationTag.SOUND_RESET, 0, R.drawable.ic_alarm,
            context.getString(R.string.sound_reset_title), context.getString(R.string.sound_reset_text),
        )
    }

    private fun post(context: Context, tag: String, id: Int, icon: Int, title: String, text: String) {
        createNotificationChannels(context)
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(icon)
            .setContentTitle(title)
            .setContentText(text)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setWhen(System.currentTimeMillis())
            .setShowWhen(true)
            .setContentIntent(openAppIntent(context))
            .setAutoCancel(true)
            .build()
        notifyIfAllowed(context, tag, id, notification)
    }
}
