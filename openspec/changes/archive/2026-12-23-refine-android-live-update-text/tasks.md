# Tasks

Builds on `enrich-android-live-update`, archived. Step A of the card's rework: its text only.

## 1. What the notification shows

- [x] 1.1 The countdown line carries the minutes left, rounded up, one at the least, and the chip
  reads them, "14 min" then "1 h 05", in `:monitoring` — verify: JDK tests on the recorded cook
  for "Cooking with an estimate", "Last minute" and "Chip with the minutes left"
- [x] 1.2 The end time is the clock plus the minutes left, and the notification compares equal
  while the minutes left and the minute of the end time hold — verify: JDK tests for "The end time
  agrees with the minutes left" and "Posted again as the text changes"

## 2. Words

- [x] 2.1 The title "44 °C → 65 °C", the precise text "14 min left · ready around 15:38" and the
  approximate text "About 15 min left", with their French strings from `docs/UX.md`, in `:ui` —
  verify: the screenshot tests render them in both languages, with a duration from an hour on in
  one capture
- [x] 2.2 The notification preview draws the Live Update: the probe's name only when given, no
  chronometer, no details, and a new E9 capture with the probe's name — verify: the reference
  images rendered by CI, brought in with `just ui-references`, and looked at
  The 20 references come from the pull request's first CI run; looked at in both themes and
  languages: the arrow in the title, one line of text, no time in the header, "1 h 05 min", the
  probe's name on E9 only.

## 3. Handed to Android

- [x] 3.1 No chronometer and no time in the header, the Live Update without its details line,
  the classic notification keeping them when expanded — verify: Robolectric tests for "Countdown
  shown as an end time", "Long cook", "Promotion allowed", "Promotion refused by the person"
  and "Before Android 16"
- [x] 3.2 The probe's name as sub-text only with several cooks, every other ongoing notification
  posted again when the count crosses one — verify: Robolectric tests for "One cook", "A second
  cook" and "Back to one cook"
- [x] 3.3 `docs/UX.md` (the ongoing notification's parts, states and chip, D-73 replaced), the
  README's 🔔 row and `docs/ROADMAP.md` stage 3 — verify: `just repository-check` passes

## 4. Integration

- [x] 4.1 Phone check by adb on `org.rotisseur.debug`, with the phone on USB: the card before and
  after, in the light and dark themes, a compact screenshot — verify: the list in the pull request
  description, each item run
  Run on 2026-12-23 on Android 16 on the maintainer's phone, with no cook: a local hook, never
  committed, posted `CookNotifications.ongoing` for a simulated cook, read with
  `dumpsys notification` and screenshots.
- [x] 4.2 `just check` passes — verify: CI gate green on the pull request
  Done on 2026-12-23: `just check` passes locally, and CI gate is green on the pull request, with
  the reference images rendered by CI.

## Real cook

- A real cook is never a task of a change. What only one can check here, the minutes left and the
  end time moving with the app open, in the background and with the screen locked, and the
  probe's name in the header with two cooks, waits in the Pending checks of `docs/ROADMAP.md`.
