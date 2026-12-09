package io.github.henriksten65.alarmclock

import android.app.AlarmManager
import android.app.Application
import android.app.NotificationManager
import android.content.Intent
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
import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.util.Locale
import java.util.TimeZone

/** [AlarmReceiver] (alarm fired, Snooze/Dismiss actions) and [BootReceiver] (reboot, time changes). */
@RunWith(AndroidJUnit4::class)
class ReceiversTest {

    private val context get() = TestSupport.context
    private val app get() = shadowOf(context as Application)
    private val repo get() = TestSupport.repository
    private val minute = 60_000L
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

    private fun receive(action: String, alarmId: Int) =
        AlarmReceiver().onReceive(context, Intent(action).putExtra(EXTRA_ALARM_ID, alarmId))

    private fun missedNotifications() = shadowOf(context.getSystemService(NotificationManager::class.java)).allNotifications
        .filter { it.channelId == "missed_alarms" }

    private fun boot(action: String) = BootReceiver().onReceive(context, Intent(action))

    private fun startedServiceAlarmId(): Int? = app.nextStartedService
        ?.takeIf { it.component?.className == AlarmService::class.java.name }
        ?.getIntExtra(EXTRA_ALARM_ID, -1)

    // --- AlarmReceiver ---

    @Test
    fun firedOneTimeAlarmSwitchesOffAndStartsRinging() {
        repo.upsert(Alarm(id = 1, hour = 7, minute = 0, snoozedUntil = System.currentTimeMillis() - 1))
        AlarmScheduler.schedule(TestSupport.context, repo.get(1)!!)
        receive(AlarmReceiver.ACTION_FIRE, 1)

        assertEquals(Alarm(id = 1, hour = 7, minute = 0, enabled = false), repo.get(1))
        assertEquals(1, startedServiceAlarmId())
        // Nothing is due any more, so a reboot won't report it as missed.
        assertEquals(0L, deviceProtectedPrefs(context, "due_times").getLong("1", 0L))
    }

    @Test
    fun aNewPhoneLanguageRenamesTheNotificationChannels() {
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(android.app.NotificationChannel(AlarmService.CHANNEL_ID, "Old name", NotificationManager.IMPORTANCE_HIGH))
        BootReceiver().onReceive(context, Intent(Intent.ACTION_LOCALE_CHANGED))
        assertEquals(context.getString(R.string.channel_name), manager.getNotificationChannel(AlarmService.CHANNEL_ID).name)
        assertEquals(context.getString(R.string.timer), manager.getNotificationChannel(Timer.CHANNEL_ID).name)
    }

    @Test
    fun anAlarmThatMayNotStartRingingSaysSoInsteadOfCrashing() {
        AlarmService.startService = { _, _ -> throw IllegalStateException("startForegroundService() not allowed") }
        repo.upsert(Alarm(id = 1, hour = 6, minute = 15, label = "Work"))
        receive(AlarmReceiver.ACTION_FIRE, 1)

        val missed = shadowOf(context.getSystemService(NotificationManager::class.java)).allNotifications
            .map { shadowOf(it) }.single { it.contentTitle == "Missed alarm: 06:15 · Work" }
        assertEquals("Couldn't ring: alarms & reminders aren't allowed for this app", missed.contentText)
    }

    @Test
    fun firedRepeatingAlarmSchedulesItsNextDay() {
        repo.upsert(Alarm(id = 1, hour = 7, minute = 0, days = Alarm.EVERY_DAY, snoozedUntil = System.currentTimeMillis()))
        val now = System.currentTimeMillis()
        receive(AlarmReceiver.ACTION_FIRE, 1)

        val alarm = repo.get(1)!!
        assertTrue(alarm.enabled)
        assertEquals(0L, alarm.snoozedUntil)
        val next = TestSupport.scheduledTimes().single()
        assertTrue("next ring is at least a minute away", next > now + minute)
        assertEquals(alarm.nextTriggerMillis(now + minute), next)
        assertEquals(1, startedServiceAlarmId())
    }

