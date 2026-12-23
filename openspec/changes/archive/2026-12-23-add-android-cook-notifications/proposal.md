# Proposal

## Why

Roadmap stage 3, Android app v1, direct mode. A cook monitored in the background must read at a
glance from the lock screen and the status bar, and call for attention when something has to be
done: take the dish out, or check a lost probe. The core decides when a cook calls for attention,
once for every client (`cook-events`); this change decides how the Android app shows and alerts.

## What Changes

- The ongoing notification of `docs/UX.md`, E1 to E5 and E9: the core against the target, the
  remaining time from `cook-progress`, and the progress from the start of cooking to the target.
- A Live Update on Android 16 and later, through `Notification.ProgressStyle` with promotion
  requested; elsewhere, or when the person refuses promotion, the same content as a classic
  ongoing notification.
- The ambient value labelled "Ambient (probe)", never "oven".
- The alerts E6 to E8 on their own channel, from the core's cook events: target reached, probe
  lost and found, cook ended with its summary.
- The banner of the cook screen when notifications are off (D3).
- In English and French.

## Capabilities

### New Capabilities

- `cook-alerts`: how the app calls for attention on each cook event of the core.

### Modified Capabilities

- `cook-notification`: the ongoing notification, its Live Update and the ambient label, next to
  the readable figures of `add-android-direct-mode`.
- `cook-monitoring`: docking a probe whose cook ended, or its summary showing its 30 minutes, leaves
  that summary, instead of removing every notification.

Builds on `cook-progress`, on `cook-events`, which decides when each alert fires, and on
`cook-monitoring`, whose foreground service carries the ongoing notification.

## Out of scope

- When a cook calls for attention, and its thresholds: `cook-events`, in the core.
- An alert when the core goes far past the target, which waits for the bench test of
  `add-cook-events`.
- The signed APK and the stage 3 exit check: `add-android-release`.
- Gateway mode (stage 4), whose notifications come from Home Assistant.

## Impact

- `android/app`: the two notification channels, the ongoing notification and its Live Update, the
  alerts, and the D3 banner; `POST_PROMOTED_NOTIFICATIONS` declared.
- The notification's content built on the JDK from the core's values, so that its scenarios run
  on fixture frames without Android.
- `docs/UX.md` points to this change for the E screens and D3, and settles the colours of the Live
  Update chip it leaves open.
