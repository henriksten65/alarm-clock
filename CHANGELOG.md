# Changelog

What changed in each version of Alarm Clock, newest first. Releases with the signed APK are on
[GitHub Releases](https://github.com/henriksten65/alarm-clock/releases).

## Unreleased

- Timers can be put in your own order: drag a timer's ≡ handle up or down (the list scrolls at its
  top and bottom edge; screen readers get Move up / Move down).
- Settings → Timer list → Closest first: ringing timers at the top, then running ones by time left,
  then paused ones, then the others by their set time.
- When an alarm stops by itself (or is snoozed or dismissed) just as another alarm or timer goes
  off, e.g. two alarms set the auto-stop time apart, the second one now rings instead of being
  silenced and reported as missed.
- Deleting an alarm and then rotating the phone within the 15 s no longer loses the Undo (and with
  it the alarm).
- Saving an alarm's edit dialog no longer undoes a skip set while it was open (Dismiss on the
  "Upcoming alarm" notification), and no longer cancels a snooze when the time and days are
  unchanged (e.g. only the label or snooze length was changed).
- A timer that ended long before the phone was restarted gets a "Missed timer … The phone was off
  when it was due" notification instead of silently going back to its set time.
- "Next alarm … in …" is right as soon as the screen comes back on (it could be stale for up to a
  minute).
- The stopwatch numbers laps correctly past its 999-lap limit.

## 3.22

- A repeating alarm no longer rings a second time the same morning when the clock is set back or
  the time zone moves west after it rang (e.g. driving across a border). After crossing the date
  line eastwards, the next morning still rings. Switching the alarm off and on again forgets which
  ring it had.
- A one-time alarm whose snooze the clock jumped past (moved forward by hand or by the network)
  rings instead of being switched off silently.
- A sound file that is slow to open (e.g. one a cloud app downloads first) no longer freezes the
  ring screen or Settings; after 5 s the next sound is tried, as intended.
- Developer: `tools/emulator/smoke.sh` (and the CI smoke job) passes again; it failed since 3.18.

## 3.21

- An alarm missed while the phone was on (a power saving mode or battery setting kept the app from
  ringing, e.g. "super power saving mode" on some phones) no longer says "The phone was off when it
  was due" in its "Missed alarm" notification, but "Blocked by the phone's power saving or battery
  settings".

## 3.20

- The Snooze button on the ring screen is as large as Dismiss, with larger text, and now clearly
  looks like a button (a filled background with a border instead of a thin outline that barely
  showed). Same for +1 min when a timer rings.

## 3.19

- Typed times (alarm Keyboard mode and the Timer): tap the hour or the minutes (on the Timer also
  the seconds) to change only that part; the rest stays. Typing straight away still replaces the
  whole time as before (`630` → 6:30).
- The alarm time dialog always uses the app's keypad, also with the Phone layout (1 2 3 at the top)
  instead of the phone's keyboard.

## 3.18

- When a timer rings, "Time's up" is larger and the timer's name or set time ("5:00 timer") is as
  large as the clock above it, so the clock no longer looks like the time the timer was set for.
- The ring screen scrolls when it doesn't fit (a phone in landscape, a long timer label), so Stop and
  Snooze can always be reached.

## 3.17

- Android 12/12L with "Alarms & reminders" off: an alarm now gives a "Missed alarm … Couldn't ring"
  notice at its time instead of nothing, and timers ring again as soon as the permission is allowed.
- Picking an audio file that the app wouldn't be allowed to keep reading shows a message instead of
  crashing the app.
- The edit and settings dialogs no longer wait for a slow (cloud) app to tell a sound's name.
- Music or a podcast pauses while a sound preview plays.
- The tests run on Android 16.

## 3.16

- Alarms and timers keep the phone awake until their sound plays, so a phone with the screen off
  can't fall asleep in between (most noticeable with full-screen alerts turned off).
- If Android stops the app right after one alarm took over from another, only the newer one rings
  again (before, the older one rang briefly too and was reported missed twice).
- A running timer or stopwatch no longer wakes the phone many times a second while the app is in the
  background.
- No false "Missed alarm — the phone was off" after a reboot when an alarm couldn't be scheduled.
- CI also builds the release APK.

## 3.15

- **Timers that end together ring together**: "Time's up: Eggs, Tea", one Stop for all, +1 min starts each
  again. Before, the second pushed the first out with a "Missed timer" notice.
- Settings → **Timer sound**: timers can have their own sound (by default the alarm sound).
- Each alarm can have its **own snooze length** (in its edit dialog; by default the one from Settings).
- A Dismiss or Snooze tap on an alarm's notification that arrives after another alarm took over no longer
  stops that one.
- "Next alarm in …" updates right away when the phone's clock or time zone changes.
- The smoke test also runs in CI on an Android 14 emulator (pull requests and manual runs).

## 3.14

New:
- **Timer presets**: tap a saved length to start a timer with it.
- **Hold to dismiss** (Settings → Ringing): Dismiss has to be held, so it isn't hit half asleep.
- **Gradually louder** is on by default: the alarm starts quiet and reaches full volume in 30 s.
- The Snooze button says when the alarm rings again ("Rings again at 07:40").
- The "Upcoming alarm" notification says "tomorrow 00:05" for an alarm after midnight.
- The alarm list warns when battery use is restricted for the app.

