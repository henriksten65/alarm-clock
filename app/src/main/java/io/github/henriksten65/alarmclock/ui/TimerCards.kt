package io.github.henriksten65.alarmclock.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import io.github.henriksten65.alarmclock.AlarmScheduler
import io.github.henriksten65.alarmclock.R
import io.github.henriksten65.alarmclock.Timer
import io.github.henriksten65.alarmclock.TimerPreset
import io.github.henriksten65.alarmclock.TimerState
import io.github.henriksten65.alarmclock.TimerStatus
import io.github.henriksten65.alarmclock.formatDuration

/* The Timer tab's list: timer cards and the label dialog. */

@Composable
internal fun TimerList(
    timers: List<TimerState>,
    ringingTimerIds: List<Int>,
    onRename: (Int) -> Unit,
    onEdit: (Int) -> Unit,
    presets: List<TimerPreset>,
    onPreset: (TimerPreset) -> Unit,
    onLongPressPreset: (TimerPreset) -> Unit,
) {
    val context = LocalContext.current
    // One clock for all cards, ticking while any timer runs.
    val nowElapsed = rememberElapsedNow(ticking = timers.any { it.status == TimerStatus.RUNNING }, intervalMillis = 100)
    Column(
        Modifier
            .widthIn(max = MAX_CONTENT_WIDTH)
            .fillMaxWidth()
            // Room at the bottom so the floating button doesn't cover the last card's buttons.
            .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 88.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        PresetChips(presets, onPreset, onLongPressPreset)
        timers.forEach { timer ->
            TimerCard(
                timer = timer,
                nowElapsed = nowElapsed,
                ringing = timer.id in ringingTimerIds,
                onRename = { onRename(timer.id) },
                onEdit = { onEdit(timer.id) }.takeIf { Timer.isEditable(timer) && timer.id !in ringingTimerIds },
                onStart = { Timer.start(context, timer.id) },
                onPause = { Timer.pause(context, timer.id) },
                onResume = { Timer.resume(context, timer.id) },
                onReset = { Timer.reset(context, timer.id) },
                onAddMinute = { Timer.addMinute(context, timer.id) },
                onStop = { AlarmScheduler.stopRinging(context) },
                onDelete = { Timer.delete(context, timer.id) },
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TimerCard(
    timer: TimerState,
    nowElapsed: Long,
    ringing: Boolean,
    onRename: () -> Unit,
    onEdit: (() -> Unit)?,
    onStart: () -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onReset: () -> Unit,
    onAddMinute: () -> Unit,
    onStop: () -> Unit,
    onDelete: () -> Unit,
) {
    val remaining = timer.remaining(nowElapsed)
    // Screen readers name the timer by its label, or by its set time: "Eggs timer", "5:00 timer".
    val timerName = stringResource(R.string.timer_name, timer.label.ifBlank { formatDuration(timer.durationMillis) })
    Card(
        colors = if (ringing) {
            CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)
        } else {
            CardDefaults.cardColors()
        },
    ) {
        Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 4.dp, bottom = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    timer.label.ifBlank { stringResource(R.string.add_label) },
                    style = MaterialTheme.typography.titleMedium,
                    color = if (timer.label.isBlank()) MaterialTheme.colorScheme.onSurfaceVariant else Color.Unspecified,
                    modifier = Modifier
                        .weight(1f)
                        .clip(MaterialTheme.shapes.small)
                        .clickable(onClickLabel = stringResource(R.string.label), onClick = onRename)
                        .padding(vertical = 12.dp),
                )
                // Only while the timer isn't running or ringing; tapping the time does the same.
                if (onEdit != null) {
                    IconButton(onClick = onEdit) {
                        Icon(Icons.Filled.Edit, contentDescription = stringResource(R.string.edit_named_timer, timerName))
                    }
                }
                IconButton(onClick = onDelete) {
                    Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.delete_named_alarm, timerName))
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(56.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(
                        progress = {
                            when {
                                timer.status == TimerStatus.IDLE -> if (ringing) 0f else 1f
                                timer.totalMillis > 0 -> remaining.toFloat() / timer.totalMillis
                                else -> 0f
                            }
                        },
                        modifier = Modifier.fillMaxSize(),
                        strokeWidth = 6.dp,
                        trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                        gapSize = 0.dp,
                    )
                }
                Spacer(Modifier.width(16.dp))
                Column(
                    if (onEdit != null) {
                        Modifier
                            .clip(MaterialTheme.shapes.small)
                            .clickable(onClickLabel = stringResource(R.string.edit_timer), onClick = onEdit)
                            .padding(horizontal = 4.dp)
                    } else {
                        Modifier
                    },
                ) {
                    Text(
                        if (ringing) stringResource(R.string.times_up) else formatDuration(remaining),
                        style = MaterialTheme.typography.displaySmall,
                        maxLines = 1,
                    )
                    if (timer.status == TimerStatus.PAUSED) {
                        Text(stringResource(R.string.paused), style = MaterialTheme.typography.titleSmall)
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            FlowRow(
                Modifier.fillMaxWidth().padding(end = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                val buttonModifier = Modifier.heightIn(min = 48.dp)
                when {
                    ringing -> {
                        OutlinedButton(onClick = onAddMinute, modifier = buttonModifier) { Text(stringResource(R.string.add_minute)) }
                        Button(onClick = onStop, modifier = buttonModifier.widthIn(min = 112.dp)) { Text(stringResource(R.string.stop)) }
                    }
                    timer.status == TimerStatus.IDLE -> {
                        Button(onClick = onStart, modifier = buttonModifier.widthIn(min = 112.dp)) { Text(stringResource(R.string.start)) }
                    }
                    else -> {
                        val running = timer.status == TimerStatus.RUNNING
                        OutlinedButton(onClick = onReset, modifier = buttonModifier) { Text(stringResource(R.string.reset)) }
                        OutlinedButton(onClick = onAddMinute, modifier = buttonModifier) { Text(stringResource(R.string.add_minute)) }
                        Button(onClick = if (running) onPause else onResume, modifier = buttonModifier.widthIn(min = 112.dp)) {
                            Text(stringResource(if (running) R.string.pause else R.string.resume))
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun LabelDialog(initial: String, onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    // Cursor at the end, and the keyboard up right away (like the typed-time dialog).
    var field by rememberSaveable(stateSaver = TextFieldValue.Saver) {
        mutableStateOf(TextFieldValue(initial, TextRange(initial.length)))
    }
    val focusRequester = remember { FocusRequester() }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.label)) },
        text = {
            // In the dialog's own composition, so the field is attached when focus is requested.
            val keyboard = LocalSoftwareKeyboardController.current
            LaunchedEffect(Unit) {
                focusRequester.requestFocus()
                keyboard?.show()
            }
            OutlinedTextField(
                value = field,
                onValueChange = { field = it },
                singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { onConfirm(field.text) }),
                modifier = Modifier.fillMaxWidth().focusRequester(focusRequester),
            )
        },
        confirmButton = { TextButton(onClick = { onConfirm(field.text) }) { Text(stringResource(R.string.ok)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}