    @Test
    fun aRepeatingAlarmDoesNotRingTwiceWhenTheTimeZoneMovesWest() {
        // UTC+2, then UTC+1 (fixed offsets, no DST): the alarm that just rang is an hour ahead again.
        TimeZone.setDefault(TimeZone.getTimeZone("Etc/GMT-2"))
        val now = System.currentTimeMillis()
        val rang = OffsetDateTime.ofInstant(Instant.ofEpochMilli(now), ZoneId.systemDefault()).truncatedTo(ChronoUnit.MINUTES)
        repo.upsert(Alarm(id = 1, hour = rang.hour, minute = rang.minute, days = Alarm.EVERY_DAY))
        receive(AlarmReceiver.ACTION_FIRE, 1)
        assertEquals(rang, repo.get(1)!!.lastRang)

        TimeZone.setDefault(TimeZone.getTimeZone("Etc/GMT-1"))
        boot(Intent.ACTION_TIMEZONE_CHANGED)
        val tomorrow = rang.toLocalDateTime().plusDays(1).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        assertEquals(listOf(tomorrow), TestSupport.scheduledTimes())
    }

    @Test
    fun aSnoozeRingIsNotTakenForTheRegularOne() {
        val earlier = OffsetDateTime.of(2026, 1, 1, 7, 0, 0, 0, ZoneOffset.ofHours(1))
        repo.upsert(Alarm(id = 1, hour = 7, minute = 0, days = Alarm.EVERY_DAY, snoozedUntil = System.currentTimeMillis(), lastRang = earlier))
        receive(AlarmReceiver.ACTION_FIRE, 1)
        assertEquals(earlier, repo.get(1)!!.lastRang)
    }

    @Test
    fun firedRepeatingAlarmKeepsAFutureSkipAndDropsAPassedOne() {
        val now = System.currentTimeMillis()
        val base = Alarm(id = 1, hour = 7, minute = 0, days = Alarm.EVERY_DAY)
        // A snooze rang while tomorrow's occurrence is being skipped: the skip must survive.
        val tomorrow = base.nextOccurrenceMillis(now + minute)
        repo.upsert(base.copy(skippedAt = tomorrow))
        receive(AlarmReceiver.ACTION_FIRE, 1)
        assertEquals(tomorrow, repo.get(1)!!.skippedAt)
        assertEquals(base.nextOccurrenceMillis(tomorrow), TestSupport.scheduledTimes().single())

        repo.upsert(base.copy(skippedAt = now - minute))
        receive(AlarmReceiver.ACTION_FIRE, 1)
        assertEquals(0L, repo.get(1)!!.skippedAt)
    }

    @Test
    fun disabledOrDeletedAlarmsDoNotRing() {
        repo.upsert(Alarm(id = 1, hour = 7, minute = 0, enabled = false))
        receive(AlarmReceiver.ACTION_FIRE, 1)
        receive(AlarmReceiver.ACTION_FIRE, 2)
        assertNull(startedServiceAlarmId())
        assertEquals(Alarm(id = 1, hour = 7, minute = 0, enabled = false), repo.get(1))
    }

    @Test
    fun snoozeActionSnoozes() {
        repo.upsert(Alarm(id = 1, hour = 7, minute = 0, enabled = false))
        TestSupport.setRingingAlarmId(1)
        receive(AlarmReceiver.ACTION_SNOOZE, 1)
        assertTrue(repo.get(1)!!.isSnoozed())
        assertEquals(AlarmService::class.java.name, app.nextStoppedService?.component?.className)
    }

    @Test
    fun dismissActionStopsRingingAndChangesNothingElse() {
        repo.upsert(Alarm(id = 1, hour = 7, minute = 0, days = Alarm.EVERY_DAY))
        TestSupport.setRingingAlarmId(1)
        receive(AlarmReceiver.ACTION_DISMISS, 1)
        assertEquals(AlarmService::class.java.name, app.nextStoppedService?.component?.className)
        assertEquals(Alarm(id = 1, hour = 7, minute = 0, days = Alarm.EVERY_DAY), repo.get(1))
    }

    @Test
    fun aLateTapOnTheOldAlarmsButtonsLeavesTheNewOneRinging() {
        repo.upsert(Alarm(id = 1, hour = 7, minute = 0))
        repo.upsert(Alarm(id = 2, hour = 7, minute = 5))
        TestSupport.setRingingAlarmId(2) // Took over from alarm 1.
        receive(AlarmReceiver.ACTION_DISMISS, 1)
        receive(AlarmReceiver.ACTION_SNOOZE, 1)
        assertNull(app.nextStoppedService)
        assertFalse(repo.get(1)!!.isSnoozed())
    }

