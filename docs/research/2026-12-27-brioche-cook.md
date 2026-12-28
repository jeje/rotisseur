# 2026-12-27 — Brioche cook followed on a phone, read-only

Consolidated result: [`../PROTOCOL.md`](../PROTOCOL.md) (version 0.5) and the pending checks of
[`../ROADMAP.md`](../ROADMAP.md#pending-checks). This is the first whole real cook the Android app
followed, from the probe leaving its charger to the end of following. Raw captures are kept
outside the repository; none is reproduced here, and no address, identifier or device name. Times
are relative to the app's link to the charger coming up (T+0:00), read from the app's log; a time
known only to the minute, from a message or the notification history, is marked ≈ and given to the
minute.

## Setup

- Dish: a brioche baked in a domestic oven. Target: **96 °C core**, set on the TM7. A guided
  recipe ran on the TM7, as the maintainer reported after the cook.
- The TM7 drove the cook as the charger's first central; the phone was the second.
- Phone: release 0.1.0 (9) of the app, tagged `android-v0.1.0-9`, installed from the project's
  releases before the cook, the app in French. The texts quoted below are the app's
  English strings for what it showed. A Wear OS watch was paired with the phone. The phone's
  automatic screen lock was off, and its screen on or off as it went.
- Recorded: the app's log over adb, the phone's notification history, a few screenshots of the
  app, and messages from the maintainer with what the TM7 showed. The phone's Bluetooth HCI log
  was enabled, which restarted Bluetooth just before the probe came out; it gave no frame (see
  [No raw frames](#no-raw-frames)).

## Timeline

| Time | Event | Core (°C) | The app shows |
| --- | --- | --- | --- |
| T+0:00 | link to the charger established; MTU 517 requested 3 s later (the value granted was not noted) | | |
| T+0:27 | following starts on its own, the app closed, the probe out of its charger | 19 | "No cook · 19 °C" |
| T+15:57 | state `02` (cooking) begins | 23 | |
| ≈ T+17 | message: the brioche is in the oven | | |
| ≈ T+23 | message: the TM7 shows "23 °C of 96 °C, 50 min left", an end within a minute of the real one | 24 | "Estimating · cooking for 6 min" |
| T+33:22 | **first estimate in the app**, 17 min 25 s after state `02` began | 31 | "About 1 h 25 left" |
| T+40:42 | first precise display | 44 | "31 min left · ready around …", the end time right to the minute |
| ≈ T+59 → T+60 | back to an approximate display for about a minute | | |
| ≈ T+65 | message: the TM7 shows 5 min; the app shows 3 min; about 7 min were left | 92 | "3 min left" |
| T+71:55 | **target reached**: E6 rings on the phone, reaches the watch 5.7 s later | 96 | E6 |
| T+72:13 | **cook ended**, 18 s after the target: E6 withdrawn from the phone, then from the watch; E8 replaces the ongoing notification | 96 | "Cook ended · 96 °C reached in 56 min · peak core 96 °C" |
| T+73:10 | the brioche out of the oven, the probe left in it | | |
| T+98:23 | the cook screen still shows the live core; the notification shows E8 | 76 | |
| T+102:13 | **following ends**: the summary has shown for 30 minutes; the app closes its link and posts E8 alone, silent, dismissible | | E8 |
| T+102:17 | link down, ended by the phone, 1 h 42 min after it was established, with no break | | |
| T+106:19 → T+112:12 | the phone hears the charger advertising, with no connection | | |
| T+107:05 | the probe list shows the probe nearby, with no temperature | | |

The maintainer confirmed at ≈ T+73 that the end-of-cook alert had shown on the phone and on the
watch: that alert was E6 (see [Watch](#watch)).

## Remaining-time estimate

The charger's field (bytes 10-13 of `EstimatorCookStatus`) could not be recorded. The table gives
what the app showed, which is the field after the app's display rules
(`core/domain/src/cook_progress.rs`): an approximate "about N min" until an estimate settles, then
a countdown that meets a lower estimate within 30 s and a higher one at half the clock's speed.
The last column compares the end time the app showed, "ready around" a clock time to the minute,
with the target reached at T+71:55:

| Time | Core (°C) | Minutes left shown | End time shown, against the real one |
| --- | --- | --- | --- |
| T+33:22 | 31 | about 1 h 25 | about +46 min |
| T+40:42 | 44 | 31 min | 0 |
| T+43:20 | 51 | 22 min | −7 min |
| T+48:36 | 65 | 13 min | −10 min |
| T+53:50 | 79 | 9 min | −9 min |
| T+58:04 | 86 | 6 min | −8 min |
| T+60:41 | 89 | 5 min | −6 min |
| T+64:23 | 92 | 3 min | about −5 min |
| T+68:05 | 94 | 3 min | −1 min |
| T+70:45 | 96 | 1 min | 0 |
| T+71:48 | 96 | 1 min | +1 min |

Two more approximate displays came at ≈ T+37 (35 °C) and ≈ T+39 (40 °C).

Unlike the fish's (`2026-12-16-tm7-cook.md`), this estimate did not converge from above: late by
about 46 min at first, right at T+40:42, then up to 10 min early for about 20 minutes, and within
a minute again in the last 4 minutes. The end time the app gave slid later at each update from
T+48:36 on, from 10 min early to 1 min late.

## End of the cook

- **Target reached at T+71:55**: E6 rang and vibrated on the phone; the watch showed it at
  T+72:00, held back while the phone was in use. No touch on E6 is recorded on the phone.
- **At T+72:13 the app withdrew E6 and posted E8.** It does both only when the cook ends, and for
  the Thermomix Sensor a cook ends only on state `00` (`core/domain/src/cook_events.rs`: states
  `01`, `02` and `06` keep it under way). The charger therefore went from `06` back to `00` about
  18 s after the target, while the brioche was still in the oven; in the fish cook this took
  2 min 40 s. What ended it is not known: the maintainer does not remember whether the TM7 was
  touched then.
- **E8 never reached the watch.** It took the ongoing notification's place, and the watch bridge
  skips ongoing notifications. The E8 posted on its own at T+102:14 was queued for a watch no
  longer connected.

## Following after the cook, and after the link

- After E8, the cook screen kept the live core: 76 °C at T+98:23, 25 minutes after the brioche
  left the oven. The notification showed E8 only. No reading was kept between T+72:13 and T+98:23.
- At ≈ T+82 the maintainer read the app as following until "Done" is tapped. It follows for 30
  minutes after the summary, as `cook-monitoring` requires ("The summary ends monitoring",
  `CookMonitor.SUMMARY_MILLIS`): at T+102:13 it closed its link, 30 min 0.4 s after posting E8,
  and its foreground service stopped. The phone ended the link at T+102:17.
- With the link closed, the phone only heard the charger advertise, the same payload throughout,
  with no gap longer than 5 s. The advertisement carries no measurement (`PROTOCOL.md` § 2): once
  the app lets go, the cool-down cannot be followed. When the TM7 switched off is not known.

## Watch

- E6 reached the watch and was withdrawn from it within 0.1 s of the phone. Withdrawing it on the
  phone withdrew it on the watch.
- E8 did not reach it, see above. The Live Update's minutes left on the watch were not reported
  by the maintainer, which does not say whether the watch showed them. Its text there, which
  [`../UX.md`](../UX.md) means to be the phone's, and "Got it" there were not checked. The watch
  bridge skipped E8 as an ongoing notification; whether it shows the Live Update, ongoing too, is
  open.

## Seen and supposed

Seen, in the app's log or the notification history: the times of the timeline, the texts shown,
the link held for 1 h 42 min with no frame rejected (no `GattProbeLink` line, where the app logs
each rejected frame, over the whole log, from before the link came up to after it closed), E6
posted then withdrawn by the app, E8 replacing the ongoing notification, the link closed by the app
30 minutes after E8, and the charger heard advertising afterwards.

Supposed, with the evidence for each:

- **The charger went back to `00` at T+72:13.** The app ends a Sensor cook on no other state; the
  frame itself was not recorded.
- **The TM7 does not take its estimate only from bytes 10-13.** At ≈ T+23 it showed 50 min left,
  an end within a minute of the real one, while the app still showed "Estimating", which it does
  in state `02` only when the field holds no estimate; no frame was rejected. The TM7 then had an
  estimate the charger did not send yet. A guided recipe ran on the TM7, as the maintainer
  reported; this cook does not tell whether the estimate came from it, from the TM7's own
  estimator or from a source not identified. In the fish cook, the TM7's "no time estimate"
  matched the field's `0xFFFFFFFF`.
- **The first estimate comes once the core has risen by about 8 °C since state `02`.** Fish: 5.3
  to 13.3 °C, after 7 min. Brioche: 23 to 31 °C in whole degrees, after 17 min. Two cooks.
- **Most of the display's earliness was the charger's.** While the display is precise, an
  estimate landing more than 2 min from what it shows makes it approximate again (`SETTLED_MILLIS`
  in `core/domain/src/cook_progress.rs`), so at each precise reading the field was at most 2 min
  above it. At T+48:36 the app's end time was 10 min early: the charger's was at least 8 min
  early, and the half-speed rule adds 2 minutes at most. At ≈ T+65 the TM7 showed 5 min and
  the app 3 min, with about 7 min left: if the TM7 showed the field then, the app was the full 2 min
  under it. A bread's core slows as it nears 100 °C, which the charger may not foresee.

Not known, and to observe on the next cook:

- What ended the cook 18 s after the target, and so withdrew E6: the maintainer does not
  remember whether the TM7 was touched then. Next cook: whether anything is done on the TM7 at
  the target.
- When the TM7 switched off after the cook. Next cook: note it, as T+m:ss.
- Where the TM7's estimate at ≈ T+23 came from: a guided recipe ran, but this cook does not tell
  whether the estimate was its (`../PROTOCOL.md` § 6, question 11).
- Whether the watch shows the Live Update's minutes left: not reported by the maintainer. Next
  cook: look at the watch while the cook goes on.

## No raw frames

No GATT frame of this cook was captured. The phone's full HCI log was on, but Android writes it
in a system folder that cannot be read without root. The phone's bug report only holds a
summary ring of the last minutes (T+106:19 → T+114:27 here), and the manufacturer's dump tool a
later window (T+116:08 → T+141:29): neither reaches back to the cook. The values above are
therefore what the app decoded and showed, never the frames.

For the next recorded cook, ways to keep the frames:

- The app's raw frame log, since `add-frame-log`: every frame in hex under its own logcat tag,
  enabled by adb on the release build, read over adb and kept outside the repository
  ([`../DIAGNOSTICS.md`](../DIAGNOSTICS.md#raw-frame-log)).
- The ESPHome gateway as the second central, with its frames logged at debug level.
- The Mac bench (`tools/ble-lab/`) records every characteristic, but only instead of the phone:
  the charger takes two centrals, and the TM7 holds one.

## App consequences

- The end time the app gave ran up to 10 minutes early for 20 minutes on a bread, mostly from the
  charger's own estimate: the display rule that meets a higher estimate at half speed adds 2
  minutes at most. Recording the field during a cook would give the charger's exact course.
- E6 is withdrawn at the end of the cook, on the idea that the dish is out by then
  ([`../UX.md`](../UX.md), E6). Here the cook ended 18 s after the target, with the dish still in
  the oven.
- E8 does not reach a watch while following goes on.
- Following ends 30 minutes after the summary, while the probe can still read a cooling dish; the
  maintainer would like to follow the cool-down from the app, even as an option.

## Since this cook

Added afterwards; the record above is left as it was.

- The watch's companion app, read on the phone by adb after the cook, lists its notification
  filters: it leaves out notifications that cannot be dismissed, with "Live Updates bridging:
  disabled", and does not block silent ones. The ongoing notification and its Live Update cannot
  be dismissed, which answers the watch's open question above: the companion bridges neither,
  and E8, posted in the ongoing notification's place, could not reach the watch.
- [`follow-cook-cool-down`](../../openspec/changes/archive/2026-12-28-follow-cook-cool-down/proposal.md)
  takes up the last two app consequences: following goes on for 2 hours after the cook ended, the
  core in the ongoing notification, and E8 is posted apart, dismissible, so that a watch can show
  it. Both wait for a real cook ([`../ROADMAP.md`](../ROADMAP.md#pending-checks)).
