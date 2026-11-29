package io.github.henriksten65.alarmclock

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import io.github.henriksten65.alarmclock.ui.AlarmClockTheme
import io.github.henriksten65.alarmclock.ui.MainScreen
import io.github.henriksten65.alarmclock.ui.Tab
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private val requestNotificationPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { /* the list re-checks on resume */ }

    private var tab by mutableStateOf(Tab.ALARMS)

    /** The ringing alarm we've already opened the ring screen for, so Back doesn't reopen it in a loop. */
    private var ringScreenShownFor: Ringing? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        // Created up front so the app can tell if the user has blocked it.
        AlarmService.createNotificationChannel(this)

        // Needed on Android 13+ for the ringing notification / full-screen alarm.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            requestNotificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }

        // Opening the app while an alarm rings goes straight to the ring screen, so an alarm can
        // always be stopped – even when notifications (and with them the Dismiss button) are off.
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                AlarmService.ringing.collect { ringing ->
                    if (ringing != null && ringing != ringScreenShownFor) {
                        startActivity(
                            Intent(this@MainActivity, RingActivity::class.java)
                                .putExtra(EXTRA_ALARM_ID, ringing.code)
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                        )
                    }
                    ringScreenShownFor = ringing
                }
            }
        }

        if (savedInstanceState == null) {
            // Only on a fresh start: during a rotation an "Undo" for a deleted alarm may still be showing.
            AlarmSound.resetUnreadable(this)
            AlarmSound.releaseUnused(this)
            // AlarmManager may have lost our alarms (force stop, restored backup); see restoreSchedules.
            restoreSchedules(this, catchUpMissed = true)
        }

        // The tab from before a rotation, or the one asked for (the timer and stopwatch notifications open their
        // tabs), or else the one the app was last on.
        showTab(
            savedInstanceState?.getString(KEY_TAB)?.let { Tab.valueOf(it) } ?: tabFrom(intent)
                ?: AppSettings.getInstance(this).lastTab?.let { name -> Tab.entries.firstOrNull { it.name == name } }
                ?: Tab.ALARMS,
        )

        val repository = AlarmRepository.getInstance(this)
        setContent {
            AlarmClockTheme {
                MainScreen(repository, AppSettings.getInstance(this), tab, onTabChange = ::showTab)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        tabFrom(intent)?.let(::showTab)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(KEY_TAB, tab.name)
    }

    /** Switches to [newTab] and remembers it for the next time the app opens. */
    private fun showTab(newTab: Tab) {
        tab = newTab
        AppSettings.getInstance(this).lastTab = newTab.name
    }

    private fun tabFrom(intent: Intent?): Tab? = when (intent?.getStringExtra(EXTRA_TAB)) {
        TAB_TIMER -> Tab.TIMER
        TAB_STOPWATCH -> Tab.STOPWATCH
        else -> null
    }

    companion object {
        const val EXTRA_TAB = "io.github.henriksten65.alarmclock.EXTRA_TAB"
        const val TAB_TIMER = "timer"
        const val TAB_STOPWATCH = "stopwatch"
        private const val KEY_TAB = "tab"
    }
}