    // --- BootReceiver ---

    @Test
    fun receiversAreDirectBootAware() {
        val pm = context.packageManager
        listOf(AlarmReceiver::class.java, BootReceiver::class.java).forEach {
            val info = pm.getReceiverInfo(android.content.ComponentName(context, it), 0)
            assertTrue("${it.simpleName} must run before the first unlock", info.directBootAware)
        }
    }

    @Test
    fun bootReschedulesEnabledAlarms() {
        repo.upsert(Alarm(id = 1, hour = 7, minute = 0))
        repo.upsert(Alarm(id = 2, hour = 8, minute = 0, enabled = false))
        boot(Intent.ACTION_LOCKED_BOOT_COMPLETED)
        assertEquals(listOf(repo.get(1)!!.nextRingMillis()), TestSupport.scheduledTimes())
    }

    @Test
    fun appStartRegistersAlarmsAndTimersAgainThatAlarmManagerLost() {
        // As after a force stop: the app's data says "on", AlarmManager has nothing.
        repo.upsert(Alarm(id = 1, hour = 7, minute = 0))
        Timer.add(context, 5 * minute)
        TestSupport.shadowAlarmManager.scheduledAlarms.toList().forEach { a ->
            context.getSystemService(AlarmManager::class.java).cancel(a.pendingIntent!!)
        }
        assertTrue(TestSupport.shadowAlarmManager.scheduledAlarms.isEmpty())

        restoreSchedules(context, catchUpMissed = true)
        assertEquals(listOf(repo.get(1)!!.nextRingMillis()), TestSupport.scheduledTimes())
        assertEquals(1, TestSupport.timerAlarms.size)
        assertTrue("no missed notification for alarms still to come", missedNotifications().isEmpty())
    }

    @Test
    fun bootAndUpdateCatchUpOnMissedAlarms() {
        listOf(Intent.ACTION_LOCKED_BOOT_COMPLETED, Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED)
            .forEachIndexed { i, action ->
                val id = i + 1
                repo.upsert(Alarm(id = id, hour = 6, minute = 0))
                deviceProtectedPrefs(context, "due_times").edit().putLong(id.toString(), System.currentTimeMillis() - 60 * minute).commit()
                boot(action)
                assertFalse("$action: missed one-time alarm is switched off", repo.get(id)!!.enabled)
            }
        assertEquals(3, missedNotifications().size)
    }

    @Test
    fun timeAndZoneChangesDoNotReportMissedAlarms() {
        listOf(Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED).forEach { action ->
            repo.upsert(Alarm(id = 1, hour = 6, minute = 0))
            deviceProtectedPrefs(context, "due_times").edit().putLong("1", System.currentTimeMillis() - 60 * minute).commit()
            boot(action)
            assertTrue(action, repo.get(1)!!.enabled)
        }
        assertTrue(missedNotifications().isEmpty())
        assertEquals(listOf(repo.get(1)!!.nextRingMillis()), TestSupport.scheduledTimes())
    }

    @Test
    fun exactAlarmPermissionGrantReschedules() {
        repo.upsert(Alarm(id = 1, hour = 7, minute = 0))
        boot(AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED)
        assertEquals(1, TestSupport.scheduledTimes().size)
    }

    @Test
    fun exactAlarmPermissionGrantSetsRunningTimersAgain() {
        // Started while exact alarms were off, so its alarm was inexact: it must be set again (exactly).
        Timer.add(context, 5 * minute)
        TestSupport.shadowAlarmManager.scheduledAlarms.toList().forEach { a ->
            context.getSystemService(AlarmManager::class.java).cancel(a.pendingIntent!!)
        }
        boot(AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED)
        assertEquals(1, TestSupport.timerAlarms.size)
    }

    @Test
    fun otherBroadcastsAreIgnored() {
        repo.upsert(Alarm(id = 1, hour = 7, minute = 0))
        boot(Intent.ACTION_SCREEN_ON)
        assertTrue(TestSupport.scheduledTimes().isEmpty())
    }
}
