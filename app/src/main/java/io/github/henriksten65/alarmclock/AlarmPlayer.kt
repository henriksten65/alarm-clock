package io.github.henriksten65.alarmclock

import android.content.Context
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.net.Uri
import android.os.Handler
import android.os.PowerManager
import android.os.SystemClock
import androidx.annotation.VisibleForTesting
import androidx.core.net.toUri

/**
 * Plays the sound of a ringing alarm or timer for [AlarmService]: tries sounds in turn until one
 * plays, makes it gradually louder if asked, and holds the audio focus (quiet, never silent,
 * during a phone call). All on [handler]'s thread.
 */
class AlarmPlayer(private val context: Context, private val handler: Handler) {

    private var player: MediaPlayer? = null

    /** Tests: the player of the sound that plays now. */
    @VisibleForTesting
    internal val currentPlayer: MediaPlayer? get() = player

    val isPlaying: Boolean get() = player != null

    /** The sounds to try, best first, and the next one to try if the current one fails. */
    private var sources: List<Uri> = emptyList()
    private var nextSource = 0
    /** A sound that takes this long to load (e.g. a file from a cloud provider) is given up for the next one. */
    private val prepareTimeout = Runnable { playNext() }

    private var focusRequest: AudioFocusRequest? = null

    /**
     * True while another app has audio focus for a while, e.g. a phone call: the sound then plays at
     * [RAMP_START_VOLUME] so it doesn't drown the call, but is never silent. Back to full when it ends.
     */
    private var focusLost = false
    private val focusListener = AudioManager.OnAudioFocusChangeListener { change ->
        // Only a passing loss (a call) makes it quiet: after a permanent one Android never gives the
        // focus back, so the alarm would stay quiet until it's stopped.
        focusLost = change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT
        applyVolume()
    }

    /** Whether the sound that plays next gets louder gradually (set by [play]). */
    private var gradual = false
    /** When the sound started, for the gradually-louder ramp. */
    private var rampStartElapsed = 0L
    private var ramping = false
    private val rampStep = object : Runnable {
        override fun run() {
            applyVolume()
            if (rampFraction() < 1f) handler.postDelayed(this, RAMP_STEP_MILLIS)
        }
    }

    /** How far the gradually-louder ramp is (1 when it's done or off). */
    private fun rampFraction(): Float =
        if (!ramping) 1f else ((SystemClock.elapsedRealtime() - rampStartElapsed).toFloat() / RAMP_MILLIS).coerceIn(0f, 1f)

    /** Sets the player's volume from the ramp and [focusLost]. */
    private fun applyVolume() {
        var volume = RAMP_START_VOLUME + (1f - RAMP_START_VOLUME) * rampFraction()
        if (focusLost) volume = minOf(volume, RAMP_START_VOLUME)
        player?.setVolume(volume, volume)
    }

