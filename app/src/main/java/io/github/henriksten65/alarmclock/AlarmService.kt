package io.github.henriksten65.alarmclock

import androidx.annotation.VisibleForTesting
import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.core.app.NotificationChannelCompat
import androidx.core.net.toUri
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Foreground service that plays the alarm sound and vibrates while an alarm is ringing.
 * Its notification launches [RingActivity] full screen and has Snooze / Dismiss actions.
 */
class AlarmService : Service() {

    private var player: MediaPlayer? = null

    /** Tests: the player of the sound that rings now. */
    @VisibleForTesting
    internal val currentPlayer: MediaPlayer? get() = player
    private var vibrator: Vibrator? = null
    private val handler = Handler(Looper.getMainLooper())
    /** True when the alarm stopped by itself after ringing [autoStopMinutes] without Dismiss/Snooze. */
    private var timedOut = false
    private var autoStopMinutes = 0
    private val autoStop = Runnable {
        timedOut = true
        stopSelf()
    }

    private val alarmAudioAttributes: AudioAttributes = AlarmSound.audioAttributes

    /** The sounds to try, best first, and the next one to try if the current one fails. */
    private var sources: List<Uri> = emptyList()
    private var nextSource = 0
    /** A sound that takes this long to load (e.g. a file from a cloud provider) is given up for the next one. */
    private val prepareTimeout = Runnable { playNext() }

    private var focusRequest: AudioFocusRequest? = null

    /**
     * True while another app has audio focus for a while, e.g. a phone call: the alarm then plays at
     * [RAMP_START_VOLUME] so it doesn't drown the call, but is never silent. Back to full when it ends.
     */
    private var focusLost = false
    private val focusListener = AudioManager.OnAudioFocusChangeListener { change ->
        // Only a passing loss (a call) makes it quiet: after a permanent one Android never gives the
        // focus back, so the alarm would stay quiet until it's stopped.
        focusLost = change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT
        applyVolume()
    }

    /** True when this ring replaced another that was still ringing: no [AppSettings.gradualVolume]. */
    private var takingOver = false

    /** When the sound started, for [AppSettings.gradualVolume]. */
    private var rampStartElapsed = 0L
    private val rampStep = object : Runnable {
        override fun run() {
            applyVolume()
            if (rampFraction() < 1f) handler.postDelayed(this, RAMP_STEP_MILLIS)
        }
    }

    /** How far the gradually-louder ramp is (1 when it's done or off). */
    private var ramping = false
    private fun rampFraction(): Float =
        if (!ramping) 1f else ((SystemClock.elapsedRealtime() - rampStartElapsed).toFloat() / RAMP_MILLIS).coerceIn(0f, 1f)

    /** Sets the player's volume from the ramp and [focusLost]. */
    private fun applyVolume() {
        var volume = RAMP_START_VOLUME + (1f - RAMP_START_VOLUME) * rampFraction()
        if (focusLost) volume = minOf(volume, RAMP_START_VOLUME)
        player?.setVolume(volume, volume)
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val ringing = Ringing.fromCode(intent?.getIntExtra(EXTRA_ALARM_ID, -1) ?: -1)
        val alarm = (ringing as? Ringing.Alarm)?.let { AlarmRepository.getInstance(this).get(it.alarmId) }
        // Another alarm or timer was ringing: this one takes over, so tell the user they missed it.
        _ringing.value?.takeIf { it != ringing }?.let { replaced ->
            val why = if (ringing is Ringing.Timer) R.string.missed_replaced_by_timer else R.string.missed_replaced_by_alarm
            notifyMissedRing(this, replaced, getString(why))
            // Play the new alarm's own sound, at full volume: the user is already being woken.
            stopSound()
            takingOver = true
        }
        _ringing.value = ringing

        createNotificationChannel(this)
        ServiceCompat.startForeground(
            this,
            NOTIFICATION_ID,
            buildNotification(ringing, alarm),
            when {
                // The type meant for alarm apps. A mediaPlayback service may not be started in the
                // first seconds after boot / first unlock (Android 15+), and an alarm can ring then.
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE -> ServiceInfo.FOREGROUND_SERVICE_TYPE_SYSTEM_EXEMPTED
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q -> ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
                else -> 0
            },
        )

        startRinging(alarm)

        // Don't ring forever if nobody is around.
        autoStopMinutes = AppSettings.getInstance(this).autoStopMinutes.value
        handler.removeCallbacks(autoStop)
        // Counted from when it started ringing: a restart after Android killed the service (the
        // same Intent again) doesn't make it ring longer.
        val started = intent?.getLongExtra(EXTRA_STARTED_ELAPSED, 0L)?.takeIf { it > 0L } ?: SystemClock.elapsedRealtime()
        val ringingFor = (SystemClock.elapsedRealtime() - started).coerceAtLeast(0L)
        handler.postDelayed(autoStop, (autoStopMinutes * 60_000L - ringingFor).coerceAtLeast(0L))
        // If Android kills the service while it rings, it's started again with the same alarm,
        // rather than the alarm going quiet with no "Missed" notice.
        return START_REDELIVER_INTENT
    }

