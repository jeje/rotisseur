# Tasks

Starts once `add-cook-events` and `add-android-background-following` are archived.

## 1. Ongoing notification

- [ ] 1.1 The notification's content on the JDK, from the snapshot and the remaining time: title,
  text, progress segment, chip, expanded details — verify: tests for the `cook-notification`
  scenarios "Cooking with an estimate", "Cooking before the first estimate", "Estimates still
  settling" and "Expanded notification", on fixture frames
- [ ] 1.2 The two channels, the ongoing notification and its Live Update (E1 to E5, E9 in
  `docs/UX.md`), and the D3 banner, in English and French; the colours of the Live Update chip
  settled in `docs/UX.md` — verify: Robolectric test for "Promotion refused by the person", and
  screenshot tests of the classic notification's content in both themes and both languages

## 2. Alerts

- [ ] 2.1 Target reached, probe lost and found, and cook ended alerts (E6 to E8), from the core's
  cook events — verify: tests for every `cook-alerts` scenario on a deterministic clock

## 3. Integration

- [ ] 3.1 `just check` passes — verify: CI gate green on the pull request
- [ ] 3.2 Stage 3 exit check (a complete real cook followed on a physical phone, with the
  notification and alerts): reachable once this change lands; `add-android-release` owns it —
  verify: the pull request description says so
