package io.github.henriksten65.alarmclock

import androidx.annotation.VisibleForTesting
import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import android.util.Log
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.edit
import androidx.core.net.toUri
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

enum class TimerStatus { IDLE, RUNNING, PAUSED }

/**
 * One countdown timer. [durationMillis] is what the user set (a finished or reset timer stays
 * in the list with it, ready to start again); [totalMillis] is that plus any "+1 min", for the
 * progress ring.
 *
 * While RUNNING it ends at [endElapsed] ([SystemClock.elapsedRealtime], so changing the clock
 * doesn't affect it); [endWall] is the same moment on the wall clock, for the notification and
 * for after a reboot, when elapsed time starts again from 0 ([bootCount] tells).
 * While PAUSED, [remainingMillis] is what's left.
 */
data class TimerState(
    val id: Int = 0,
    val label: String = "",
    val status: TimerStatus = TimerStatus.IDLE,
    val durationMillis: Long = 5 * 60_000L,
    val totalMillis: Long = 0L,
    val endElapsed: Long = 0L,
    val endWall: Long = 0L,
    val bootCount: Int = 0,
    val remainingMillis: Long = 0L,
) {
    /** Time left now (RUNNING / PAUSED), never negative; the set time when IDLE. */
    fun remaining(nowElapsed: Long = SystemClock.elapsedRealtime()): Long = when (status) {
        TimerStatus.RUNNING -> (endElapsed - nowElapsed).coerceAtLeast(0L)
        TimerStatus.PAUSED -> remainingMillis
        TimerStatus.IDLE -> durationMillis
    }

    fun toJson(): JSONObject = JSONObject()
        .put("id", id)
        .put("label", label)
        .put("status", status.name)
        .put("duration", durationMillis)
        .put("total", totalMillis)
        .put("endElapsed", endElapsed)
        .put("endWall", endWall)
        .put("bootCount", bootCount)
        .put("remaining", remainingMillis)

    companion object {
        fun fromJson(o: JSONObject) = TimerState(
            id = o.getInt("id"),
            label = o.optString("label"),
            status = TimerStatus.entries.firstOrNull { it.name == o.optString("status") } ?: TimerStatus.IDLE,
            durationMillis = o.optLong("duration", TimerState().durationMillis),
            totalMillis = o.optLong("total"),
            endElapsed = o.optLong("endElapsed"),
            endWall = o.optLong("endWall"),
            bootCount = o.optInt("bootCount"),
            remainingMillis = o.optLong("remaining"),
        )
    }
}

/**
 * The countdown timers: add, start, pause, end and delete them; keeps each one's AlarmManager
 * alarm and status-bar notification in step.
 */
object Timer {

    const val MAX_MILLIS = (99 * 3600L + 59 * 60L + 59L) * 1000L

    private val _timers = MutableStateFlow<List<TimerState>>(emptyList())
    private val _lastDuration = MutableStateFlow(TimerState().durationMillis)
    private var loaded = false

    /** All timers in the user's order (a new one goes last; see [move]), read from storage the first time. */
    fun timers(context: Context): StateFlow<List<TimerState>> {
        load(context)
        return _timers.asStateFlow()
    }

    /** The time last set on the keypad, shown there for the next new timer. */
    fun lastDuration(context: Context): StateFlow<Long> {
        load(context)
        return _lastDuration.asStateFlow()
    }

    fun get(context: Context, id: Int): TimerState? = timers(context).value.firstOrNull { it.id == id }

    /** A new timer for [durationMillis], started right away. Returns its id. */
    fun add(context: Context, durationMillis: Long, label: String = ""): Int {
        load(context)
        val duration = durationMillis.coerceIn(1_000L, MAX_MILLIS)
        val p = prefs(context)
        val id = maxOf(p.getInt(KEY_LAST_ID, 0), _timers.value.maxOfOrNull { it.id } ?: 0) + 1
        _lastDuration.value = duration
        p.edit {
            putInt(KEY_LAST_ID, id)
            putLong(KEY_LAST_DURATION, duration)
        }
        run(context, TimerState(id = id, label = label.trim(), durationMillis = duration, totalMillis = duration), duration)
        return id
    }

