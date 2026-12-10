package io.github.henriksten65.alarmclock

import android.app.Application
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import java.time.OffsetDateTime

/** [AlarmActions]: what saving, switching, deleting and restoring an alarm does, without the UI. */
@RunWith(AndroidJUnit4::class)
class AlarmActionsTest {

    private val context get() = TestSupport.context
    private val repo get() = TestSupport.repository
    private fun stoppedService() = shadowOf(context as Application).nextStoppedService?.component?.className

    @Before
    fun setUp() {
        TestSupport.resetAppState()
        TestSupport.useZoneAndLocale()
    }

    @Test
    fun enableSavesSwitchedOnWithoutSnoozeAndSchedules() {
        val saved = AlarmActions.enable(context, Alarm(id = 1, hour = 7, minute = 0, enabled = false, snoozedUntil = 1L))!!
        assertTrue(saved.enabled)
        assertEquals(0L, saved.snoozedUntil)
        assertEquals(saved, repo.get(1))
        assertEquals(listOf(saved.nextRingMillis()), TestSupport.scheduledTimes())
    }

    @Test
    fun switchedOnAgainItForgetsItsLastRingButAnEditKeepsIt() {
        // Switching it off and on is how to get a ring back that a wrong clock used up.
        val rang = OffsetDateTime.now().minusHours(1)
        val alarm = Alarm(id = 1, hour = 7, minute = 0, days = Alarm.EVERY_DAY, lastRang = rang)
        repo.upsert(alarm)
        assertEquals(rang, AlarmActions.enable(context, alarm.copy(label = "Edited"))!!.lastRang)
        repo.upsert(alarm.copy(enabled = false))
        assertNull(AlarmActions.enable(context, alarm.copy(enabled = false))!!.lastRang)
    }

    @Test
    fun anEditSavedAfterTheAlarmRangKeepsThatRing() {
        // The dialog was opened at 06:59 (its copy has no ring); the alarm rang at 07:00; Save at 07:01.
        val opened = Alarm(id = 1, hour = 7, minute = 0, days = Alarm.EVERY_DAY)
        val rang = OffsetDateTime.now().minusMinutes(1)
        repo.upsert(opened.copy(lastRang = rang))
        assertEquals(rang, AlarmActions.enable(context, opened.copy(label = "Work"))!!.lastRang)
    }

    @Test
    fun anEditKeepsASkipSetWhileTheDialogWasOpenUnlessTheScheduleChanged() {
        val opened = Alarm(id = 1, hour = 7, minute = 0, days = Alarm.EVERY_DAY)
        repo.upsert(opened)
        // Dismiss on "Upcoming alarm" while the dialog is open.
        AlarmScheduler.skipNext(context, 1)
        val skip = repo.get(1)!!.skippedAt
        assertEquals(skip, AlarmActions.saveEdit(context, opened.copy(label = "Work"), opened)!!.skippedAt)
        assertEquals(0L, AlarmActions.saveEdit(context, opened.copy(minute = 30), opened)!!.skippedAt)
    }

    @Test
    fun anEditOfASnoozedAlarmKeepsTheSnoozeUnlessTheScheduleChanged() {
        val opened = Alarm(id = 1, hour = 7, minute = 0, days = Alarm.EVERY_DAY)
        repo.upsert(opened)
        AlarmScheduler.snooze(context, 1)
        val until = repo.get(1)!!.snoozedUntil
        val saved = AlarmActions.saveEdit(context, opened.copy(label = "Work", snoozeMinutes = 5), opened)!!
        assertEquals(until, saved.snoozedUntil)
        assertEquals(listOf(until), TestSupport.scheduledTimes())
        val moved = AlarmActions.saveEdit(context, saved.copy(hour = 8), saved)!!
        assertEquals(0L, moved.snoozedUntil)
        assertEquals(listOf(moved.nextRingMillis()), TestSupport.scheduledTimes())
    }

    @Test
    fun switchedOnAgainASnoozeIsNotKept() {
        // Switching off clears the snooze anyway; the switch never keeps one.
        val alarm = Alarm(id = 1, hour = 7, minute = 0, days = Alarm.EVERY_DAY, snoozedUntil = System.currentTimeMillis() + 60_000L)
        repo.upsert(alarm)
        assertEquals(0L, AlarmActions.enable(context, alarm)!!.snoozedUntil)
    }

    @Test
    fun anEditKeepsNoSkipUndoneWhileTheDialogWasOpen() {
        val base = Alarm(id = 1, hour = 7, minute = 0, days = Alarm.EVERY_DAY)
        val opened = base.copy(skippedAt = base.nextOccurrenceMillis())
        repo.upsert(opened)
        AlarmScheduler.cancelSkip(context, 1)
        assertEquals(0L, AlarmActions.saveEdit(context, opened.copy(label = "Work"), opened)!!.skippedAt)
    }

    @Test
    fun disableClearsSnoozeAndSkipCancelsAndStopsItsRing() {
        val alarm = AlarmActions.enable(context, Alarm(id = 1, hour = 7, minute = 0, days = Alarm.EVERY_DAY))!!
            .copy(snoozedUntil = System.currentTimeMillis() + 60_000L, skippedAt = 5L)
        TestSupport.setRingingAlarmId(1)
        AlarmActions.disable(context, alarm)
        val saved = repo.get(1)!!
        assertFalse(saved.enabled)
        assertEquals(0L, saved.snoozedUntil)
        assertEquals(0L, saved.skippedAt)
        assertTrue(TestSupport.scheduledTimes().isEmpty())
        assertEquals(AlarmService::class.java.name, stoppedService())
    }

    @Test
    fun disablingAnotherAlarmLeavesTheRingingOneAlone() {
        val alarm = AlarmActions.enable(context, Alarm(id = 1, hour = 7, minute = 0))!!
        TestSupport.setRingingAlarmId(2)
        AlarmActions.disable(context, alarm)
        assertNull(stoppedService())
    }

    @Test
    fun deleteAndRestoreBringBackTheSameAlarm() {
        val alarm = AlarmActions.enable(context, Alarm(id = 1, hour = 7, minute = 0, label = "Work"))!!
        TestSupport.setRingingAlarmId(1)
        AlarmActions.delete(context, alarm)
        assertNull(repo.get(1))
        assertTrue(TestSupport.scheduledTimes().isEmpty())
        assertEquals(AlarmService::class.java.name, stoppedService())

        AlarmActions.restore(context, alarm)
        assertEquals(alarm, repo.get(1))
        assertEquals(listOf(alarm.nextRingMillis()), TestSupport.scheduledTimes())
    }

    @Test
    fun restoringASwitchedOffAlarmSchedulesNothing() {
        val alarm = Alarm(id = 1, hour = 7, minute = 0, enabled = false)
        repo.upsert(alarm)
        AlarmActions.delete(context, alarm)
        AlarmActions.restore(context, alarm)
        assertEquals(alarm, repo.get(1))
        assertTrue(TestSupport.scheduledTimes().isEmpty())
    }
}
