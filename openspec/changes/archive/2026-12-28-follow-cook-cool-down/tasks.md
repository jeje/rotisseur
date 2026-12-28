# Tasks

The cool-down followed by default, as the maintainer chose: 2 hours after the cook ended, the core
live in the ongoing notification, silently, E8 posted apart so a watch shows it, a "Cooling" chip
in C7, and no probe-lost alert meanwhile.

## 1. Monitoring

- [x] 1.1 `CookMonitor` ends the monitoring 2 hours after the cook ended: `COOL_DOWN_MILLIS` in
  place of `SUMMARY_MILLIS`, `Ending.COOL_DOWN_OVER` in place of `SUMMARY_TIMED_OUT`, and
  `MonitorService`'s sets of endings renamed with them — verify: JDK test "Cool-down followed",
  still monitoring at 1 h 59 min, and "Summary left on screen", ended at 2 h, on a deterministic
  clock
- [x] 1.2 `CookNotification.Ended` carries the core rounded to the degree while the link is heard,
  and none while it is unheard — verify: JDK tests "Core followed during the cool-down" (76 °C from
  75.6 °C) and "Cook ended after the target" with the probe unheard, no core
- [x] 1.3 No probe-lost alert during the cool-down — verify: JDK test "Probe unheard during the
  cool-down", a silence of more than a minute after the cook's end, no probe-lost alert, the summary
  still shown

## 2. Notification and screen

- [x] 2.1 The cool-down's text with the core: `ended_cooling` in English and French, the outcome
  kept in the expanded view, the summary of today when there is no core; the ongoing notification
  shows it and names its probe — verify: Robolectric test "the ongoing notification follows the
  core cooling" ("52 °C, peak 70 °C", the probe named), and the notification's reference images
  `notification-e8-cooling` in English and French
- [x] 2.2 E8 apart: posted once on the cook's end on a new channel `cook_ended`, of default
  importance, vibrating without a sound, dismissible, with `setOnlyAlertOnce`, its dismissal id
  shared with a watch; not posted again as the core falls; left without the core and without a
  second vibration when monitoring ends, docked or after the cool-down; not back once swiped away;
  withdrawn by a new cook — verify: Robolectric tests "the summary posted apart and once", "docked
  during the cool-down", "a summary swiped away during the cool-down does not come back", "a new
  cook during the cool-down withdraws its summary" and "the summary's channel vibrates, without a
  sound nor a heads-up"
- [x] 2.3 The C7 chip: `chip_cooling` in English and French, used by the cook screen and the list's
  row, in the normal tone while heard and dimmed while unheard — verify: the cook screen's
  reference images `following-c7` rendered again and `following-c7-unheard` added, in English and
  French, light and dark

## 3. Docs

- [x] 3.1 `docs/UX.md` (the flow map, "Follow automatically", C7, E8, the channels, the watch and
  the strings), `CONTEXT.md` (cool-down), `docs/PROTOCOL.md` § 1, the README's status table, the
  brioche cook's research log (its open question on the watch) and `docs/ROADMAP.md`: stage 3, the
  "Later — Following the cool-down" section taken up, and the Pending checks of a real cool-down,
  of the link when the TM7 switches off (question 12) and of E8 on a watch — verify:
  `just repository-check` passes

## 4. Integration

- [x] 4.1 Phone check by adb on `org.rotisseur.debug`: the build installed beside the release, the
  app launched on the maintainer's go-ahead, and what can be seen without a cook — verify: the list
  in the pull request description, each item run or said not run; the debug build uninstalled after
  Run on 2026-12-28. The debug build installed beside the release, whose version and install time
  stayed the same. Cold start: COLD 521 ms, the first-launch screen in French, no crash. The
  release's channels: `cook_in_progress` and `cook_alerts`, with no `following` channel left for
  this change to delete. The debug build uninstalled after. Not run: the `cook_ended` channel read
  by `dumpsys notification`, and the list with a probe on its charger, since the app creates its
  channels only once it follows a probe, which needs pairing through the system's association
  dialog; the Robolectric tests cover the channel, and both wait in `docs/ROADMAP.md`'s pending
  checks with the real cook.
- [x] 4.2 `just check` passes — verify: `just check` locally; CI gate green on the pull request

## Workflow follow-up

- A real cook is not a task here: the cool-down followed on a phone after a real cook, the core
  falling in the ongoing notification, the chip, E8 on a watch, and what the charger does once the
  TM7 switches off, wait in `docs/ROADMAP.md`'s Pending checks, with the stage 3 exit check.
- Archive the change in the pull request that does its last task.
