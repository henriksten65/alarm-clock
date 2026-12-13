package io.github.henriksten65.alarmclock.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.scrollBy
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
import androidx.compose.runtime.key
import androidx.compose.runtime.withFrameNanos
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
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
    reorderable: Boolean = false,
    scrollState: ScrollState? = null,
) {
    val context = LocalContext.current
    // One clock for all cards, ticking while any timer runs.
    val nowElapsed = rememberElapsedNow(ticking = timers.any { it.status == TimerStatus.RUNNING }, intervalMillis = 100)
    val spacing = 12.dp
    val density = LocalDensity.current
    val reorder = remember(density) { ReorderState(with(density) { spacing.toPx() }) }
    // The order just dropped, until the stored list (collected from a flow, maybe a frame later) has it.
    var droppedOrder by remember { mutableStateOf<List<Int>?>(null) }
    LaunchedEffect(timers) { droppedOrder = null }
    val shown = droppedOrder?.takeIf { reorderable }?.let { order -> timers.sortedBy { order.indexOf(it.id).takeIf { i -> i >= 0 } ?: Int.MAX_VALUE } } ?: timers
    val order = shown.map { it.id }
    val drop = { id: Int, toIndex: Int ->
        if (order.indexOf(id) != toIndex) {
            droppedOrder = order.filterNot { it == id }.toMutableList().apply { add(toIndex.coerceIn(0, size), id) }
            Timer.move(context, id, toIndex)
        }
    }
    // The dragged timer deleted meanwhile (e.g. from its notification), or the list became automatic.
    val dragGone = reorder.draggedId != null && (!reorderable || reorder.draggedId !in order)
    LaunchedEffect(dragGone) { if (dragGone) reorder.cancel() }
    // Dragging near the top or bottom edge scrolls the list, faster the closer the finger is.
    if (scrollState != null) {
        val edge = with(density) { 64.dp.toPx() }
        val maxSpeed = with(density) { MAX_SCROLL_PER_FRAME.toPx() }
        LaunchedEffect(reorder.draggedId != null) {
            while (reorder.draggedId != null) {
                withFrameNanos { }
                val viewport = reorder.viewport ?: continue
                val y = reorder.pointerY
                val speed = when {
                    y < viewport.top + edge -> -(viewport.top + edge - y).coerceAtMost(edge) / edge * maxSpeed
                    y > viewport.bottom - edge -> (y - (viewport.bottom - edge)).coerceAtMost(edge) / edge * maxSpeed
                    else -> 0f
                }
                if (speed != 0f) reorder.scrolled(scrollState.scrollBy(speed))
            }
        }
    }
    Column(
        Modifier
            .widthIn(max = MAX_CONTENT_WIDTH)
            .fillMaxWidth()
            // The visible part (clipped by the scrolling container), for scrolling while dragging.
            .onGloballyPositioned { reorder.viewport = it.boundsInWindow() }
            // Room at the bottom so the floating button doesn't cover the last card's buttons.
            .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 88.dp),
        verticalArrangement = Arrangement.spacedBy(spacing),
    ) {
        PresetChips(presets, onPreset, onLongPressPreset)
        Column(verticalArrangement = Arrangement.spacedBy(spacing)) {
            shown.forEach { timer ->
                // Keyed, so a card keeps its state (and a drag its gesture) when the order changes.
                key(timer.id) {
                    val dragged = reorder.draggedId == timer.id
                    val moved = reorder.displacement(timer.id)
                    // The cards making room slide; the dragged one follows the finger, and all snap when it's dropped.
                    val slide by animateFloatAsState(
                        targetValue = moved,
                        animationSpec = if (reorder.draggedId == null || dragged) snap() else spring(),
                        label = "reorder",
                    )
                    val timerName = stringResource(R.string.timer_name, timer.label.ifBlank { formatDuration(timer.durationMillis) })
                    val cardShape = CardDefaults.shape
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
                        dragHandle = if (reorderable && shown.size > 1) {
                            {
                                DragHandle(
                                    state = reorder,
                                    id = timer.id,
                                    order = order,
                                    description = stringResource(R.string.move_named_timer, timerName),
                                    moveUpLabel = stringResource(R.string.move_up),
                                    moveDownLabel = stringResource(R.string.move_down),
                                    onMoveBy = { by -> drop(timer.id, order.indexOf(timer.id) + by) },
                                    onDrop = drop,
                                )
                            }
                        } else {
                            null
                        },
                        modifier = Modifier
                            .onSizeChanged { reorder.setHeight(timer.id, it.height) }
                            .zIndex(if (dragged) 1f else 0f)
                            .graphicsLayer {
                                translationY = if (dragged) reorder.offset else slide
                                // Lifted: a shadow under it.
                                if (dragged) {
                                    shadowElevation = 8.dp.toPx()
                                    shape = cardShape
                                }
                            },
                    )
                }
            }
        }
    }
}

/** How fast dragging at the very edge scrolls the timer list. */
private val MAX_SCROLL_PER_FRAME = 16.dp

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
    modifier: Modifier = Modifier,
    dragHandle: (@Composable () -> Unit)? = null,
) {
    val remaining = timer.remaining(nowElapsed)
    // Screen readers name the timer by its label, or by its set time: "Eggs timer", "5:00 timer".
    val timerName = stringResource(R.string.timer_name, timer.label.ifBlank { formatDuration(timer.durationMillis) })
    Card(
        modifier = modifier,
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
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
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
                // The time takes the room left by the ring and the drag handle; only the time itself is tappable.
                Box(Modifier.weight(1f)) {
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
                dragHandle?.invoke()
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
