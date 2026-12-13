package io.github.henriksten65.alarmclock.ui

import android.app.Activity
import android.content.Intent
import android.media.RingtoneManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import androidx.core.content.IntentCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.henriksten65.alarmclock.AlarmSound
import io.github.henriksten65.alarmclock.AppSettings
import io.github.henriksten65.alarmclock.KeypadLayout
import io.github.henriksten65.alarmclock.R
import io.github.henriksten65.alarmclock.ThemeMode
import io.github.henriksten65.alarmclock.TimeEntryMode
import kotlinx.coroutines.launch

/* The settings dialog (gear on every tab) and its building blocks. */

/** The gear in the top bar of every tab; opens the [SettingsDialog]. */
@Composable
internal fun SettingsButton(settings: AppSettings) {
    // Saveable, so the open dialog survives rotating the phone.
    var showSettings by rememberSaveable { mutableStateOf(false) }
    IconButton(onClick = { showSettings = true }) {
        Icon(Icons.Filled.Settings, contentDescription = stringResource(R.string.settings))
    }
    if (showSettings) SettingsDialog(settings, onDismiss = { showSettings = false })
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SettingsDialog(settings: AppSettings, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val timeEntryMode by settings.timeEntryMode.collectAsStateWithLifecycle()
    val keyboard24Hour by settings.keyboard24Hour.collectAsStateWithLifecycle()
    val alarmSoundUri by settings.alarmSoundUri.collectAsStateWithLifecycle()
    val soundTitle = rememberSoundTitle(alarmSoundUri)
    val timerSoundUri by settings.timerSoundUri.collectAsStateWithLifecycle()
    val timerSoundTitle = if (timerSoundUri == null) stringResource(R.string.same_as_alarm_sound) else rememberSoundTitle(timerSoundUri)
    val snoozeMinutes by settings.snoozeMinutes.collectAsStateWithLifecycle()
    val autoStopMinutes by settings.autoStopMinutes.collectAsStateWithLifecycle()
    val vibrate by settings.vibrate.collectAsStateWithLifecycle()
    val gradualVolume by settings.gradualVolume.collectAsStateWithLifecycle()
    val holdToDismiss by settings.holdToDismiss.collectAsStateWithLifecycle()
    val themeMode by settings.themeMode.collectAsStateWithLifecycle()
    val keypadLayout by settings.keypadLayout.collectAsStateWithLifecycle()
    val showSkipNext by settings.showSkipNext.collectAsStateWithLifecycle()
    val timersClosestFirst by settings.timersClosestFirst.collectAsStateWithLifecycle()

    val pickers = rememberSoundPickers { AlarmSound.choose(context, settings, it) }
    val timerPickers = rememberSoundPickers { AlarmSound.chooseForTimers(context, settings, it) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.settings)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                SettingsTitle(R.string.time_entry)
                RadioOptions(
                    listOf(TimeEntryMode.DIAL to R.string.time_entry_dial, TimeEntryMode.KEYBOARD to R.string.time_entry_keyboard),
                    selected = timeEntryMode,
                    onSelect = settings::setTimeEntryMode,
                )
                // Only meaningful for typed times, so it's greyed out while the dial is chosen.
                SwitchRow(
                    R.string.keyboard_24_hour,
                    checked = keyboard24Hour,
                    onCheckedChange = settings::setKeyboard24Hour,
                    enabled = timeEntryMode == TimeEntryMode.KEYBOARD,
                    modifier = Modifier.padding(start = 36.dp),
                )

                HorizontalDivider(Modifier.padding(vertical = 16.dp))

                SettingsTitle(R.string.keypad_layout)
                RadioOptions(
                    listOf(KeypadLayout.CALCULATOR to R.string.keypad_calculator, KeypadLayout.PHONE to R.string.keypad_phone),
                    selected = keypadLayout,
                    onSelect = settings::setKeypadLayout,
                )
                SettingsHint(R.string.keypad_layout_hint)

                HorizontalDivider(Modifier.padding(vertical = 16.dp))

                SettingsTitle(R.string.alarm_sound)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(soundTitle, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                    SoundPreviewButton(alarmSoundUri)
                }
                // Wraps onto two lines when both buttons don't fit (narrow screens, large text).
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                    OutlinedButton(onClick = { pickers.phoneSound(AlarmSound.pickerIntent(context, alarmSoundUri)) }) {
                        Text(stringResource(R.string.phone_sounds))
                    }
                    OutlinedButton(onClick = pickers.audioFile) {
                        Text(stringResource(R.string.audio_file))
                    }
                }
                SettingsHint(R.string.alarm_sound_hint)

                HorizontalDivider(Modifier.padding(vertical = 16.dp))

                SettingsTitle(R.string.timer_sound)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(timerSoundTitle, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                    SoundPreviewButton(timerSoundUri ?: alarmSoundUri)
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                    // No "Default" entry in the picker: here "default" is the alarm sound, the button below.
                    OutlinedButton(onClick = { timerPickers.phoneSound(AlarmSound.pickerIntent(context, timerSoundUri, showDefault = false, titleRes = R.string.timer_sound)) }) {
                        Text(stringResource(R.string.phone_sounds))
                    }
                    OutlinedButton(onClick = timerPickers.audioFile) {
                        Text(stringResource(R.string.audio_file))
                    }
                    if (timerSoundUri != null) {
                        OutlinedButton(onClick = { settings.setTimerSoundUri(null) }) {
                            Text(stringResource(R.string.use_alarm_sound))
                        }
                    }
                }

                HorizontalDivider(Modifier.padding(vertical = 16.dp))

                SettingsTitle(R.string.ringing)
                MinutesSetting(R.string.snooze_length, snoozeMinutes, AppSettings.SNOOZE_MINUTE_OPTIONS, settings::setSnoozeMinutes)
                MinutesSetting(R.string.auto_stop, autoStopMinutes, AppSettings.AUTO_STOP_MINUTE_OPTIONS, settings::setAutoStopMinutes)
                SwitchRow(R.string.vibrate, checked = vibrate, onCheckedChange = settings::setVibrate)
                SwitchRow(R.string.gradual_volume, checked = gradualVolume, onCheckedChange = settings::setGradualVolume)
                SettingsHint(R.string.gradual_volume_hint)
                SwitchRow(R.string.hold_to_dismiss, checked = holdToDismiss, onCheckedChange = settings::setHoldToDismiss)
                SettingsHint(R.string.hold_to_dismiss_setting_hint)

                HorizontalDivider(Modifier.padding(vertical = 16.dp))

                SettingsTitle(R.string.alarm_list)
                SwitchRow(R.string.show_skip_next, checked = showSkipNext, onCheckedChange = settings::setShowSkipNext)
                SettingsHint(R.string.show_skip_next_hint)

                HorizontalDivider(Modifier.padding(vertical = 16.dp))

                SettingsTitle(R.string.timer_list)
                SwitchRow(R.string.timers_closest_first, checked = timersClosestFirst, onCheckedChange = settings::setTimersClosestFirst)
                SettingsHint(R.string.timers_closest_first_hint)

                HorizontalDivider(Modifier.padding(vertical = 16.dp))

                SettingsTitle(R.string.appearance)
                RadioOptions(
                    listOf(
                        ThemeMode.SYSTEM to R.string.theme_system,
                        ThemeMode.LIGHT to R.string.theme_light,
                        ThemeMode.DARK to R.string.theme_dark,
                    ),
                    selected = themeMode,
                    onSelect = settings::setThemeMode,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.done)) }
        },
    )
}

