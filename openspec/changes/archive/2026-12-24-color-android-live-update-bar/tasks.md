# Tasks

Builds on `refine-android-live-update-text`. Step B of the card's rework: its bar and its marks.

## 1. Tokens and resources

- [x] 1.1 The light theme's accent and `ok` green as colour resources in `:ui`, a test holding them
  equal to `LightColors` — verify: the `:ui` unit test fails when a resource and its token differ

## 2. The bar's marks

- [x] 2.1 The target's bull's-eye drawn as `ic_live_update_target`, and the tracker's disc read
  from the accent resource — verify: the drawables name `@color/theme_accent` and
  `@color/theme_ok`, no colour written in them by hand
- [x] 2.2 The notification's colour and the bar's segment in the light theme's accent, the
  bull's-eye as the bar's end icon, no point, the estimate's bar running with no end in the same
  accent — verify: Robolectric tests for "Core on its way to the target", "Accent without
  colorizing", "Bar in the accent" and "Estimate's bar in the accent"
- [x] 2.3 `NotificationProgress` without the target's point — verify: the JDK tests of
  `:monitoring` pass, the point's test removed with it
- [x] 2.4 `docs/UX.md` (the Live Update's bar and its marks), the README's 🔔 row and
  `docs/ROADMAP.md` stage 3, with its pending check for a real cook — verify:
  `just repository-check` passes

## 3. Integration

- [x] 3.1 Phone check by adb on `org.rotisseur.debug`, with the phone on USB and a simulated cook:
  the bar and its marks in the light and dark themes, a cook of more than an hour, the estimate
  and the approximate countdown, two cooks, and the locked screen with the test lock-screen activity
  bar on and off — verify: the list in the pull request description, each item run; what it could
  not see waits in `docs/ROADMAP.md`'s pending checks
- [x] 3.2 `just check` passes — verify: CI gate green on the pull request

## Workflow follow-up

- A real cook is not a task here: the bar and its marks during one, locked screen included, wait
  in `docs/ROADMAP.md`'s pending checks, with the stage 3 exit check.
- Archive the change in the pull request that does its last task.
