package io.github.henriksten65.alarmclock

import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.net.Uri
import android.os.Vibrator
import android.os.VibratorManager
import androidx.test.ext.junit.runners.AndroidJUnit4
import android.os.Looper
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.shadows.ShadowSystemClock
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ServiceController
import org.robolectric.shadows.ShadowMediaPlayer
import org.robolectric.shadows.util.DataSource
import java.time.Duration
import java.util.Locale
import java.util.TimeZone

/** The ringing foreground service: notification, sound fallback chain, vibration, auto-stop. */
@RunWith(AndroidJUnit4::class)
class AlarmServiceTest {

    private val context get() = TestSupport.context
    private val repo get() = TestSupport.repository
    private lateinit var savedZone: TimeZone
    private lateinit var savedLocale: Locale
    private val fallbackUri get() = Uri.parse("android.resource://${context.packageName}/${R.raw.fallback_alarm}")

    @Before
    fun setUp() {
        savedZone = TimeZone.getDefault()
        savedLocale = Locale.getDefault()
        TestSupport.resetAppState()
        TestSupport.useZoneAndLocale()
        TestSupport.use24HourClock(true)
        ShadowMediaPlayer.resetStaticState()
    }

    @After
    fun tearDown() {
        TimeZone.setDefault(savedZone)
        Locale.setDefault(savedLocale)
    }

    /** Lets the fake media player "play" [uri]; others fail as if the file were unreadable. */
    private fun playable(uri: Uri) =
        ShadowMediaPlayer.addMediaInfo(DataSource.toDataSource(context, uri), ShadowMediaPlayer.MediaInfo(1_000, 0))

    /** Starts ringing [alarmId] and lets the sound load (it's prepared in the background). */
    private fun start(alarmId: Int): ServiceController<AlarmService> =
        Robolectric.buildService(AlarmService::class.java, Intent().putExtra(EXTRA_ALARM_ID, alarmId))
            .create()
            .startCommand(0, 1)
            .also { shadowOf(Looper.getMainLooper()).idle() }

    private fun audioManager() = context.getSystemService(AudioManager::class.java)

    private fun player(service: AlarmService): MediaPlayer? =
        service.currentPlayer

    private fun vibrator(): Vibrator = context.getSystemService(VibratorManager::class.java).defaultVibrator

    private fun notifications() = shadowOf(context.getSystemService(NotificationManager::class.java)).allNotifications

    @Test
    fun ringingNotification() {
        repo.upsert(Alarm(id = 3, hour = 6, minute = 30, label = "Work"))
        val service = start(3).get()
        val notification = shadowOf(service).lastForegroundNotification
        assertNotNull("runs as a foreground service", notification)

        val shadow = shadowOf(notification)
        assertEquals("Work", shadow.contentTitle)
        assertEquals("06:30", shadow.contentText)
        assertEquals(Notification.CATEGORY_ALARM, notification.category)
        assertEquals(AlarmService.CHANNEL_ID, notification.channelId)
        assertTrue(notification.flags and Notification.FLAG_ONGOING_EVENT != 0)
        assertEquals(listOf("Snooze", "Dismiss"), notification.actions.map { it.title.toString() })

        val ringScreen = shadowOf(notification.fullScreenIntent).savedIntent
        assertEquals(RingActivity::class.java.name, ringScreen.component?.className)
        assertEquals(3, ringScreen.getIntExtra(EXTRA_ALARM_ID, -1))

        val snooze = shadowOf(notification.actions[0].actionIntent).savedIntent
        assertEquals(AlarmReceiver.ACTION_SNOOZE, snooze.action)
        assertEquals(3, snooze.getIntExtra(EXTRA_ALARM_ID, -1))
        assertEquals(AlarmReceiver.ACTION_DISMISS, shadowOf(notification.actions[1].actionIntent).savedIntent.action)
    }

