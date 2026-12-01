package io.github.henriksten65.alarmclock.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Typing into a time made of parts: the whole time, or one tapped part. */
class TimePartsTest {

    private val alarm = alarmRules()
    private fun TimeParts.typeAll(keys: String, rules: TimePartRules) = keys.fold(this) { e, k -> e.type(k.toString(), rules) }

    @Test
    fun typingTheWholeAlarmTimeReadsTheLastTwoDigitsAsMinutes() {
        val start = TimeParts(listOf("7", "30"))
        assertEquals(listOf("6", "30"), start.typeAll("630", alarm).parts)
        assertEquals(listOf("18", "45"), start.typeAll("18459", alarm).parts)
        assertEquals(listOf("7", ""), start.typeAll("7", alarm).parts)
        assertEquals(listOf("00", "05"), start.typeAll("0005", alarm).parts)
    }

    @Test
    fun aTappedPartIsReplacedAndTheOthersStay() {
        val minutes = TimeParts(listOf("7", "30")).select(1).typeAll("45", alarm)
        assertEquals(listOf("7", "45"), minutes.parts)
        assertEquals(7 to 45, alarmTime(minutes, is24Hour = true, pm = false))

        val hour = TimeParts(listOf("7", "30")).select(0).typeAll("19", alarm)
        assertEquals(listOf("19", "30"), hour.parts)
        assertEquals(1, hour.active) // full after two digits: the minutes are next
        assertEquals(true, hour.replacing)
    }

    @Test
    fun theLastPartStartsOverWhenFull() {
        val entry = TimeParts(listOf("7", "30")).select(1).typeAll("456", alarm)
        assertEquals(listOf("7", "6"), entry.parts)
    }

    @Test
    fun anAlarmHourFrom3To9IsFullAfterOneDigit() {
        val entry = TimeParts(listOf("7", "30")).select(0).typeAll("2", alarm)
        assertEquals(0, entry.active) // 20–23 are still possible
        val eight = TimeParts(listOf("7", "30")).select(0).typeAll("8", alarm)
        assertEquals(1, eight.active)
    }

    @Test
    fun backspace() {
        // The whole alarm time selected: cleared.
        assertEquals(listOf("", ""), TimeParts(listOf("7", "30")).backspace(alarm).parts)
        // The whole timer selected: the last digit goes, as before.
        val timer = TimeParts(TIMER_RULES.split("500"))
        assertEquals(listOf("00", "00", "50"), timer.backspace(TIMER_RULES).parts)
        // In a part: the selected part is cleared, then backspace moves to the part before.
        val part = TimeParts(listOf("7", "30")).select(1).backspace(alarm)
        assertEquals(listOf("7", ""), part.parts)
        val before = part.backspace(alarm)
        assertEquals(0, before.active)
        assertEquals(listOf("", ""), before.backspace(alarm).parts)
    }

    @Test
    fun timerParts() {
        val entry = TimeParts(TIMER_RULES.split("500"))
        assertEquals(listOf("00", "05", "00"), entry.parts)
        assertEquals(listOf("00", "01", "30"), entry.typeAll("130", TIMER_RULES).parts)
        // Seconds only: minutes stay.
        val seconds = entry.select(2).typeAll("3", TIMER_RULES)
        assertEquals(listOf("00", "05", "3"), seconds.parts)
        assertEquals(5 * 60_000L + 3_000L, timerMillis(seconds))
        // After a tapped part, Save as preset selects the whole time again; typing starts a new time
        // and a later backspace counts the one-digit part as two digits.
        val again = seconds.selectAll().typeAll("2", TIMER_RULES)
        assertEquals(listOf("00", "00", "02"), again.parts)
        assertEquals(listOf("00", "00", "50"), TimeParts(listOf("00", "5", "00")).copy(replacing = false).backspace(TIMER_RULES).parts)
    }

    @Test
    fun emptyAlarmTimeIsNotValid() {
        assertNull(alarmTime(TimeParts(listOf("", "")), is24Hour = true, pm = false))
    }
}
