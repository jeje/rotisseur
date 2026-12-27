# Tasks

Builds on `add-android-cook-notifications`, archived.

## 1. The target's point

- [x] 1.1 The target's point on the progress segment, one tenth of a degree before its end, built
  on the JDK in `:monitoring` — verify: a JDK test for the `cook-notification` scenario "Point
  kept inside the bar", on fixture frames

## 2. Live Update

- [ ] 2.1 The tracker drawable, Lucide's thermometer in white on an aubergine disc with a white
  ring, its provenance in `NOTICE` — verify: lint passes and the drawable renders in the phone
  check (3.1)
  Open: lint passes and the drawable renders off the phone; on the phone it shows only during a
  cook (3.1).
- [x] 2.2 The Live Update's tracker icon and target point, and the aubergine accent through
  `setColor` without colorizing, on the ongoing notification in both forms — verify: Robolectric
  tests on API 36 for "Core on its way to the target" and "Accent without colorizing"
- [x] 2.3 The form chosen by asking Android whether it may promote the app's notifications before
  each post, the decision injectable for tests — verify: Robolectric tests for "Promotion
  allowed", "Promotion refused by the person" on API 36 and "Before Android 16" on API 31
- [x] 2.4 `docs/UX.md` (the Live Update's progress, colours and fallback), the README's
  🔔 row and `docs/ROADMAP.md` stage 3 — verify: `just repository-check` passes

## 3. Integration

- [ ] 3.1 Phone check by adb, with the phone on USB: the Live Update promoted with its tracker,
  point and accent, in the light and dark themes, a compact screenshot — verify: the list in the
  pull request description, each item run
  Open: run on 2026-12-23 with no cook, the probe in its charger: the notification promoted
  (`FLAG_PROMOTED_ONGOING`) with the accent (`color=0xff6b4fd8`) and not colorized, read with
  `dumpsys notification`, and screenshots in the dark and light themes, the probe label legible
  in both. The tracker, the point and the bar show only during a cook: grouped with the real
  cook (3.3).
- [x] 3.2 `just check` passes — verify: CI gate green on the pull request
- [x] 3.3 Stage 3 exit check (a complete real cook followed on a physical phone, with the
  notification and alerts): reachable once this change lands; `add-android-release` owns it —
  verify: the pull request description says so
  Done: seen at the cook of 2026-12-27 (`docs/research/2026-12-27-brioche-cook.md`).

## Workflow follow-up

- Archive the change in the branch before the merge.