    @Test
    fun notificationWithoutALabelSaysAlarm() {
        repo.upsert(Alarm(id = 1, hour = 7, minute = 0, label = " "))
        assertEquals("Alarm", shadowOf(shadowOf(start(1).get()).lastForegroundNotification).contentTitle)
    }

    @Test
    fun ringingChannelIsSilentSoTheServicePlaysTheSound() {
        createNotificationChannels(context)
        val manager = context.getSystemService(NotificationManager::class.java)
        val ringing = manager.getNotificationChannel(AlarmService.CHANNEL_ID)
        assertEquals(NotificationManager.IMPORTANCE_HIGH, ringing.importance)
        assertNull(ringing.sound)
        assertFalse(ringing.shouldVibrate())
        assertNotNull(manager.getNotificationChannel("missed_alarms"))
    }

    @Test
    fun publishesTheRingingAlarmUntilStopped() {
        repo.upsert(Alarm(id = 4, hour = 7, minute = 0))
        val controller = start(4)
        assertEquals(Ringing.Alarm(4), AlarmService.ringing.value)

        controller.destroy()
        assertNull(AlarmService.ringing.value)
        val broadcasts = shadowOf(context as Application).broadcastIntents.map { it.action }
        assertTrue("tells the ring screen to close", AlarmService.ACTION_ALARM_STOPPED in broadcasts)
    }

    @Test
    fun playsTheAlarmsOwnSound() {
        val own = Uri.parse("content://media/external/audio/media/7")
        playable(own)
        playable(fallbackUri)
        TestSupport.settings.setAlarmSoundUri("content://media/external/audio/media/8")
        repo.upsert(Alarm(id = 1, hour = 7, minute = 0, soundUri = own.toString()))

        val player = player(start(1).get())!!
        assertEquals(DataSource.toDataSource(context, own), shadowOf(player).dataSource)
        assertTrue(player.isLooping)
        assertTrue(player.isPlaying)
    }

    @Test
    fun aTimerPlaysTheTimerSoundAndAlarmsKeepTheirs() {
        val alarmSound = Uri.parse("content://media/external/audio/media/8")
        val timerSound = Uri.parse("content://media/external/audio/media/9")
        playable(alarmSound)
        playable(timerSound)
        TestSupport.settings.setAlarmSoundUri(alarmSound.toString())
        TestSupport.settings.setTimerSoundUri(timerSound.toString())
        val eggs = Timer.add(context, 60_000L, "Eggs")
        val timer = start(Ringing.Timer(eggs).code)
        assertEquals(DataSource.toDataSource(context, timerSound), shadowOf(player(timer.get())!!).dataSource)
        timer.destroy()

        repo.upsert(Alarm(id = 1, hour = 7, minute = 0))
        assertEquals(DataSource.toDataSource(context, alarmSound), shadowOf(player(start(1).get())!!).dataSource)
    }

    @Test
    fun withoutATimerSoundATimerPlaysTheAlarmSound() {
        val alarmSound = Uri.parse("content://media/external/audio/media/8")
        playable(alarmSound)
        TestSupport.settings.setAlarmSoundUri(alarmSound.toString())
        val eggs = Timer.add(context, 60_000L, "Eggs")
        assertEquals(DataSource.toDataSource(context, alarmSound), shadowOf(player(start(Ringing.Timer(eggs).code).get())!!).dataSource)
    }

    @Test
    fun withoutItsOwnSoundAnAlarmPlaysTheSettingsSound() {
        val fromSettings = Uri.parse("content://media/external/audio/media/8")
        playable(fromSettings)
        TestSupport.settings.setAlarmSoundUri(fromSettings.toString())
        repo.upsert(Alarm(id = 1, hour = 7, minute = 0))
        assertEquals(DataSource.toDataSource(context, fromSettings), shadowOf(player(start(1).get())!!).dataSource)
    }

