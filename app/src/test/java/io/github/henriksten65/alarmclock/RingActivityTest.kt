package io.github.henriksten65.alarmclock

import android.app.Application
import android.content.Intent
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import io.github.henriksten65.alarmclock.ui.HOLD_TO_DISMISS_MILLIS
import org.junit.Assert.assertNull
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowToast

/** The full-screen ring screen: label, Dismiss, Snooze, Back while ringing, closing when the alarm stops. */
@RunWith(AndroidJUnit4::class)
class RingActivityTest {

    @get:Rule
    val compose = createEmptyComposeRule()

    private val context get() = TestSupport.context
    private val repo get() = TestSupport.repository

    @Before
    fun setUp() = TestSupport.resetAppState()

    private fun launch(alarmId: Int): ActivityScenario<RingActivity> =
        ActivityScenario.launch(Intent(context, RingActivity::class.java).putExtra(EXTRA_ALARM_ID, alarmId))

    private fun stoppedService() = shadowOf(context as Application).nextStoppedService?.component?.className

    private fun ActivityScenario<RingActivity>.isFinishing(): Boolean {
        var finishing = false
        if (state == Lifecycle.State.DESTROYED) return true
        onActivity { finishing = it.isFinishing }
        return finishing
    }

    @Test
    fun closesWhenNothingRingsAnyMore() {
        repo.upsert(Alarm(id = 1, hour = 7, minute = 0))
        TestSupport.setRingingAlarmId(null)
        assertTrue(launch(1).isFinishing())
    }

    /** "Time's up", and below it, as large as the clock, the [names] of the timers that ring. */
    private fun assertTimesUp(names: String) {
        compose.onNodeWithText("Time's up").assertExists()
        compose.onNodeWithText(names).assertExists()
    }

    @Test
    fun timersRingingTogetherAreNamedTogether() {
        val eggs = Timer.add(context, 60_000L, "Eggs")
        val tea = Timer.add(context, 60_000L, "Tea")
        TestSupport.setRinging(Ringing.Timer(tea), alsoTimers = listOf(eggs))
        launch(Ringing.Timer(tea).code)
        assertTimesUp("Eggs, Tea")
    }

    @Test
    fun showsTheAlarmsOwnSnoozeLength() {
        repo.upsert(Alarm(id = 1, hour = 7, minute = 0, snoozeMinutes = 20))
        TestSupport.settings.setSnoozeMinutes(5)
        TestSupport.setRingingAlarmId(1)
        launch(1)
        compose.onNodeWithText("Snooze 20 min").assertExists()
    }

    @Test
    fun showsTheLabelAndSnoozeLength() {
        repo.upsert(Alarm(id = 1, hour = 7, minute = 0, label = "Work"))
        TestSupport.settings.setSnoozeMinutes(5)
        launch(1)
        compose.onNodeWithText("Work").assertExists()
        compose.onNodeWithText("Snooze 5 min").assertExists()
    }

    @Test
    fun aTimerSaysTimesUpWithItsLabel() {
        Timer.add(context, 60_000L, "Eggs")
        TestSupport.timerDone(1)
        TestSupport.setRinging(Ringing.Timer(1))
        launch(Ringing.Timer(1).code)
        assertTimesUp("Eggs")
    }

    @Test
    fun aTimerWithoutLabelSaysTimesUpWithItsLength() {
        Timer.add(context, 90_000L)
        TestSupport.timerDone(1)
        TestSupport.setRinging(Ringing.Timer(1))
        launch(Ringing.Timer(1).code)
        assertTimesUp("1:30 timer")
    }

    @Test
    fun followsASecondTimerThatStartsRingingWhileItShows() {
        Timer.add(context, 60_000L, "Tea")
        Timer.add(context, 60_000L, "Eggs")
        TestSupport.timerDone(1)
        TestSupport.setRinging(Ringing.Timer(1))
        launch(Ringing.Timer(1).code)
        assertTimesUp("Tea")

        // Eggs ends too: the service rings it now, and this screen's +1 min is for Eggs.
        TestSupport.timerDone(2)
        TestSupport.setRinging(Ringing.Timer(2))
        assertTimesUp("Eggs")
        compose.onNodeWithText("+1 min").performScrollTo().performClick()
        assertEquals(TimerStatus.RUNNING, Timer.get(context, 2)!!.status)
        assertEquals(TimerStatus.IDLE, Timer.get(context, 1)!!.status)
    }

    @Test
    fun withoutALabelItSaysAlarm() {
        repo.upsert(Alarm(id = 1, hour = 7, minute = 0))
        launch(1)
        compose.onNodeWithText("Alarm").assertExists()
    }

