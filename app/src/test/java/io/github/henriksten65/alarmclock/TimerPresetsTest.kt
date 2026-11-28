package io.github.henriksten65.alarmclock

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** [TimerPresets]: saving, de-duplicating, limiting, deleting and starting presets. */
@RunWith(AndroidJUnit4::class)
class TimerPresetsTest {

    private val context get() = TestSupport.context
    private fun presets() = TimerPresets.presets(context).value
    private val minute = 60_000L

    @Before
    fun setUp() = TestSupport.resetAppState()

    @Test
    fun savedPresetsSurviveARestartInOrder() {
        assertTrue(TimerPresets.add(context, 7 * minute, " Eggs "))
        assertTrue(TimerPresets.add(context, 3 * minute, ""))
        TestSupport.restartProcess()
        assertEquals(listOf("Eggs" to 7 * minute, "" to 3 * minute), presets().map { it.label to it.durationMillis })
    }

    @Test
    fun theSamePresetIsSavedOnce() {
        assertTrue(TimerPresets.add(context, 7 * minute, "Eggs"))
        assertFalse(TimerPresets.add(context, 7 * minute, "Eggs "))
        assertTrue("another label is another preset", TimerPresets.add(context, 7 * minute, "Tea"))
        assertEquals(2, presets().size)
    }

    @Test
    fun atMostMaxPresets() {
        repeat(TimerPresets.MAX) { assertTrue(TimerPresets.add(context, (it + 1) * minute, "")) }
        assertFalse(TimerPresets.add(context, 99 * minute, ""))
        assertEquals(TimerPresets.MAX, presets().size)
    }

    @Test
    fun deletingKeepsTheOthersAndIdsAreNotReusedWhileOthersExist() {
        TimerPresets.add(context, minute, "A")
        TimerPresets.add(context, 2 * minute, "B")
        TimerPresets.delete(context, presets().first().id)
        assertEquals(listOf("B"), presets().map { it.label })
        TimerPresets.add(context, 3 * minute, "C")
        assertEquals(presets().map { it.id }.toSet().size, presets().size)
    }

    @Test
    fun startingAPresetStartsATimerWithItsTimeAndLabel() {
        TimerPresets.add(context, 7 * minute, "Eggs")
        val id = TimerPresets.start(context, presets().single())
        val timer = Timer.get(context, id)!!
        assertEquals(TimerStatus.RUNNING, timer.status)
        assertEquals(7 * minute, timer.durationMillis)
        assertEquals("Eggs", timer.label)
    }

    @Test
    fun presetsAreBackedUp() {
        val rules = context.resources.getXml(R.xml.data_extraction_rules)
        val paths = generateSequence { if (rules.next() == org.xmlpull.v1.XmlPullParser.END_DOCUMENT) null else rules }
            .mapNotNull { it.getAttributeValue(null, "path") }.toSet()
        assertEquals(setOf("alarms.xml", "settings.xml", "${TimerPresets.PREFS_NAME}.xml"), paths)
    }
}