    @Test
    fun fallsBackToTheBundledSoundWhenNothingElsePlays() {
        // E.g. right after a reboot, before unlock: the user's file and the system sounds can't be read.
        playable(fallbackUri)
        TestSupport.settings.setAlarmSoundUri("content://media/external/audio/media/deleted")
        repo.upsert(Alarm(id = 1, hour = 7, minute = 0))
        assertEquals(DataSource.toDataSource(context, fallbackUri), shadowOf(player(start(1).get())!!).dataSource)
    }

    @Test
    fun aSoundThatLoadsTooSlowlyIsReplacedByTheNextOne() {
        // E.g. a file from a cloud provider: never prepared (delay -1).
        val slow = Uri.parse("content://media/external/audio/media/slow")
        ShadowMediaPlayer.addMediaInfo(DataSource.toDataSource(context, slow), ShadowMediaPlayer.MediaInfo(1_000, -1))
        playable(fallbackUri)
        TestSupport.settings.setAlarmSoundUri(slow.toString())
        repo.upsert(Alarm(id = 1, hour = 7, minute = 0))
        val service = start(1).get()
        assertEquals(DataSource.toDataSource(context, slow), shadowOf(player(service)!!).dataSource)

        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(AlarmPlayer.PREPARE_TIMEOUT_MILLIS))
        val player = player(service)!!
        assertEquals(DataSource.toDataSource(context, fallbackUri), shadowOf(player).dataSource)
        assertTrue(player.isPlaying)
    }

    @Test
    fun aSoundFileThatNeverOpensIsReplacedByTheNextOne() {
        // E.g. a cloud app downloading the file: setDataSource doesn't return (it runs on a thread of its own).
        val stuck = Uri.parse("content://media/external/audio/media/stuck")
        val held = mutableListOf<Runnable>()
        AlarmPlayer.openInBackground = { if (held.isEmpty()) held += it else it.run() }
        playable(fallbackUri)
        TestSupport.settings.setAlarmSoundUri(stuck.toString())
        repo.upsert(Alarm(id = 1, hour = 7, minute = 0))
        val service = start(1).get()
        assertEquals(1, held.size)
        assertFalse(player(service)!!.isPlaying)

        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(AlarmPlayer.PREPARE_TIMEOUT_MILLIS))
        val player = player(service)!!
        assertTrue(player.isPlaying)
        // The next sounds are tried (here only the built-in one can be played).
        assertEquals(DataSource.toDataSource(context, fallbackUri), shadowOf(player).dataSource)

        // When the stuck file finally opens, it's let go and the sound playing now keeps playing.
        held.single().run()
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue(player(service) === player && player.isPlaying)
    }

    @Test
    fun takesAudioFocusWhileRinging() {
        playable(fallbackUri)
        repo.upsert(Alarm(id = 1, hour = 7, minute = 0))
        val controller = start(1)
        val request = shadowOf(audioManager()).lastAudioFocusRequest.audioFocusRequest
        assertEquals(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT, request.focusGain)
        assertEquals(AudioAttributes.USAGE_ALARM, request.audioAttributes.usage)

        controller.destroy()
        assertEquals(request, shadowOf(audioManager()).lastAbandonedAudioFocusRequest)
    }

    @Test
    fun aPhoneCallMakesTheAlarmQuietButNotSilent() {
        playable(fallbackUri)
        TestSupport.settings.setGradualVolume(false)
        repo.upsert(Alarm(id = 1, hour = 7, minute = 0))
        val player = player(start(1).get())!!
        val listener = shadowOf(audioManager()).lastAudioFocusRequest.listener

        listener.onAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)
        assertEquals(AlarmPlayer.RAMP_START_VOLUME, shadowOf(player).leftVolume, 0f)
        assertTrue(player.isPlaying)

        listener.onAudioFocusChange(AudioManager.AUDIOFOCUS_GAIN)
        assertEquals(1f, shadowOf(player).leftVolume, 0f)
    }

    @Test
    fun anotherAppTakingTheAudioForGoodDoesNotMakeTheAlarmQuiet() {
        playable(fallbackUri)
        TestSupport.settings.setGradualVolume(false)
        repo.upsert(Alarm(id = 1, hour = 7, minute = 0))
        val player = player(start(1).get())!!
        shadowOf(audioManager()).lastAudioFocusRequest.listener.onAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS)
        assertEquals(1f, shadowOf(player).leftVolume, 0f)
    }

    @Test
    fun startedAgainAfterBeingKilledItStillStopsOnTime() {
        TestSupport.settings.setAutoStopMinutes(5)
        repo.upsert(Alarm(id = 1, hour = 6, minute = 15))
        // Started ringing 3 minutes ago; Android killed the service and redelivers the Intent.
        val started = android.os.SystemClock.elapsedRealtime()
        ShadowSystemClock.advanceBy(Duration.ofMinutes(3))
        val controller = Robolectric.buildService(
            AlarmService::class.java,
            Intent().putExtra(EXTRA_ALARM_ID, 1).putExtra(AlarmService.EXTRA_STARTED_ELAPSED, started),
        ).create().startCommand(0, 1)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMinutes(2))
        assertTrue(shadowOf(controller.get()).isStoppedBySelf)
    }

    @Test
    fun stopRingingStopsTheServiceThroughItsOwnStart() {
        repo.upsert(Alarm(id = 1, hour = 6, minute = 15))
        val controller = start(1)
        // stopSelfResult(start id), not stopService: a start that is on its way would survive it.
        AlarmScheduler.stopRinging(context)
        assertTrue(shadowOf(controller.get()).isStoppedBySelf)
        assertNull(shadowOf(context as android.app.Application).nextStoppedService)
        controller.destroy()
        // No service, nothing rings: stopService would only cancel a start on its way, so nothing is done.
        AlarmScheduler.stopRinging(context)
        assertNull(shadowOf(context as android.app.Application).nextStoppedService)
    }

    @Test
    fun startedAgainWithItsAlarmIfAndroidKillsIt() {
        repo.upsert(Alarm(id = 1, hour = 7, minute = 0))
        val service = Robolectric.buildService(AlarmService::class.java).create().get()
        assertEquals(
            android.app.Service.START_REDELIVER_INTENT,
            service.onStartCommand(Intent().putExtra(EXTRA_ALARM_ID, 1), 0, 1),
        )
    }

    @Test
    fun fullVolumeWhenGraduallyLouderIsOff() {
        playable(fallbackUri)
        TestSupport.settings.setGradualVolume(false)
        repo.upsert(Alarm(id = 1, hour = 7, minute = 0))
        assertEquals(1f, shadowOf(player(start(1).get())!!).leftVolume, 0f)
    }

    @Test
    fun graduallyLouderStartsQuietAndReachesFullVolume() {
        // An hour long, so the fake player doesn't loop (and keep the looper busy) while time passes.
        ShadowMediaPlayer.addMediaInfo(DataSource.toDataSource(context, fallbackUri), ShadowMediaPlayer.MediaInfo(3_600_000, 0))
        // On by default.
        repo.upsert(Alarm(id = 1, hour = 7, minute = 0))
        val player = player(start(1).get())!!
        assertEquals(AlarmPlayer.RAMP_START_VOLUME, shadowOf(player).leftVolume, 0.01f)

        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(AlarmPlayer.RAMP_MILLIS / 2))
        assertEquals(0.55f, shadowOf(player).leftVolume, 0.05f)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(AlarmPlayer.RAMP_MILLIS))
        assertEquals(1f, shadowOf(player).leftVolume, 0f)
    }

    @Test
    fun stoppingReleasesThePlayer() {
        playable(fallbackUri)
        repo.upsert(Alarm(id = 1, hour = 7, minute = 0))
        val controller = start(1)
        val player = player(controller.get())!!
        controller.destroy()
        assertEquals(ShadowMediaPlayer.State.END, shadowOf(player).state)
        assertNull(player(controller.get()))
    }

    @Test
    fun vibratesUnlessSwitchedOff() {
        repo.upsert(Alarm(id = 1, hour = 7, minute = 0))
        val controller = start(1)
        assertTrue(shadowOf(vibrator()).isVibrating)
        controller.destroy()
        assertFalse(shadowOf(vibrator()).isVibrating)

        TestSupport.settings.setVibrate(false)
        start(1)
        assertFalse(shadowOf(vibrator()).isVibrating)
    }

    @Test
    fun stopsByItselfAfterTheAutoStopTimeAndReportsAMissedAlarm() {
        TestSupport.settings.setAutoStopMinutes(5)
        repo.upsert(Alarm(id = 1, hour = 6, minute = 15, label = "Work"))
        val controller = start(1)

        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMinutes(4))
        assertFalse(shadowOf(controller.get()).isStoppedBySelf)

        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMinutes(1))
        assertTrue(shadowOf(controller.get()).isStoppedBySelf)
        controller.destroy()

        val missed = shadowOf(notifications().single())
        assertEquals("Missed alarm: 06:15 · Work", missed.contentTitle)
        assertEquals("Rang for 5 minutes without being dismissed", missed.contentText)
    }

    @Test
    fun dismissedAlarmIsNotReportedAsMissed() {
        repo.upsert(Alarm(id = 1, hour = 7, minute = 0))
        start(1).destroy()
        assertTrue(notifications().isEmpty())
    }

    @Test
    fun aTimerTakingOverReportsTheAlarmItStoppedAsMissed() {
        repo.upsert(Alarm(id = 1, hour = 6, minute = 15, label = "Work"))
        start(1)
        val eggs = Timer.add(context, 5 * 60_000L, "Eggs")
        start(Ringing.Timer(eggs).code)
        assertEquals(Ringing.Timer(eggs), AlarmService.ringing.value)

        val missed = shadowOf(notifications().single { it.channelId == "missed_alarms" })
        assertEquals("Missed alarm: 06:15 · Work", missed.contentTitle)
        assertEquals("Stopped ringing when a timer went off", missed.contentText)
    }

    @Test
    fun anAlarmTakingOverReportsTheTimerItStoppedAsMissed() {
        val eggs = Timer.add(context, 5 * 60_000L, "Eggs")
        val plain = Timer.add(context, 3 * 60_000L)
        start(Ringing.Timer(eggs).code)
        start(Ringing.Timer(plain).code)
        repo.upsert(Alarm(id = 1, hour = 7, minute = 0))
        start(1)

        val missed = notifications().filter { it.channelId == "missed_alarms" }.map { shadowOf(it) }
        assertEquals(
            mapOf(
                // The two timers rang together; the alarm stopped both.
                "Missed timer: Eggs" to "Stopped ringing when another alarm went off",
                "Missed timer: 3:00" to "Stopped ringing when another alarm went off",
            ),
            missed.associate { it.contentTitle.toString() to it.contentText.toString() },
        )
    }

    @Test
    fun twoTimersEndingTogetherRingTogether() {
        val eggs = Timer.add(context, 5 * 60_000L, "Eggs")
        val plain = Timer.add(context, 3 * 60_000L)
        start(Ringing.Timer(eggs).code)
        val controller = start(Ringing.Timer(plain).code)

        assertTrue(notifications().none { it.channelId == "missed_alarms" })
        assertEquals(listOf(eggs, plain), AlarmService.ringingTimers.value)
        assertEquals("Eggs, 3:00 timer", shadowOf(controller.get()).lastForegroundNotification.extras.getString("android.text"))

        controller.destroy()
        assertTrue(AlarmService.ringingTimers.value.isEmpty())
    }

    @Test
    fun timersRingingTogetherThatNobodyStopsAreAllReportedAsMissed() {
        TestSupport.settings.setAutoStopMinutes(5)
        val eggs = Timer.add(context, 5 * 60_000L, "Eggs")
        val tea = Timer.add(context, 3 * 60_000L, "Tea")
        start(Ringing.Timer(eggs).code)
        val controller = start(Ringing.Timer(tea).code)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMinutes(5))
        controller.destroy()
        val missed = notifications().filter { it.channelId == "missed_alarms" }.map { shadowOf(it).contentTitle.toString() }
        assertEquals(setOf("Missed timer: Eggs", "Missed timer: Tea"), missed.toSet())
    }

    @Test
    fun anAlarmTakingOverPlaysItsOwnSoundAtFullVolume() {
        val first = Uri.parse("content://media/external/audio/media/1")
        val second = Uri.parse("content://media/external/audio/media/2")
        playable(first)
        playable(second)
        TestSupport.settings.setGradualVolume(true)
        repo.upsert(Alarm(id = 1, hour = 7, minute = 0, soundUri = first.toString()))
        repo.upsert(Alarm(id = 2, hour = 7, minute = 0, soundUri = second.toString()))
        val controller = start(1)
        val firstPlayer = player(controller.get())!!

        // The same running service gets the second alarm.
        controller.withIntent(Intent().putExtra(EXTRA_ALARM_ID, 2)).startCommand(0, 2)
        shadowOf(Looper.getMainLooper()).idle()

        val player = player(controller.get())!!
        assertEquals(DataSource.toDataSource(context, second), shadowOf(player).dataSource)
        assertTrue(player.isPlaying)
        assertEquals(1f, shadowOf(player).leftVolume, 0f)
        assertEquals(ShadowMediaPlayer.State.END, shadowOf(firstPlayer).state)
    }

    @Test
    fun theSameAlarmRingingAgainIsNotReportedAsMissed() {
        repo.upsert(Alarm(id = 1, hour = 7, minute = 0))
        start(1)
        start(1)
        assertTrue(notifications().none { it.channelId == "missed_alarms" })
    }

    @Test
    fun aTimerThatRingsUntilTheAutoStopTimeIsReportedAsMissed() {
        TestSupport.settings.setAutoStopMinutes(5)
        val tea = Timer.add(context, 3 * 60_000L, "Tea")
        val controller = start(Ringing.Timer(tea).code)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMinutes(5))
        controller.destroy()

        val missed = shadowOf(notifications().single { it.channelId == "missed_alarms" })
        assertEquals("Missed timer: Tea", missed.contentTitle)
        assertEquals("Rang for 5 minutes without being dismissed", missed.contentText)
    }

    @Test
    fun keepsThePhoneAwakeFromRingUntilStopped() {
        repo.upsert(Alarm(id = 1, hour = 7, minute = 0))
        AlarmService.startService = { _, _ -> }
        AlarmService.ring(context, Ringing.Alarm(1))
        assertTrue(RingWakeLock.isHeld)
        start(1).destroy()
        assertFalse(RingWakeLock.isHeld)
    }

    @Test
    fun noWakeLockLeftWhenAndroidRefusesToRing() {
        repo.upsert(Alarm(id = 1, hour = 7, minute = 0))
        AlarmService.startService = { _, _ -> throw IllegalStateException("not allowed") }
        AlarmService.ring(context, Ringing.Alarm(1))
        assertFalse(RingWakeLock.isHeld)
    }

    @Test
    fun aTakeOverForgetsTheReplacedStartSoAKillDoesNotRingItAgain() {
        repo.upsert(Alarm(id = 1, hour = 7, minute = 0))
        repo.upsert(Alarm(id = 2, hour = 7, minute = 5))
        val controller = start(1)
        assertFalse(shadowOf(controller.get()).isStoppedBySelf)
        controller.withIntent(Intent().putExtra(EXTRA_ALARM_ID, 2)).startCommand(0, 2)
        // stopSelfResult(1) forgets start 1. Robolectric records that as "stopped by itself"; Android
        // keeps the service running while a newer start exists (checked on the emulator).
        assertTrue(shadowOf(controller.get()).isStoppedBySelf)
    }
}
