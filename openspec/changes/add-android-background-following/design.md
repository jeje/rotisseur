# Design

## Context

The core decodes a probe's frames in a session (`core-bindings`), says whether the probe is heard
across connections (`link-state`), what remains of the cook (`cook-progress`), and when the cook
calls for attention (`cook-events`, from `add-cook-events`). Each takes its times from the client.
The Android app pairs and lists probes (`add-android-direct-mode`, `add-android-pairing-wizard`,
`add-android-probe-list`) but never connects to one. This change connects, and holds the link.

## Goals / Non-Goals

**Goals:**

- A cook followed from start to end with the phone locked, without the person touching it.
- A link loss that the person does not have to fix by hand.
- The app feeds the core and draws what it returns; it decides nothing about a cook.

**Non-Goals:**

- The notification's content and the alerts (`add-android-cook-notifications`).

## Decisions

- **Foreground service of type `connectedDevice`.** It holds the GATT link while a cook is
  followed, and stops when following ends: the cook ended, the probe docked, or "Stop following".
  It shows the notification Android requires, the probe's label alone, until
  `add-android-cook-notifications` gives it its content.
- **Background start.** The association of `add-android-direct-mode` lets the app start its
  foreground service from the background when the probe appears. A6, in the wizard, covers phones
  that still report the app as battery-optimised.
- **One object per followed probe, in the core.** `add-cook-events` leaves its tracker out of the
  bindings until this change. The bindings give one object per followed probe that groups the
  session, the link tracker, the cook progress and the cook events: the app passes it each frame,
  each end of connection and the time on its timer, and reads back a snapshot, the link state, the
  remaining time and the events raised. The object holds no clock and reads none; the client's
  monotonic clock stays the one source of time (`core-bindings` › Time given by the client). The
  service holds one such object per followed probe, so that several cooks are followed at once,
  each with its notification (E9).
- **Reconnection.** On a lost link, the app asks Android to connect again with `autoConnect`, so
  that the system reconnects when the charger is back in reach, without a scan of the app's own.
  D5 shows from the loss, and D6 from the core's probe-lost event.
- **Slot refused.** A connection that fails while the charger still advertises reads as the
  charger refusing the phone, D8. Retrying stays the person's choice.
- **States from the link state.** The cook screen's chip, the dimmed values of D5 and D6, and the
  list's B3 row come from the link state and the remaining time the core gives; the app keeps no
  timer of its own besides the one that calls the core.
- **Signal on the cook screen.** The tile shows the scan signal level of `probe-listing` from the
  connection's signal strength, read when the link state is updated; the thresholds, open in
  `docs/UX.md`, are settled with this change.

## Risks / Trade-offs

- [Vendors kill background services despite the foreground service] → the battery hint in the
  wizard (A6), and the test on a physical phone with the screen locked for 30 minutes.
- [The charger's second slot is taken by another phone] → the slot explanation (D8), and the
  gateway (stage 4).
- [`autoConnect` reconnects slowly on some phones] → measured on the phone of the exit check,
  against the 60 s after which the core raises probe lost.