Ringing is more reliable:
- Other audio pauses while an alarm rings. During a phone call the alarm plays quietly instead of not at all.
- If Android stops the ringing alarm, it starts again, and still stops at "Stop ringing after".
- An alarm that takes over from another plays its own sound, at full volume.
- Alarms in the hour skipped when the clocks go forward ring at the right time and show the right time.
- Alarms and timers are registered again when the app opens, e.g. after a force stop or restoring a backup.
- When Android doesn't allow an alarm or timer to ring, you get a notification saying so instead of a crash.
- A timer whose alarm was lost gets a "Missed timer" notification instead of resetting silently.
- After restoring a backup on a new phone, alarms with an audio file from the old phone go back to the default
  sound, with a notification saying so. Only alarms, settings and timer presets are backed up.
- Vibration uses the alarm vibration settings on Android 13 and later.
- The ring screen closes if the alarm already stopped, and keeps the alarm's or timer's name up to date.

Fixes:
- Tapping a timer or stopwatch notification opens its tab again.
- An "Upcoming alarm" notification you swiped away stays away when the app opens.
- Undo for a deleted alarm still works after switching tabs.
- Notification channel names follow the phone's language.

## 3.13

- A ringing **timer without a label shows its length** ("Time's up: 5:00 timer")

## 3.12

- All tabs equal: **Back** leaves the app from any tab; the app **reopens on the last used tab**

## 3.11

- **Edit timers** that aren't running (finished, reset or paused)

## 3.10

- Selection highlight on pre-filled keypad digits; "Skip next" can be hidden; sound preview ▶/■; settings gear on the Timer and Stopwatch tabs

## 3.9

- Bigger keys in the typed-time dialog (same as the Timer's); duplicated code consolidated (`Notifications.kt`, `ui/Layout.kt`)

## 3.7

- **Number keypad** setting (calculator layout by default, app keypad in the typed-time dialog); rotating keeps open dialogs and typed text

## 3.6

- **Stopwatch tab**: one stopwatch with Start/Lap/Pause/Resume/Reset, hundredths, laps (lap time + total, newest first), count-up notification with buttons; survives updates, clock changes and reboots

## 3.5

- **Compose upgrade**: Compose BOM 2026.11.01, compileSdk 37.1 (`android-37.1` installed by the user); lint shows no warnings

## 3.4

- **Maintenance**: lint warnings fixed (toUri, mipmap-anydpi, InlinedApi note); Gradle 9.9.2, AGP 9.5.2, lifecycle 2.11.1, Robolectric 4.18.1. Compose BOM kept (2026.11.01 needs compileSdk 37.1)

## 3.3

- **Missed notice on takeover**: when another alarm or timer rings while one rings, the stopped one gets "Missed alarm/timer … — Stopped ringing when a timer/another alarm went off"; a timer that rings until auto-stop gets "Missed timer" too. User decided: finished timers stay in the list; card text colour stays

## 3.2

- **Several timers with labels** (cards, + to add, tap label to rename, × to delete; one notification each); ring screen follows whatever rings now

## 3.1

- New alarm with Keyboard time entry opens on the typed-time dialog with the keypad up (`mkalarm.sh` no longer taps the time)

## 3.0

- **Timer** tab (keypad entry, Pause/Resume/+1 min/Reset, countdown notification in the status bar, rings like an alarm)

## 2.10

- **Upcoming alarm** notification from 2 h before (status-bar icon, Dismiss skips that ring)

## 2.9

- **targetSdk 37** (Android 16/17 behaviour changes checked: background audio, predictive back)

## 2.8

- **Library upgrade**: AGP 9.5.1, Gradle 9.8.2, Kotlin 2.4.21, Compose BOM 2026.09.00, AndroidX, compileSdk 37

## 2.7

- **Translations**: Swedish, German, French, Spanish, Portuguese; per-app language on Android 13+; long button texts on cards wrap

## 2.6

- **Screens**: dialogs scroll and survive rotation, landscape top-bar "Add", tablet width cap, large-text wrapping, 48 dp day touch targets, screen-reader names on switch/delete

## 2.5

- **Automated tests** (147, `./gradlew testDebugUnitTest`); day buttons sized explicitly; keyboard focus requested inside the time dialog

## 2.4

- Settings → **Appearance**: same as phone (default), light, dark

## 2.3

- "Skip next" for repeating alarms (`Alarm.skippedAt`); cards refresh every minute

## 2.2

- Ready for installing directly: app id `io.github.henriksten65.alarmclock`, release signing, R8 minify + resource shrinking, debug builds get `.debug`

## 2.1

- Settings → Ringing (snooze length, stop-ringing-after, vibrate); sound per alarm; ringing service type `systemExempted` on 14+ (boot-window crash fix); alarms missed while the phone was off ring late or notify

## 2.0

- Undo after deleting an alarm (15 s snackbar; ids never reused)
- "Next alarm: tomorrow 07:30 · in 9 h 20 min" summary
- "Missed alarm" notification when an alarm rings 10 min undismissed
- Back on the ring screen doesn't hide a ringing alarm (shows a hint)

## 1.3

- **Direct Boot** (rings after a reboot before unlock); **ringing alarm can always be stopped from the app** (Ringing card, app opens the ring screen); **warning banners** (exact alarms, notifications off, full-screen alerts off, alarm volume at its lowest, Do Not Disturb silencing alarms); **visible, cancellable, persistent snooze**

## 1.2

- **Weekday selection** per alarm (replaces "repeat daily", with migration); **alarm sound setting** (system alarm sounds or any audio file)

## 1.1

- Settings dialog (gear icon); time entry by **clock dial** or **typing digits on the number keypad**; "Typed times use 24-hour clock" setting

## 1.0

- Base app: alarm list, add/edit, label, daily repeat, `setAlarmClock` exact alarms, foreground ringing service, full-screen ring screen over lock screen, snooze/dismiss, reschedule on boot/time change
