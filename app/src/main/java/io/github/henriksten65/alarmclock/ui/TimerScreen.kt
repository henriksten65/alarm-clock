package io.github.henriksten65.alarmclock.ui

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.henriksten65.alarmclock.AlarmService
import io.github.henriksten65.alarmclock.AppSettings
import io.github.henriksten65.alarmclock.R
import io.github.henriksten65.alarmclock.Timer
import io.github.henriksten65.alarmclock.TimerPreset
import io.github.henriksten65.alarmclock.TimerPresets
import io.github.henriksten65.alarmclock.closestFirst

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TimerScreen(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val timers by Timer.timers(context).collectAsStateWithLifecycle()
    val lastDuration by Timer.lastDuration(context).collectAsStateWithLifecycle()
    val keypadLayout by AppSettings.getInstance(context).keypadLayout.collectAsStateWithLifecycle()
    val ringingTimerIds by AlarmService.ringingTimers.collectAsStateWithLifecycle()
    val sortClosestFirst by AppSettings.getInstance(context).timersClosestFirst.collectAsStateWithLifecycle()

    // The keypad for a new timer: on its own when there are no timers, otherwise after "Add timer".
    var adding by rememberSaveable { mutableStateOf(false) }
    // The timer being edited (same screen as a new one, with its time and label), or null.
    var editing by rememberSaveable { mutableStateOf<Int?>(null) }
    val editedTimer = editing?.let { id -> timers.firstOrNull { it.id == id } }
    // Started (e.g. Resume in the notification), ringing or deleted meanwhile: no more editing.
    val editable = editedTimer != null && Timer.isEditable(editedTimer) && editedTimer.id !in ringingTimerIds
    LaunchedEffect(editing, editable) { if (editing != null && !editable) editing = null }
    val showEntry = adding || editable || timers.isEmpty()
    val canCancel = showEntry && timers.isNotEmpty()
    val closeEntry = { adding = false; editing = null }
    BackHandler(enabled = canCancel) { closeEntry() }

    var renaming by rememberSaveable { mutableStateOf<Int?>(null) }
    val presets by TimerPresets.presets(context).collectAsStateWithLifecycle()
    var deletingPreset by rememberSaveable { mutableStateOf<Int?>(null) }
    val startPreset = { preset: TimerPreset ->
        TimerPresets.start(context, preset)
        closeEntry()
    }

    val shortWindow = isShortWindow()
    val scrollState = rememberScrollState()

    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = {
                    Text(stringResource(if (editable) R.string.edit_timer else if (canCancel) R.string.new_timer else R.string.timer))
                },
                navigationIcon = {
                    if (canCancel) {
                        IconButton(onClick = closeEntry) {
                            Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.cancel))
                        }
                    }
                },
                actions = {
                    if (!showEntry && shortWindow) {
                        IconButton(onClick = { adding = true }) {
                            Icon(Icons.Filled.Add, contentDescription = stringResource(R.string.add_timer))
                        }
                    }
                    SettingsButton(AppSettings.getInstance(context))
                },
            )
        },
        floatingActionButton = {
            if (!showEntry && !shortWindow) {
                FloatingActionButton(onClick = { adding = true }) {
                    Icon(Icons.Filled.Add, contentDescription = stringResource(R.string.add_timer))
                }
            }
        },
    ) { innerPadding ->
        Box(
            Modifier
                .padding(innerPadding)
                .fillMaxSize()
                .verticalScroll(scrollState),
            contentAlignment = Alignment.TopCenter,
        ) {
            if (showEntry && editable && editedTimer != null) {
                // Keyed, so its typed digits and label are its own, not a new timer's.
                key(editedTimer.id) {
                    TimerEntry(
                        initialMillis = editedTimer.durationMillis,
                        initialLabel = editedTimer.label,
                        confirmRes = R.string.save,
                        keypadLayout = keypadLayout,
                        onConfirm = { millis, label ->
                            Timer.edit(context, editedTimer.id, millis, label)
                            editing = null
                        },
                    )
                }
            } else if (showEntry) {
                TimerEntry(
                    initialMillis = lastDuration,
                    keypadLayout = keypadLayout,
                    onConfirm = { millis, label ->
                        Timer.add(context, millis, label)
                        adding = false
                    },
                    presets = presets,
                    onPreset = startPreset,
                    onLongPressPreset = { deletingPreset = it.id },
                    onSavePreset = { millis, label ->
                        val message = when {
                            TimerPresets.add(context, millis, label) -> R.string.preset_saved
                            presets.size >= TimerPresets.MAX -> R.string.presets_full
                            else -> R.string.preset_exists
                        }
                        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
                    },
                )
            } else {
                TimerList(
                    timers = if (sortClosestFirst) closestFirst(timers, ringingTimerIds) else timers,
                    ringingTimerIds = ringingTimerIds,
                    onRename = { renaming = it },
                    onEdit = { editing = it },
                    presets = presets,
                    onPreset = startPreset,
                    onLongPressPreset = { deletingPreset = it.id },
                    reorderable = !sortClosestFirst,
                    scrollState = scrollState,
                )
            }
        }
    }

    // A preset or timer deleted meanwhile (e.g. from another screen): close its dialog, outside of drawing.
    val presetGone = deletingPreset != null && presets.none { it.id == deletingPreset }
    LaunchedEffect(presetGone) { if (presetGone) deletingPreset = null }
    val timerGone = renaming != null && timers.none { it.id == renaming }
    LaunchedEffect(timerGone) { if (timerGone) renaming = null }

    deletingPreset?.let { id ->
        val preset = presets.firstOrNull { it.id == id }
        if (preset != null) {
            AlertDialog(
                onDismissRequest = { deletingPreset = null },
                title = { Text(stringResource(R.string.delete_preset)) },
                text = { Text(presetText(preset)) },
                confirmButton = {
                    TextButton(onClick = {
                        TimerPresets.delete(context, id)
                        deletingPreset = null
                    }) { Text(stringResource(R.string.delete)) }
                },
                dismissButton = { TextButton(onClick = { deletingPreset = null }) { Text(stringResource(R.string.cancel)) } },
            )
        }
    }

    renaming?.let { id ->
        val timer = timers.firstOrNull { it.id == id }
        if (timer != null) {
            LabelDialog(
                initial = timer.label,
                onDismiss = { renaming = null },
                onConfirm = {
                    Timer.setLabel(context, id, it)
                    renaming = null
                },
            )
        }
    }
}
