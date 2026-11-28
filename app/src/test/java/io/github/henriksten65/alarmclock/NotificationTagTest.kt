package io.github.henriksten65.alarmclock

import android.app.Notification
import android.app.NotificationManager
import androidx.core.app.NotificationCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf

/** Notifications of different kinds never replace each other, however large the ids grow. */
@RunWith(AndroidJUnit4::class)
class NotificationTagTest {

    private val context get() = TestSupport.context
    private val manager get() = context.getSystemService(NotificationManager::class.java)

    @Before
    fun setUp() = TestSupport.resetAppState()

    private fun simple(title: String): Notification =
        NotificationCompat.Builder(context, Timer.CHANNEL_ID).setSmallIcon(R.drawable.ic_timer).setContentTitle(title).build()

    @Test
    fun aCountdownAndAMissedTimerWithTheOldCollidingNumbersBothShow() {
        // Before tags: 3000 + 1001 (countdown of timer 1001) == 4000 + 1 (missed timer 1).
        notifyIfAllowed(context, NotificationTag.TIMER, 1001, simple("Countdown"))
        notifyIfAllowed(context, NotificationTag.MISSED_TIMER, 1, simple("Missed"))
        notifyIfAllowed(context, NotificationTag.STOPWATCH, 0, simple("Stopwatch"))
        notifyIfAllowed(context, NotificationTag.TIMER, 2000, simple("Timer 2000"))
        assertEquals(4, manager.activeNotifications.size)
    }

    @Test
    fun anUpdateRemovesTheOldUntaggedNotificationsButNotTheRingingOne() {
        manager.notify(3001, simple("Old timer"))
        manager.notify(AlarmService.NOTIFICATION_ID, simple("Ringing"))
        restoreSchedules(context, catchUpMissed = true)
        assertEquals(listOf(AlarmService.NOTIFICATION_ID), manager.activeNotifications.map { it.id })
        assertEquals("Ringing", shadowOf(manager.activeNotifications.single().notification).contentTitle)
    }
}
