# Handoff — Android Alarm Clock app

_Written 2026-11-20, last updated 2026-12-13 (version 3.23). Read this first, then `README.md`._

## 1. Goal

The user is building a personal **Android alarm clock app** (Kotlin, Jetpack Compose,
Material 3) in `/mnt/data2/dev/Claude/code/alarm-clock`. It was started in a Claude desktop app
conversation and has been developed in Claude Code since. There's no fixed spec: the user
asks for features one at a time, tests them in the emulator, and then says
**"Save this as version X"**.

## 2. Current state (as of this handoff)

- **Version 2.0** (`versionCode 5`), tagged `v2.0` on `main`. After the tag: this `HANDOFF.md`
  and `tools/emulator/` (see §7).
- **Version 2.1** (`versionCode 6`), tagged `v2.1`: the 2026-11-21 features (see the table below).
- **Version 2.2** (`versionCode 7`), tagged `v2.2`: the release-build setup (app id, signing, minify).
- **Version 2.3** (`versionCode 8`), tagged `v2.3`: "Skip next".
- **Version 2.4** (`versionCode 9`), tagged `v2.4`: Settings → Appearance (same as phone / light / dark).
- **Version 2.5** (`versionCode 10`), tagged `v2.5`: 147 automated tests; two small edit-dialog fixes they found.
- **Version 2.6** (`versionCode 11`), tagged `v2.6`: screen sizes, landscape, rotation, large text, screen readers (156 tests).
- **Version 2.7** (`versionCode 12`), tagged `v2.7`: translations (sv, de, fr, es, pt); 162 tests.
- **Version 2.8** (`versionCode 13`), tagged `v2.8`: library upgrade (AGP 9.5.1, Gradle 9.8.2, Kotlin 2.4.21, Compose BOM 2026.09.00, compileSdk 37).
- **Version 2.9** (`versionCode 14`), tagged `v2.9`: targetSdk 37 (Android 17).
- **Version 2.10** (`versionCode 15`), tagged `v2.10`: "Upcoming alarm" notification 2 h before an alarm (175 tests).
- **Version 3.0** (`versionCode 16`), tagged `v3.0`: Timer tab with a status-bar countdown (197 tests).
- **Version 3.1** (`versionCode 17`), tagged `v3.1`: a new alarm in Keyboard mode opens straight on the typed-time dialog (keypad up).
- **Version 3.2** (`versionCode 18`), tagged `v3.2`: several timers with labels (211 tests).
- **Version 3.3** (`versionCode 19`), tagged `v3.3`: "Missed" notice when a ring is taken over by another alarm/timer (215 tests).
- **Version 3.4** (`versionCode 20`), tagged `v3.4`: lint fixes and patch upgrades (Gradle 9.9.2, AGP 9.5.2, lifecycle 2.11.1, Robolectric 4.18.1); no user-visible changes.
- **Version 3.5** (`versionCode 21`), tagged `v3.5`: Compose BOM 2026.11.01, compileSdk 37.1; lint clean; no user-visible changes.
- **Version 3.6** (`versionCode 22`), tagged `v3.6`: Stopwatch tab (one stopwatch, laps, count-up notification; `Stopwatch.kt`, `StopwatchReceiver.kt`, `ui/StopwatchScreen.kt`); 231 tests.
- **Version 3.7** (`versionCode 23`), tagged `v3.7`: Settings → **Number keypad** (Calculator 7 8 9 on top, **the default**
  (user's choice 2026-11-25) / Phone 1 2 3 on top; `AppSettings.keypadLayout`, `KeypadLayout`; shared `ui/Keypad.kt`).
  Timer keypad follows it; with Calculator the typed-time dialog shows the app keypad instead of the IME (read-only
  display + hardware keys via `onPreviewKeyEvent`; in windows < 480 dp high the keypad sits beside the time, no title,
  platform width off, max 520 dp). Plus the rotation fix (dialogs/typed text kept, see §5); 239 tests.
- **Version 3.8** (`versionCode 24`), tagged `v3.8`: keypad easter egg (three secret sequences, see §5); no other
  changes. Not mentioned in the release notes, on purpose; 246 tests.
- **Version 3.9** (`versionCode 25`), tagged `v3.9`: typed-time dialog keypad as big as the Timer's (72 dp keys in
  portrait; 48 dp beside the time in short windows, or the bottom row is cut off). Plus a refactor with no behaviour
  change: shared helpers in `Notifications.kt` and `ui/Layout.kt`, Settings dialog pieces (`RadioOptions`,
  `SwitchRow`, `rememberSoundPickers`); 246 tests.
- **Version 3.10** (`versionCode 26`), tagged `v3.10`: pre-selected keypad digits (typed-time dialog, Timer entry) shown
  with the text-selection highlight instead of dimmed (`Modifier.selectedHighlight` in `ui/Layout.kt`); Settings →
  Alarm list → Show "Skip next" (`AppSettings.showSkipNext`, on by default; a skip already set still shows with
  Don't skip); ▶/■ sound preview (`ui/SoundPreview.kt`, alarm volume, max 15 s, `AlarmSound.audioAttributes`);
  settings gear on all tabs (shared `SettingsButton`); 254 tests.
- **Version 3.11** (`versionCode 27`), tagged `v3.11`: edit timers that aren't running (pencil or tap the time →
  the keypad screen with time + label and Save; `Timer.edit`, `Timer.isEditable`; a paused timer is reset to the new
  time); 259 tests.
- **Version 3.12** (`versionCode 28`), tagged `v3.12`: Back leaves the app from every tab (no more Timer/Stopwatch →
  Alarms); the app reopens on the last used tab (`AppSettings.lastTab`); 260 tests.
- **Version 3.13** (`versionCode 29`), tagged `v3.13`: a ringing timer without a label shows its set time
  ("Time's up: 5:00 timer", notification "5:00 timer", "Missed timer: 5:00"; `Timer.displayName`); 262 tests.
- **Version 3.14** (`versionCode 30`), tagged `v3.14` and released 2026-11-29: the review rounds since 3.13
  (timer presets, hold to dismiss, ringing reliability, the fourth round; see `CHANGELOG.md`); 313 tests.
- **Version 3.15** (`versionCode 31`), tagged `v3.15` and released 2026-11-29: the fifth review
  round (timers ringing together, Timer sound, per-alarm snooze, CI smoke job; see `CHANGELOG.md`); 332 tests.
- **Version 3.16** (`versionCode 32`), tagged `v3.16` and released 2026-11-29: the sixth review round (wake lock,
  redelivery after a takeover, background ticking, stale due time, CI release build); 335 tests.
- **Version 3.17** (`versionCode 33`), tagged `v3.17` and released 2026-11-29: the seventh review round (exact alarms
  off on Android 12, sound picking, background sound names, preview audio focus, tests on Android 16); 340 tests.
- **Version 3.18** (`versionCode 34`), tagged `v3.18` and released 2026-11-30: the timer ring screen shows "Time's up" (headlineLarge) and
  below it the timer names as large as the clock (displayLarge, `TextAutoSize` down to 24 sp in two lines), so the
  clock doesn't look like the time the timer was set for (the user's request); `RingScreen(heading = …)`,
  `times_up_named` removed. The ring screen scrolls when it doesn't fit (`BoxWithConstraints` +
  `verticalScroll` + `heightIn(min = maxHeight)`, so it's still centred when it fits): before, it was cut off in
  landscape and the bigger text no longer fit Robolectric's default 320×470 dp screen. 342 tests.
