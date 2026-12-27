# Design

## Context

See proposal.md for the motivation. The notification is decided in three layers:
`android/monitoring` builds what the notification shows from the monitor's state, on the JDK
(`CookNotification`, its `NotificationLine` and its chip); `android/ui` puts it into words from the
app's resources; `android/app` hands it to Android as a Live Update or a classic notification.

Today a precise estimate is a `NotificationLine.Countdown` that carries only the end, on the
monotonic clock. The app turns it into "Ready around 19:42" and a chronometer that Android counts
down itself, in the header and the chip (D-73), so the notification is posted again only when the
end moves by more than 5 s. The probe's name is always the notification's sub-text, and the Live
Update joins the ambient and the elapsed time on a second line of its text.

## Goals / Non-Goals

**Goals:**

- One line of text that says the time left and the end time, in both languages, from minutes to
  hours.
- No more than one post per minute while the estimate holds.
- The probe's name shown only when it tells two cooks apart.

**Non-Goals:**

- Any change to the bar, its tracker, its point or its colour (step B).
- Any change to the cook screen, the alerts or the cook ended summary.

## Decisions

### The minutes left are rounded up, in `android/monitoring`

The countdown line carries the minutes left with its end: the seconds left from `cook-progress`,
rounded up to the minute, one at the least. 12 min 34 s read "13 min"; the last 40 s read
"1 min". Rounding up never announces the dish before it is ready, and never shows "0 min" while
the core is still short of the target. Rounding to the nearest minute, as the cook ended summary
does for a duration that is over, was rejected for that reason.

The rounding lives in `android/monitoring`, beside the chip, so the JDK tests check it against the
recorded cook and a deterministic clock.

### The end time is the clock plus the minutes shown

Rounding the minutes up and printing the core's end to the minute can contradict each other: at
15:24:10, with the core ending at 15:36:20, the text would read "13 min left · ready around
15:36", twelve minutes from the clock. The end shown is therefore the end the minutes shown give
from now: the core's end plus the seconds the rounding added, 15:37:10, read "15:37". The clock's
minute plus the minutes left then always give the time shown, whatever the second. The cost is a
time up to a minute later than the core's own end, which `cook-progress` smooths to the second:
for the first seconds of each minute the time shown is one minute later than the cook screen's
"Ready around", which prints the core's end. The minutes left are the figure the card leads with,
so they win.

The line is built in `android/monitoring`, which knows both: the core's end is its seconds left
from now, to the millisecond.

### Posted again when the text changes, instead of a chronometer

Android's chronometer cannot read "14 min left": it counts seconds, reads as a time of day next to
the title, and repeats the time left that the text already gives. It goes, with the header's time
(`setShowWhen(false)`). The notification is posted again when the minutes left change, or when the
minute of the phone's clock the end falls in changes: what the text says, and nothing finer. The
end's jitter within a minute no longer counts. That is at most two posts a minute while the
estimate holds, far below Android's rate limit. This replaces D-73.

### The chip reads the minutes left

Without the chronometer the chip would be empty during a countdown. It reads the minutes left as
the text does: "14 min" under an hour, then "1 h 05", the text's duration without its last unit,
since "1 h 05 min" is ten characters and the chip holds seven. It is built in
`android/monitoring`, as the approximate chip "~45 min" already is. The units are the same in both
languages.

### Words

| Part | English |
| --- | --- |
| Title | 44 °C → 65 °C |
| Precise (E1, E3) | 14 min left · ready around 15:38 |
| Approximate (E5) | About 15 min left |
| Estimating (E4) | Estimating · cooking for 3 min |

`docs/UX.md` gives the French strings next to them.

The arrow reads "on its way to" and drops the fraction. The title stays: Android does not promote a
notification without one. The estimating text keeps the elapsed time, the only value that moves
before the first estimate. Durations from an hour on use the existing "1 h 05 min".

### Details only on the classic notification

The app's text builder keeps returning the ambient and the elapsed time as details. The Live
Update no longer joins them to its text; the classic notification still shows them when expanded,
as `Live Update where supported` requires for a person who turned live notifications off.

### The probe's name follows the count of cooks

The service knows how many probes it follows. It hands that to the notification builder, which sets
the probe's name as sub-text only with more than one. When a probe is added or removed and the
count crosses one, the service posts every other ongoing notification again from its last state:
their content has not changed, so the usual comparison would not post them.

### The preview draws the Live Update

The theme's notification preview, recorded in screenshot tests, draws the Live Update: the app's
name, the probe's name only when given, the title, the text, the bar and the action; no
chronometer and no details. A new capture, E9, shows the probe's name with several cooks.

## Risks / Trade-offs

- [A long text on a narrow screen, the French "1 h 05 min" text on a folded phone's cover
  screen] → Android ends the line with an ellipsis; the time left comes first, so it is what
  stays. Checked on a phone.
- [A paired watch counted the seconds down with the chronometer] → it now shows the minutes,
  refreshed with the phone's post; accepted with the card's new text.
- [The maintainer's phone and Pixel draw the Live Update differently] → accepted; the phone test
  records the maintainer's phone.
- [The minutes left stand still while the service's timer is held back with the screen locked,
  where Android's chronometer counted on its own] → the risk `add-android-background-following`
  left open: the real cook's 30 minutes with the screen locked decide a wake lock or alarms in
  `add-android-release`, and now check the minutes left too.

## Open Questions

- The estimating text (E4) keeps the elapsed cooking time, the one figure that moves before an
  estimate, where the maintainer's direction keeps the elapsed time in the app. Kept until the
  maintainer says otherwise.
- The classic notification keeps the ambient and the elapsed time when expanded; dropping them
  there too would change `Live Update where supported` again.
