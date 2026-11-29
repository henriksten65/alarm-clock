package io.github.henriksten65.alarmclock

import android.app.AlarmManager
import android.app.NotificationManager
import android.app.PendingIntent
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowAlarmManager
import java.util.Locale
import java.util.TimeZone

/** An AlarmManager that refuses exact alarms like Android 12/12L with "Alarms & reminders" off. */
@Implements(AlarmManager::class)
class ShadowAlarmManagerWithoutExactAlarms : ShadowAlarmManager() {
    @Implementation
    override fun setAlarmClock(info: AlarmManager.AlarmClockInfo, operation: PendingIntent) {
        throw SecurityException("Caller needs to hold android.permission.SCHEDULE_EXACT_ALARM")
    }
}

/** Alarms when exact alarms aren't allowed: set inexactly, so a "Couldn't ring" notice comes instead of nothing. */
@RunWith(AndroidJUnit4::class)
@Config(shadows = [ShadowAlarmManagerWithoutExactAlarms::class])
class ExactAlarmsRefusedTest {

    private val context get() = TestSupport.context
    private val repo get() = TestSupport.repository
    private lateinit var savedZone: TimeZone
    private lateinit var savedLocale: Locale

    @Before
    fun setUp() {
        savedZone = TimeZone.getDefault()
        savedLocale = Locale.getDefault()
        TestSupport.resetAppState()
        TestSupport.useZoneAndLocale()
        TestSupport.use24HourClock(true)
    }

    @After
    fun tearDown() {
        TimeZone.setDefault(savedZone)
        Locale.setDefault(savedLocale)
    }

    @Test
    fun aRefusedAlarmIsSetInexactlyAndShowsNoUpcomingNotice() {
        val alarm = Alarm(id = 1, hour = 7, minute = 0).also { repo.upsert(it) }
        assertFalse(AlarmScheduler.schedule(context, alarm))

        assertTrue("no alarm clock", TestSupport.alarmClocks.isEmpty())
        val fire = TestSupport.shadowAlarmManager.scheduledAlarms.single()
        assertEquals(alarm.nextRingMillis(), fire.triggerAtMs)
        assertEquals(AlarmReceiver.ACTION_FIRE, shadowOf(fire.pendingIntent).savedIntent.action)
        assertEquals(alarm.nextRingMillis(), deviceProtectedPrefs(context, "due_times").getLong("1", 0L))
    }

    @Test
    fun whenItGoesOffTheUserIsToldItCouldNotRing() {
        AlarmService.startService = { _, _ -> throw IllegalStateException("startForegroundService() not allowed") }
        val alarm = Alarm(id = 1, hour = 6, minute = 15, label = "Work").also { repo.upsert(it) }
        AlarmScheduler.schedule(context, alarm)

        val fire = TestSupport.shadowAlarmManager.scheduledAlarms.single()
        AlarmReceiver().onReceive(context, shadowOf(fire.pendingIntent).savedIntent)

        val missed = shadowOf(context.getSystemService(NotificationManager::class.java)).allNotifications
            .map { shadowOf(it) }.single { it.contentTitle == "Missed alarm: 06:15 · Work" }
        assertEquals("Couldn't ring: alarms & reminders aren't allowed for this app", missed.contentText)
        assertNull("the one-time alarm is used up", repo.get(1)!!.takeIf { it.enabled })
    }

    @Test
    fun theAlarmListStillSavesItAndSaysItCouldNotBeScheduled() {
        assertNull(AlarmActions.enable(context, Alarm(id = 1, hour = 7, minute = 0)))
        assertTrue(repo.get(1)!!.enabled)
        assertEquals(1, TestSupport.shadowAlarmManager.scheduledAlarms.size)
    }
}
