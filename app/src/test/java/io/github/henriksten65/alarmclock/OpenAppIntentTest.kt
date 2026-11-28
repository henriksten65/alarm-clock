package io.github.henriksten65.alarmclock

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf

/** The notifications' "open the app" PendingIntents mustn't replace each other. */
@RunWith(AndroidJUnit4::class)
class OpenAppIntentTest {

    private val context get() = TestSupport.context

    @Before
    fun setUp() = TestSupport.resetAppState()

    @Test
    fun alarmShowIntentsDoNotReplaceTheTabIntents() {
        val timer = openTabIntent(context, MainActivity.TAB_TIMER, 1)
        val stopwatch = openTabIntent(context, MainActivity.TAB_STOPWATCH, 2)
        // Scheduling alarms 1 and 2 creates their "next alarm" intents with the same request codes.
        val alarm1 = openAppIntent(context, 1)
        openAppIntent(context, 2)

        assertEquals(MainActivity.TAB_TIMER, shadowOf(timer).savedIntent.getStringExtra(MainActivity.EXTRA_TAB))
        assertEquals(MainActivity.TAB_STOPWATCH, shadowOf(stopwatch).savedIntent.getStringExtra(MainActivity.EXTRA_TAB))
        assertEquals(null, shadowOf(alarm1).savedIntent.getStringExtra(MainActivity.EXTRA_TAB))
    }
}
