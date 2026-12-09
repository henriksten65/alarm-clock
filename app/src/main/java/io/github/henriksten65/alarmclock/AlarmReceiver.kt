package io.github.henriksten65.alarmclock

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Receives the AlarmManager trigger plus the Snooze / Dismiss notification actions. */
class AlarmReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val alarmId = intent.getIntExtra(EXTRA_ALARM_ID, -1)
        when (intent.action) {
            ACTION_FIRE -> onAlarmFired(context, alarmId)
            // The ringing notification's buttons. Only for what still rings: a tap that arrives after
            // another alarm or timer took over mustn't stop that one.
            ACTION_SNOOZE -> if (AlarmService.ringing.value?.code == alarmId) AlarmScheduler.snooze(context, alarmId)
            ACTION_DISMISS -> if (AlarmService.ringing.value?.code == alarmId) AlarmScheduler.stopRinging(context)
            ACTION_UPCOMING -> UpcomingAlarm.onReminderDue(context, alarmId)
            ACTION_DISMISS_UPCOMING -> AlarmScheduler.dismissUpcoming(context, alarmId)
            ACTION_UPCOMING_SWIPED -> UpcomingAlarm.onSwiped(context, alarmId, intent.getLongExtra(EXTRA_RING_AT, 0L))
        }
    }

    private fun onAlarmFired(context: Context, alarmId: Int) {
        val repository = AlarmRepository.getInstance(context)
        val alarm = repository.get(alarmId) ?: return
        if (!alarm.enabled) return
        UpcomingAlarm.hide(context, alarmId)

        // Ringing now, so any snooze is used up (and a skip that has passed). A regular ring (not a
        // snooze) is remembered, so a time change can't make this occurrence come round again.
        if (alarm.repeats) {
            val now = System.currentTimeMillis()
            val updated = alarm.copy(
                snoozedUntil = 0L,
                skippedAt = alarm.skippedAt.takeIf { it > now } ?: 0L,
                lastRang = if (alarm.snoozedUntil == 0L) alarm.occurrenceRingingAt(now) else alarm.lastRang,
            )
            repository.upsert(updated)
            // Schedule the next selected day (offset by a minute so we never re-pick this occurrence).
            AlarmScheduler.schedule(context, updated, updated.nextTriggerMillis(now + 60_000L))
        } else {
            AlarmScheduler.switchOff(context, alarm)
            AlarmScheduler.forgetDueTime(context, alarmId)
        }

        // Alarms set with setAlarmClock() are allowed to start a foreground service from the background.
        AlarmService.ring(context, Ringing.Alarm(alarmId))
    }

    companion object {
        const val ACTION_FIRE = "io.github.henriksten65.alarmclock.action.FIRE"
        const val ACTION_SNOOZE = "io.github.henriksten65.alarmclock.action.SNOOZE"
        const val ACTION_DISMISS = "io.github.henriksten65.alarmclock.action.DISMISS"
        const val ACTION_UPCOMING = "io.github.henriksten65.alarmclock.action.UPCOMING"
        const val ACTION_DISMISS_UPCOMING = "io.github.henriksten65.alarmclock.action.DISMISS_UPCOMING"
        const val ACTION_UPCOMING_SWIPED = "io.github.henriksten65.alarmclock.action.UPCOMING_SWIPED"
        const val EXTRA_RING_AT = "io.github.henriksten65.alarmclock.EXTRA_RING_AT"
    }
}
