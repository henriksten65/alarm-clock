package io.github.henriksten65.alarmclock

/**
 * What rings: an alarm or a timer. Intents and PendingIntent request codes carry it as one number,
 * [code] ([EXTRA_ALARM_ID]): the alarm's id, or −1000 − the timer's id (alarm ids are ≥ 1).
 */
sealed interface Ringing {
    val code: Int

    data class Alarm(val alarmId: Int) : Ringing {
        override val code: Int get() = alarmId
    }

    data class Timer(val timerId: Int) : Ringing {
        override val code: Int get() = TIMER_BASE - timerId
    }

    companion object {
        private const val TIMER_BASE = -1000

        /** The [Ringing] that [code] stands for. */
        fun fromCode(code: Int): Ringing = if (code <= TIMER_BASE) Timer(TIMER_BASE - code) else Alarm(code)
    }
}
