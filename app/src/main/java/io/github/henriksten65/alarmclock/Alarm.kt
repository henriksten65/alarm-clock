package io.github.henriksten65.alarmclock

import org.json.JSONObject
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.OffsetDateTime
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
 *
 * [lastRang] is the regular occurrence of a repeating alarm that rang last (not a snooze): its
 * wall-clock date and time, and the time zone's offset then. When the clock is set back, or the
 * time zone moves west, the same morning's 07:00 comes round again and would ring twice; it isn't
 * picked again if it's less than [RINGS_AGAIN_AFTER_HOURS] after the ring. Crossing the date line
 * eastwards also brings the same date back, but a whole day later: a new morning, which rings.
 * A ring that far in the clock's future came from a clock that was wrong (days fast), and is ignored.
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
    val lastRang: OffsetDateTime? = null,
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

    /**
     * The next occurrence of the alarm's time (on a selected day), strictly after [fromMillis];
     * ignores [skippedAt], but never the occurrence that rang already ([lastRang]).
     */
    fun nextOccurrenceMillis(fromMillis: Long = System.currentTimeMillis()): Long {
        // java.time, not Calendar: on a day when the clocks go forward, a time in the skipped hour
        // (02:30) becomes 03:30 that day only. Calendar kept the moved time for the following days
        // too (or moved it back to 01:30), so an alarm in that hour rang an hour off.
        val zone = ZoneId.systemDefault()
        val time = LocalTime.of(hour, minute)
        var date = Instant.ofEpochMilli(fromMillis).atZone(zone).toLocalDate()
        fun at(d: LocalDate) = ZonedDateTime.of(d, time, zone).toInstant().toEpochMilli()
        fun toSelectedDay() {
            // At most 6 more days until we reach a selected weekday.
            if (repeats) while (!isOnDay(date.dayOfWeek.toCalendarDay())) date = date.plusDays(1)
        }
        if (at(date) <= fromMillis) date = date.plusDays(1)
        toSelectedDay()
        if (hasRung(LocalDateTime.of(date, time), at(date), fromMillis)) {
            date = date.plusDays(1)
            toSelectedDay()
        }
        return at(date)
    }

    /** Whether the occurrence at [local] ([millis]) is the one that rang (see [lastRang]). */
    private fun hasRung(local: LocalDateTime, millis: Long, fromMillis: Long): Boolean {
        val rang = lastRang ?: return false
        val rangAt = rang.toInstant().toEpochMilli()
        val within = RINGS_AGAIN_AFTER_HOURS * 3_600_000L
        return local == rang.toLocalDateTime() && millis - rangAt < within && rangAt - fromMillis < within
    }

    /**
     * The latest wall-clock date and time of this alarm's time at or before [nowMillis], on any
     * day: the occurrence that rings now (also when it rings late, after midnight, after a reboot),
     * with the time zone's offset now.
     */
    fun occurrenceRingingAt(nowMillis: Long): OffsetDateTime {
        val now = Instant.ofEpochMilli(nowMillis).atZone(ZoneId.systemDefault())
        val today = LocalDateTime.of(now.toLocalDate(), LocalTime.of(hour, minute))
        return (if (today <= now.toLocalDateTime()) today else today.minusDays(1)).atOffset(now.offset)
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
        .apply { if (lastRang != null) put("rang", lastRang.toString()) }

    companion object {
        const val EVERY_DAY = 0b1111111
        /** See [lastRang]: the same occurrence this much later is a new day (e.g. across the date line). */
        const val RINGS_AGAIN_AFTER_HOURS = 12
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
            // Only a guard against ringing twice: if it can't be read, it's simply left out.
            lastRang = json.optString("rang").ifEmpty { null }?.let { runCatching { OffsetDateTime.parse(it) }.getOrNull() },
        )
    }
}

/** The [Calendar] day constant ([Calendar.SUNDAY] = 1 … [Calendar.SATURDAY] = 7) for this day. */
private fun DayOfWeek.toCalendarDay(): Int = value % 7 + 1
