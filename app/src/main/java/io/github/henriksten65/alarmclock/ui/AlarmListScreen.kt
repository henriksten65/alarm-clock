package io.github.henriksten65.alarmclock.ui

import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.henriksten65.alarmclock.Alarm
import io.github.henriksten65.alarmclock.AlarmActions
import io.github.henriksten65.alarmclock.AlarmHealth
import io.github.henriksten65.alarmclock.AlarmRepository
import io.github.henriksten65.alarmclock.AlarmScheduler
import io.github.henriksten65.alarmclock.AlarmService
import io.github.henriksten65.alarmclock.AppSettings
import io.github.henriksten65.alarmclock.R
import io.github.henriksten65.alarmclock.Ringing
import io.github.henriksten65.alarmclock.Timer
import io.github.henriksten65.alarmclock.timeUntilText
import java.util.Calendar
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject



private const val UNDO_TIMEOUT_MILLIS = 15_000L

/** The id of an alarm being added that isn't saved yet (saved alarms have ids from 1). */
private const val NEW_ALARM_ID = 0

/**
 * The "Alarm deleted · Undo" snackbar on [snackbarHostState]; call the returned function with the
 * alarm just deleted. The alarm and when its Undo ends are saved state, so rotating the phone (or
 * the app being recreated otherwise) shows the snackbar again for the time left, instead of
 * cancelling it and losing the alarm. Another delete replaces the offer.
 */
@Composable
internal fun rememberUndoDelete(snackbarHostState: SnackbarHostState): (Alarm) -> Unit {
    val context = LocalContext.current
    val resources = LocalResources.current
    // The deleted alarm and the SystemClock.elapsedRealtime() its Undo ends at.
    var pending by rememberSaveable(stateSaver = DeletedAlarmSaver) { mutableStateOf<Pair<Alarm, Long>?>(null) }
    LaunchedEffect(pending) {
        val (alarm, until) = pending ?: return@LaunchedEffect
        snackbarHostState.currentSnackbarData?.dismiss()
        // Up for 15 s (a little longer than the standard "long" 10 s); cancelling showSnackbar on
        // timeout removes it.
        val result = withTimeoutOrNull((until - SystemClock.elapsedRealtime()).coerceIn(0L, UNDO_TIMEOUT_MILLIS)) {
            snackbarHostState.showSnackbar(
                message = resources.getString(R.string.alarm_deleted),
                actionLabel = resources.getString(R.string.undo),
                withDismissAction = true,
                duration = SnackbarDuration.Indefinite,
            )
        }
        if (result == SnackbarResult.ActionPerformed) AlarmActions.restore(context, alarm)
        pending = null
    }
    return { alarm -> pending = alarm to SystemClock.elapsedRealtime() + UNDO_TIMEOUT_MILLIS }
}

private val DeletedAlarmSaver = Saver<Pair<Alarm, Long>?, String>(
    save = { it?.let { (alarm, until) -> JSONObject().put("alarm", alarm.toJson()).put("until", until).toString() } ?: "" },
    restore = { if (it.isEmpty()) null else JSONObject(it).let { o -> Alarm.fromJson(o.getJSONObject("alarm")) to o.getLong("until") } },
)

