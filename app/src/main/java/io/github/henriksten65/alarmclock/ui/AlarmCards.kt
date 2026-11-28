package io.github.henriksten65.alarmclock.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.henriksten65.alarmclock.Alarm
import io.github.henriksten65.alarmclock.R
import io.github.henriksten65.alarmclock.dayAndTimeText
import io.github.henriksten65.alarmclock.formatTime
import io.github.henriksten65.alarmclock.joinNonBlank
import io.github.henriksten65.alarmclock.repeatText
import io.github.henriksten65.alarmclock.timeUntilShortText

/* The pieces of the alarm list: next-alarm summary, warning banners, the Ringing card, alarm cards. */

/** "Next alarm: tomorrow 07:30 · in 9 h 20 min" (or "No alarms on") as of [now]. */
@Composable
internal fun NextAlarmSummary(alarms: List<Alarm>, now: Long) {
    val context = LocalContext.current
    val next = alarms.filter { it.enabled }.minOfOrNull { it.nextRingMillis(now) }
    Text(
        text = if (next == null) {
            stringResource(R.string.no_alarms_on)
        } else {
            stringResource(
                R.string.next_alarm,
                dayAndTimeText(context, next, now),
                timeUntilShortText(context, next, now),
            )
        },
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 16.dp),
    )
}

@Composable
internal fun WarningBanner(textRes: Int, actionRes: Int, onAction: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 12.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
    ) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(textRes), Modifier.weight(1f))
            TextButton(onClick = onAction) { Text(stringResource(actionRes)) }
        }
    }
}

/** Shown at the top of the list while an alarm rings, so it can always be stopped from the app. */
@Composable
internal fun RingingCard(alarm: Alarm?, onSnooze: () -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    Card(
        modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 12.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
    ) {
        Column(Modifier.padding(16.dp)) {
            val name = alarm?.label?.takeIf { it.isNotBlank() } ?: stringResource(R.string.alarm)
            val time = alarm?.let { " · " + formatTime(context, it.hour, it.minute) }.orEmpty()
            Text(stringResource(R.string.ringing_now, name + time), style = MaterialTheme.typography.titleMedium)
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(top = 12.dp),
            ) {
                Button(onClick = onDismiss) { Text(stringResource(R.string.dismiss)) }
                OutlinedButton(onClick = onSnooze) { Text(stringResource(R.string.snooze)) }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AlarmCard(
    alarm: Alarm,
    now: Long,
    showSkipNext: Boolean,
    onClick: () -> Unit,
    onToggle: (Boolean) -> Unit,
    onCancelSnooze: () -> Unit,
    onSkipNext: () -> Unit,
    onCancelSkip: () -> Unit,
    onDelete: () -> Unit,
) {
    val context = LocalContext.current
    val contentAlpha = if (alarm.enabled) 1f else 0.5f
    val subtitle = joinNonBlank(alarm.label, repeatText(context, alarm.days))

    Card(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    formatTime(context, alarm.hour, alarm.minute),
                    style = MaterialTheme.typography.displaySmall,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = contentAlpha),
                )
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = contentAlpha),
                )
                if (alarm.enabled && alarm.isSnoozed(now)) {
                    // The button moves to its own line when the text is long (e.g. German, large text).
                    FlowRow {
                        Text(
                            stringResource(R.string.snoozed_until, formatTime(context, alarm.snoozedUntil)),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.align(Alignment.CenterVertically),
                        )
                        TextButton(onClick = onCancelSnooze) { Text(stringResource(R.string.cancel_snooze)) }
                    }
                }
                if (alarm.enabled && alarm.repeats) {
                    if (alarm.isSkipping(now)) {
                        FlowRow {
                            Text(
                                stringResource(R.string.skipping, dayAndTimeText(context, alarm.skippedAt, now)),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.align(Alignment.CenterVertically),
                            )
                            TextButton(onClick = onCancelSkip) { Text(stringResource(R.string.dont_skip)) }
                        }
                    } else if (showSkipNext) {
                        // A skip already set (e.g. from the "Upcoming alarm" notification) is still shown
                        // above, so it can be undone with the button switched off.
                        TextButton(onClick = onSkipNext, contentPadding = PaddingValues(horizontal = 0.dp)) {
                            Text(stringResource(R.string.skip_next))
                        }
                    }
                }
            }
            // Screen readers say which alarm the button and switch belong to, e.g. "06:30 Work alarm".
            val alarmName = stringResource(
                R.string.alarm_name,
                joinNonBlank(formatTime(context, alarm.hour, alarm.minute), alarm.label, separator = " "),
            )
            IconButton(onClick = onDelete) {
                Icon(Icons.Filled.Delete, contentDescription = stringResource(R.string.delete_named_alarm, alarmName))
            }
            Spacer(Modifier.width(4.dp))
            Switch(
                checked = alarm.enabled,
                onCheckedChange = onToggle,
                modifier = Modifier.semantics { contentDescription = alarmName },
            )
        }
    }
}
