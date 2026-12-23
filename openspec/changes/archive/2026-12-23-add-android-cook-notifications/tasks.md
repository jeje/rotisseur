# Tasks

Builds on `cook-events` and `cook-monitoring`, both archived.

## 1. Ongoing notification

- [x] 1.1 The notification's content on the JDK, from the snapshot and the remaining time: title,
  text, progress segment, chip, expanded details — verify: tests for the `cook-notification`
  scenarios "Cooking with an estimate", "Cooking before the first estimate", "Estimates still
  settling" and "Expanded notification", on fixture frames
- [x] 1.2 The two channels, the ongoing notification and its Live Update (E1 to E5, E9 in
  `docs/UX.md`), and the D3 banner, in English and French; the colours of the Live Update chip
  settled in `docs/UX.md` — verify: Robolectric test for "Promotion refused by the person", and
  screenshot tests of the classic notification's content in both themes and both languages

## 2. Alerts

- [x] 2.1 Target reached, probe lost and found, and cook ended alerts (E6 to E8), from the core's
  cook events — verify: tests for every `cook-alerts` scenario on a deterministic clock

## 2b. Watch (D-73, applied after the rebase)

- [x] 2b.1 The precise countdown (E1, E3) as an end time: `setWhen(end)`,
  `setUsesChronometer(true)`, `setChronometerCountDown(true)`, in the Live Update and the classic
  notification; "estimating" and "about N min" keep their text — verify: a new `cook-notification`
  scenario, "Countdown shown as an end time", and a Robolectric test on API 31 and 36
- [x] 2b.2 Alerts bridged to the watch: E6 to E8 never `setLocalOnly` nor `FLAG_NO_CLEAR`, each
  with its `setDismissalId`; "Got it" through a `BroadcastReceiver`, opening no activity —
  verify: Robolectric tests of the flags, the dismissal ids and the receiver

## 3. Integration

- [x] 3.1 `just check` passes — verify: CI gate green on the pull request
- [ ] 3.2 Stage 3 exit check (a complete real cook followed on a physical phone, with the
  notification and alerts, and what a paired Wear OS watch shows of the alerts and of the
  Live Update: the countdown running on the watch between two posts, "Got it" on the watch silencing
  E6 on the phone, an alert dismissed on one side gone from the other): reachable once this change
  lands; `add-android-release` owns it — verify: the pull request description says so
  Open: the real cook is grouped later with the stage 3 exit check, after this change is archived;
  the pull request description says so.
- [ ] 3.3 Phone checks of this change, by adb with the phone on USB, with the probe and watch
  gestures they need: the Live Update promoted, the refused promotion, D3, E6 to E8, the taps,
  a restart, French — verify: the list in the pull request description, each item run
  Open: the checks that need no cook passed by adb on 2026-12-23 (1 channels, 4 D3, 8 taps on the
  ongoing notification, 10 French); E7 is raised only during a cook, and the test phone shows no
  per-app switch for live notifications. Left for the real cook, grouped later: 2 Live Update,
  3 refused promotion, 5 E6, 6 E6 at the end of the cook (D-98), 7 E7, 8 taps on E6, E7 and E8,
  9 restart after "Got it", probe gestures 2 to 5, and the watch (D-73).
