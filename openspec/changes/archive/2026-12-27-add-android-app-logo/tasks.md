# Tasks

The logo N2, chosen by the maintainer: its fixed icons, its splash screen and the Live Update's
tracker. Its animated moments inside the app, and the README's logo, come later.

## 1. Icons

- [x] 1.1 The adaptive launcher icon: the flame as foreground, the logo's teal as background, the
  monochrome layer — verify: a Robolectric test loads the launcher icon as an adaptive icon with a
  teal background, and with a monochrome layer from Android 13
- [x] 1.2 `ic_notification`, the flame in white for 24 dp, as the small icon of the ongoing
  notification, the alerts, the cook summary and the idle stop — verify: Robolectric test
  "Notifications of a cook", every notification of a followed cook carrying `ic_notification`
- [x] 1.3 The tracker redrawn from the logo, the flame in white on a disc in `@color/theme_accent`,
  its Lucide entry removed from `NOTICE` — verify: the drawable's disc names `@color/theme_accent`,
  not a colour by hand; Robolectric test "Core on its way to the target" still passes, renamed for the
  logo
- [x] 1.4 `CONTEXT.md` (logo, launcher icon, small icon, splash screen, tracker) and `docs/UX.md`
  (the logo and the Live Update's tracker) — verify: `just repository-check` passes

## 2. Splash screen

- [x] 2.1 `Theme.Rotisseur`, with the teal background, the splash's animated vector and its
  800 ms, named in the manifest — verify: lint passes, and the merged manifest names the theme
- [x] 2.2 The time left to the lighting, a pure function on a `java.time.Clock` — verify: JDK tests
  "First screen ready while the logo lights up", "First screen ready after the logo is lit" and
  "Animations removed" on a deterministic clock
- [x] 2.3 `MainActivity` keeps the splash screen for that time, then fades it out and removes it —
  verify: the app's build and lint pass; the phone check (3.1) measures it
- [x] 2.4 `docs/UX.md` (the splash screen), the README's status table and `docs/ROADMAP.md` stage
  3, its pending check for a real cook and the trademark search in stage 7 — verify:
  `just repository-check` passes

## 3. Integration

- [x] 3.1 Phone check by adb on `org.rotisseur.debug`, with the phone on USB: the launcher icon
  under the launcher's mask, the themed icon, the splash screen at a cold, warm and hot start
  measured by `adb shell screenrecord`, with and without the exit listener, the splash screen with
  animations removed, and the small icon in the light and dark themes — verify: the list in the
  pull request description, each item run; what it could not see waits in `docs/ROADMAP.md`'s
  pending checks
  Run on 2026-12-27. Cold start with the exit listener: COLD 488 ms, the splash screen for
  0.82 s, then a 0.18 s fade; without it, a 70 ms black flash. Warm start: WARM 75 ms; without
  the listener, the logo cut short. Hot start: HOT 39 ms, no splash screen. Animations removed:
  COLD 478 ms, the logo whole and still. The launcher icon whole under the launcher's mask; no
  crash. Two departures from the task: the warm start was simulated with
  `--splashscreen-show-icon`, and adb ran over Wi-Fi, not USB. Not seen: the themed icon, and the
  small icon in the status bar, in either theme, where the system showed the app's icon instead,
  the notification being silent; both wait in `docs/ROADMAP.md`'s pending checks. The themed
  icon was seen on 2026-12-28, by adb on the release app: the monochrome layer drawn in the
  palette's colours, with the launcher's themed icons setting turned on for the check.
- [x] 3.2 `just check` passes — verify: `just check` locally; CI gate green on the pull request

## Workflow follow-up

- A real cook is not a task here: the flame riding the bar during one, the phone locked included,
  waits in `docs/ROADMAP.md`'s pending checks, with the stage 3 exit check.
- The notification preview's 32 reference images change only if the maintainer moves its header
  to the logo, and only CI renders them.
- Archive the change in the pull request that does its last task.
