# Proposal

## Why

Roadmap stage 3, Android app v1, direct mode. This change is step B of the Live Update card's
rework, after `refine-android-live-update-text` (step A, its text). On the card, Android draws the
bar in its own default colour, black on a light background, instead of the app's accent. It marks
the target with a small green point a tenth of a degree before the bar's end, which reads as a
stray dot more than as a target. The colours the notification does carry are hex values written
in the code, apart from the theme's tokens. A new accent, which the next series of logos may
bring, would therefore have to be changed in several places.

## What Changes

- The bar takes the app's accent, read from the theme's token. The notification already takes
  that colour. Android adapts it to a dark background.
- The bar of the estimate, which runs with no end, takes the same accent.
- An icon at the bar's end marks the target: a bull's-eye in the theme's target-reached green.
- **BREAKING** (behaviour): the bar carries no point any more. `NotificationProgress.targetPoint`
  is removed from `android/monitoring`, with the rule that kept it inside the bar.
- The theme's tokens are the one place for these colours: the notification, the bar's segment,
  and the two icons of the bar (the tracker and the target). The icons read colour resources that
  a test holds equal to the tokens.

## Capabilities

### New Capabilities

None.

### Modified Capabilities

- `cook-notification`: an icon at the bar's end marks the target, instead of a point. The bar is
  drawn in the app's accent, during a countdown as during the estimate. "Live Update marks the
  core and the target" gives way to "Live Update marks the core and the target with icons", since
  a modified requirement cannot drop the point's scenario.

## Out of scope

- The card's text, chip and header: step A, `refine-android-live-update-text`.
- A new accent or a glyph from the next series of logos. This change only gives them one place
  to land.
- The background of the card, the lock-screen activity bar and the colours a skin gives the chip.
  Each skin reserves them to its own list of apps, so they are Android's choice and accepted as they
  are.
- The notification preview in `android/ui`. It shows the notification's words, progress and
  action, and has never drawn the tracker or the point.
- The cook screen's progress bar: unchanged.
- A real cook. The bar and its target during a cook, the locked screen included, are listed in
  the roadmap's Pending checks. They are not a task of this change.

## Impact

- `android/monitoring`: `NotificationProgress` loses `targetPoint` and its test. Built and tested
  on the JDK.
- `android/ui`: colour resources for the accent and the target-reached green, with a test that
  holds them equal to `LightColors`.
- `android/app`: the bar's segment in the accent token, with no hex constants left. The
  indeterminate bar gets the same segment. A new target drawable is set as the bar's end icon,
  and the tracker drawable reads the accent resource.
- `docs/UX.md`: the Live Update's bar. `README.md`'s 🔔 row and `docs/ROADMAP.md`: stage 3 and
  its Pending checks.
