# Design

## Context

`cook-monitoring` holds the link in a foreground service, whose notification shows only the probe's
label, and gives the app, through one object per monitored probe, the snapshot, the remaining time
and the core's cook events. This change gives that notification its content and turns the cook
events into alerts.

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
- **The notification's logic stays in the `:monitoring` module (D-104).** What the notification
  says and when an alert is raised or withdrawn (`CookNotification.kt`) stay in their own Kotlin
  module, as the cook screen's decisions do, rather than in `:app` (slower Robolectric tests) or
  in the Rust core. The Mac app needs the same decisions and cannot share Kotlin: the roadmap
  moves this logic into the core before stage 6.
- **Live Update.** Through `Notification.ProgressStyle`, with `setRequestPromotedOngoing(true)` and
  the permission `POST_PROMOTED_NOTIFICATIONS` (Android 16 and later). Elsewhere, the same content
  serves as a classic ongoing notification. The progress segment runs from the core at the start
  of cooking to the target, the cook screen's segment.
- **Separate alert channel.** Sound and vibration for target reached and probe lost, on the
  "Cook alerts" channel; the ongoing notification, on "Cook in progress", stays silent.
- **Alerts from the cook events alone.** Target reached raises E6, probe lost raises E7 and probe
  found withdraws it, cook ended withdraws E6 and E7 (D-98) and replaces the ongoing notification
  with E8. The app keeps no rule of its own about when; a docked probe raises no probe-lost event,
  so it raises no E7.
- **Notifications off.** When the person has turned the app's notifications off, the cook screen
  shows D3 with a way to turn them on; monitoring goes on without them.
- **A countdown is an end time, not a text (D-73).** In the precise state alone (E1, E3), the
  ongoing notification, Live Update and classic alike, carries the end time through
  `setWhen(end)`, `setUsesChronometer(true)` and `setChronometerCountDown(true)`, instead of a
  text rewritten every second. "Estimating" and "about N min" keep their text. This is the form
  Wear OS 7 recommends to relay a Live Update to the watch, and it spares the phone's battery.
- **Alerts reach the watch (D-73).** E6, E7 and E8 are never `setLocalOnly` nor
  `FLAG_NO_CLEAR`, so Android bridges them to a paired watch. "Got it" goes through a
  `BroadcastReceiver`, opening no activity on the phone, so that it works from the watch. Each
  alert has its `setDismissalId`, so that dismissing it on the watch removes it from the phone too.
  This bridges what the phone shows; it is no wearable surface of its own (non-goal above).

## Risks / Trade-offs

- [Promoted notifications differ across Android skins] → the classic notification carries the
  same content, covered by screenshot tests; the colours of the chip and segment on each skin are
  recorded in `docs/UX.md`.
- [The person refuses promoted notifications] → the classic ongoing notification shows the same
  values (`cook-notification` › Live Update where supported).
- [An alert rings while the person is next to the oven] → "Got it" acknowledges it at once, from
  the notification or the cook screen (C6).