/** Keeps the alarm being edited across rotation and other configuration changes. */
internal val AlarmSaver = Saver<Alarm?, String>(
    save = { it?.toJson()?.toString() ?: "" },
    restore = { if (it.isEmpty()) null else Alarm.fromJson(JSONObject(it)) },
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AlarmListScreen(
    repository: AlarmRepository,
    settings: AppSettings,
    modifier: Modifier = Modifier,
    // Passed in by MainScreen, which stays while the tabs change, so a deleted alarm's Undo isn't
    // lost when the user looks at another tab meanwhile.
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
    offerUndo: (Alarm) -> Unit = rememberUndoDelete(snackbarHostState),
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val alarms by repository.alarms.collectAsStateWithLifecycle()
    val timeEntryMode by settings.timeEntryMode.collectAsStateWithLifecycle()
    val keyboard24Hour by settings.keyboard24Hour.collectAsStateWithLifecycle()
    val keypadLayout by settings.keypadLayout.collectAsStateWithLifecycle()
    val defaultSoundUri by settings.alarmSoundUri.collectAsStateWithLifecycle()
    val showSkipNext by settings.showSkipNext.collectAsStateWithLifecycle()
    // Saveable, so an open dialog (and what was changed in it) survives rotating the phone.
    var editing by rememberSaveable(stateSaver = AlarmSaver) { mutableStateOf<Alarm?>(null) }
    val ringing by AlarmService.ringing.collectAsStateWithLifecycle()

    // Counts minutes (and starts and clock changes), so `now` below is re-read; see there.
    var minuteTick by remember { mutableIntStateOf(0) }

    // Phone settings that can stop alarms from being heard, seen or dismissed.
    var canScheduleExact by remember { mutableStateOf(true) }
    var notificationsBlocked by remember { mutableStateOf(false) }
    var fullScreenBlocked by remember { mutableStateOf(false) }
    var volumeLow by remember { mutableStateOf(false) }
    var dndBlocksAlarms by remember { mutableStateOf(false) }
    var batteryRestricted by remember { mutableStateOf(false) }
    fun recheck() {
        batteryRestricted = AlarmHealth.batteryRestricted(context)
        canScheduleExact = AlarmScheduler.canScheduleExactAlarms(context)
        notificationsBlocked = AlarmHealth.notificationsBlocked(context)
        fullScreenBlocked = AlarmHealth.fullScreenBlocked(context)
        volumeLow = AlarmHealth.alarmVolumeLow(context)
        dndBlocksAlarms = AlarmHealth.doNotDisturbBlocksAlarms(context)
    }

    // Re-check when returning from the system settings screens…
    LifecycleResumeEffect(Unit) {
        recheck()
        onPauseOrDispose { }
    }
    // …and when the volume or Do Not Disturb changes while the app is open.
    DisposableEffect(Unit) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) = recheck()
        }
        val filter = IntentFilter().apply {
            addAction("android.media.VOLUME_CHANGED_ACTION")
            addAction(NotificationManager.ACTION_INTERRUPTION_FILTER_CHANGED)
            addAction(NotificationManager.ACTION_NOTIFICATION_POLICY_CHANGED)
        }
        ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        onDispose { context.unregisterReceiver(receiver) }
    }

    // The current time, re-read every minute and whenever the alarms change (e.g. right after a
    // snooze), for the "Next alarm" summary and the snooze/skip lines on the cards (see minuteTick).
    // While the screen shows, from each start: the delay doesn't count deep sleep, so one waiting since
    // before the screen went off would end up to a minute late; the time is re-read right away, too.
    // (STARTED, not RESUMED: in split screen or behind a permission dialog the list still shows.)
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            minuteTick++
            while (true) {
                // Wake just after the next minute boundary so the texts stay in step with the clock.
                delay(60_000L - System.currentTimeMillis() % 60_000L + 50L)
                minuteTick++
            }
        }
    }
    // …and right away when the phone's clock or time zone is changed while the app is open.
    DisposableEffect(Unit) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) {
                minuteTick++
            }
        }
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
        }
        ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        onDispose { context.unregisterReceiver(receiver) }
    }
    val now = remember(alarms, minuteTick) { System.currentTimeMillis() }


    fun toastNextRing(alarm: Alarm) =
        Toast.makeText(context, timeUntilText(context, alarm.nextRingMillis()), Toast.LENGTH_SHORT).show()

    /** Toasts when [saved] (the alarm switched on, or null if it couldn't be scheduled) rings next. */
    fun toastScheduled(saved: Alarm?) {
        val message = saved?.let { timeUntilText(context, it.nextRingMillis()) } ?: resources.getString(R.string.schedule_failed)
        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
    }

    fun addAlarm() {
        val now = Calendar.getInstance()
        // Id 0 until it's saved, so cancelling doesn't use up an id.
        editing = Alarm(
            id = NEW_ALARM_ID,
            hour = now.get(Calendar.HOUR_OF_DAY),
            minute = now.get(Calendar.MINUTE),
        )
    }

    val shortWindow = isShortWindow()

    Scaffold(
        modifier = modifier,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.app_name)) },
                actions = {
                    if (shortWindow) {
                        IconButton(onClick = ::addAlarm) {
                            Icon(Icons.Filled.Add, contentDescription = stringResource(R.string.add_alarm))
                        }
                    }
                    SettingsButton(settings)
                },
            )
        },
        floatingActionButton = {
            // In a short window the floating button would cover much of the list, so it's in the top bar instead.
            if (!shortWindow) {
                FloatingActionButton(onClick = ::addAlarm) {
                    Icon(Icons.Filled.Add, contentDescription = stringResource(R.string.add_alarm))
                }
            }
        },
    ) { innerPadding ->
      // Centred and at most MAX_CONTENT_WIDTH wide, so cards don't stretch across a tablet.
      Box(Modifier.padding(innerPadding).fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(Modifier.widthIn(max = MAX_CONTENT_WIDTH).fillMaxSize()) {
            // (A ringing timer is shown on the Timer tab.)
            (ringing as? Ringing.Alarm)?.alarmId?.let { id ->
                RingingCard(
                    alarm = alarms.firstOrNull { it.id == id },
                    onSnooze = { AlarmScheduler.snooze(context, id) },
                    onDismiss = { AlarmScheduler.stopRinging(context) },
                )
            }
            if (!canScheduleExact && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                WarningBanner(R.string.exact_alarm_needed, R.string.allow) {
                    context.startActivity(
                        Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM)
                            .setData("package:${context.packageName}".toUri()),
                    )
                }
            }
            if (notificationsBlocked) {
                WarningBanner(R.string.notifications_blocked, R.string.allow) {
                    context.startActivity(AlarmHealth.notificationSettingsIntent(context))
                }
            } else if (fullScreenBlocked) {
                WarningBanner(R.string.full_screen_blocked, R.string.allow) {
                    context.startActivity(AlarmHealth.fullScreenSettingsIntent(context))
                }
            }
            if (batteryRestricted) {
                WarningBanner(R.string.battery_restricted, R.string.open_settings) {
                    context.startActivity(AlarmHealth.appSettingsIntent(context))
                }
            }
            if (dndBlocksAlarms) {
                WarningBanner(R.string.dnd_blocks_alarms, R.string.open_settings) {
                    context.startActivity(AlarmHealth.doNotDisturbSettingsIntent())
                }
            } else if (volumeLow) {
                WarningBanner(R.string.alarm_volume_low, R.string.turn_up) {
                    AlarmHealth.turnUpAlarmVolume(context)
                    recheck()
                }
            }

            if (alarms.isNotEmpty()) NextAlarmSummary(alarms, now)

            if (alarms.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        stringResource(R.string.no_alarms),
                        style = MaterialTheme.typography.bodyLarge,
                        textAlign = TextAlign.Center,
                    )
                }
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(16.dp, 16.dp, 16.dp, 96.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(alarms, key = { it.id }) { alarm ->
                        AlarmCard(
                            alarm = alarm,
                            now = now,
                            showSkipNext = showSkipNext,
                            onClick = { editing = alarm },
                            onToggle = { checked ->
                                if (checked) toastScheduled(AlarmActions.enable(context, alarm)) else AlarmActions.disable(context, alarm)
                            },
                            onCancelSnooze = { AlarmScheduler.cancelSnooze(context, alarm.id) },
                            onSkipNext = { AlarmScheduler.skipNext(context, alarm.id)?.let(::toastNextRing) },
                            onCancelSkip = { AlarmScheduler.cancelSkip(context, alarm.id)?.let(::toastNextRing) },
                            onDelete = {
                                AlarmActions.delete(context, alarm)
                                offerUndo(alarm)
                            },
                        )
                    }
                }
            }
        }
      }
    }

    editing?.let { alarm ->
        EditAlarmDialog(
            initial = alarm,
            isNew = alarm.id == NEW_ALARM_ID || repository.get(alarm.id) == null,
            timeEntryMode = timeEntryMode,
            keyboard24Hour = keyboard24Hour,
            keypadLayout = keypadLayout,
            defaultSoundUri = defaultSoundUri,
            onDismiss = { editing = null },
            onSave = { edited ->
                toastScheduled(AlarmActions.saveEdit(context, if (edited.id == NEW_ALARM_ID) edited.copy(id = repository.nextId()) else edited, alarm))
                editing = null
            },
        )
    }

}

/** One radio button per option (value to its label), the whole row tappable. */
@Composable
internal fun <T> RadioOptions(options: List<Pair<T, Int>>, selected: T, onSelect: (T) -> Unit) {
    Column(Modifier.selectableGroup()) {
        options.forEach { (value, labelRes) ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .selectable(selected = value == selected, role = Role.RadioButton, onClick = { onSelect(value) }),
            ) {
                RadioButton(selected = value == selected, onClick = null)
                Spacer(Modifier.width(12.dp))
                Text(stringResource(labelRes))
            }
        }
    }
}