    /** Starts a finished or reset timer again with its set time. */
    fun start(context: Context, id: Int) {
        val state = get(context, id) ?: return
        stopIfRinging(context, id)
        run(context, state.copy(totalMillis = state.durationMillis), state.durationMillis)
    }

    fun pause(context: Context, id: Int) {
        val state = get(context, id) ?: return
        if (state.status != TimerStatus.RUNNING) return
        cancelAlarm(context, id)
        save(context, state.copy(status = TimerStatus.PAUSED, remainingMillis = state.remaining()))
    }

    fun resume(context: Context, id: Int) {
        val state = get(context, id) ?: return
        if (state.status != TimerStatus.PAUSED) return
        run(context, state, state.remainingMillis)
    }

    /** Back to its set time, not running; it stays in the list. */
    fun reset(context: Context, id: Int) {
        val state = get(context, id) ?: return
        cancelAlarm(context, id)
        stopIfRinging(context, id)
        save(context, state.copy(status = TimerStatus.IDLE, totalMillis = 0L, remainingMillis = 0L))
    }

    fun delete(context: Context, id: Int) {
        load(context)
        cancelAlarm(context, id)
        stopIfRinging(context, id)
        hideNotification(context, id)
        store(context, _timers.value.filterNot { it.id == id })
    }

    /** Puts the timer at [toIndex] in the list (the user dragged it there); the others keep their order. */
    fun move(context: Context, id: Int, toIndex: Int) {
        load(context)
        val list = _timers.value
        val timer = list.firstOrNull { it.id == id } ?: return
        val rest = list.filterNot { it.id == id }
        val moved = rest.toMutableList().apply { add(toIndex.coerceIn(0, rest.size), timer) }
        if (moved != list) store(context, moved)
    }

    /**
     * Changes the set time and label of a timer that isn't running or ringing. A paused timer is
     * reset to the new time (not started).
     */
    fun edit(context: Context, id: Int, durationMillis: Long, label: String) {
        val state = get(context, id) ?: return
        if (!isEditable(state)) return
        val duration = durationMillis.coerceIn(1_000L, MAX_MILLIS)
        save(
            context,
            state.copy(label = label.trim(), durationMillis = duration, status = TimerStatus.IDLE, totalMillis = 0L, remainingMillis = 0L),
        )
    }

    /** Whether [edit] may change the timer: not while it runs or rings. */
    fun isEditable(state: TimerState) = state.status != TimerStatus.RUNNING && !isRinging(state.id)

    fun setLabel(context: Context, id: Int, label: String) {
        val state = get(context, id) ?: return
        save(context, state.copy(label = label.trim()))
    }

    /**
     * +1 min: on a running or paused timer, or one that is ringing (it starts again with 1 min; so do
     * the others that ring with it).
     */
    fun addMinute(context: Context, id: Int) {
        val state = get(context, id) ?: return
        when (state.status) {
            TimerStatus.RUNNING -> run(context, state.copy(totalMillis = state.totalMillis + 60_000L), state.remaining() + 60_000L)
            TimerStatus.PAUSED -> save(
                context,
                state.copy(totalMillis = state.totalMillis + 60_000L, remainingMillis = state.remainingMillis + 60_000L),
            )
            TimerStatus.IDLE -> if (isRinging(id)) {
                val together = AlarmService.ringingTimers.value
                AlarmScheduler.stopRinging(context)
                together.mapNotNull { get(context, it) }.forEach { run(context, it.copy(totalMillis = 60_000L), 60_000L) }
            }
        }
    }