/** A heading above a group of settings. */
@Composable
internal fun SettingsTitle(textRes: Int) {
    Text(stringResource(textRes), style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(bottom = 8.dp))
}

/** Small explanatory text under a setting. */
@Composable
internal fun SettingsHint(textRes: Int) {
    Text(
        stringResource(textRes),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 8.dp),
    )
}

/** A label with a switch at the end, the whole row tappable; greyed out when not [enabled]. */
@Composable
internal fun SwitchRow(
    textRes: Int,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .then(modifier)
            .toggleable(value = checked, enabled = enabled, role = Role.Switch, onValueChange = onCheckedChange),
    ) {
        Text(
            stringResource(textRes),
            modifier = Modifier.weight(1f),
            color = if (enabled) Color.Unspecified else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f),
        )
        Spacer(Modifier.width(12.dp))
        Switch(checked = checked, onCheckedChange = null, enabled = enabled)
    }
}

/** Starts the phone's alarm-sound picker (with its intent) or the audio-file picker. */
internal class SoundPickers(val phoneSound: (Intent) -> Unit, val audioFile: () -> Unit)

/**
 * The system sound picker (one of the phone's alarm sounds; [onPicked] gets null if it gives no
 * sound back) and the document picker (any audio file; cancelling it picks nothing).
 */
@Composable
internal fun rememberSoundPickers(onPicked: (Uri?) -> Unit): SoundPickers {
    val system = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val data = result.data ?: return@rememberLauncherForActivityResult
        if (result.resultCode != Activity.RESULT_OK) return@rememberLauncherForActivityResult
        onPicked(IntentCompat.getParcelableExtra(data, RingtoneManager.EXTRA_RINGTONE_PICKED_URI, Uri::class.java))
    }
    val file = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) onPicked(uri)
    }
    return SoundPickers(phoneSound = system::launch, audioFile = { file.launch(arrayOf("audio/*")) })
}

/** "Snooze length    10 min ▾": a label with a drop-down list of minute values. */
@Composable
private fun MinutesSetting(labelRes: Int, minutes: Int, options: List<Int>, onChange: (Int) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
    ) {
        Text(stringResource(labelRes), modifier = Modifier.weight(1f))
        Box {
            TextButton(onClick = { expanded = true }) {
                Text(stringResource(R.string.minutes_short, minutes))
                Icon(Icons.Filled.ArrowDropDown, contentDescription = null)
            }
            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                options.forEach { option ->
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.minutes_short, option)) },
                        onClick = {
                            onChange(option)
                            expanded = false
                        },
                    )
                }
            }
        }
    }
}
