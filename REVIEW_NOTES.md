# Review notes

Decisions from code reviews, so later reviews don't raise them again. Newest first.

## Won't fix

- **A forward clock jump past a non-snoozed alarm's time** (2026-12-09): `rescheduleAll` on TIME_SET
  reschedules it from the new time, which looks like it loses today's ring. It doesn't: AOSP's AlarmThread
  sends the alarm's FIRE in the same loop iteration as TIME_CHANGED, before our receiver can call
  `setAlarmClock`, and the alarm stays on, so the FIRE rings. "Schedule now when the due time passed" would
  make a repeating alarm ring twice.
- **The phone's "next alarm" shows tomorrow for a one-time alarm after a forward clock jump past it**
  (2026-12-09): `rescheduleAll` sets tomorrow before the FIRE switches the alarm off; that later FIRE does
  nothing. Cosmetic.
- **`mLock` fairness in AlarmManagerService** letting our `setAlarmClock` run before the past-due FIRE is
  sent (2026-12-09): theoretical.

## Intentional

- **Save in the edit dialog switches a one-time alarm on again after Dismiss on its "Upcoming alarm"
  notification while the dialog was open** (user confirmed, 2026-12-10): saving an edited alarm switches it
  on. (A skip of a repeating alarm set that way is kept: `AlarmActions.saveEdit`.)
- **Saving an edit keeps a pending snooze only if the time and days are unchanged** (user's decision,
  2026-12-10); a changed time or days drops it, like a skip.

- **A one-time alarm whose snooze passed is left as it is on a time change** (2026-12-09): its FIRE follows the
  TIME_SET broadcast. A ring blocked long ago is reported by the catch-up at the next app start or boot, as
  without the time change.
- **`Alarm.lastRang` survives edits** (2026-12-09); only switching the alarm on again clears it. An edit
  saved after the alarm rang keeps the ring as stored, not the dialog's older copy.
- **A ring from a wrong clock is taken as rung** (user's decision, 2026-12-09): if the phone's clock was fast
  when an alarm rang and is then set right, the real occurrence with the same date and time is left out
  (`lastRang`), unless the alarm is switched off and on. Only with a clock wrong by hours and automatic time
  off. A fix comparing with "now" (4c0f120) was reverted: as now moved on, it skipped the real ring in its
  last 12 hours. Don't retry that.