    override fun onDestroy() {
        handler.removeCallbacks(autoStop)
        handler.removeCallbacks(prepareTimeout)
        handler.removeCallbacks(rampStep)
        if (timedOut) {
            _ringing.value?.let {
                notifyMissedRing(this, it, resources.getQuantityString(R.plurals.missed_alarm_text, autoStopMinutes, autoStopMinutes))
            }
        }
        stopSound()
        focusRequest?.let { getSystemService(AudioManager::class.java).abandonAudioFocusRequest(it) }
        focusRequest = null
        vibrator?.cancel()
        vibrator = null
        _ringing.value = null
        // Tell RingActivity (if showing) to close.
        sendBroadcast(Intent(ACTION_ALARM_STOPPED).setPackage(packageName))
        super.onDestroy()
    }

    private fun stopSound() {
        handler.removeCallbacks(prepareTimeout)
        handler.removeCallbacks(rampStep)
        player?.run {
            stop()
            release()
        }
        player = null
    }

    private fun startRinging(alarm: Alarm?) {
        requestAudioFocus()
        if (player == null) {
            // The alarm's own sound or the one from the settings first; fall back to the system
            // defaults if it can't be played (e.g. the audio file was deleted).
            sources = listOfNotNull(
                (alarm?.soundUri ?: AppSettings.getInstance(this).alarmSoundUri.value)?.let(Uri::parse),
                RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM),
                RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE),
                RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION),
                // Built into the app, so it plays even right after a reboot before the phone is
                // unlocked, when the user's audio files and the system default can't be read.
                "android.resource://$packageName/${R.raw.fallback_alarm}".toUri(),
            )
            nextSource = 0
            playNext()
        }
        if (vibrator == null && AppSettings.getInstance(this).vibrate.value) {
            vibrator = (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                getSystemService(VibratorManager::class.java).defaultVibrator
            } else {
                getSystemService(Vibrator::class.java)
            })?.also {
                val pattern = VibrationEffect.createWaveform(longArrayOf(0, 800, 800), 0)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    // The supported way to vibrate as an alarm (also with touch vibration off).
                    it.vibrate(pattern, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_ALARM))
                } else {
                    @Suppress("DEPRECATION")
                    it.vibrate(pattern, alarmAudioAttributes)
                }
            }
        }
    }

    /** Other audio (music, a podcast) pauses or ducks while the alarm rings. A phone call makes the alarm quiet, never silent. */
    private fun requestAudioFocus() {
        if (focusRequest != null) return
        val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
            .setAudioAttributes(alarmAudioAttributes)
            .setAcceptsDelayedFocusGain(true)
            .setOnAudioFocusChangeListener(focusListener, handler)
            .build()
        // During a call focus isn't granted now (delayed until the call ends): play quietly meanwhile.
        focusLost = getSystemService(AudioManager::class.java).requestAudioFocus(request) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        focusRequest = request
    }

    /**
     * Loads the next sound from [sources] in the background (not on the main thread, which a slow
     * file would block) and plays it when ready. If it can't be read, fails while playing, or takes
     * longer than [PREPARE_TIMEOUT_MILLIS], the next one is tried.
     */
    private fun playNext() {
        handler.removeCallbacks(prepareTimeout)
        player?.release()
        player = null
        while (nextSource < sources.size) {
            val mediaPlayer = MediaPlayer()
            try {
                mediaPlayer.apply {
                    setAudioAttributes(alarmAudioAttributes)
                    setDataSource(this@AlarmService, sources[nextSource++])
                    isLooping = true
                    setOnPreparedListener { onPrepared(it) }
                    setOnErrorListener { _, _, _ ->
                        playNext()
                        true
                    }
                    prepareAsync()
                }
                player = mediaPlayer
                handler.postDelayed(prepareTimeout, PREPARE_TIMEOUT_MILLIS)
                return
            } catch (e: Exception) {
                mediaPlayer.release()
            }
        }
    }

    private fun onPrepared(mediaPlayer: MediaPlayer) {
        if (mediaPlayer !== player) return
        handler.removeCallbacks(prepareTimeout)
        ramping = AppSettings.getInstance(this).gradualVolume.value && !takingOver
        rampStartElapsed = SystemClock.elapsedRealtime()
        applyVolume()
        handler.removeCallbacks(rampStep)
        if (ramping) handler.postDelayed(rampStep, RAMP_STEP_MILLIS)
        mediaPlayer.start()
    }

    private fun buildNotification(ringing: Ringing, alarm: Alarm?): Notification {
        val fullScreenIntent = PendingIntent.getActivity(
            this,
            ringing.code,
            Intent(this, RingActivity::class.java)
                .putExtra(EXTRA_ALARM_ID, ringing.code)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_USER_ACTION),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val timerId = (ringing as? Ringing.Timer)?.timerId
        val isTimer = timerId != null
        val title = when {
            isTimer -> getString(R.string.times_up)
            else -> alarm?.label?.takeIf { it.isNotBlank() } ?: getString(R.string.alarm)
        }
        val text = when (timerId) {
            null -> alarm?.let { formatTime(this, it.hour, it.minute) }
            else -> Timer.get(this, timerId)?.let { Timer.displayName(this, it) } ?: getString(R.string.timer)
        }

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(if (isTimer) R.drawable.ic_timer else R.drawable.ic_alarm)
            .setContentTitle(title)
            .setContentText(text)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setContentIntent(fullScreenIntent)
            .setFullScreenIntent(fullScreenIntent, true)
            .apply {
                if (timerId != null) {
                    addAction(0, getString(R.string.add_minute), Timer.action(this@AlarmService, TimerReceiver.ACTION_ADD_MINUTE, timerId))
                    addAction(0, getString(R.string.stop), actionIntent(AlarmReceiver.ACTION_DISMISS, ringing.code))
                } else {
                    addAction(0, getString(R.string.snooze), actionIntent(AlarmReceiver.ACTION_SNOOZE, ringing.code))
                    addAction(0, getString(R.string.dismiss), actionIntent(AlarmReceiver.ACTION_DISMISS, ringing.code))
                }
            }
            .build()
    }

    private fun actionIntent(action: String, alarmId: Int): PendingIntent =
        PendingIntent.getBroadcast(
            this,
            alarmId,
            Intent(this, AlarmReceiver::class.java).setAction(action).putExtra(EXTRA_ALARM_ID, alarmId),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

    companion object {
        const val ACTION_ALARM_STOPPED = "io.github.henriksten65.alarmclock.action.ALARM_STOPPED"
        const val CHANNEL_ID = "ringing_alarms"
        /** [SystemClock.elapsedRealtime] when [ring] was called. */
        const val EXTRA_STARTED_ELAPSED = "io.github.henriksten65.alarmclock.EXTRA_STARTED_ELAPSED"

        private val _ringing = MutableStateFlow<Ringing?>(null)

        /** The alarm or timer that is ringing right now, or null. */
        val ringing: StateFlow<Ringing?> = _ringing.asStateFlow()

        /** Tests: pretend [ringing] rings (null: nothing), as the service does while it runs. */
        @VisibleForTesting
        internal fun setRingingForTests(ringing: Ringing?) {
            _ringing.value = ringing
        }

        /** Tests: the real [startService] again. */
        @VisibleForTesting
        internal fun resetForTests() {
            startService = ::startForegroundService
        }

        /**
         * Starts ringing [ringing]. Android 12+ lets a
         * foreground service start from the background only after an exact alarm; when it refuses
         * (e.g. Android 12/12L with exact alarms off, where a timer's alarm is inexact), this posts a
         * "Missed" notification saying so instead of crashing.
         */
        fun ring(context: Context, ringing: Ringing) {
            try {
                startService(
                    context,
                    Intent(context, AlarmService::class.java)
                        .putExtra(EXTRA_ALARM_ID, ringing.code)
                        .putExtra(EXTRA_STARTED_ELAPSED, SystemClock.elapsedRealtime()),
                )
            } catch (e: IllegalStateException) {
                Log.w("AlarmService", "Can't ring $ringing", e)
                notifyMissedRing(context, ringing, context.getString(R.string.missed_no_exact_alarms))
            }
        }

        /** Starts the service; tests replace it to see what happens when Android refuses. */
        @VisibleForTesting
        internal var startService: (Context, Intent) -> Unit = ::startForegroundService

        private fun startForegroundService(context: Context, intent: Intent) {
            ContextCompat.startForegroundService(context, intent)
        }

        /** A "Missed …" notification for [ringing], with [text] saying why. */
        fun notifyMissedRing(context: Context, ringing: Ringing, text: String) {
            when (ringing) {
                is Ringing.Alarm -> AlarmRepository.getInstance(context).get(ringing.alarmId)?.let { notifyMissed(context, it, text) }
                is Ringing.Timer -> {
                    val timerId = ringing.timerId
                    // "Missed timer: Eggs", or by its set time: "Missed timer: 5:00".
                    val timer = Timer.get(context, timerId)
                    val title = when {
                        timer == null -> context.getString(R.string.missed_timer_unnamed)
                        else -> context.getString(R.string.missed_timer, timer.label.ifBlank { formatDuration(timer.durationMillis) })
                    }
                    postMissed(context, NotificationTag.MISSED_TIMER, timerId, R.drawable.ic_timer, title, text)
                }
            }
        }

        /** "Missed alarm: 06:15 · Work" with [text] saying why. */
        fun notifyMissed(context: Context, alarm: Alarm, text: String) {
            val what = joinNonBlank(formatTime(context, alarm.hour, alarm.minute), alarm.label)
            postMissed(context, NotificationTag.MISSED_ALARM, alarm.id, R.drawable.ic_alarm, context.getString(R.string.missed_alarm, what), text)
        }

        /** "Alarm sound not found": see [AlarmSound.resetUnreadable]. */
        fun notifySoundsReset(context: Context) {
            postMissed(
                context, NotificationTag.SOUND_RESET, 0, R.drawable.ic_alarm,
                context.getString(R.string.sound_reset_title), context.getString(R.string.sound_reset_text),
            )
        }

        private fun postMissed(context: Context, tag: String, id: Int, icon: Int, title: String, text: String) {
            createNotificationChannel(context)
            val notification = NotificationCompat.Builder(context, MISSED_CHANNEL_ID)
                .setSmallIcon(icon)
                .setContentTitle(title)
                .setContentText(text)
                .setCategory(NotificationCompat.CATEGORY_REMINDER)
                .setWhen(System.currentTimeMillis())
                .setShowWhen(true)
                .setContentIntent(openAppIntent(context))
                .setAutoCancel(true)
                .build()
            notifyIfAllowed(context, tag, id, notification)
        }

        /** Creates the notification channels (safe to call repeatedly). */
        fun createNotificationChannel(context: Context) {
            val ringing = NotificationChannelCompat.Builder(CHANNEL_ID, NotificationManagerCompat.IMPORTANCE_HIGH)
                .setName(context.getString(R.string.channel_name))
                .setSound(null, null) // The service plays the sound itself.
                .setVibrationEnabled(false)
                .build()
            val missed = NotificationChannelCompat.Builder(MISSED_CHANNEL_ID, NotificationManagerCompat.IMPORTANCE_DEFAULT)
                .setName(context.getString(R.string.missed_channel_name))
                .build()
            NotificationManagerCompat.from(context).createNotificationChannelsCompat(listOf(ringing, missed))
            UpcomingAlarm.createNotificationChannel(context)
            Timer.createNotificationChannel(context)
            Stopwatch.createNotificationChannel(context)
        }

        private const val MISSED_CHANNEL_ID = "missed_alarms"
        /** The ringing notification's number (the foreground service's; untagged). */
        const val NOTIFICATION_ID = 1

        const val PREPARE_TIMEOUT_MILLIS = 5_000L
        /** With [AppSettings.gradualVolume]: from this share of the alarm volume to all of it in [RAMP_MILLIS]. */
        const val RAMP_START_VOLUME = 0.1f
        const val RAMP_MILLIS = 30_000L
        private const val RAMP_STEP_MILLIS = 1_000L
    }
}