- **Version 3.19** (`versionCode 35`), tagged `v3.19` and released 2026-12-01: typed times can change only one part
  (tap the hour/minutes, Timer h/m/s; `ui/TimeParts.kt`); the alarm time dialog always uses the app keypad. 355 tests.
- **Version 3.20** (`versionCode 36`), tagged `v3.20` and released 2026-12-06: the ring screen's Snooze / +1 min
  button is 64 dp high like Dismiss, titleLarge text, surface fill + 2 dp primary border (the plain outline barely
  showed on primaryContainer; the user's request). 355 tests.
- **Version 3.21** (`versionCode 37`), tagged `v3.21` and pushed 2026-12-07, **no GitHub Release** (the user's choice):
  a "Missed alarm" for an alarm due after the phone last started says "Blocked by the phone's power saving or
  battery settings" instead of "The phone was off when it was due" (a Ulefone in super power saving mode; see §5).
  356 tests.
- **Version 3.22** (`versionCode 38`), tagged `v3.22` and pushed 2026-12-09, no GitHub Release (not asked): the
  eighth review round below. 367 tests.
- **Version 3.23** (`versionCode 39`), tagged `v3.23` and pushed 2026-12-13 with a GitHub Release (the v3.18
  Release deleted, so the last three are kept): the ninth review round and the timer order below. 381 tests.
- **Ninth review round (2026-12-10, version 3.23):** three review → fix rounds
  (`/review-fix-loop`, strict, high effort). `AlarmService.stop` (from `AlarmScheduler.stopRinging`) stops through
  the running service with `stopSelfResult(lastStartId)`, and auto-stop does too: a plain `stopService`/`stopSelf`
  also killed a newer start already handed to the service (two alarms the auto-stop time apart), which then never
  sounded. If refused, the current ring is quieted and its notification removed (`stopForeground`), so the newer
  one starts fresh (ring screen, gradual volume). Without a service instance nothing rings, so nothing is stopped
  (only tests fake ringing: then `stopService`). Undo for a deleted alarm is saved state (`rememberUndoDelete`),
  so rotation keeps it. `AlarmActions.saveEdit` takes the stored skip (as `enable` takes `lastRang`) and, with the
  same time and days, keeps a pending snooze (user's decision 2026-12-10; before, any Save cancelled it). The "Next
  alarm" minute loop runs under `repeatOnLifecycle(STARTED)`. A timer overdue after a reboot posts "Missed timer …
  phone was off". Stopwatch `lapsDropped`/`droppedTotal`. Checked on the emulator: Undo after rotation, skip kept
  on Save, two alarms 1 min apart with a 1-min auto-stop (the second rang), Snooze/Dismiss from the notification,
  auto-stop, the reboot-timer notice (boot count changed in prefs), the countdown after 75 s screen off. The
  refused-stop branch can't be forced on the emulator or in Robolectric (its `stopSelfResult` always succeeds).
  Also checked: editing a snoozed alarm's label keeps the snooze. 375 tests.
- **Timer order (2026-12-13, version 3.23):** the user asked for manual
  reordering of the timer list and an option for "closest (least time left) first". The stored list's order is
  the user's order (`Timer.move`; a new timer goes last). Drag the ≡ handle (`ui/Reorder.kt`: `ReorderState`,
  `DragHandle`): the Column keeps its order during the drag (the card follows the finger via `graphicsLayer`,
  the ones it passes slide aside), the list changes once on drop, so no card moves in the composition mid-drag.
  Dragging at the top/bottom 64 dp scrolls the Timer tab's `ScrollState`. The handle consumes every event while
  dragging, also ones without movement: otherwise the `verticalScroll` took over a finger held at the edge and
  scrolled the whole way back (seen on the emulator). The drag counts from the down position (touch slop
  included). TalkBack: custom actions Move up / Move down. Settings → Timer list → **Closest first**
  (`AppSettings.timersClosestFirst`, off; `closestFirst()` in Timer.kt): ringing, running by `endElapsed`,
  paused by time left, idle by set time, ties in the user's order; handles hidden. My choice, not the user's:
  running before paused even with more time left (they're the ones that will ring), stated in the hint.
  Notifications still sort by timer id. Checked on the emulator: drag down/up with edge scrolling (held still
  and with small movements), order kept across an app restart, Closest first on/off, start/pause re-sorting,
  landscape. 381 tests.
- **Eighth review round (2026-12-09, version 3.22):** four review → fix rounds
  (`/review-fix-loop`, high effort). `Alarm.lastRang` (OffsetDateTime, JSON `"rang"`): the regular occurrence of a
  repeating alarm that last rang (set in `AlarmReceiver.onAlarmFired`, not for snooze rings);
  `nextOccurrenceMillis` leaves out the same wall-clock date-time if it's < 12 h after that ring
  (`RINGS_AGAIN_AFTER_HOURS`; across the date line it's ~24 h, a new morning); `AlarmActions.enable` clears it
  when the alarm was off and otherwise takes it from the saved alarm (an edit dialog's copy may predate the ring). `rescheduleAll` without catch-up leaves a one-time alarm whose snooze passed as it is
  (AlarmManager's FIRE follows TIME_SET; switched off, it rang nothing). `AlarmPlayer.openInBackground`: sound
  files open on a thread per sound (ringing and the preview), a player still opening is released when its open
  ends; tests run it inline (`TestSupport.resetAppState`). `smoke.sh` fixed. Checked on the emulator: zone
  Stockholm → London after a ring (`cmd alarm set-timezone`) keeps tomorrow; switch off/on clears `rang`; a
  snoozed one-time alarm rings after `cmd alarm set-time` +20 min (set `auto_time` 0 first, 1 afterwards);
  preview ▶/■; smoke.sh; an edit saved keeps `rang`. A fast-clock tweak (4c0f120) was reverted; the user decided
  the wrong-clock case stays (see `REVIEW_NOTES.md`). 367 tests.
- **After 3.13 (2026-11-28, committed, no version yet):** a code review's fixes: alarms in the skipped DST hour
  (java.time in `Alarm.nextOccurrenceMillis`); Timer/Stopwatch notification taps (tab intents got a `tab://` data
  URI, they collided with alarms 1/2's "next alarm" intents); audio focus while ringing; `prepareAsync` with a
  5 s timeout per sound; Settings → Ringing → **Gradually louder** (`AppSettings.gradualVolume`, on by default, 10 % → 100 % in
  30 s); `Timer.onDone` re-arms instead of ringing if > 1 s is left (logs a warning; see the early-ring report);
  alarm/timer lists are read item by item and unreadable data is kept as `alarms_unreadable` /
  `timers_unreadable`.
  Second round (same day): `restoreSchedules` (BootReceiver.kt) also runs at every fresh app start (force stop /
  restored backup left alarms unregistered); a timer whose alarm was lost long ago is reset. Backup rules: only
  `alarms.xml`, `settings.xml`, `timer_presets.xml` (`res/xml/`; checked with `bmgr` + LocalTransport + `pm clear`).
  Notifications use a tag per kind (`NotificationTag`; only the ringing one is untagged id 1), old untagged ones are
  removed by `restoreSchedules`. Settings → Ringing → **Hold to dismiss** (`AppSettings.holdToDismiss`, off;
  `HoldButton` in `RingScreen.kt`, 1 s, screen readers get a click action). Undo survives tab switches (snackbar state
  in `MainScreen`). `AlarmListScreen.kt` split into `AlarmCards.kt`, `EditAlarmDialog.kt`, `SettingsDialog.kt`.
  `AlarmActions` (enable/disable/delete/restore). Tests use `resetForTests()` etc. instead of reflection.
  Stopwatch keeps `state_unreadable`. **Timer presets** (`TimerPresets.kt`, prefs `timer_presets`, max 12, chips on
  the Timer tab and keypad, long-press to delete). `.github/workflows/ci.yml` (tests + lint; not run yet: nothing
  pushed), `.github/dependabot.yml` (weekly, 14-day cooldown), `tools/release.sh` (bump / publish; see §3).
  User decided: saving an edited alarm still switches it on.
  Third round (same day): alarm cards format a clock time in UTC (`formatTime(context, hour, minute)`), so 02:30
  no longer reads 03:30 on the spring-forward day. A ring that takes over another gets its own sound at full
  volume (`AlarmService` rebuilt the player only when there was none). A swiped-away "Upcoming alarm"
  notification stays away when the app starts (`setDeleteIntent` → prefs `upcoming_swiped`, alarm id → ring
  time; shown again for a different ring time). `Timer.onDone` catches the refused foreground-service start
  (Android 12/12L with exact alarms off: the timer's alarm is inexact) and posts "Missed timer … Couldn't
  ring: alarms & reminders aren't allowed".
  Ideas round (same day, user picked 1–8 and 11–13 of the review's ideas): `AlarmService` returns
  `START_REDELIVER_INTENT` (checked: `kill -9` while ringing → rings again in a new process); while another app has
  audio focus (a call; delayed focus accepted) the alarm plays at `RAMP_START_VOLUME` (checked with `adb emu gsm
  call`). `AlarmService.ring()` starts ringing for alarms and timers and posts "Missed … Couldn't ring" when Android
  refuses (`AlarmService.startService` is the test hook). `deviceProtectedPrefs` moves old files once per process.
  `readJsonList` / `writeJsonList` in Storage.kt. `ui/TimerScreen.kt` split into `TimerCards.kt`, `TimerEntry.kt`.
  A new alarm has id 0 until saved. `BootReceiver` renames notification channels on `LOCALE_CHANGED` (checked on the
  Android 12 emulator through Settings → Languages). Ring screen: "Rings again at 06:25" under Snooze. Upcoming alarm
  after midnight: "tomorrow 00:15". Idea 3 (PendingIntent collisions) needed no change: every one differs by
  component, action, data or request code. Idea 5 saved far less than estimated (about 4 lines per store); the
  object vs getInstance singletons were left as they are.
- **Fourth review round (2026-11-29, version 3.14):** the ring screen closes in `onResume` when nothing rings; a timer
  overdue on the same boot posts "Missed timer … alarm was lost" before resetting; only `AUDIOFOCUS_LOSS_TRANSIENT`
  makes the alarm quiet; `AlarmService.EXTRA_STARTED_ELAPSED` (set by `ring()`, redelivered after a kill) so
  auto-stop counts from the first ring; `AlarmSound.resetUnreadable` at app start (picked files, recognised by a
  `/document/` or `/tree/` path, without a persisted permission → default sound + "Alarm sound not found"
  notification); `AlarmHealth.batteryRestricted` banner (opens the app's settings page); vibration with
  `VibrationAttributes` USAGE_ALARM on 13+; the ring screen reads names from the live alarm/timer lists. Lint
  `warningsAsErrors` (version checks off); CI checks the wrapper and caches the Robolectric jars;
  `tools/emulator/smoke.sh`; `CHANGELOG.md`. The "after midnight" Upcoming test no longer depends on the time of
  day (Robolectric doesn't move the wall clock; it uses a zone where it's 23:30). 313 tests.
- **Fifth review round (2026-11-29, version 3.15):** stale notification taps ignored (`AlarmReceiver`
  checks `AlarmService.ringing`); the alarm list re-reads the time on `TIME_SET`/`TIMEZONE_CHANGED`;
  `OlderAndroidTest` (`@Config(sdk = [...])`; Robolectric's `setAlarmClock` doesn't throw without exact alarms,
  so that refusal is only checked on the Android 12 emulator); `Ringing` sealed type (`Ringing.Alarm` /
  `Ringing.Timer`, `.code` in Intents); sound split into `AlarmPlayer`; timers ringing together
  (`AlarmService.ringingTimers`, joined names, +1 min restarts all; resetting or deleting one of them stops all,
  as before); `AppSettings.timerSoundUri` (null = alarm sound; picker titled "Timer sound"; the Pixel picker
  ignores "no Default entry"); `Alarm.snoozeMinutes` (JSON "snooze", null = settings); CI `smoke` job
  (android-emulator-runner, API 34, only `pull_request` / `workflow_dispatch`; passed on GitHub after a fix
  below). Checked on the Android 17 emulator: two timers ringing together, +1 min, the Timer sound picker, the
  snooze menu, smoke test. 332 tests. The CI emulator has a small 320x640 screen (Start is below the timer
  keypad), so `ui.py tap` scrolls down to find a button and `smoke.sh` prints the screen when it fails.
- **Sixth review round (2026-11-29, version 3.16):** `RingWakeLock` (partial wake lock from `AlarmService.ring()`
  until the service stops, 60 s timeout) + `MediaPlayer.setWakeMode`; `AlarmService` calls
  `stopSelfResult(previous startId)` after a takeover, so `START_REDELIVER_INTENT` doesn't replay the replaced ring
  (checked with `kill -9` on the emulator: only start 2 redelivered, one "Missed" notice; Robolectric marks the
  service stopped on any `stopSelfResult`, real Android doesn't); `rememberElapsedNow` ticks under
  `repeatOnLifecycle(STARTED)` (a `withFrameMillis` loop made Compose tests never idle); a failed `schedule()`
  forgets the old due time (not checked on a device: Robolectric can't throw there); CI runs `assembleRelease`. 335 tests.
- **Seventh review round (2026-11-29, version 3.17):** the exact-alarm permission broadcast runs `restoreSchedules`
  (timers set inexactly meanwhile become exact; checked on Android 12: `window=0` after `appops … allow`, the timer
  rang from the background); with exact alarms refused `schedule()` sets the alarm with `setAndAllowWhileIdle`
  and keeps its due time, no "Upcoming" (checked on Android 12: "Missed alarm: 18:52 · Test — Couldn't ring …");
  `AlarmSound.accept` returns `Picked?` and refuses a file without a persistable grant (toast `sound_not_kept`;
  the refusal itself is untested, a normal pick checked); `rememberSoundTitle` (Dispatchers.IO);
  `MissedNotice.kt` + `createNotificationChannels`; TimerScreen closes gone dialogs in effects; the preview takes
  transient audio focus; Robolectric `sdk=36` (CI cache key includes `robolectric.properties`). 340 tests.
- GitHub Releases with the signed APK are kept for the **last three versions only** (older ones deleted
  2026-11-29 at the user's request; the git tags stay); see §3 for how they're made.
- It builds and lints cleanly. Everything below was **tested by hand on the emulator**.
  Since 2.5 there are automated tests (now **381**: `./gradlew testDebugUnitTest`, ~30 s, JVM +
  Robolectric; see README "Automated tests" and §7).
- 2.6: screen-size, rotation, large-text and screen-reader fixes (§5 "Screens").
- Version history: **`CHANGELOG.md`** (moved out of this file 2026-11-29). The 3.8 keypad easter egg is left
  out of it on purpose (see §5).


- **Emulator apps** (rebuilt 2026-11-22 after the emulator reset, see §8): `com.example.alarmclock`
  is the old debug build (**v1.0** code now) with the user's alarm. `io.github.henriksten65.alarmclock`
  is the release APK (2.9). `io.github.henriksten65.alarmclock.debug` is the
  current debug build. The two new ones have no alarms; Keyboard time entry + 24-hour typing in both.
  The emulator's own dark theme is **off** (`cmd uimode night no`); system clock set to 24-hour.
- **Emulator state:** the AVD `Medium_Phone_API_37.0` runs as `emulator-5554`. It contains the user's
  **09:54 one-time alarm (switched off)** and a "Test 10:58" alarm in `com.example.alarmclock`; don't
  delete them. Lock screen: swipe; alarm volume 6/7. `test_tone.wav` is no longer on the emulator.
  **Start it with a cold boot (`emulator -avd Medium_Phone_API_37.0 -no-snapshot-load`)**: its only
  snapshot is from 2026-11-18 and a quick boot resets the storage to that day.
- **Android 12 emulator:** AVD `Android12_API31` (Pixel 5, API 31 Google APIs x86_64, test data only), started
  with `emulator -avd Android12_API31 -no-snapshot-load -port 5556` next to the other one. `avdmanager`
  (cmdline-tools in the SDK; both they and the API 31 image had gone from `~/Android/Sdk` and were reinstalled
  2026-11-29 for 3.17 with `sdkmanager --sdk_root=$HOME/Android/Sdk`) writes new AVDs to `~/.config/.android/avd`; the emulator reads
  `~/.android/avd`, so move them (and fix `path=` in the .ini). With two emulators, set
  `ANDROID_SERIAL=emulator-5556` for adb, `ui.py` and `smoke.sh`.

## 3. Build & run (environment specifics)

- **JDK:** the system Java and Android Studio's bundled JBR are both **JDK 25**, so Gradle
  must be **≥ 9.1** (now 9.9.2; AGP 8.x doesn't run on Gradle ≥ 9.6). Build with:
  `JAVA_HOME=/mnt/data2/dev/android-studio/jbr ./gradlew installDebug`
- **`tools/release.sh`** (since 2026-11-28) does both: `bump X "Co-Authored-By: …"` for "save as version X", and
  `publish X notes.md` for a release (asks before pushing). The manual steps it automates:
- **GitHub Release** (when the user asks for "a release"): after the version commit + tag are
  pushed, `gh release create vX <apk> --repo henriksten65/alarm-clock --title "Alarm Clock X"
  --notes-file <notes> --verify-tag --latest`. Notes follow the earlier ones (`gh release view
  v2.4`): New in X / Recent changes / Features / Install (2 steps, "installs over … keeps your
  alarms") / SHA-256 of the APK. Then `gh release download` it again and compare the checksum.
- **Release APK:** `./gradlew assembleRelease` →
  `app/build/outputs/apk/release/AlarmClock-<version>-release.apk`, signed with
  `~/.android/keystores/alarmclock-release.jks` (alias `alarmclock`). The passwords are in the
  gitignored `keystore.properties` in the repo root. Without that file the release APK is
  unsigned. The user was told to back both up: every update must use the same key.
- Versions (upgraded 2026-11-22, patch upgrades 2026-11-24): AGP 9.5.2 · Gradle 9.9.2 · Kotlin 2.4.21 · Compose BOM 2026.11.01 ·
  core 1.19.1 · lifecycle 2.11.1 · activity 1.13.0 · Robolectric 4.18.1 · compileSdk **37.1** (required by
  these AndroidX versions; platform `android-37.0` is installed, `android-36` was auto-installed too; Compose BOM 2026.11 needs 37.1: `android-37.1` installed 2026-11-24, set with `compileSdk { version = release(37) { minorApiLevel = 1 } }`) ·
  targetSdk **37** (since 2.9) · minSdk 26. AGP 9 has built-in Kotlin: the `kotlin-android` plugin was removed (keep the
  `kotlin-compose` plugin; its version sets the Kotlin version). Versions were picked ≥ ~2 weeks old;
  since 2026-11-24 all are the newest; no lint or Kotlin compiler warnings (check with `--rerun-tasks` to see compiler warnings).
- **targetSdk 37** (Android 16 + 17 behaviour changes), checked on the API 37 emulator: the alarm rings
  with sound with the screen off (`dumpsys audio`: `state:started`, `mutedState:none`); Back on the ring
  screen still only shows the hint (predictive back; we use `OnBackPressedCallback`); "Turn up" still
  sets the volume. Android 17's background-audio hardening allows our case: a non-short foreground
  service playing `USAGE_ALARM` with the exact-alarm permission. `dumpsys audio` → "Hardening
  enforcement" logs "background playback would be muted … level: full … USAGE_ALARM" for every ring
  (also at target 35 and for the old app): that's what the strict test mode
  (`cmd audio set-hardening enable`) would do, not the normal behaviour. Watch this if a future Android
  tightens it; a fix would be to start the service with while-in-use rights.
- **Since Compose 1.12:** Escape on a hardware keyboard closes a dialog (Back still hides the keyboard
  first). `mkalarm.sh` now hides the keyboard with Back. Under Robolectric, opening the typed-time dialog
  on top of the edit dialog hangs, so `AlarmListScreenTest.addAnAlarm` doesn't retype the time. Likewise the timer
  `LabelDialog` hangs over the Timer screen (and under `PHONE_SCREEN`), so `LabelDialogTest` drives it alone.
- SDK: `~/Android/Sdk` (`local.properties`); adb: `~/Android/Sdk/platform-tools/adb`.
- Android Studio lives in `/mnt/data2/dev/android-studio`. "No target device found" in Studio
  just means the emulator isn't running; start it from Device Manager.
- The repo has a **local** git identity: user `henriks`, email = the GitHub no-reply address
  `17674524+henriksten65@users.noreply.github.com`. The history was rewritten to it before the first push,
  so the user's Gmail address isn't public; keep it that way.
- **GitHub:** public repo `github.com/henriksten65/alarm-clock` (remote `origin`). `gh` is logged
  in as `henriksten65`. Push `main` and the tags (`git push --follow-tags`) when the user asks. Commit messages end with the
  `Co-Authored-By` attribution line that the harness specifies.

## 4. Architecture (where things are)

`app/src/main/java/io/github/henriksten65/alarmclock/`

| File | Role |
|---|---|
| `Alarm.kt` | Data class: `id, hour, minute, label, enabled, days` (bitmask, bit `d-1` per `Calendar` day; 0 = one-time), `snoozedUntil` (epoch ms, 0 = none), `soundUri` (null = sound from Settings), `skippedAt` (one skipped occurrence, epoch ms; only counts while it equals the next occurrence, so it lapses by itself). `nextTriggerMillis()`, `nextRingMillis()` (snooze-aware), JSON incl. migration from old `repeatDaily` |
| `AlarmRepository.kt` | Alarms as JSON in SharedPreferences, exposed as `StateFlow`. `nextId()` uses a persisted counter (`last_id`), so ids are never reused |
| `AppSettings.kt` | Settings `StateFlow`s: `timeEntryMode` (DIAL/KEYBOARD), `keyboard24Hour`, `alarmSoundUri`, `snoozeMinutes`, `autoStopMinutes`, `vibrate`, `gradualVolume`, `showSkipNext`, `keypadLayout` (CALCULATOR/PHONE), `themeMode` (SYSTEM/LIGHT/DARK); plain `lastTab` |
| `Storage.kt` | `deviceProtectedPrefs()`: device-protected storage for Direct Boot, plus a one-time move from normal storage; `parseJsonList` (item by item) and `keepUnreadable` (`<key>_unreadable` copy) |
| `Timer.kt` | The timers (`Timer` object + `TimerState` list as JSON in device-protected prefs `timer`, key `timers`; `last_id` (ids never reused), `duration` = last keypad time). Each: `setExactAndAllowWhileIdle(ELAPSED_REALTIME_WAKEUP)` → `TimerReceiver` `TIMER_DONE` (extra `EXTRA_TIMER_ID`, data `timer://id` keeps PendingIntents apart) → `AlarmService` with id `Timer.ringId(id)` = −1000 − id (`timerIdOf` maps back), so it rings like an alarm. Ongoing countdown notification per timer (id 3000 + timer id, channel `timer`). Finished/reset timers stay IDLE in the list. `restore()` from `BootReceiver` (boot/update/time change): same boot → elapsed time; new boot (`Settings.Global.BOOT_COUNT`) → wall clock, rings if < auto-stop late. 3.0's single timer (flat prefs keys) is moved to timer 1 on first load |
| `TimerReceiver.kt` | Timer done + notification actions (Pause/Resume/+1 min/Reset), per timer id |
| `ui/MainScreen.kt` | Alarms / Timer tabs: `NavigationBar`, or `NavigationRail` below 480 dp height; Back leaves the app from every tab (since 3.12; before, Back on Timer/Stopwatch → Alarms); the app reopens on the last tab (`AppSettings.lastTab`). `MainActivity` keeps the tab (saved state; `EXTRA_TAB` from the timer notification) |
| `ui/Reorder.kt` | Drag to reorder a plain Column (Timer list): `ReorderState` (dragged id, offset, target index, displacement of the others), `DragHandle` (≡, gestures, Move up/down actions), `DragHandleIcon` (not in icons-core) |
| `ui/TimerScreen.kt` | Keypad entry with label (`timerDigitsToMillis`, hhmmss from the right; shown alone when there are no timers, else after +), timer cards (one shared 100 ms tick), `LabelDialog`; keypad side-by-side above 560 dp width |
| `UpcomingAlarm.kt` | "Upcoming alarm" notification 2 h before: a second AlarmManager alarm (`setExactAndAllowWhileIdle`, action `UPCOMING`) per alarm, kept in step by `AlarmScheduler.schedule`/`cancel`; posted right away if the alarm is < 2 h away; hidden when it rings; Dismiss → `AlarmScheduler.dismissUpcoming` |
| `AlarmScheduler.kt` | `setAlarmClock` scheduling, cancel, `rescheduleAll(catchUpMissed)`, `snooze`, `cancelSnooze`, `stopRinging`. Remembers each alarm's due time (`due_times` prefs) to find alarms missed while the phone was off |
| `AlarmReceiver.kt` | Alarm fired: clears the snooze, reschedules repeating alarms / disables one-time alarms, starts the service. Also handles Snooze/Dismiss actions |
| `AlarmService.kt` | Foreground service (`systemExempted` on 14+, mediaPlayback before): transient audio focus, sound fallback chain (`prepareAsync`, next sound on error or after `PREPARE_TIMEOUT_MILLIS`), optional volume ramp, vibration, ringing notification with full-screen intent, 10-min auto-stop, `ringing` / `ringingTimers` StateFlows. The "Missed" notices are in `MissedNotice.kt`, all channels in `createNotificationChannels` (`Notifications.kt`) |
| `AlarmSound.kt` | Sound picker intent, display name, `accept` (persist read access), `releaseUnused` (at app start) |
| `AlarmHealth.kt` | Checks + settings intents behind the warning banners |
| `BootReceiver.kt` | `LOCKED_BOOT_COMPLETED`, `BOOT_COMPLETED`, package replaced, time/timezone change, exact-alarm permission change → `rescheduleAll` |
| `RingActivity.kt` | Full-screen ring UI over the lock screen (directBootAware); Back handling |
| `MainActivity.kt` | Creates channels, asks for POST_NOTIFICATIONS, **auto-opens RingActivity** when an alarm is ringing |
| `TimeFormat.kt` | Time formatting, weekday names/order, "Weekdays/Weekends/Mon, Wed" text, countdown texts |
| `ui/AlarmListScreen.kt` | Main screen: banners, Ringing card, next-alarm summary, the list, undo snackbar; pieces in `ui/AlarmCards.kt`, `ui/EditAlarmDialog.kt` (+ sound chooser, M3 TimePicker), `ui/SettingsDialog.kt`; actions in `AlarmActions.kt` |
| `ui/KeyboardTimeDialog.kt` | Custom typed-digits time entry on the app keypad (`alarmRules`, `alarmTime`, `parseDigits`: "630" → 6:30) |
| `ui/TimeParts.kt` | Shared part entry for the alarm dialog and the Timer: `TimeParts` (digits per part, `active` part or null = whole time, `replacing`), `TimePartRules` (split/join of whole-time digits, `fullAfter`), `TimePartsDisplay` (tappable parts) |
| `ui/DaySelector.kt` | Seven round toggle buttons, in the locale's week order |
| `res/raw/fallback_alarm.wav` | Generated beep, last-resort sound (readable before unlock) |

Manifest: `AlarmReceiver`, `BootReceiver`, `AlarmService` and `RingActivity` are
`directBootAware`. Permissions: `USE_EXACT_ALARM` (33+) / `SCHEDULE_EXACT_ALARM` (≤32),
`POST_NOTIFICATIONS`, `USE_FULL_SCREEN_INTENT`, `FOREGROUND_SERVICE(_SYSTEM_EXEMPTED, _MEDIA_PLAYBACK)`,
`RECEIVE_BOOT_COMPLETED`, `VIBRATE`, `WAKE_LOCK`.

## 5. Key decisions and why

- **`AlarmManager.setAlarmClock()`** for every alarm: exact, fires in Doze, shows the
  system alarm icon, and lets the receiver start a foreground service from the background.
- **SharedPreferences + JSON** instead of Room: little data, simple, and easy to move to
  device-protected storage.
- **Direct Boot** (v1.3): without it, a phone that reboots overnight (e.g. an automatic
  update) never rings until it's unlocked. Verified with a real PIN and reboot.
- **Sound fallback chain:** chosen sound → system default alarm → ringtone → notification →
  bundled `fallback_alarm.wav`. Before the first unlock the user's file isn't readable; in
  testing Android's cached default (`/data/system_de/0/ringtones/alarm_alert_cache`) played.
- **Alarm sound**: a global one in Settings, plus an optional sound per alarm ("Default" = the
  Settings sound). File read permissions are released only at a fresh app start, when no alarm
  or setting uses the file, so Undo/cancel never leaves an alarm with an unreadable file.
- **Snooze length, auto-stop and vibration are global settings** (like the alarm sound).
- **Appearance (light/dark)** is applied in Compose only: `AlarmClockTheme` reads `themeMode` and
  re-calls `enableEdgeToEdge` with a matching `SystemBarStyle` so the status-bar icons contrast.
  The window theme (`themes.xml`) and notifications still follow the phone; no AppCompat needed.
- **Missed while off**: after boot / app update (`catchUpMissed`; not on time/zone changes), an
  alarm whose stored due time passed rings now if less than the auto-stop time late, otherwise
  posts "Missed alarm … The phone was off when it was due" (one-time → off, repeating → next day).
  If the due time is after the phone last started (`now - elapsedRealtime()`), the phone was on and
  something stopped the app instead: the text is "Blocked by the phone's power saving or battery
  settings" (`missed_blocked`). Reported 2026-12-07: a Ulefone in "super power saving mode" (only
  whitelisted apps run; the system Clock still rang) — nothing an app can do; checked on the emulator
  with `am force-stop` after setting an alarm.
- **FGS type `systemExempted`** (14+): `mediaPlayback` can't start during the BOOT_COMPLETED
  allowance on Android 15+ (crash: "FGS type mediaPlayback not allowed to start from BOOT_COMPLETED").
- **Weekdays as a `Calendar`-based bitmask**; `repeatDaily: true` migrates to all seven days.
  Day buttons follow the locale's first day of the week (Monday on the emulator).
- **Custom keyboard time entry**: digits are typed freely; the last two are the minutes
  ("630" → 6:30, "1845" → 18:45, "7" → 7:00). AM/PM switch on 12-hour phones unless
  "Typed times use 24-hour clock" is on. The field starts fully selected so typing replaces it.
- **Changing one part** (user's request 2026-12-01, option 1 of several offered): tapping the hour or
  minutes (Timer: h/m/s) selects only that part; two digits fill it and select the next part (alarm
  hour 3–9 after one digit). Typing without tapping keeps the old whole-time rules, so "630" still
  works. Since then the alarm dialog always shows the app keypad (Phone layout too, not the IME):
  parts can't be done reliably with the phone's keyboard (cf. the rejected M3 `TimeInput`).
- **The ringing state is an in-process `StateFlow`** in `AlarmService`. The app uses it for the
  Ringing card, to open the ring screen when launched, and to stop ringing when the alarm is
  switched off or deleted. This makes an alarm stoppable even with notifications blocked.
- **Banners:** "notifications off" takes precedence over "full-screen off" (FSI needs
  notifications anyway), and "Do Not Disturb silencing alarms" over "volume low". The
  volume check is **"at minimum or muted"**, not "0": on this Android the alarm stream's
  minimum is 1/7. "Turn up" sets about 2/3 of max.
- **Snooze** stored on the alarm (`snoozedUntil`) so it shows in the UI and survives
  reboots. For a repeating alarm, the snooze replaces the pending regular trigger (same
  PendingIntent); the regular schedule is recomputed when the snooze fires or is cancelled.
- **Undo** uses an Indefinite snackbar wrapped in `withTimeoutOrNull(15 s)` (the standard
  "Long" of 10 s was too short), plus a ✕ button.
- **Next-alarm countdown rounds up** (consistent with the "Alarm set for …" toast) and
  recomputes on every minute boundary **and** whenever the alarm list changes.
- **Screens** (2.6): the edit and settings dialogs scroll; dialog state is `rememberSaveable`
  (the edited alarm via `AlarmSaver`, JSON), so rotation keeps open dialogs and changes; content is
  capped at 640 dp (`MAX_CONTENT_WIDTH`); below 480 dp window height "Add alarm" moves to the top bar;
  sound buttons in Settings use `FlowRow`; day buttons: touch area = 1/7 of the row × ≥ 48 dp, circle
  ≤ 56 dp; switch/delete have "06:30 Work alarm" descriptions. Checked on the emulator at 360×640 dp,
  411×914 dp, 800×1280 dp, landscape and font scale 1.5 (`wm size`/`wm density`/`settings put system
  font_scale|user_rotation`; reset afterwards).
- **Translations** (2.7): `values-sv|de|fr|es|pt` (pt = Brazilian wording), plus `app_name` in
  `src/debug/res/values-*`. `androidResources.localeFilters` keeps only these languages (no mixed
  library strings); `generateLocaleConfig` + `res/resources.properties` give Android 13+'s per-app
  language setting. fr/es/pt plurals have `one`/`many`/`other`. `TranslationsTest` checks keys,
  placeholders and plural forms. Card rows (snooze/skip) use `FlowRow` so long button texts
  ("Nicht auslassen") move to their own line. Checked every language on the emulator with
  `cmd locale set-app-locales <pkg> --locales de-SE` (reset with `--locales ""`). Note: a plain
  `en` app locale means en-US, i.e. a 12-hour clock, which breaks `mkalarm.sh`.
- **Upcoming-alarm channel** (`upcoming`) is IMPORTANCE_DEFAULT with no sound/vibration, not LOW:
  Android puts LOW ones under "Silent" and hides their status-bar icon, and the point is the icon.
  (A first build used a LOW channel `upcoming_alarms`; importance can't be raised later, hence the new
  id. It only ever existed in the emulator's debug build.)
- **Timer rings through `AlarmService`/`RingActivity`** (id `Timer.RING_ID`) to reuse the sound
  fallback chain, vibration, auto-stop, full-screen intent and "opening the app goes to the ring screen".
  Not `setAlarmClock` (that would show the timer as the phone's "next alarm"); the timer notification
  is a plain ongoing notification, not a foreground service (Android 14+ lets users swipe it away;
  the timer keeps running).
- **One composition tree for both orientations** (`MainScreen`, fixed 2026-11-25): only the NavigationBar
  (Scaffold `bottomBar`) or the NavigationRail (first child of a `Row`) is switched; the tab's screen is always
  at the same place. Separate `Row`/`Scaffold` trees gave different `rememberSaveable` keys per orientation, so
  rotating closed open dialogs and rotating back resurrected older state. `RotationTest` guards this.
- **Easter egg** (user's request, 2026-11-25, after 3.7): three secret 10-digit sequences on the app's keypads (Timer,
  calculator time dialog; not the phone keyboard or hardware keys) show a "Greetings, Master!" toast. Stored only
  as SHA-256 hashes in `ui/Keypad.kt` (`SecretSequence`) because the repo is public; the user knows the digits.
  Deliberately not in the README.
- **Back on the ring screen** is consumed while ringing (hint toast); Home is still allowed.
- **Time changes** (eighth review round): AOSP's AlarmThread sends TIME_CHANGED and then, in the same loop,
  delivers the alarms the clock jumped past; our TIME_SET receiver usually runs first, but the FIRE is already
  on its way. So `rescheduleAll(catchUpMissed = false)` must never switch off an alarm the FIRE is for, and
  must not schedule "now" for a repeating alarm (it would ring twice). See `REVIEW_NOTES.md`.

## 6. Rejected approaches (don't retry these)

- **Gradle 8.x**: doesn't run on JDK 25 (the build fails with just "25.0.x").
- **Framework `TimePickerDialog`**: old teal Holo look; replaced by M3 `TimePicker`.
- **M3 `TimeInput`** for keyboard entry: it didn't replace existing digits on typing and
  didn't reliably move from hours to minutes. Replaced by `KeyboardTimeDialog`.
- **Renaming `mipmap-anydpi-v26` → `mipmap-anydpi`** (lint suggestion): aapt2 then failed
  with "resource mipmap/ic_launcher not found". Keep `-v26`.
- **Warning at alarm volume 0**: impossible on this Android (min 1).
- **`SnackbarDuration.Long`** for Undo: too short.
- **Testing "phone off" with `am force-stop`** (doesn't clear AlarmManager alarms on this Android)
  or `pm disable` of a component (not allowed for the shell). What worked: switch the alarms off,
  wait past the due time, write the saved `alarms.xml`/`due_times.xml` back with
  `run-as … sh -c 'cat > …'` (app force-stopped), then `adb reboot`.
  But careful: on 2026-11-21 a test alarm set just before `am force-stop` never rang and was gone
  from `dumpsys alarm`, so don't force-stop between creating a test alarm and its ring.

## 7. Testing workflow (how things were verified)

The user wants each change **checked thoroughly on the emulator** before committing.
Tools used:

- `tools/emulator/ui.py`: `dump`, `tap TEXT
  [--near TEXT2]`, `has TEXT` via `uiautomator dump`. `tools/emulator/mkalarm.sh HHMM
  [Monday …]` creates an alarm through the UI (needs Keyboard time entry + 24-hour typing;
  set `LABEL=Wake%sup` for a label, since `%s` is a space in `adb input text`).
- Package names below: debug builds are `io.github.henriksten65.alarmclock.debug`, release
  `io.github.henriksten65.alarmclock`. `run-as` works only on the debug build. Prefs:
  `/data/user_de/0/<package>/shared_prefs/{alarms,settings,due_times}.xml`.
- Check scheduling: `adb shell dumpsys alarm | grep -A2 io.github.henriksten65.alarmclock | grep origWhen`.
- Check ringing: `dumpsys activity services io.github.henriksten65.alarmclock` (ServiceRecord),
  `dumpsys audio | grep USAGE_ALARM | grep state:started`, `dumpsys media.player` (open file).
- Alarm volume: **`adb shell cmd audio set-volume 4 N`** / `get-stream-volume 4`
  (`cmd media_session volume` silently doesn't work here).
- DND: `cmd notification set_dnd none|priority|off`.
- Phone dark theme: `cmd uimode night yes|no` (set back to `no`). To check colours without
  looking, `screencap -p` and sample a background pixel (dark ≈ `(13,14,18)`, light ≈ `(250,248,254)`).
- Ring screen on demand: ``T=$(adb shell date -d @$(( $(adb shell date +%s) + 60 )) +%H%M);
  tools/emulator/mkalarm.sh $T``, then wait until `ui.py has Dismiss`.
- Notifications: after tapping "Don't allow", `pm grant` alone doesn't work; first run
  `pm clear-permission-flags io.github.henriksten65.alarmclock android.permission.POST_NOTIFICATIONS user-set user-fixed`.
  Revoking notifications also reset `USE_FULL_SCREEN_INTENT`; fix with
  `appops set io.github.henriksten65.alarmclock USE_FULL_SCREEN_INTENT allow`.
- Direct Boot test: `locksettings set-pin 1234`, create an alarm, `adb reboot`, don't unlock
  (`dumpsys user` shows `RUNNING_LOCKED`), wait for the ring; afterwards unlock,
  `locksettings clear --old 1234`, then `locksettings set-disabled false` (otherwise the lock
  screen stays fully disabled).
- The screen sleeps during long tests: `svc power stayon true` (set back to `false` afterwards).
- After every test, delete the test alarms and leave the user's 09:54 alarm alone.

### Automated tests (added for 2.5)

- `app/src/test/`: plain JVM tests plus Robolectric 4.18.1 (`robolectric.properties`: sdk 36, since 3.17) and
  Compose UI tests (`createComposeRule`). They run on JDK 25 (warnings about `System::load` are harmless).
- `TestSupport.resetAppState()` clears the singletons (`AlarmRepository`/`AppSettings` instance,
  `AlarmService._ringingAlarmId`) by reflection before each test; tests fix the zone to Europe/Berlin.
- UI tests use `PHONE_SCREEN` (`w411dp-h891dp-mdpi`); Robolectric's default 320×470 dp screen hid buttons.
  `AlarmListScreenTest` steps the Compose clock by hand (`settle()`), except the settings test.
- **Pitfalls found:** (1) `weight(1f).aspectRatio(1f)` in `DaySelector` made Compose re-measure the
  edit dialog forever under Robolectric (random 60 s hangs); now the buttons get an explicit size from
  `BoxWithConstraints`. (2) `KeyboardTimeDialog` requested focus from outside the dialog's
  composition ("FocusRequester is not initialized"); the `LaunchedEffect` is now inside the dialog.
  (3) Robolectric's `AlarmManager` doesn't throw when exact alarms are disallowed; since 3.17
  `ExactAlarmsRefusedTest` uses a shadow (`ShadowAlarmManagerWithoutExactAlarms`) that throws like Android 12. (4) `StateRestorationTester` with a dialog open sometimes hangs, so
  rotation is tested only on the emulator (plus an `AlarmSaver` round-trip test). (5) Robolectric's
  text measuring differs from a phone's: it did not reproduce the squeezed German button, so that
  is checked on the emulator only. (6) A crash or hang in one Compose test can make later ones in the same
  JVM hang; when that happens, run classes one by one (`--tests …`) to find the culprit. (7) The sound is prepared asynchronously: `AlarmServiceTest.start` idles the main
  looper. With the 1 s fake sound looping, `idleFor` over many seconds hangs; give such tests a long `MediaInfo`.
  (8) `Timer.onDone` ignores early alarms, so tests let the time pass with `TestSupport.timerDone(id)`.

## 8. Open questions / unresolved issues

- **Not yet done from the improvement list:**
  - *Extra features:* (translations done in 2.7: sv, de, fr, es, pt).
  - *Publishing:* the user only wants an APK to install directly for now (2026-11-21). Still open
    for a later Play release (targetSdk is 37 now, above Play's requirement of 36):
    Console declarations (exact alarms, full-screen intent, systemExempted FGS), privacy policy,
    data-safety form, store graphics; an AAB (`bundleRelease`) instead of an APK.
- **Emulator reset (2026-11-22):** the emulator process exited overnight (cause unknown). Starting it
  again with a normal (quick) boot loaded the AVD's only snapshot, `default_boot` from 2026-11-18, which
  reset its storage to that day: the 2.x installs, the old app's state and settings were lost. Rebuilt:
  `com.example.alarmclock` (v1.0 there now) has a "Test 10:58" alarm and the user's **09:54 one-time
  alarm (off, no label)** written back into its prefs; release 2.7 and the debug build reinstalled with
  Keyboard + 24-hour typing; system 24-hour clock on; region not restorable from the shell (default);
  `test_tone.wav` gone. **Start the emulator with `-no-snapshot-load` (cold boot)** so the current disk
  state is kept, or let Android Studio save quick-boot state on a clean exit.
- **Unexplained emulator restart** at about 10:33 on 2026-11-20 during testing. Dropbox only had
  `SYSTEM_RESTART`, with no app or system_server crash. Probably not the app; watch for a repeat.
- **When the phone is unlocked and in use**, Android shows the alarm as a heads-up
  notification instead of opening the ring screen (platform behaviour; the user was told).
  Also cosmetic: the heads-up notification overlaps the top of the ring screen.
- **Appearance is Compose-only:** the window background before Compose draws, and all
  notifications (incl. the heads-up alarm), still follow the phone's theme. Not noticeable so far.
- Lint is clean (since 3.5); since 3.14 warnings are errors.
- Not checked on the emulator: the volume ramp itself (Android's `dumpsys audio` doesn't show a player's own
  volume; the unit test covers it), the DST fix (unit tests) and the notification-intent fix (the emulator's
  debug build has no alarm with id 1 or 2; unit test).
- **Checked on Android 12 (2026-11-29, AVD `Android12_API31`, Google APIs image):** with
  `appops set <pkg> SCHEDULE_EXACT_ALARM deny` and the app in the background, a 15 s timer's inexact alarm
  fired, Android refused the foreground service (`ForegroundServiceStartNotAllowedException` in logcat), and the
  app posted "Missed timer: 0:15 — Couldn't ring: alarms & reminders aren't allowed for this app"; no crash.
  Moving Svenska above English in Settings → Languages renamed all channels ("Ringande alarm", "Missade alarm",
  "Kommande alarm", "Stoppur") without opening the app, and back again. `smoke.sh` passes there too.
  The emulator check of the DST card fix only shows no regression (it isn't the spring-forward day; unit test).
- On the emulator, Gradle installs the **debug** build as `io.github.henriksten65.alarmclock.debug`
  (launcher name "Alarm Clock Debug"); `io.github.henriksten65.alarmclock` is the older release APK. Test the
  debug one: `am start -n io.github.henriksten65.alarmclock.debug/io.github.henriksten65.alarmclock.MainActivity`.

## 9. Immediate next step

Nothing is half-finished. **Ask the user what to do next**, offering the remaining items
from §8 (extra features, or preparing for publishing). Follow the established workflow:
implement → build/install → test thoroughly on the emulator (and fix what you find) →
update `README.md` → commit (one commit per item if asked) → when the user says "save as
version X", bump `versionCode` (+1) and `versionName` in `app/build.gradle.kts`, commit
"Alarm Clock version X", and add an annotated tag `vX`. Push / make a GitHub Release only
when asked (§3).

## 10. Key artifacts

- Repo: `/mnt/data2/dev/Claude/code/alarm-clock` (branch `main`, tags `v1.0`–`v1.3`, `v2.0`–`v2.10`, `v3.0`–`v3.13`),
  pushed to `github.com/henriksten65/alarm-clock`
- `README.md`: user-facing feature list, layout, permissions (kept up to date with each change)
- `HANDOFF.md`: this file
- `tools/emulator/ui.py`, `tools/emulator/mkalarm.sh`: emulator UI helpers
- `app/src/main/res/raw/fallback_alarm.wav`: bundled fallback sound
- Session transcript PDFs: `/mnt/data2/dev/Claude/notes/alarm-clock-sessions/AlarmClock-2.4-session.pdf`,
  `AlarmClock-2.7-session.pdf`, `AlarmClock-2.8-session.pdf` and `AlarmClock-2.9-session.pdf` (the
  2.5–2.9 session: tests, screens, translations, library upgrade, target SDK 37; the 2.7 and 2.8 ones
  are the same session up to those versions), kept **outside
  the repo** on purpose (user's choice; don't commit transcripts). It was rendered from the
  session JSONL with reportlab in a throwaway venv, with the Gmail address redacted.
- Claude memory: `~/.claude/projects/-mnt-data2-dev-Claude-alarm/memory/` (build environment, handoff pointer)
