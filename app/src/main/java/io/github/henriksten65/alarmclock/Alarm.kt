package io.github.henriksten65.alarmclock

import org.json.JSONObject
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.Calendar

const val EXTRA_ALARM_ID = "io.github.henriksten65.alarmclock.EXTRA_ALARM_ID"

/**
 * A single alarm. Time is stored as wall-clock hour/minute in the device's time zone.
 *
 * [days] is a bit set of the weekdays the alarm repeats on: bit `d - 1` for each
 * [Calendar] day constant `d` ([Calendar.SUNDAY] = 1 … [Calendar.SATURDAY] = 7).
 * 0 means a one-time alarm.
 *
 * [snoozedUntil] is the epoch millis a snoozed alarm will ring again, or 0 if not snoozed.
 *
 * [skippedAt] is the epoch millis of one regular occurrence the user chose to skip, or 0.
 * It only has an effect while it matches an upcoming occurrence exactly, so it lapses by itself.
 *
 * [soundUri] is this alarm's own sound (a ringtone or audio-file URI), or null to use the
 * alarm sound from the settings.
 *
 * [snoozeMinutes] is this alarm's own snooze length, or null to use the one from the settings.
 */
data class Alarm(
    val id: Int,
    val hour: Int,
    val minute: Int,
    val label: String = "",
    val enabled: Boolean = true,
    val days: Int = 0,
    val snoozedUntil: Long = 0L,
    val soundUri: String? = null,
    val skippedAt: Long = 0L,
    val snoozeMinutes: Int? = null,
) {
    val repeats: Boolean get() = days != 0

    fun isSnoozed(nowMillis: Long = System.currentTimeMillis()): Boolean = snoozedUntil > nowMillis

    /** When this alarm will ring next: the snooze time if snoozed, otherwise the regular time. */
    fun nextRingMillis(nowMillis: Long = System.currentTimeMillis()): Long =
        if (isSnoozed(nowMillis)) snoozedUntil else nextTriggerMillis(nowMillis)

    /** True while the next regular occurrence is being skipped. */
    fun isSkipping(nowMillis: Long = System.currentTimeMillis()): Boolean =
        skippedAt > nowMillis && nextOccurrenceMillis(nowMillis) == skippedAt

    fun isOnDay(calendarDay: Int): Boolean = days and dayBit(calendarDay) != 0

    /** The next time (epoch millis) this alarm should ring, strictly after [fromMillis], leaving out a skipped occurrence. */
    fun nextTriggerMillis(fromMillis: Long = System.currentTimeMillis()): Long {
        val next = nextOccurrenceMillis(fromMillis)
        return if (next == skippedAt) nextOccurrenceMillis(next) else next
    }

    /** The next occurrence of the alarm's time (on a selected day), strictly after [fromMillis]; ignores [skippedAt]. */
    fun nextOccurrenceMillis(fromMillis: Long = System.currentTimeMillis()): Long {
        // java.time, not Calendar: on a day when the clocks go forward, a time in the skipped hour
        // (02:30) becomes 03:30 that day only. Calendar kept the moved time for the following days
        // too (or moved it back to 01:30), so an alarm in that hour rang an hour off.
        val zone = ZoneId.systemDefault()
        val time = LocalTime.of(hour, minute)
        var date = Instant.ofEpochMilli(fromMillis).atZone(zone).toLocalDate()
        fun at(d: LocalDate) = ZonedDateTime.of(d, time, zone).toInstant().toEpochMilli()
        if (at(date) <= fromMillis) date = date.plusDays(1)
        if (repeats) {
            // At most 6 more days until we reach a selected weekday.
            while (!isOnDay(date.dayOfWeek.toCalendarDay())) date = date.plusDays(1)
        }
        return at(date)
    }

    fun toJson(): JSONObject = JSONObject()
        .put("id", id)
        .put("hour", hour)
        .put("minute", minute)
        .put("label", label)
        .put("enabled", enabled)
        .put("days", days)
        .put("snoozedUntil", snoozedUntil)
        .apply { if (soundUri != null) put("sound", soundUri) }
        .apply { if (skippedAt != 0L) put("skippedAt", skippedAt) }
        .apply { if (snoozeMinutes != null) put("snooze", snoozeMinutes) }

    companion object {
        const val EVERY_DAY = 0b1111111
        val WEEKDAYS = listOf(Calendar.MONDAY, Calendar.TUESDAY, Calendar.WEDNESDAY, Calendar.THURSDAY, Calendar.FRIDAY)
            .fold(0) { acc, d -> acc or dayBit(d) }
        val WEEKEND = dayBit(Calendar.SATURDAY) or dayBit(Calendar.SUNDAY)

        fun dayBit(calendarDay: Int): Int = 1 shl (calendarDay - 1)

        fun fromJson(json: JSONObject) = Alarm(
            id = json.getInt("id"),
            hour = json.getInt("hour"),
            minute = json.getInt("minute"),
            label = json.optString("label", ""),
            enabled = json.optBoolean("enabled", true),
            // Version 1.x stored "repeatDaily" instead of a set of days.
            days = if (json.has("days")) {
                json.getInt("days") and EVERY_DAY
            } else if (json.optBoolean("repeatDaily", false)) {
                EVERY_DAY
            } else {
                0
            },
            snoozedUntil = json.optLong("snoozedUntil", 0L),
            soundUri = json.optString("sound").ifEmpty { null },
            skippedAt = json.optLong("skippedAt", 0L),
            snoozeMinutes = json.optInt("snooze", 0).takeIf { it > 0 },
        )
    }
}

/** The [Calendar] day constant ([Calendar.SUNDAY] = 1 … [Calendar.SATURDAY] = 7) for this day. */
private fun DayOfWeek.toCalendarDay(): Int = value % 7 + 1