    /** What a ringing or missed timer is called: its label, or its set time ("5:00 timer"). */
    fun displayName(context: Context, state: TimerState): String =
        state.label.ifBlank { context.getString(R.string.timer_name, formatDuration(state.durationMillis)) }

    fun isRinging(id: Int) = id in AlarmService.ringingTimers.value

    /** The names of the timers that ring now ([displayName]s, "Eggs, Tea"), or "" if none do. */
    fun ringingNames(context: Context): String =
        AlarmService.ringingTimers.value.mapNotNull { get(context, it) }.joinToString(", ") { displayName(context, it) }

    /**
     * The timer's AlarmManager alarm went off: ring. If more than [EARLY_TOLERANCE_MILLIS] is still
     * left, the alarm came early (a timer once rang 45 s early on the user's phone, cause unknown):
     * set it again for the real end instead, and log it.
     */
    fun onDone(context: Context, id: Int) {
        val state = get(context, id) ?: return
        if (state.status != TimerStatus.RUNNING) return
        val left = state.remaining()
        if (left > EARLY_TOLERANCE_MILLIS) {
            Log.w(TAG, "Timer $id done ${left} ms early; set again")
            run(context, state, left)
            return
        }
        save(context, state.copy(status = TimerStatus.IDLE, totalMillis = 0L))
        // Says so with a "Missed timer" notification if Android won't let it ring (Android 12/12L with
        // exact alarms off: the timer's alarm was inexact).
        AlarmService.ring(context, Ringing.Timer(id))
    }

    /**
     * After a reboot (AlarmManager forgot the alarms, elapsed time restarted) or a clock change
     * (the wall-clock end times moved): set everything up again. A timer that ended while the
     * phone was off rings now if it's less than the "stop ringing after" time late.
     */
    fun restore(context: Context) {
        for (state in timers(context).value) {
            when (state.status) {
                TimerStatus.IDLE -> hideNotification(context, state.id)
                TimerStatus.PAUSED -> showNotification(context, state)
                TimerStatus.RUNNING -> if (state.bootCount == bootCount(context)) {
                    // Same boot: elapsed time is still right; only the wall-clock end may have moved.
                    // One that ended long ago without ringing (its alarm was lost, e.g. a force stop) is reset.
                    val overdue = SystemClock.elapsedRealtime() - state.endElapsed
                    val ringLateWindow = AppSettings.getInstance(context).autoStopMinutes.value * 60_000L
                    if (overdue >= ringLateWindow) {
                        MissedNotice.ring(context, Ringing.Timer(state.id), context.getString(R.string.missed_timer_lost))
                        reset(context, state.id)
                    } else {
                        run(context, state, state.remaining())
                    }
                } else {
                    val left = state.endWall - System.currentTimeMillis()
                    val ringLateWindow = AppSettings.getInstance(context).autoStopMinutes.value * 60_000L
                    when {
                        left > 0 -> run(context, state, left)
                        -left < ringLateWindow -> {
                            // endElapsed was on the old boot's clock: it ends now.
                            save(context, state.copy(bootCount = bootCount(context), endElapsed = SystemClock.elapsedRealtime()))
                            onDone(context, state.id)
                        }
                        else -> {
                            // As for an alarm: say so, rather than the timer silently being back at its set time.
                            MissedNotice.ring(context, Ringing.Timer(state.id), context.getString(R.string.missed_phone_off))
                            reset(context, state.id)
                        }
                    }
                }
            }
        }
    }

    private fun run(context: Context, state: TimerState, remaining: Long) {
        val nowElapsed = SystemClock.elapsedRealtime()
        val updated = state.copy(
            status = TimerStatus.RUNNING,
            endElapsed = nowElapsed + remaining,
            endWall = System.currentTimeMillis() + remaining,
            bootCount = bootCount(context),
            remainingMillis = 0L,
        )
        val alarmManager = context.getSystemService(AlarmManager::class.java)
        val done = action(context, TimerReceiver.ACTION_DONE, state.id)
        alarmManager.setExactOrInexact(AlarmManager.ELAPSED_REALTIME_WAKEUP, updated.endElapsed, done)
        save(context, updated)
    }

