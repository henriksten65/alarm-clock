package io.github.henriksten65.alarmclock.ui

import androidx.compose.ui.test.longClick
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.performTouchInput
import org.robolectric.shadows.ShadowToast
import io.github.henriksten65.alarmclock.TimerPresets
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.henriksten65.alarmclock.Alarm
import io.github.henriksten65.alarmclock.KeypadLayout
import io.github.henriksten65.alarmclock.Ringing
import io.github.henriksten65.alarmclock.PHONE_SCREEN
import io.github.henriksten65.alarmclock.TestSupport
import io.github.henriksten65.alarmclock.Timer
import io.github.henriksten65.alarmclock.TimerStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration

/** The Timer tab, driven like a user would. */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = PHONE_SCREEN)
class TimerScreenTest {

    @get:Rule
    val compose = createComposeRule()

    private val context get() = TestSupport.context

    @Before
    fun setUp() = TestSupport.resetAppState()

    private fun settle() {
        compose.mainClock.advanceTimeBy(300)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(300))
    }

    private fun showTabs() = compose.setContent {
        AlarmClockTheme {
            var tab by remember { mutableStateOf(Tab.ALARMS) }
            MainScreen(TestSupport.repository, TestSupport.settings, tab, onTabChange = { tab = it })
        }
    }

    private fun showTimer() = compose.setContent { AlarmClockTheme { TimerScreen() } }

    private fun assertEntry(vararg parts: String) = parts.forEach { compose.onNodeWithText(it).assertExists() }

    private fun tap(text: String) {
        compose.onNodeWithText(text).performClick()
        settle()
    }

    @Test
    fun settingsOpenFromTheTimerTab() {
        showTimer()
        compose.onNodeWithContentDescription("Settings").performClick()
        settle()
        compose.onNodeWithText("Appearance").assertExists()
    }

    @Test
    fun undoForADeletedAlarmSurvivesLookingAtAnotherTab() {
        val alarm = Alarm(id = 1, hour = 7, minute = 0, label = "Work")
        TestSupport.repository.upsert(alarm)
        showTabs()
        compose.onNodeWithContentDescription("Delete", substring = true).performClick()
        settle()
        tap("Timer")
        tap("Alarms")
        tap("Undo")
        assertEquals(alarm, TestSupport.repository.get(1))
    }

    @Test
    fun savingAPresetAndStartingATimerFromItsChip() {
        showTimer()
        compose.onNodeWithText("Label").performTextInput("Eggs")
        listOf("7", "0", "0").forEach { tap(it) }
        tap("Save as preset")
        assertEquals("Preset saved", ShadowToast.getTextOfLatestToast())
        compose.onNodeWithText("Eggs · 7:00").assertExists()
        // Typing after saving starts a new time.
        listOf("3", "0", "0").forEach { tap(it) }
        assertEntry("00h", "03m", "00s")

        tap("Eggs · 7:00")
        val timer = Timer.timers(context).value.single()
        assertEquals("Eggs", timer.label)
        assertEquals(7 * 60_000L, timer.durationMillis)
        // Now on the list, where the chip starts another one.
        tap("Eggs · 7:00")
        assertEquals(2, Timer.timers(context).value.size)
    }

    @Test
    fun longPressOnAPresetOffersToDeleteIt() {
        TimerPresets.add(context, 3 * 60_000L, "")
        showTimer()
        compose.onNodeWithText("3:00").performTouchInput { longClick() }
        settle()
        compose.onNodeWithText("Delete preset?").assertExists()
        tap("Delete")
        assertTrue(TimerPresets.presets(context).value.isEmpty())
        assertTrue("no timer was started", Timer.timers(context).value.isEmpty())
    }

    @Test
    fun tabsSwitchBetweenAlarmsAndTimer() {
        showTabs()
        compose.onNodeWithText("No alarms yet.\nTap + to add one.").assertExists()
        tap("Timer")
        compose.onNodeWithText("Start").assertExists()
        tap("Alarms")
        compose.onNodeWithText("No alarms yet.\nTap + to add one.").assertExists()
    }

    @Test
    fun showsTheLastDurationAndTypingReplacesIt() {
        showTimer()
        assertEntry("00h", "05m", "00s")
        tap("1"); tap("3"); tap("0")
        assertEntry("00h", "01m", "30s")
        compose.onNodeWithContentDescription("Delete digit").performClick()
        settle()
        assertEntry("00h", "00m", "13s")
        tap("00")
        assertEntry("00h", "13m", "00s")
    }

    @Test
    fun tappingAPartChangesOnlyThatPart() {
        showTimer()
        assertEntry("00h", "05m", "00s")
        tap("00s")
        tap("3"); tap("0")
        assertEntry("00h", "05m", "30s")
        tap("00h")
        tap("1") // one digit is 1 hour
        assertEntry("01h", "05m", "30s")
        tap("2") // two digits: then the minutes, which stay until typed over
        assertEntry("12h", "05m", "30s")
        tap("4"); tap("5")
        assertEntry("12h", "45m", "30s")
        tap("Start")
        assertEquals(((12 * 60 + 45) * 60 + 30) * 1000L, Timer.timers(context).value.single().durationMillis)
    }

    @Test
    fun calculatorLayoutPuts789OnTop() {
        val top = { key: String -> compose.onNodeWithText(key).getBoundsInRoot().top }
        showTimer() // the default layout
        assertTrue(top("7") < top("4"))
        assertTrue(top("4") < top("1"))
        assertTrue(top("1") < top("0"))
        tap("9"); tap("0")
        assertEntry("00h", "00m", "90s")
    }

    @Test
    fun phoneLayoutPuts123OnTop() {
        val top = { key: String -> compose.onNodeWithText(key).getBoundsInRoot().top }
        TestSupport.settings.setKeypadLayout(KeypadLayout.PHONE)
        showTimer()
        assertTrue(top("1") < top("4"))
        assertTrue(top("4") < top("7"))
        assertTrue(top("7") < top("0"))
    }

    @Test
    fun startIsOffForZero() {
        showTimer()
        repeat(3) { // "500" → "50" → "5" → ""
            compose.onNodeWithContentDescription("Delete digit").performClick()
            settle()
        }
        assertEntry("00h", "00m", "00s")
        compose.onNodeWithText("Start").assertIsNotEnabled()
    }

    private fun timers() = Timer.timers(context).value

    @Test
    fun editAStoppedTimer() {
        Timer.add(context, 5 * 60_000L, "Eggs")
        Timer.reset(context, 1)
        showTimer()
        compose.onNodeWithContentDescription("Edit Eggs timer").performClick()
        settle()
        compose.onNodeWithText("Edit timer").assertExists()
        assertEntry("00h", "05m", "00s")
        compose.onNode(hasSetTextAction() and hasText("Eggs")).performTextReplacement("Tea")
        tap("3"); tap("0"); tap("0")
        tap("Save")
        assertEquals(3 * 60_000L, timers().single().durationMillis)
        assertEquals("Tea", timers().single().label)
        assertEquals(TimerStatus.IDLE, timers().single().status)
        compose.onNodeWithText("3:00").assertExists()
    }

    @Test
    fun runningTimersHaveNoEditButton() {
        Timer.add(context, 5 * 60_000L, "Eggs")
        showTimer()
        compose.onNodeWithContentDescription("Edit Eggs timer").assertDoesNotExist()
        compose.onNodeWithText("Pause").performClick()
        settle()
        compose.onNodeWithContentDescription("Edit Eggs timer").performClick()
        settle()
        compose.onNodeWithContentDescription("Cancel").performClick()
        settle()
        compose.onNodeWithText("Edit timer").assertDoesNotExist()
        assertEquals(TimerStatus.PAUSED, timers().single().status)
    }

    @Test
    fun startPauseResumeResetOnTheTimersCard() {
        showTimer()
        compose.onNode(hasSetTextAction() and hasText("Label")).performTextInput("Eggs")
        tap("2"); tap("0")
        tap("Start")
        val timer = timers().single()
        assertEquals(TimerStatus.RUNNING, timer.status)
        assertEquals("Eggs", timer.label)
        assertEquals(20_000L, timer.durationMillis)
        compose.onNodeWithText("Eggs").assertExists()
        compose.onNodeWithText("0:20").assertExists()
        tap("Pause")
        compose.onNodeWithText("Paused").assertExists()
        tap("Resume")
        assertEquals(TimerStatus.RUNNING, timers().single().status)
        tap("+1 min")
        assertEquals(80_000L, timers().single().totalMillis)
        tap("Reset")
        // The timer stays, with its set time, ready to start again.
        assertEquals(TimerStatus.IDLE, timers().single().status)
        compose.onNodeWithText("0:20").assertExists()
        tap("Start")
        assertEquals(TimerStatus.RUNNING, timers().single().status)
    }

    @Test
    fun addASecondTimer() {
        Timer.add(context, 60_000L, "Tea")
        showTimer()
        compose.onNodeWithText("Tea").assertExists()
        compose.onNodeWithContentDescription("Add timer").performClick()
        settle()
        compose.onNodeWithText("New timer").assertExists()
        // The keypad shows the last time used.
        assertEntry("00h", "01m", "00s")
        compose.onNode(hasSetTextAction() and hasText("Label")).performTextInput("Eggs")
        tap("6"); tap("0"); tap("0")
        tap("Start")
        assertEquals(listOf("Tea", "Eggs"), timers().map { it.label })
        assertEquals(360_000L, timers()[1].durationMillis)
        compose.onNodeWithText("Tea").assertExists()
        compose.onNodeWithText("Eggs").assertExists()
    }

    @Test
    fun cancellingANewTimerGoesBackToTheList() {
        Timer.add(context, 60_000L, "Tea")
        showTimer()
        compose.onNodeWithContentDescription("Add timer").performClick()
        settle()
        compose.onNodeWithContentDescription("Cancel").performClick()
        settle()
        compose.onNodeWithText("Tea").assertExists()
        assertEquals(1, timers().size)
    }

    @Test
    fun deleteATimer() {
        Timer.add(context, 60_000L, "Tea")
        Timer.add(context, 300_000L)
        showTimer()
        compose.onNodeWithContentDescription("Delete Tea timer").performClick()
        settle()
        assertEquals(listOf(2), timers().map { it.id })
        // A timer without a label is named by its set time.
        compose.onNodeWithContentDescription("Delete 5:00 timer").performClick()
        settle()
        assertTrue(timers().isEmpty())
        // No timers left: straight to the keypad.
        compose.onNodeWithText("Start").assertExists()
    }

    @Test
    fun ringingTimerShowsTimesUpAndStop() {
        Timer.add(context, 60_000L, "Eggs")
        Timer.onDone(context, 1)
        TestSupport.setRinging(Ringing.Timer(1))
        showTimer()
        compose.onNodeWithText("Time's up").assertExists()
        compose.onNodeWithText("Stop").assertExists()
        TestSupport.setRingingAlarmId(null)
    }

    private fun labelsOnScreen(vararg labels: String) =
        labels.map { compose.onNodeWithText(it).getBoundsInRoot().top }.let { tops -> assertEquals(tops.sorted(), tops) }

    @Test
    fun moveATimerWithTheScreenReaderActions() {
        Timer.add(context, 60_000L, "Tea")
        Timer.add(context, 300_000L, "Eggs")
        showTimer()
        val actions = compose.onNodeWithContentDescription("Move Tea timer").fetchSemanticsNode().config[SemanticsActions.CustomActions]
        assertEquals(listOf("Move down"), actions.map { it.label })
        compose.runOnUiThread { actions.single().action() }
        settle()
        assertEquals(listOf("Eggs", "Tea"), timers().map { it.label })
        labelsOnScreen("Eggs", "Tea")
    }

    @Test
    fun dragATimerDownByItsHandle() {
        Timer.add(context, 60_000L, "Tea")
        Timer.add(context, 300_000L, "Eggs")
        Timer.add(context, 600_000L, "Rice")
        showTimer()
        val cardHeight = compose.onNodeWithText("Eggs").getBoundsInRoot().top - compose.onNodeWithText("Tea").getBoundsInRoot().top
        compose.onNodeWithContentDescription("Move Tea timer").performTouchInput {
            down(center)
            // Past the middle of Eggs (after the touch slop), not of Rice.
            moveBy(Offset(0f, cardHeight.toPx() * 0.7f), delayMillis = 50)
            moveBy(Offset(0f, cardHeight.toPx() * 0.6f), delayMillis = 50)
            up()
        }
        settle()
        assertEquals(listOf("Eggs", "Tea", "Rice"), timers().map { it.label })
        labelsOnScreen("Eggs", "Tea", "Rice")
    }

    @Test
    fun closestFirstSortsTheListAndHidesTheHandles() {
        Timer.add(context, 600_000L, "Rice")
        Timer.add(context, 60_000L, "Tea")
        Timer.add(context, 300_000L, "Eggs")
        Timer.pause(context, 2)
        TestSupport.settings.setTimersClosestFirst(true)
        showTimer()
        settle()
        // Running ones by time left, then the paused one.
        labelsOnScreen("Eggs", "Rice", "Tea")
        compose.onNodeWithContentDescription("Move Tea timer").assertDoesNotExist()
        // The order of their own is kept for when it's switched off.
        assertEquals(listOf("Rice", "Tea", "Eggs"), timers().map { it.label })
        TestSupport.settings.setTimersClosestFirst(false)
        settle()
        labelsOnScreen("Rice", "Tea", "Eggs")
        compose.onNodeWithContentDescription("Move Tea timer").assertExists()
    }

    @Test
    fun aSingleTimerHasNoHandle() {
        Timer.add(context, 60_000L, "Tea")
        showTimer()
        compose.onNodeWithContentDescription("Move Tea timer").assertDoesNotExist()
    }
}
