package io.github.henriksten65.alarmclock

import android.content.Context

/**
 * What the alarm list does when the user saves, switches, deletes or restores an alarm: the
 * stored alarm, its AlarmManager alarm and a ringing alarm kept in step. Plain functions, so they
 * can be tested without the UI; the screen only adds the toasts and the Undo snackbar.
 */
object AlarmActions {

    /**
     * Saves [alarm] switched on, without a snooze, and schedules it. Returns the saved alarm, or
     * null if AlarmManager refused (exact alarms not allowed); it's saved either way. Switched on
     * again, it forgets which ring it had (so after setting a wrong clock right, it rings next at
     * the time it now shows); saving an edit keeps it, as saved now: an edit dialog opened before
     * the alarm rang still has the ring before.
     */
    fun enable(context: Context, alarm: Alarm): Alarm? {
        val repository = AlarmRepository.getInstance(context)
        val lastRang = repository.get(alarm.id)?.takeIf { it.enabled }?.lastRang
        val enabled = alarm.copy(enabled = true, snoozedUntil = 0L, lastRang = lastRang)
        repository.upsert(enabled)
        return enabled.takeIf { AlarmScheduler.schedule(context, it) }
    }

    /**
     * Saves [edited], from the edit dialog opened on [before], switched on (see [enable]). A skip set or
     * undone while the dialog was open (e.g. Dismiss on the "Upcoming alarm" notification) is kept as
     * saved now; it's dropped if the time or days changed, since it belonged to one occurrence of those.
     */
    fun saveEdit(context: Context, edited: Alarm, before: Alarm): Alarm? {
        val sameSchedule = edited.hour == before.hour && edited.minute == before.minute && edited.days == before.days
        val savedSkip = AlarmRepository.getInstance(context).get(edited.id)?.skippedAt ?: 0L
        return enable(context, edited.copy(skippedAt = if (sameSchedule) savedSkip else 0L))
    }

    /** Switched off: no snooze or skip left, nothing scheduled, and it stops if it's ringing. */
    fun disable(context: Context, alarm: Alarm) {
        AlarmRepository.getInstance(context).upsert(alarm.copy(enabled = false, snoozedUntil = 0L, skippedAt = 0L))
        AlarmScheduler.cancel(context, alarm.id)
        stopIfRinging(context, alarm.id)
    }

    /** Deletes [alarm] (and stops it if it's ringing); [restore] brings it back. */
    fun delete(context: Context, alarm: Alarm) {
        AlarmScheduler.cancel(context, alarm.id)
        AlarmRepository.getInstance(context).delete(alarm.id)
        stopIfRinging(context, alarm.id)
    }

    /** Undo for [delete]: back exactly as it was, including on/off and any snooze. */
    fun restore(context: Context, alarm: Alarm) {
        AlarmRepository.getInstance(context).upsert(alarm)
        if (alarm.enabled) AlarmScheduler.schedule(context, alarm)
    }

    private fun stopIfRinging(context: Context, alarmId: Int) {
        if (AlarmService.ringing.value == Ringing.Alarm(alarmId)) AlarmScheduler.stopRinging(context)
    }
}
