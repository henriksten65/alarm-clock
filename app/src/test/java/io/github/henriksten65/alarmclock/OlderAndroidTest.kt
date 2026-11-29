package io.github.henriksten65.alarmclock

import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.os.Looper
import android.os.VibrationAttributes
import android.os.Vibrator
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowAlarmManager

/**
 * The code paths that only run on older Android versions (the other tests run as Android 15,
 * robolectric.properties): each test here says which versions it runs as.
 */
@RunWith(AndroidJUnit4::class)
class OlderAndroidTest {

    private val context get() = TestSupport.context

    @Before
    fun setUp() = TestSupport.resetAppState()

    private fun ring(alarmId: Int): AlarmService =
        Robolectric.buildService(AlarmService::class.java, Intent().putExtra(EXTRA_ALARM_ID, alarmId))
            .create()
            .startCommand(0, 1)
            .also { shadowOf(Looper.getMainLooper()).idle() }
            .get()

    @Suppress("DEPRECATION") // VibratorManager is Android 12+; the plain Vibrator service is there on all.
    private fun vibrator(): Vibrator = context.getSystemService(Vibrator::class.java)

    @Test
    @Config(sdk = [26])
    fun ringsOnAndroid8() {
        TestSupport.repository.upsert(Alarm(id = 1, hour = 7, minute = 0, label = "Work"))
        val service = ring(1)
        assertEquals("Work", shadowOf(service).lastForegroundNotification.extras.getString("android.title"))
        assertTrue(shadowOf(vibrator()).isVibrating)
        // Before Android 13 the vibration is marked as an alarm with AudioAttributes.
        assertEquals(AudioAttributes.USAGE_ALARM, shadowOf(vibrator()).audioAttributesFromLastVibration!!.usage)
    }

    @Test
    @Config(sdk = [29])
    fun ringsAsMediaPlaybackOnAndroid10To13() {
        TestSupport.repository.upsert(Alarm(id = 1, hour = 7, minute = 0))
        assertEquals(ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK, ring(1).foregroundServiceType)
    }

    @Test
    @Config(sdk = [34])
    fun ringsAsSystemExemptedFromAndroid14() {
        TestSupport.repository.upsert(Alarm(id = 1, hour = 7, minute = 0))
        assertEquals(ServiceInfo.FOREGROUND_SERVICE_TYPE_SYSTEM_EXEMPTED, ring(1).foregroundServiceType)
    }

    @Test
    @Config(sdk = [33])
    fun vibratesWithAlarmVibrationAttributesFromAndroid13() {
        TestSupport.repository.upsert(Alarm(id = 1, hour = 7, minute = 0))
        ring(1)
        val attributes = shadowOf(vibrator()).vibrationAttributesFromLastVibration as VibrationAttributes
        assertEquals(VibrationAttributes.USAGE_ALARM, attributes.usage)
    }

    @Test
    @Config(sdk = [31])
    fun onAndroid12WithoutExactAlarmsATimerStillGetsAnAlarmAndSaysWhenItCantRing() {
        ShadowAlarmManager.setCanScheduleExactAlarms(false)
        val id = Timer.add(context, 60_000L, "Eggs")
        // Inexact, but set.
        assertNotNull(TestSupport.timerAlarm(id))

        AlarmService.startService = { _, _ -> throw IllegalStateException("not allowed") }
        TestSupport.timerDone(id)
        val missed = shadowOf(context.getSystemService(android.app.NotificationManager::class.java)).allNotifications
            .map { shadowOf(it) }.single { it.contentTitle == "Missed timer: Eggs" }
        assertEquals("Couldn't ring: alarms & reminders aren't allowed for this app", missed.contentText)
    }

    @Test
    @Config(sdk = [31])
    fun onAndroid12TheAppSeesThatExactAlarmsAreOff() {
        // (Robolectric's setAlarmClock doesn't throw then, as a real phone does, so the refusal
        // itself is checked on the Android 12 emulator, HANDOFF §8.)
        assertTrue(AlarmScheduler.canScheduleExactAlarms(context))
        ShadowAlarmManager.setCanScheduleExactAlarms(false)
        assertFalse(AlarmScheduler.canScheduleExactAlarms(context))
    }

    @Test
    @Config(sdk = [27])
    fun healthChecksThatNeedNewerAndroidSayAllIsWell() {
        assertFalse(AlarmHealth.batteryRestricted(context)) // Android 9+
        assertFalse(AlarmHealth.fullScreenBlocked(context)) // Android 14+
        assertFalse(AlarmHealth.doNotDisturbBlocksAlarms(context))
    }
}
