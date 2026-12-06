package io.github.henriksten65.alarmclock.ui

import androidx.annotation.DrawableRes
import android.widget.Toast
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.ButtonDefaults
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import kotlinx.coroutines.launch
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import io.github.henriksten65.alarmclock.AppSettings
import io.github.henriksten65.alarmclock.R
import io.github.henriksten65.alarmclock.formatTime
import kotlinx.coroutines.delay

@Composable
fun RingScreen(
    label: String,
    onSnooze: () -> Unit,
    onDismiss: () -> Unit,
    @DrawableRes icon: Int = R.drawable.ic_alarm,
    dismissText: String = stringResource(R.string.dismiss),
    snoozeText: String? = null,
    /** The alarm's own snooze length, or null for the one from the settings. */
    snoozeMinutes: Int? = null,
    /**
     * For timers: "Time's up", shown above a [label] (the timers' names) as large as the clock, so
     * the clock doesn't look like the time the timer was set for.
     */
    heading: String? = null,
) {
    val context = LocalContext.current
    val snoozeLength = remember(snoozeMinutes) { snoozeMinutes ?: AppSettings.getInstance(context).snoozeMinutes.value }
    val holdToDismiss = remember { AppSettings.getInstance(context).holdToDismiss.value }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = System.currentTimeMillis()
            delay(1_000)
        }
    }

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.primaryContainer) {
        // Centred when it fits; scrolls when it doesn't (landscape phone, large text, a long timer
        // label), so the buttons can always be reached.
        BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding()) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .fillMaxWidth()
                    .heightIn(min = maxHeight)
                    .padding(32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Icon(
                    painterResource(icon),
                    contentDescription = null,
                    modifier = Modifier.size(72.dp),
                )
                Spacer(Modifier.height(24.dp))
                Text(formatTime(context, now), style = MaterialTheme.typography.displayLarge)
                if (heading != null) {
                    Text(heading, style = MaterialTheme.typography.headlineLarge, textAlign = TextAlign.Center)
                    if (label.isNotBlank()) {
                        val large = MaterialTheme.typography.displayLarge
                        Text(
                            label,
                            // Line height relative to the font size, so it shrinks with it.
                            style = large.copy(lineHeight = 1.15.em),
                            textAlign = TextAlign.Center,
                            maxLines = 2,
                            // Shrinks a long name (or several) to fit in two lines.
                            autoSize = TextAutoSize.StepBased(minFontSize = 24.sp, maxFontSize = large.fontSize),
                        )
                    }
                } else {
                    Text(
                        label.ifBlank { stringResource(R.string.alarm) },
                        style = MaterialTheme.typography.headlineSmall,
                        textAlign = TextAlign.Center,
                    )
                }
                Spacer(Modifier.height(64.dp))
                if (holdToDismiss) {
                    HoldButton(dismissText, onDismiss, Modifier.fillMaxWidth().height(64.dp))
                } else {
                    Button(onClick = onDismiss, modifier = Modifier.fillMaxWidth().height(64.dp)) {
                        Text(dismissText, style = MaterialTheme.typography.titleLarge)
                    }
                }
                Spacer(Modifier.height(16.dp))
                // As big as Dismiss and clearly a button: a filled surface with a primary border
                // stands out on the primaryContainer background (a plain outline didn't), yet looks
                // different from Dismiss so the two aren't mixed up.
                OutlinedButton(
                    onClick = onSnooze,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 64.dp),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = MaterialTheme.colorScheme.surface,
                        contentColor = MaterialTheme.colorScheme.primary,
                    ),
                    border = BorderStroke(2.dp, MaterialTheme.colorScheme.primary),
                ) {
                    if (snoozeText != null) {
                        Text(snoozeText, style = MaterialTheme.typography.titleLarge)
                    } else {
                        // "Snooze 10 min" and, below it, when that would ring again.
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(stringResource(R.string.snooze_minutes, snoozeLength), style = MaterialTheme.typography.titleLarge)
                            Text(
                                stringResource(R.string.snooze_rings_again_at, formatTime(context, now + snoozeLength * 60_000L)),
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        }
                    }
                }
            }
        }
    }
}

/** How long the Dismiss button has to be held with [AppSettings.holdToDismiss]. */
internal const val HOLD_TO_DISMISS_MILLIS = 1_000

/**
 * A button that only acts after being held for [HOLD_TO_DISMISS_MILLIS], filling up meanwhile, so a
 * sleepy tap can't stop the alarm. A short tap explains it. Screen readers get a normal click action,
 * since holding isn't possible there.
 */
@Composable
private fun HoldButton(text: String, onHeld: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val progress = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val shape = ButtonDefaults.shape
    val colors = MaterialTheme.colorScheme
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .clip(shape)
            .background(colors.primary.copy(alpha = 0.55f))
            .drawBehind { drawRect(colors.primary, size = size.copy(width = size.width * progress.value)) }
            .semantics(mergeDescendants = true) {
                role = Role.Button
                onClick { onHeld(); true }
            }
            .pointerInput(Unit) {
                detectTapGestures(
                    onPress = {
                        val hold = scope.launch {
                            progress.animateTo(1f, tween(HOLD_TO_DISMISS_MILLIS, easing = LinearEasing))
                            onHeld()
                        }
                        val released = tryAwaitRelease()
                        if (hold.isActive) {
                            hold.cancel()
                            scope.launch { progress.animateTo(0f, tween(150)) }
                            if (released) Toast.makeText(context, R.string.hold_to_dismiss_hint, Toast.LENGTH_SHORT).show()
                        }
                    },
                )
            },
    ) {
        Text(text, style = MaterialTheme.typography.titleLarge, color = colors.onPrimary)
    }
}
