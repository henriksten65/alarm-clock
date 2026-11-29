package io.github.henriksten65.alarmclock

import android.content.Context
import android.os.PowerManager
import androidx.annotation.VisibleForTesting

/**
 * Keeps the CPU awake from the moment an alarm or timer goes off until its sound plays.
 * AlarmManager holds the phone awake only while the receiver runs; starting the service and
 * loading the sound happen after that, and with the screen off (no full-screen ring screen to
 * turn it on) the phone could fall asleep in between. Taken in the receivers, released by
 * [AlarmService] once it stops (while the sound plays, the player keeps the phone awake).
 */
object RingWakeLock {

    private const val TIMEOUT_MILLIS = 60_000L
    private var lock: PowerManager.WakeLock? = null

    @Synchronized
    fun acquire(context: Context) {
        val l = lock ?: context.applicationContext.getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "AlarmClock:ring")
            .apply { setReferenceCounted(false) }
            .also { lock = it }
        // A timeout, so a ring that never starts can't keep the phone awake for good.
        l.acquire(TIMEOUT_MILLIS)
    }

    @Synchronized
    fun release() {
        lock?.takeIf { it.isHeld }?.release()
    }

    /** Tests: whether the lock is held. */
    @VisibleForTesting
    internal val isHeld: Boolean @Synchronized get() = lock?.isHeld == true
}
