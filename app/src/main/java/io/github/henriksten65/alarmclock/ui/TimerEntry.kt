package io.github.henriksten65.alarmclock.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import io.github.henriksten65.alarmclock.KeypadLayout
import io.github.henriksten65.alarmclock.R
import io.github.henriksten65.alarmclock.TimerPreset
import io.github.henriksten65.alarmclock.formatDuration

/* Setting a timer: the keypad entry, its display and the preset chips. */

/** At most six digits, read as hhmmss from the right: "130" is 1 min 30 s. */
internal fun timerDigitsToMillis(digits: String): Long {
    val d = digits.takeLast(6).padStart(6, '0')
    val h = d.substring(0, 2).toLong()
    val m = d.substring(2, 4).toLong()
    val s = d.substring(4, 6).toLong()
    return ((h * 60 + m) * 60 + s) * 1000L
}

/** The digits that show [millis] on the keypad display: 5 min → "500". */
internal fun millisToTimerDigits(millis: Long): String {
    val total = millis / 1000
    return "%02d%02d%02d".format(total / 3600, total / 60 % 60, total % 60).trimStart('0')
}

/**
 * A timer's hours, minutes and seconds: typed as a whole, the digits fill in from the right
 * ("130" is 1 min 30 s); each part takes 0–99.
 */
internal val TIMER_RULES = TimePartRules(
    maxDigits = 6,
    split = { d -> d.padStart(6, '0').chunked(2) },
    join = { parts -> parts.joinToString("") { it.padStart(2, '0') }.trimStart('0') },
)

internal fun timerMillis(entry: TimeParts): Long =
    ((entry.value(0) * 60L + entry.value(1)) * 60 + entry.value(2)) * 1000L


@Composable
internal fun TimerEntry(
    initialMillis: Long,
    keypadLayout: KeypadLayout,
    initialLabel: String = "",
    confirmRes: Int = R.string.start,
    onConfirm: (millis: Long, label: String) -> Unit,
    // Only for a new timer: start one from a preset, or save what's typed as one.
    presets: List<TimerPreset> = emptyList(),
    onPreset: (TimerPreset) -> Unit = {},
    onLongPressPreset: (TimerPreset) -> Unit = {},
    onSavePreset: ((millis: Long, label: String) -> Unit)? = null,
) {
    // Shows the last time used (or the edited timer's); typing replaces it (like the typed alarm
    // time), and tapping the hours, minutes or seconds changes only that part.
    var entry by rememberSaveable(stateSaver = TimeParts.Saver) {
        mutableStateOf(TimeParts(TIMER_RULES.split(millisToTimerDigits(initialMillis))))
    }
    var label by rememberSaveable { mutableStateOf(initialLabel) }
    val millis = timerMillis(entry)

    fun type(key: String) { entry = entry.type(key, TIMER_RULES) }

    fun backspace() {
        // Backspace deletes the last digit, also while the whole time is selected.
        entry = entry.backspace(TIMER_RULES)
    }

    BoxWithConstraints(Modifier.fillMaxWidth().padding(16.dp)) {
        val wide = maxWidth > 560.dp
        val keySize = if (wide) 56.dp else 72.dp
        val labelField = @Composable {
            OutlinedTextField(
                value = label,
                onValueChange = { label = it },
                label = { Text(stringResource(R.string.label)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                modifier = Modifier.widthIn(max = 360.dp).fillMaxWidth(),
            )
        }
        val display = @Composable {
            TimerEntryDisplay(entry, onSelect = { entry = entry.select(it) })
        }
        val start = @Composable {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Button(
                    onClick = { onConfirm(millis, label) },
                    enabled = millis > 0,
                    modifier = Modifier.widthIn(min = 200.dp).height(56.dp),
                ) { Text(stringResource(confirmRes), style = MaterialTheme.typography.titleMedium) }
                if (onSavePreset != null) {
                    TextButton(
                        onClick = {
                            onSavePreset(millis, label)
                            // The next digits start a new time instead of adding to the saved one.
                            entry = entry.selectAll()
                        },
                        enabled = millis > 0,
                    ) {
                        Text(stringResource(R.string.save_preset))
                    }
                }
            }
        }
        val presetChips = @Composable { PresetChips(presets, onPreset, onLongPressPreset, Modifier.widthIn(max = 360.dp)) }
        val keypad = @Composable { Keypad(keySize, keypadLayout, ::type, ::backspace) }
        if (wide) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    presetChips()
                    labelField()
                    Spacer(Modifier.height(16.dp))
                    display()
                    Spacer(Modifier.height(24.dp))
                    start()
                }
                keypad()
            }
        } else {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                presetChips()
                labelField()
                Spacer(Modifier.height(16.dp))
                display()
                Spacer(Modifier.height(16.dp))
                keypad()
                Spacer(Modifier.height(16.dp))
                start()
            }
        }
    }
}

/**
 * "00h 05m 00s", digits large and units small; tapping a part selects it (see [TimePartsDisplay]).
 * A part with one digit typed shows it with a leading zero, as the value it is.
 */
@Composable
internal fun TimerEntryDisplay(entry: TimeParts, onSelect: (Int) -> Unit) {
    val units = listOf(stringResource(R.string.hours_unit), stringResource(R.string.minutes_unit), stringResource(R.string.seconds_unit))
    val unitSize = MaterialTheme.typography.titleLarge.fontSize
    val texts = entry.parts.mapIndexed { i, part ->
        buildAnnotatedString {
            append(part.padStart(2, '0'))
            withStyle(SpanStyle(fontSize = unitSize)) { append(units[i]) }
        }
    }
    TimePartsDisplay(
        texts = texts,
        entry = entry,
        partLabels = listOf(stringResource(R.string.change_hours), stringResource(R.string.change_minutes), stringResource(R.string.change_seconds)),
        onSelect = onSelect,
        style = MaterialTheme.typography.displayMedium,
        separator = " ",
    )
}

/** "Eggs · 7:00", or just "7:00" without a label. */
@Composable
internal fun presetText(preset: TimerPreset): String =
    if (preset.label.isBlank()) formatDuration(preset.durationMillis) else "${preset.label} · ${formatDuration(preset.durationMillis)}"

/** The presets as chips: a tap starts a timer, a long press offers to delete the preset. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PresetChips(
    presets: List<TimerPreset>,
    onPreset: (TimerPreset) -> Unit,
    onLongPress: (TimerPreset) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (presets.isEmpty()) return
    FlowRow(
        modifier.fillMaxWidth().padding(bottom = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        presets.forEach { preset ->
            Surface(
                shape = MaterialTheme.shapes.small,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                modifier = Modifier
                    .clip(MaterialTheme.shapes.small)
                    .combinedClickable(
                        onClickLabel = stringResource(R.string.start),
                        onLongClickLabel = stringResource(R.string.delete_preset),
                        onClick = { onPreset(preset) },
                        onLongClick = { onLongPress(preset) },
                    ),
            ) {
                Text(
                    presetText(preset),
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.heightIn(min = 48.dp).wrapContentHeight().padding(horizontal = 16.dp),
                )
            }
        }
    }
}
