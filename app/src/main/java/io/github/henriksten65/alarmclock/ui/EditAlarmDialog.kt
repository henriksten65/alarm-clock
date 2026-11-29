package io.github.henriksten65.alarmclock.ui

import android.text.format.DateFormat
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material3.Icon
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.henriksten65.alarmclock.AppSettings
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.henriksten65.alarmclock.Alarm
import io.github.henriksten65.alarmclock.AlarmSound
import io.github.henriksten65.alarmclock.KeypadLayout
import io.github.henriksten65.alarmclock.R
import io.github.henriksten65.alarmclock.TimeEntryMode
import io.github.henriksten65.alarmclock.formatTime
import io.github.henriksten65.alarmclock.repeatText

/* Adding/editing an alarm: the dialog, its sound chooser and the clock-dial time picker. */

@Composable
internal fun EditAlarmDialog(
    initial: Alarm,
    isNew: Boolean,
    timeEntryMode: TimeEntryMode,
    keyboard24Hour: Boolean,
    keypadLayout: KeypadLayout,
    defaultSoundUri: String?,
    onDismiss: () -> Unit,
    onSave: (Alarm) -> Unit,
) {
    val context = LocalContext.current
    var hour by rememberSaveable(initial.id) { mutableIntStateOf(initial.hour) }
    var minute by rememberSaveable(initial.id) { mutableIntStateOf(initial.minute) }
    var label by rememberSaveable(initial.id) { mutableStateOf(initial.label) }
    var days by rememberSaveable(initial.id) { mutableIntStateOf(initial.days) }
    var soundUri by rememberSaveable(initial.id) { mutableStateOf(initial.soundUri) }
    var snoozeMinutes by rememberSaveable(initial.id) { mutableStateOf(initial.snoozeMinutes) }

    // A new alarm with typed times opens straight on the typed-time dialog, so the number
    // keyboard is up without tapping the time first. Saveable, so rotating doesn't reopen it.
    var pickingTime by rememberSaveable { mutableStateOf(isNew && timeEntryMode == TimeEntryMode.KEYBOARD) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(if (isNew) R.string.new_alarm else R.string.edit_alarm)) },
        text = {
            // Scrolls when the window is short (landscape, large text), like the settings dialog.
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                TextButton(onClick = { pickingTime = true }, modifier = Modifier.fillMaxWidth()) {
                    Text(formatTime(context, hour, minute), style = MaterialTheme.typography.displayMedium)
                }
                OutlinedTextField(
                    value = label,
                    onValueChange = { label = it },
                    label = { Text(stringResource(R.string.label)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.repeat), style = MaterialTheme.typography.titleSmall)
                    DaySelector(days = days, onDaysChange = { days = it })
                    Text(
                        repeatText(context, days),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                AlarmSoundChooser(soundUri, defaultSoundUri, onChange = { soundUri = it })
                SnoozeChooser(snoozeMinutes, onChange = { snoozeMinutes = it })
            }
        },
        confirmButton = {
            TextButton(onClick = {
                // A skip belongs to one occurrence of the old time/days; drop it if those change.
                val sameSchedule = hour == initial.hour && minute == initial.minute && days == initial.days
                onSave(
                    initial.copy(
                        hour = hour, minute = minute, label = label.trim(), days = days, soundUri = soundUri,
                        snoozeMinutes = snoozeMinutes,
                        skippedAt = if (sameSchedule) initial.skippedAt else 0L,
                    ),
                )
            }) { Text(stringResource(R.string.save)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        },
    )

    if (pickingTime) {
        val onConfirm = { h: Int, m: Int ->
            hour = h
            minute = m
            pickingTime = false
        }
        when (timeEntryMode) {
            TimeEntryMode.DIAL -> TimePickerDialog(hour, minute, onDismiss = { pickingTime = false }, onConfirm = onConfirm)
            TimeEntryMode.KEYBOARD -> KeyboardTimeDialog(hour, minute, keyboard24Hour, keypadLayout, onDismiss = { pickingTime = false }, onConfirm = onConfirm)
        }
    }
}

/**
 * The alarm's own sound, or "Default (…)" for the sound from the settings, with a menu to pick
 * one of the phone's alarm sounds or an audio file, or to go back to the default.
 */
@Composable
private fun AlarmSoundChooser(soundUri: String?, defaultSoundUri: String?, onChange: (String?) -> Unit) {
    val context = LocalContext.current
    val resources = LocalResources.current
    var menuOpen by remember { mutableStateOf(false) }
    val title = remember(soundUri, defaultSoundUri, resources) {
        if (soundUri != null) {
            AlarmSound.title(context, soundUri)
        } else {
            resources.getString(R.string.sound_default, AlarmSound.title(context, defaultSoundUri))
        }
    }
    val pickers = rememberSoundPickers { uri -> uri?.let { AlarmSound.accept(context, it)?.let { picked -> onChange(picked.uri) } } }

    Column {
        Text(stringResource(R.string.sound), style = MaterialTheme.typography.titleSmall)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
            // Plays the sound this alarm will ring with: its own, or the one from the settings.
            SoundPreviewButton(soundUri ?: defaultSoundUri)
            Box {
                TextButton(onClick = { menuOpen = true }) { Text(stringResource(R.string.change)) }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.use_default_sound)) },
                        enabled = soundUri != null,
                        onClick = {
                            menuOpen = false
                            onChange(null)
                        },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.phone_sounds)) },
                        onClick = {
                            menuOpen = false
                            // No "Default" entry here: "Default" for an alarm means the settings' sound.
                            pickers.phoneSound(AlarmSound.pickerIntent(context, soundUri ?: defaultSoundUri, showDefault = false))
                        },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.audio_file)) },
                        onClick = {
                            menuOpen = false
                            pickers.audioFile()
                        },
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TimePickerDialog(
    initialHour: Int,
    initialMinute: Int,
    onDismiss: () -> Unit,
    onConfirm: (hour: Int, minute: Int) -> Unit,
) {
    val context = LocalContext.current
    val state = rememberTimePickerState(
        initialHour = initialHour,
        initialMinute = initialMinute,
        is24Hour = DateFormat.is24HourFormat(context),
    )
    AlertDialog(
        onDismissRequest = onDismiss,
        text = { TimePicker(state = state) },
        confirmButton = {
            TextButton(onClick = { onConfirm(state.hour, state.minute) }) { Text(stringResource(R.string.ok)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        },
    )
}

/** "Snooze length   Default (10 min) ▾": the alarm's own snooze length, or the one from the settings. */
@Composable
private fun SnoozeChooser(minutes: Int?, onChange: (Int?) -> Unit) {
    val context = LocalContext.current
    val defaultMinutes by AppSettings.getInstance(context).snoozeMinutes.collectAsStateWithLifecycle()
    var menuOpen by remember { mutableStateOf(false) }
    val defaultText = stringResource(R.string.sound_default, stringResource(R.string.minutes_short, defaultMinutes))
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Text(stringResource(R.string.snooze_length), style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
        Box {
            TextButton(onClick = { menuOpen = true }) {
                Text(if (minutes == null) defaultText else stringResource(R.string.minutes_short, minutes))
                Icon(Icons.Filled.ArrowDropDown, contentDescription = null)
            }
            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                DropdownMenuItem(
                    text = { Text(defaultText) },
                    onClick = {
                        menuOpen = false
                        onChange(null)
                    },
                )
                AppSettings.SNOOZE_MINUTE_OPTIONS.forEach { option ->
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.minutes_short, option)) },
                        onClick = {
                            menuOpen = false
                            onChange(option)
                        },
                    )
                }
            }
        }
    }
}
