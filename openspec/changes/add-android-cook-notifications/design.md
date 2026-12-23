# Design

## Context

`add-android-background-following` holds the link in a foreground service, whose notification
shows only the probe's label, and gives the app, through one object per monitored probe, the
snapshot, the remaining time and the core's cook events. This change gives that notification its
content and turns the cook events into alerts.

## Goals / Non-Goals

**Goals:**

- The cook read from the lock screen without unlocking: core, target, remaining time, progress.
- An alert that cannot be missed when the dish has to come out.
- The same content on every Android version the app supports.

**Non-Goals:**

- Deciding when an alert fires: the core's cook events do, and the app adds no threshold.
- A wearable or widget surface.

## Decisions

- **Content built on the JDK.** The notification's text, title, progress and chip are built from
  the snapshot and the remaining time by plain Kotlin, tested on fixture frames; the Android
  layer only maps them onto `Notification.Builder`. The scenarios of `cook-notification` run
  without a device.
- **Live Update.** Through `Notification.ProgressStyle`, with `setRequestPromotedOngoing(true)` and
  the permission `POST_PROMOTED_NOTIFICATIONS` (Android 16 and later). Elsewhere, the same content
  serves as a classic ongoing notification. The progress segment runs from the core at the start
  of cooking to the target, the cook screen's segment.
- **Separate alert channel.** Sound and vibration for target reached and probe lost, on the
  "Cook alerts" channel; the ongoing notification, on "Cook in progress", stays silent.
- **Alerts from the cook events alone.** Target reached raises E6, probe lost raises E7 and probe
  found withdraws it, cook ended replaces the ongoing notification with E8. The app keeps no rule
  of its own about when; a docked probe raises no probe-lost event, so it raises no E7.
- **Notifications off.** When the person has turned the app's notifications off, the cook screen
  shows D3 with a way to turn them on; monitoring goes on without them.

## Risks / Trade-offs

- [Promoted notifications differ across Android skins] → the classic notification carries the
  same content, covered by screenshot tests; the colours of the chip and segment on each skin are
  recorded in `docs/UX.md`.
- [The person refuses promoted notifications] → the classic ongoing notification shows the same
  values (`cook-notification` › Live Update where supported).
- [An alert rings while the person is next to the oven] → "Got it" acknowledges it at once, from
  the notification or the cook screen (C6).
