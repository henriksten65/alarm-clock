package io.github.henriksten65.alarmclock.ui

import android.text.format.DateFormat
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.focusable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.utf16CodePoint
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.unit.dp
import io.github.henriksten65.alarmclock.KeypadLayout
import io.github.henriksten65.alarmclock.R

/**
 * Time entry by typing digits on the app's keypad: "630" → 6:30, "1845" → 18:45.
 * The last two digits are the minutes. Tapping the hour or the minutes changes only that part
 * (see [TimeParts]). On 12-hour devices an AM/PM switch picks the half of the day for hours 1–12;
 * hours 0 and 13–23 are taken as 24-hour times. With [force24Hour] (a user setting) typed digits
 * are always a 24-hour time and there is no AM/PM switch.
 *
 * The keypad follows [keypadLayout] (7 8 9 or 1 2 3 at the top); a hardware keyboard works too:
 * digits, Backspace, Enter, and ← → to move between the hour and the minutes.
 */
@Composable
fun KeyboardTimeDialog(
    initialHour: Int,
    initialMinute: Int,
    force24Hour: Boolean,
    keypadLayout: KeypadLayout = KeypadLayout.CALCULATOR,
    onDismiss: () -> Unit,
    onConfirm: (hour: Int, minute: Int) -> Unit,
) {
    val context = LocalContext.current
    val is24Hour = remember(force24Hour) { force24Hour || DateFormat.is24HourFormat(context) }
    val rules = remember { alarmRules() }

    // Starts with the whole time selected so the first digit typed replaces it.
    // Saveable, so typed digits survive rotating the phone.
    var entry by rememberSaveable(stateSaver = TimeParts.Saver) {
        val shownHour = if (is24Hour) initialHour else (initialHour % 12).let { if (it == 0) 12 else it }
        mutableStateOf(TimeParts(listOf("$shownHour", "%02d".format(initialMinute))))
    }
    var pm by rememberSaveable { mutableStateOf(initialHour >= 12) }

    val result = alarmTime(entry, is24Hour, pm)
    val confirm = { result?.let { (h, m) -> onConfirm(h, m) } }
    fun typeKey(key: String) { entry = entry.type(key, rules) }
    fun backspace() { entry = entry.backspace(rules) }
    fun move(by: Int) { entry = entry.select(((entry.active ?: if (by > 0) -1 else 2) + by).coerceIn(0, 1)) }

    // In a short window (landscape) the keypad goes beside the time and the title is left
    // out, so nothing needs scrolling.
    val keypadBeside = isShortWindow()

    val focusRequester = remember { FocusRequester() }
    AlertDialog(
        onDismissRequest = onDismiss,
        // Wider than the platform's dialog default, so the time fits next to the keypad.
        properties = DialogProperties(usePlatformDefaultWidth = !keypadBeside),
        modifier = if (keypadBeside) Modifier.padding(horizontal = 24.dp).widthIn(max = 520.dp) else Modifier,
        title = if (keypadBeside) null else { { Text(stringResource(R.string.enter_time)) } },
        text = {
            // In the dialog's own composition (its window), so the time below is already
            // attached when focus is requested; from outside the dialog that isn't guaranteed.
            val keyboard = LocalSoftwareKeyboardController.current
            LaunchedEffect(Unit) {
                focusRequester.requestFocus()
                keyboard?.hide()
            }
            val invalid = !entry.isEmpty() && result == null
            val hint = stringResource(if (invalid) R.string.invalid_time else R.string.type_time_hint)
            val display = @Composable {
                TimePartsDisplay(
                    texts = listOf(
                        AnnotatedString(entry.parts[0].ifEmpty { "0" }),
                        AnnotatedString(entry.parts[1].padStart(2, '0')),
                    ),
                    entry = entry,
                    partLabels = listOf(stringResource(R.string.change_hours), stringResource(R.string.change_minutes)),
                    onSelect = { entry = entry.select(it) },
                    separator = ":",
                    style = if (keypadBeside) MaterialTheme.typography.displaySmall else MaterialTheme.typography.displayMedium,
                    color = when {
                        invalid -> MaterialTheme.colorScheme.error
                        entry.isEmpty() -> MaterialTheme.colorScheme.onSurfaceVariant
                        else -> MaterialTheme.colorScheme.onSurface
                    },
                    modifier = Modifier
                        .focusRequester(focusRequester)
                        .onPreviewKeyEvent { event -> hardwareKey(event, ::typeKey, ::backspace, ::move) { confirm() } }
                        .focusable(),
                )
                Text(
                    hint,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (invalid) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
                if (!is24Hour) {
                    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                        listOf(false to R.string.am, true to R.string.pm).forEachIndexed { index, (isPm, labelRes) ->
                            SegmentedButton(
                                selected = pm == isPm,
                                onClick = { pm = isPm },
                                shape = SegmentedButtonDefaults.itemShape(index, 2),
                            ) { Text(stringResource(labelRes)) }
                        }
                    }
                }
            }
            // The same key size as on the Timer tab, smaller only when the dialog is too narrow for it.
            val keypad = @Composable { keySize: Dp ->
                BoxWithConstraints(contentAlignment = Alignment.Center) {
                    val spacing = 16.dp
                    val fitting = ((maxWidth - spacing * 2) / 3).coerceAtMost(keySize)
                    Keypad(fitting, keypadLayout, ::typeKey, ::backspace, spacing = spacing, keyColor = MaterialTheme.colorScheme.secondaryContainer)
                }
            }
            if (keypadBeside) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(24.dp, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.weight(1f),
                    ) { display() }
                    keypad(48.dp) // Any bigger and the bottom row is cut off in a phone in landscape.
                }
            } else {
                // Scrolls when it still doesn't fit (large text).
                Column(
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                ) {
                    display()
                    keypad(72.dp)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { confirm() }, enabled = result != null) { Text(stringResource(R.string.ok)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        },
    )
}

/**
 * An alarm time's parts: typed as a whole, the last two digits are the minutes and 1–2 digits
 * are a whole hour; an hour starting with 3–9 can't take a second digit.
 */
internal fun alarmRules() = TimePartRules(
    maxDigits = 4,
    split = { d -> if (d.length <= 2) listOf(d, "") else listOf(d.dropLast(2), d.takeLast(2)) },
    backspaceClearsSelection = true,
    fullAfter = { part, digit -> part == 0 && digit >= '3' },
)

/** Digits, Backspace, Enter and ← → from a hardware keyboard, for the time next to the app's keypad. */
private fun hardwareKey(
    event: KeyEvent,
    onDigit: (String) -> Unit,
    onBackspace: () -> Unit,
    onMove: (Int) -> Unit,
    onEnter: () -> Unit,
): Boolean {
    val char = event.utf16CodePoint.toChar()
    val handled = char.isDigit() || event.key in listOf(Key.Backspace, Key.Enter, Key.NumPadEnter, Key.DirectionLeft, Key.DirectionRight)
    if (handled && event.type == KeyEventType.KeyDown) {
        when {
            char.isDigit() -> onDigit(char.toString())
            event.key == Key.Backspace -> onBackspace()
            event.key == Key.DirectionLeft -> onMove(-1)
            event.key == Key.DirectionRight -> onMove(1)
            else -> onEnter()
        }
    }
    return handled
}

/** The typed hour and minutes as (hour 0–23, minute), or null if they aren't a valid time. */
internal fun alarmTime(entry: TimeParts, is24Hour: Boolean, pm: Boolean): Pair<Int, Int>? {
    if (entry.isEmpty()) return null
    val minute = entry.value(1)
    if (minute > 59) return null
    return toDayHour(entry.value(0), is24Hour, pm)?.let { it to minute }
}

/** Turns up to 4 digits typed as a whole time into (hour 0–23, minute), or null if they aren't a valid time. */
internal fun parseDigits(digits: String, is24Hour: Boolean, pm: Boolean): Pair<Int, Int>? =
    alarmTime(TimeParts(alarmRules().split(digits)), is24Hour, pm)

private fun toDayHour(hour: Int, is24Hour: Boolean, pm: Boolean): Int? = when {
    hour > 23 -> null
    is24Hour || hour == 0 || hour > 12 -> hour
    else -> (hour % 12) + if (pm) 12 else 0
}