    private fun stopIfRinging(context: Context, id: Int) {
        if (isRinging(id)) AlarmScheduler.stopRinging(context)
    }

    private fun cancelAlarm(context: Context, id: Int) {
        context.getSystemService(AlarmManager::class.java).cancel(action(context, TimerReceiver.ACTION_DONE, id))
    }

    /** Puts [state] in place of the timer with its id (or adds it), saves, updates the notification. */
    @VisibleForTesting(otherwise = VisibleForTesting.PRIVATE)
    internal fun save(context: Context, state: TimerState) {
        load(context)
        val list = _timers.value
        store(context, if (list.any { it.id == state.id }) list.map { if (it.id == state.id) state else it } else list + state)
        if (state.status == TimerStatus.IDLE) hideNotification(context, state.id) else showNotification(context, state)
    }

    @Synchronized
    private fun store(context: Context, list: List<TimerState>) {
        _timers.value = list
        prefs(context).writeJsonList(KEY_TIMERS, list, TimerState::toJson)
    }

    /** Tests: read the state from storage again on next use (as after a process restart). */
    @VisibleForTesting
    @Synchronized
    internal fun resetForTests() {
        loaded = false
    }

    @Synchronized
    private fun load(context: Context) {
        if (loaded) return
        val p = prefs(context)
        _lastDuration.value = p.getLong(KEY_LAST_DURATION, TimerState().durationMillis)
        _timers.value = p.readJsonList(KEY_TIMERS, TimerState::fromJson) ?: migrateSingleTimer(context)
        loaded = true
    }

    /**
     * Version 3.0 had one timer, saved as single values. A running or paused one becomes
     * timer 1; its set time is kept for the keypad either way.
     */
    private fun migrateSingleTimer(context: Context): List<TimerState> {
        val p = prefs(context)
        val status = p.getString("status", null)?.let { s -> TimerStatus.entries.firstOrNull { it.name == s } }
            ?: return emptyList()
        val list = if (status == TimerStatus.IDLE) {
            emptyList()
        } else {
            listOf(
                TimerState(
                    id = 1,
                    status = status,
                    durationMillis = p.getLong(KEY_LAST_DURATION, TimerState().durationMillis),
                    totalMillis = p.getLong("total", 0L),
                    endElapsed = p.getLong("end_elapsed", 0L),
                    endWall = p.getLong("end_wall", 0L),
                    bootCount = p.getInt("boot_count", 0),
                    remainingMillis = p.getLong("remaining", 0L),
                ),
            )
        }
        p.edit {
            listOf("status", "total", "end_elapsed", "end_wall", "boot_count", "remaining").forEach(::remove)
            putString(KEY_TIMERS, JSONArray(list.map { it.toJson() }).toString())
            if (list.isNotEmpty()) putInt(KEY_LAST_ID, 1)
        }
        // The old timer's alarm and notification; restore() sets up timer 1's own.
        context.getSystemService(AlarmManager::class.java).cancel(
            PendingIntent.getBroadcast(
                context, 0,
                Intent(context, TimerReceiver::class.java).setAction(TimerReceiver.ACTION_DONE),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            ),
        )
        NotificationManagerCompat.from(context).cancel(OLD_NOTIFICATION_ID)
        return list
    }

    // --- Notifications ---

