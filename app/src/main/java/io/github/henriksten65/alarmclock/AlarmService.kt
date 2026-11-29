package io.github.henriksten65.alarmclock

import androidx.annotation.VisibleForTesting
import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.MediaPlayer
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

    private val handler = Handler(Looper.getMainLooper())
    private val sound by lazy { AlarmPlayer(this, handler) }

    /** Tests: the player of the sound that rings now. */
    @VisibleForTesting
    internal val currentPlayer: MediaPlayer? get() = sound.currentPlayer
    private var vibrator: Vibrator? = null
    /** True when the alarm stopped by itself after ringing [autoStopMinutes] without Dismiss/Snooze. */
    private var timedOut = false
    private var autoStopMinutes = 0
    private val autoStop = Runnable {
        timedOut = true
        stopSelf()
    }

    /** True when this ring replaced another that was still ringing: no [AppSettings.gradualVolume]. */
    private var takingOver = false

    /** The start that is ringing now (see [START_REDELIVER_INTENT] in [onStartCommand]). */
    private var lastStartId = 0

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val ringing = Ringing.fromCode(intent?.getIntExtra(EXTRA_ALARM_ID, -1) ?: -1)
        val alarm = (ringing as? Ringing.Alarm)?.let { AlarmRepository.getInstance(this).get(it.alarmId) }
        val previous = _ringing.value
        // A timer that ends while another timer rings joins it: both ring, one Stop stops both.
        val joins = ringing is Ringing.Timer && previous is Ringing.Timer && previous != ringing
        // Otherwise, when another alarm or timer was ringing, this one takes over: tell the user
        // they missed that one (each of the timers, if several rang).
        previous?.takeIf { it != ringing && !joins }?.let {
            val why = if (ringing is Ringing.Timer) R.string.missed_replaced_by_timer else R.string.missed_replaced_by_alarm
            ringingTogether().forEach { replaced -> notifyMissedRing(this, replaced, getString(why)) }
            // Play the new alarm's own sound, at full volume: the user is already being woken.
            sound.stop()
            takingOver = true
            // Android redelivers every start that wasn't stopped, oldest first: after a kill the replaced
            // one would ring again and be reported missed twice. This forgets the starts up to the last one
            // (and doesn't stop the service, since a newer start exists).
            if (lastStartId != 0) stopSelfResult(lastStartId)
        }
        lastStartId = startId
        _ringingTimers.value = when {
            ringing !is Ringing.Timer -> emptyList()
            joins -> _ringingTimers.value.filterNot { it == ringing.timerId } + ringing.timerId
            else -> listOf(ringing.timerId)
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

        startRinging(ringing, alarm)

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
        if (timedOut) {
            val why = resources.getQuantityString(R.plurals.missed_alarm_text, autoStopMinutes, autoStopMinutes)
            ringingTogether().forEach { notifyMissedRing(this, it, why) }
        }
        sound.release()
        RingWakeLock.release()
        vibrator?.cancel()
        vibrator = null
        _ringing.value = null
        _ringingTimers.value = emptyList()
        // Tell RingActivity (if showing) to close.
        sendBroadcast(Intent(ACTION_ALARM_STOPPED).setPackage(packageName))
        super.onDestroy()
    }

    /** What rings now: the alarm, or every timer that rings together. */
    private fun ringingTogether(): List<Ringing> =
        _ringingTimers.value.map { Ringing.Timer(it) }.ifEmpty { listOfNotNull(_ringing.value) }

    private fun startRinging(ringing: Ringing, alarm: Alarm?) {
        if (!sound.isPlaying) {
            // The alarm's own sound, or the timer sound, or else the alarm sound from the settings.
            val settings = AppSettings.getInstance(this)
            val own = if (ringing is Ringing.Timer) settings.timerSoundUri.value else alarm?.soundUri
            sound.play(
                (own ?: settings.alarmSoundUri.value)?.let(Uri::parse),
                gradually = settings.gradualVolume.value && !takingOver,
            )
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
                    it.vibrate(pattern, AlarmSound.audioAttributes)
                }
            }
        }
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
            // "Eggs, Tea" when several ring together.
            else -> Timer.ringingNames(this).ifBlank { getString(R.string.timer) }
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

        private val _ringingTimers = MutableStateFlow<List<Int>>(emptyList())

        /**
         * The timers that ring now, by id, the one that ended last at the end: more than one when a
         * timer ended while another rang. Empty while an alarm (or nothing) rings.
         */
        val ringingTimers: StateFlow<List<Int>> = _ringingTimers.asStateFlow()

        /** Tests: pretend [ringing] rings (null: nothing), as the service does while it runs. */
        @VisibleForTesting
        internal fun setRingingForTests(ringing: Ringing?, alsoTimers: List<Int> = emptyList()) {
            _ringing.value = ringing
            _ringingTimers.value = if (ringing is Ringing.Timer) alsoTimers + ringing.timerId else emptyList()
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
            // Awake until the service plays the sound (released in onDestroy, or by its timeout).
            RingWakeLock.acquire(context)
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
                RingWakeLock.release()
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

    }
}
