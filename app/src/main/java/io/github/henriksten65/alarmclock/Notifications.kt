package io.github.henriksten65.alarmclock

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.net.toUri

/**
 * The kinds of notifications. Each is posted with its tag and the alarm/timer id as the number, so
 * kinds can't collide however large the ids grow (they did with number ranges: 3000 + timer 1001 was
 * the 4000 + 1 of "Missed timer 1"). Only the ringing notification has a plain number
 * (startForeground takes no tag).
 */
internal object NotificationTag {
    const val MISSED_ALARM = "missed_alarm"
    const val MISSED_TIMER = "missed_timer"
    const val UPCOMING = "upcoming"
    const val TIMER = "timer"
    const val STOPWATCH = "stopwatch"
    const val SOUND_RESET = "sound_reset"
}

/**
 * Creates all the app's notification channels (safe to call repeatedly; also renames them after
 * a language change).
 */
fun createNotificationChannels(context: Context) {
    val ringing = NotificationChannelCompat.Builder(AlarmService.CHANNEL_ID, NotificationManagerCompat.IMPORTANCE_HIGH)
        .setName(context.getString(R.string.channel_name))
        .setSound(null, null) // The service plays the sound itself.
        .setVibrationEnabled(false)
        .build()
    val missed = NotificationChannelCompat.Builder(MissedNotice.CHANNEL_ID, NotificationManagerCompat.IMPORTANCE_DEFAULT)
        .setName(context.getString(R.string.missed_channel_name))
        .build()
    NotificationManagerCompat.from(context).createNotificationChannelsCompat(listOf(ringing, missed))
    UpcomingAlarm.createNotificationChannel(context)
    Timer.createNotificationChannel(context)
    Stopwatch.createNotificationChannel(context)
}

/** Posts [notification]; does nothing when notifications are off (the app already shows a banner about that). */
internal fun notifyIfAllowed(context: Context, tag: String, id: Int, notification: Notification) {
    try {
        NotificationManagerCompat.from(context).notify(tag, id, notification)
    } catch (e: SecurityException) {
        // Notifications are off.
    }
}

internal fun cancelNotification(context: Context, tag: String, id: Int) =
    NotificationManagerCompat.from(context).cancel(tag, id)

/**
 * Versions up to 3.13 posted notifications without a tag (numbers 1000–5999); after an update they
 * would stay next to the new tagged ones. Removes them; the ringing notification (no tag) stays.
 */
internal fun cancelUntaggedNotifications(context: Context, ringingId: Int) {
    val manager = context.getSystemService(NotificationManager::class.java)
    manager.activeNotifications.filter { it.tag == null && it.id != ringingId }.forEach { manager.cancel(it.id) }
}

/**
 * A channel with default importance, so the icon shows in the status bar (Android hides the
 * icons of low-importance "silent" notifications there), but without sound or vibration.
 */
internal fun createSilentChannel(context: Context, id: String, name: String, showBadge: Boolean = true) {
    val channel = NotificationChannelCompat.Builder(id, NotificationManagerCompat.IMPORTANCE_DEFAULT)
        .setName(name)
        .setSound(null, null)
        .setVibrationEnabled(false)
        .setShowBadge(showBadge)
        .build()
    NotificationManagerCompat.from(context).createNotificationChannel(channel)
}

/** The base of the timer and stopwatch notifications: ongoing, silent, public on the lock screen. */
internal fun ongoingNotificationBuilder(
    context: Context,
    channelId: String,
    icon: Int,
    contentIntent: PendingIntent,
): NotificationCompat.Builder = NotificationCompat.Builder(context, channelId)
    .setSmallIcon(icon)
    .setCategory(NotificationCompat.CATEGORY_STOPWATCH)
    .setPriority(NotificationCompat.PRIORITY_DEFAULT)
    .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
    .setOngoing(true)
    .setOnlyAlertOnce(true)
    .setSilent(true)
    .setContentIntent(contentIntent)

/** Opens the app on whatever it shows (the alarms, unless it's open on another tab). */
internal fun openAppIntent(context: Context, requestCode: Int = 0): PendingIntent = PendingIntent.getActivity(
    context,
    requestCode,
    Intent(context, MainActivity::class.java),
    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
)

/**
 * Opens the app on [tab] ([MainActivity.TAB_TIMER] or [MainActivity.TAB_STOPWATCH]). Extras don't tell
 * PendingIntents apart, so the data URI does: without it, [openAppIntent] for alarm 1 or 2 (same
 * request code) replaced the tab, and the other way round.
 */
internal fun openTabIntent(context: Context, tab: String, requestCode: Int): PendingIntent = PendingIntent.getActivity(
    context,
    requestCode,
    Intent(context, MainActivity::class.java)
        .setData("tab://$tab".toUri())
        .putExtra(MainActivity.EXTRA_TAB, tab)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
)

/** An exact wake-up alarm, or, when exact alarms aren't allowed, one that may be a few minutes late. */
internal fun AlarmManager.setExactOrInexact(type: Int, triggerAt: Long, operation: PendingIntent) {
    try {
        setExactAndAllowWhileIdle(type, triggerAt, operation)
    } catch (e: SecurityException) {
        setAndAllowWhileIdle(type, triggerAt, operation)
    }
}

/** Changes on every reboot, when [android.os.SystemClock.elapsedRealtime] starts again from 0. */
internal fun bootCount(context: Context): Int =
    Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, 0)

/** "06:15 · Work": the parts that aren't blank, joined with [separator]. */
fun joinNonBlank(vararg parts: String, separator: String = " · "): String =
    parts.filter { it.isNotBlank() }.joinToString(separator)