    /** "Eggs" (or "Timer") with a countdown in the status bar while running; "Eggs paused · 4:32" while paused. */
    private fun showNotification(context: Context, state: TimerState) {
        createNotificationChannel(context)
        val running = state.status == TimerStatus.RUNNING
        val name = state.label.ifBlank { context.getString(R.string.timer) }
        val builder = ongoingNotificationBuilder(context, CHANNEL_ID, R.drawable.ic_timer, openTabIntent(context, MainActivity.TAB_TIMER, 1))
            .setSortKey("%010d".format(state.id))
        if (running) {
            builder.setContentTitle(name)
                .setUsesChronometer(true)
                .setChronometerCountDown(true)
                .setWhen(state.endWall)
                .setShowWhen(true)
                .addAction(0, context.getString(R.string.pause), action(context, TimerReceiver.ACTION_PAUSE, state.id))
        } else {
            builder.setContentTitle(
                if (state.label.isBlank()) context.getString(R.string.timer_paused) else context.getString(R.string.named_timer_paused, state.label),
            )
                .setContentText(formatDuration(state.remainingMillis))
                .setShowWhen(false)
                .addAction(0, context.getString(R.string.resume), action(context, TimerReceiver.ACTION_RESUME, state.id))
        }
        builder.addAction(0, context.getString(R.string.add_minute), action(context, TimerReceiver.ACTION_ADD_MINUTE, state.id))
            .addAction(0, context.getString(R.string.reset), action(context, TimerReceiver.ACTION_RESET, state.id))
        notifyIfAllowed(context, NotificationTag.TIMER, state.id, builder.build())
    }

    private fun hideNotification(context: Context, id: Int) {
        cancelNotification(context, NotificationTag.TIMER, id)
    }

    fun createNotificationChannel(context: Context) =
        createSilentChannel(context, CHANNEL_ID, context.getString(R.string.timer), showBadge = false)

    /** A broadcast to [TimerReceiver] for one timer; the data URI keeps each timer's intents apart. */
    fun action(context: Context, action: String, id: Int): PendingIntent = PendingIntent.getBroadcast(
        context,
        id,
        Intent(context, TimerReceiver::class.java)
            .setAction(action)
            .setData("timer://$id".toUri())
            .putExtra(TimerReceiver.EXTRA_TIMER_ID, id),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    private fun prefs(context: Context) = deviceProtectedPrefs(context, "timer")

    const val CHANNEL_ID = "timer"
    const val EARLY_TOLERANCE_MILLIS = 1_000L
    private const val TAG = "Timer"
    /** Version 3.0's single timer's notification. */
    private const val OLD_NOTIFICATION_ID = 3000
    private const val KEY_TIMERS = "timers"
    private const val KEY_LAST_ID = "last_id"
    /** Also the old single timer's set time, so it carries over. */
    private const val KEY_LAST_DURATION = "duration"
}

/**
 * The timers with the closest first (Settings → Timer list → Closest first): ringing ones ([ringing]
 * ids), then running ones by time left, then paused ones by time left, then the rest by their set
 * time. Running ones go before paused ones even with more time left: they are the ones that will
 * ring. Equal ones keep the user's order. Running timers never pass each other, so the order
 * changes only when a timer is started, paused, reset, extended or rings.
 */
fun closestFirst(timers: List<TimerState>, ringing: Collection<Int>): List<TimerState> =
    timers.sortedWith(
        compareBy<TimerState> {
            when {
                it.id in ringing -> 0
                it.status == TimerStatus.RUNNING -> 1
                it.status == TimerStatus.PAUSED -> 2
                else -> 3
            }
        }.thenBy {
            when (it.status) {
                TimerStatus.RUNNING -> it.endElapsed
                TimerStatus.PAUSED -> it.remainingMillis
                TimerStatus.IDLE -> if (it.id in ringing) 0L else it.durationMillis
            }
        },
    )

/** "1:05:09", "5:09" or "0:09"; rounds up to whole seconds, so a running timer shows 0:00 only at the end. */
fun formatDuration(millis: Long): String {
    val totalSeconds = (millis.coerceAtLeast(0L) + 999L) / 1000L
    val h = totalSeconds / 3600
    val m = totalSeconds / 60 % 60
    val s = totalSeconds % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}