    /**
     * Plays [sound] (null: the phone's default alarm sound), louder over [RAMP_MILLIS] if
     * [gradually]. If it can't be played (e.g. the audio file was deleted), the system defaults
     * are tried, and last the sound built into the app.
     */
    fun play(sound: Uri?, gradually: Boolean) {
        requestAudioFocus()
        gradual = gradually
        sources = listOfNotNull(
            sound,
            RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM),
            RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE),
            RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION),
            // Built into the app, so it plays even right after a reboot before the phone is
            // unlocked, when the user's audio files and the system default can't be read.
            "android.resource://${context.packageName}/${R.raw.fallback_alarm}".toUri(),
        )
        nextSource = 0
        playNext()
    }

    /** Stops the sound (the audio focus is kept, for a sound that follows). */
    fun stop() {
        handler.removeCallbacks(prepareTimeout)
        handler.removeCallbacks(rampStep)
        dropPlayer()
    }

    /** Releases the current player, unless its file is still being opened: [onOpened] releases it then. */
    private fun dropPlayer() {
        player?.takeIf { it !in opening }?.run {
            runCatching { stop() }
            release()
        }
        player = null
    }

    /** Stops the sound and gives the audio focus back. */
    fun release() {
        stop()
        focusRequest?.let { context.getSystemService(AudioManager::class.java).abandonAudioFocusRequest(it) }
        focusRequest = null
    }

    /** Other audio (music, a podcast) pauses or ducks while the alarm rings. A phone call makes the alarm quiet, never silent. */
    private fun requestAudioFocus() {
        if (focusRequest != null) return
        val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
            .setAudioAttributes(AlarmSound.audioAttributes)
            .setAcceptsDelayedFocusGain(true)
            .setOnAudioFocusChangeListener(focusListener, handler)
            .build()
        // During a call focus isn't granted now (delayed until the call ends): play quietly meanwhile.
        focusLost = context.getSystemService(AudioManager::class.java).requestAudioFocus(request) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        focusRequest = request
    }

    /** Players whose file is being opened in the background (see [openInBackground]). */
    private val opening = mutableSetOf<MediaPlayer>()

    /**
     * Loads the next sound from [sources] in the background (not on the main thread, which a slow
     * file would block) and plays it when ready. If it can't be read, fails while playing, or takes
     * longer than [PREPARE_TIMEOUT_MILLIS] to open and load, the next one is tried.
     */
    private fun playNext() {
        handler.removeCallbacks(prepareTimeout)
        dropPlayer()
        if (nextSource >= sources.size) return
        val source = sources[nextSource++]
        val mediaPlayer = MediaPlayer().apply {
            setAudioAttributes(AlarmSound.audioAttributes)
            // Keeps the phone awake while it loads and plays (the timeouts and the ramp wait on a Handler).
            setWakeMode(context, PowerManager.PARTIAL_WAKE_LOCK)
        }
        player = mediaPlayer
        opening += mediaPlayer
        handler.postDelayed(prepareTimeout, PREPARE_TIMEOUT_MILLIS)
        openInBackground {
            val opened = runCatching { mediaPlayer.setDataSource(context, source) }.isSuccess
            handler.post { onOpened(mediaPlayer, opened) }
        }
    }

    private fun onOpened(mediaPlayer: MediaPlayer, opened: Boolean) {
        opening -= mediaPlayer
        if (mediaPlayer !== player) {
            // Stopped, or given up for the next sound, while it was opening.
            mediaPlayer.release()
            return
        }
        try {
            check(opened)
            mediaPlayer.apply {
                isLooping = true
                setOnPreparedListener { onPrepared(it) }
                setOnErrorListener { _, _, _ ->
                    playNext()
                    true
                }
                prepareAsync()
            }
        } catch (e: Exception) {
            playNext()
        }
    }

    private fun onPrepared(mediaPlayer: MediaPlayer) {
        if (mediaPlayer !== player) return
        handler.removeCallbacks(prepareTimeout)
        ramping = gradual
        rampStartElapsed = SystemClock.elapsedRealtime()
        applyVolume()
        handler.removeCallbacks(rampStep)
        if (ramping) handler.postDelayed(rampStep, RAMP_STEP_MILLIS)
        mediaPlayer.start()
    }

    companion object {
        /**
         * Runs a sound's `setDataSource` away from the main thread: for a content URI it opens the
         * file there and then, and the app holding it (e.g. a cloud app) may download it first. That
         * would freeze the ring screen and keep [PREPARE_TIMEOUT_MILLIS] from ever running. A thread
         * per sound, so one that never returns doesn't hold up the next. Tests run it right away.
         */
        @VisibleForTesting
        internal var openInBackground: (Runnable) -> Unit = { Thread(it, "sound-open").start() }

        const val PREPARE_TIMEOUT_MILLIS = 5_000L
        /** Gradually louder: from this share of the alarm volume to all of it in [RAMP_MILLIS]. */
        const val RAMP_START_VOLUME = 0.1f
        const val RAMP_MILLIS = 30_000L
        private const val RAMP_STEP_MILLIS = 1_000L
    }
}