    @Test
    fun dismissStopsRingingAndCloses() {
        repo.upsert(Alarm(id = 1, hour = 7, minute = 0))
        TestSupport.setRingingAlarmId(1)
        val scenario = launch(1)
        compose.onNodeWithText("Dismiss").performClick()
        assertEquals(AlarmService::class.java.name, stoppedService())
        assertTrue(scenario.isFinishing())
        assertFalse(repo.get(1)!!.isSnoozed())
    }

    @Test
    fun withHoldToDismissATapOnlyExplains() {
        repo.upsert(Alarm(id = 1, hour = 7, minute = 0))
        TestSupport.settings.setHoldToDismiss(true)
        TestSupport.setRingingAlarmId(1)
        val scenario = launch(1)
        compose.onNodeWithText("Dismiss").performClick()
        compose.waitForIdle()
        assertNull(stoppedService())
        assertFalse(scenario.isFinishing())
        assertEquals("Hold the button to stop the alarm", ShadowToast.getTextOfLatestToast())
    }

    @Test
    fun withHoldToDismissHoldingASecondStopsRinging() {
        repo.upsert(Alarm(id = 1, hour = 7, minute = 0))
        TestSupport.settings.setHoldToDismiss(true)
        TestSupport.setRingingAlarmId(1)
        val scenario = launch(1)
        compose.onNodeWithText("Dismiss").performTouchInput { longClick(durationMillis = HOLD_TO_DISMISS_MILLIS + 200L) }
        compose.waitForIdle()
        assertEquals(AlarmService::class.java.name, stoppedService())
        assertTrue(scenario.isFinishing())
    }

    @Test
    fun withHoldToDismissScreenReadersCanStillDismiss() {
        repo.upsert(Alarm(id = 1, hour = 7, minute = 0))
        TestSupport.settings.setHoldToDismiss(true)
        TestSupport.setRingingAlarmId(1)
        launch(1)
        compose.onNodeWithText("Dismiss").performSemanticsAction(SemanticsActions.OnClick)
        assertEquals(AlarmService::class.java.name, stoppedService())
    }

    @Test
    fun snoozeSnoozesAndCloses() {
        repo.upsert(Alarm(id = 1, hour = 7, minute = 0, enabled = false))
        TestSupport.setRingingAlarmId(1)
        val scenario = launch(1)
        compose.onNodeWithText("Snooze 10 min").performClick()
        assertTrue(repo.get(1)!!.isSnoozed())
        assertEquals(AlarmService::class.java.name, stoppedService())
        assertTrue(scenario.isFinishing())
    }

    @Test
    fun snoozeSaysWhenItRingsAgain() {
        repo.upsert(Alarm(id = 1, hour = 7, minute = 0))
        TestSupport.setRingingAlarmId(1)
        TestSupport.settings.setSnoozeMinutes(5)
        val before = System.currentTimeMillis() + 5 * 60_000L
        launch(1)
        val after = System.currentTimeMillis() + 5 * 60_000L
        // Either minute, should the clock pass a minute boundary meanwhile.
        val shown = listOf(before, after).map { "Rings again at " + formatTime(TestSupport.context, it) }.distinct()
        assertTrue(shown.any { compose.onAllNodesWithText(it, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() })
        compose.onNodeWithText("Snooze 5 min", useUnmergedTree = true).assertExists()
    }

    @Test
    fun backWhileRingingKeepsTheScreenAndExplains() {
        repo.upsert(Alarm(id = 1, hour = 7, minute = 0))
        TestSupport.setRingingAlarmId(1)
        val scenario = launch(1)
        scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        assertFalse(scenario.isFinishing())
        assertEquals("Tap Dismiss or Snooze to stop the alarm", ShadowToast.getTextOfLatestToast())
    }

    @Test
    fun backAfterTheAlarmStoppedCloses() {
        repo.upsert(Alarm(id = 1, hour = 7, minute = 0))
        val scenario = launch(1)
        scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        assertTrue(scenario.isFinishing())
    }

    @Test
    fun closesWhenTheAlarmStopsElsewhere() {
        // E.g. Dismiss in the notification, or the alarm stopping by itself.
        repo.upsert(Alarm(id = 1, hour = 7, minute = 0))
        TestSupport.setRingingAlarmId(1)
        val scenario = launch(1)
        context.sendBroadcast(Intent(AlarmService.ACTION_ALARM_STOPPED).setPackage(context.packageName))
        shadowOf(android.os.Looper.getMainLooper()).idle()
        assertTrue(scenario.isFinishing())
    }

    @Test
    fun showsOverTheLockScreen() {
        repo.upsert(Alarm(id = 1, hour = 7, minute = 0))
        launch(1).onActivity {
            assertTrue(shadowOf(it).turnScreenOn)
            assertTrue(shadowOf(it).showWhenLocked)
        }
    }
}
