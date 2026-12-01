package io.github.henriksten65.alarmclock.ui

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.henriksten65.alarmclock.KeypadLayout
import io.github.henriksten65.alarmclock.PHONE_SCREEN
import io.github.henriksten65.alarmclock.TestSupport
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * Typing a time on the app's keypad: "630" shown as 6:30, OK only for valid times, AM/PM on 12-hour
 * phones, and tapping the hour or the minutes to change only that part.
 */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = PHONE_SCREEN)
class KeyboardTimeDialogTest {

    @get:Rule
    val compose = createComposeRule()

    private var confirmed: Pair<Int, Int>? = null
    private var dismissed = false

    @Before
    fun setUp() = TestSupport.resetAppState()

    private fun show(hour: Int, minute: Int, force24Hour: Boolean, keypadLayout: KeypadLayout = KeypadLayout.CALCULATOR) = compose.setContent {
        KeyboardTimeDialog(
            initialHour = hour,
            initialMinute = minute,
            force24Hour = force24Hour,
            keypadLayout = keypadLayout,
            onDismiss = { dismissed = true },
            onConfirm = { h, m -> confirmed = h to m },
        )
    }

    /** A keypad key, not a part of the time that shows the same digits (those have a click label). */
    private val isKey = SemanticsMatcher("a keypad key") { it.config.getOrNull(SemanticsActions.OnClick)?.label == null }

    private fun hasClickLabel(label: String) =
        SemanticsMatcher("click label $label") { it.config.getOrNull(SemanticsActions.OnClick)?.label == label }

    private fun type(vararg keys: String) = keys.forEach { compose.onNode(hasText(it) and isKey).performClick() }
    private fun backspace() = compose.onNodeWithContentDescription("Delete digit").performClick()
    private fun hour(text: String) = compose.onNode(hasText(text) and hasClickLabel("Change hours"))
    private fun minutes(text: String) = compose.onNode(hasText(text) and hasClickLabel("Change minutes"))
    private fun assertTime(h: String, m: String) {
        hour(h).assertExists()
        minutes(m).assertExists()
    }
    private fun ok() = compose.onNodeWithText("OK").performClick()

    @Test
    fun startsWithTheCurrentTimeSelectedSoTypingReplacesIt() {
        TestSupport.use24HourClock(true)
        show(7, 30, force24Hour = false)
        assertTime("7", "30")

        type("1", "8", "4", "5", "9") // replaces the selected 7:30; the 5th digit is ignored
        assertTime("18", "45")
        ok()
        assertEquals(18 to 45, confirmed)
    }

    @Test
    fun invalidTimeDisablesOk() {
        show(7, 30, force24Hour = true)
        type("6", "7", "5")
        assertTime("6", "75")
        compose.onNodeWithText("Not a valid time").assertExists()
        compose.onNodeWithText("OK").assertIsNotEnabled()

        minutes("75").performClick()
        type("1", "5")
        compose.onNodeWithText("OK").assertIsEnabled().performClick()
        assertEquals(6 to 15, confirmed)
    }

    @Test
    fun backspaceAndTheDoubleZeroKey() {
        show(7, 30, force24Hour = true)
        type("1", "8", "4", "5")
        backspace()
        assertTime("1", "84") // "184" isn't valid: 84 minutes
        compose.onNodeWithText("OK").assertIsNotEnabled()
        type("00") // only one more digit fits
        assertTime("18", "40")
        ok()
        assertEquals(18 to 40, confirmed)
    }

    @Test
    fun oneDigitIsAWholeHour() {
        show(7, 30, force24Hour = true)
        type("9")
        assertTime("9", "00")
        ok()
        assertEquals(9 to 0, confirmed)
    }

    @Test
    fun tappingTheMinutesChangesOnlyTheMinutes() {
        show(7, 30, force24Hour = true)
        minutes("30").performClick()
        type("4", "5")
        assertTime("7", "45")
        ok()
        assertEquals(7 to 45, confirmed)
    }

    @Test
    fun tappingTheHourChangesOnlyTheHour() {
        show(7, 30, force24Hour = true)
        hour("7").performClick()
        type("1", "9") // two digits: the minutes are selected next, but stay as they were
        assertTime("19", "30")
        ok()
        assertEquals(19 to 30, confirmed)
    }

    @Test
    fun anHourFrom3To9MovesOnToTheMinutes() {
        show(7, 30, force24Hour = true)
        hour("7").performClick()
        type("8", "1", "5") // "8" can't take a second digit, so "15" goes into the minutes
        assertTime("8", "15")
        ok()
        assertEquals(8 to 15, confirmed)
    }

    @Test
    fun backspaceInAnEmptyPartGoesOnInThePartBefore() {
        show(7, 30, force24Hour = true)
        minutes("30").performClick()
        backspace() // clears the selected minutes
        assertTime("7", "00")
        backspace() // to the hour
        backspace() // deletes the 7
        type("9")
        assertTime("9", "00")
        ok()
        assertEquals(9 to 0, confirmed)
    }

    @Test
    fun twelveHourPhoneShowsAmPm() {
        TestSupport.use24HourClock(false)
        show(18, 30, force24Hour = false)
        assertTime("6", "30") // shown on the 12-hour clock
        compose.onNodeWithText("PM").assertIsSelected()

        type("7", "1", "5")
        compose.onNodeWithText("AM").performClick()
        ok()
        assertEquals(7 to 15, confirmed)
    }

    @Test
    fun twelveHourPhoneChangingOnlyTheMinutesKeepsPm() {
        TestSupport.use24HourClock(false)
        show(18, 30, force24Hour = false)
        minutes("30").performClick()
        type("4", "5")
        ok()
        assertEquals(18 to 45, confirmed)
    }

    @Test
    fun twentyFourHourSettingHidesAmPmOnATwelveHourPhone() {
        TestSupport.use24HourClock(false)
        show(18, 30, force24Hour = true)
        assertTime("18", "30")
        compose.onNodeWithText("PM").assertDoesNotExist()
    }

    @Test
    fun calculatorLayoutPuts789OnTop() {
        show(7, 30, force24Hour = true, keypadLayout = KeypadLayout.CALCULATOR)
        val top = { key: String -> compose.onNode(hasText(key) and isKey).getBoundsInRoot().top }
        assertTrue(top("7") < top("4"))
        assertTrue(top("4") < top("1"))
        assertTrue(top("1") < top("0"))
    }

    @Test
    fun phoneLayoutPuts123OnTop() {
        show(7, 30, force24Hour = true, keypadLayout = KeypadLayout.PHONE)
        val top = { key: String -> compose.onNode(hasText(key) and isKey).getBoundsInRoot().top }
        assertTrue(top("1") < top("4"))
        assertTrue(top("4") < top("7"))
        assertTrue(top("7") < top("0"))
        type("6", "3", "0")
        assertTime("6", "30")
    }

    @Test
    fun backspaceClearsTheSelectedTime() {
        show(7, 30, force24Hour = true)
        backspace()
        compose.onNodeWithText("OK").assertIsNotEnabled()
        type("6")
        ok()
        assertEquals(6 to 0, confirmed)
    }

    @Test
    fun cancel() {
        show(7, 30, force24Hour = true)
        compose.onNodeWithText("Cancel").performClick()
        assertEquals(true, dismissed)
        assertNull(confirmed)
    }
}
