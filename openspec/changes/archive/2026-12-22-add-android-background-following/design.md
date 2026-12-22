# Design

## Context

The core decodes a probe's frames in a session (`core-bindings`), says whether the probe is heard
across connections (`link-state`), what remains of the cook (`cook-progress`), and when the cook
calls for attention (`cook-events`, from `add-cook-events`). Each takes its times from the client.
The Android app pairs and lists probes (`add-android-direct-mode`, `add-android-pairing-wizard`,
`add-android-probe-list`) but never connects to one. This change connects, and holds the link.

## Goals / Non-Goals

**Goals:**

- A cook monitored from start to end with the phone locked, without the person touching it.
- A link loss that the person does not have to fix by hand.
- The app feeds the core and draws what it returns; it decides nothing about a cook.

**Non-Goals:**

- The notification's content and the alerts (`add-android-cook-notifications`).

## Decisions

- **Foreground service of type `connectedDevice`.** It holds the GATT link while a cook is
  monitored, and stops when monitoring ends: "Done" on the summary, "Stop following", the probe
  docked, the summary shown for 30 minutes with the probe still out of its charger, or 30
  minutes with nothing to monitor: no cook under way and no target set, or the probe unheard.
  A target set keeps it going, as the person is about to cook. The person is told on the list
  why monitoring ended (below).
  It shows the notification Android requires, the probe's label alone, until
  `add-android-cook-notifications` gives it its content.
- **Background start.** The app asks the companion-device manager to observe the presence of
  every associated probe, each time the list shows, and declares a `CompanionDeviceService`. When
  a probe's charger starts advertising, which it does once the probe is out of it, Android binds
  that service even with the app closed; the association lets it start the foreground service
  from the background. The service reads the presence from `onDeviceAppeared` below API 33, its
  `AssociationInfo` variant from 33 and `onDevicePresenceEvent` from 36. "Follow automatically",
  in Settings and on by default, is read when a probe appears, not when observing starts. Without
  the Nearby devices permission nothing starts: the list already explains it (D2). A6, in the
  wizard, covers phones that still report the app as battery-optimised.
- **Ended away from the charger, held until back in it.** "Stop following", "Done" and the
  summary's 30 minutes mark the probe on disk; its charger appearing then starts nothing on its
  own. Once monitoring ended, the app cannot hear the probe dock, and a docked probe with its
  lid closed advertises nothing: the charger disappears. So a charger the companion-device
  service saw gone for 5 minutes or more, then back, counts as its probe taken out again, and
  lifts the mark; a shorter absence, a charger briefly out of reach, does not. A charger out of
  reach for 5 minutes, or Bluetooth off as long, lifts it too; these 5 minutes were kept after
  review, with these limits. A probe no longer heard when its monitoring ends counts its charger
  gone since then: Android, which already saw it go, will not say so again. Opening the probe,
  its docking while monitored and forgetting it, even while monitored, lift it as well. Thirty
  minutes with nothing to monitor marks nothing: the charger, still in sight, appears again only
  after an absence.
- **Nothing to monitor, told on the list.** Monitoring that ends after 30 minutes with nothing
  to monitor is told in two ways, both kept on disk so that they outlive the app's process: the
  probe's row says "Following stopped: no cook for 30 min" until the probe is monitored again or
  forgotten, and the list shows a snackbar once, the next time it is in view, after D7's message
  if both are due. A probe unheard when monitoring ends, lost during a cook or out of reach, reads
  "no signal" instead of "no cook": there may well have been a cook. This wording, "no signal for
  30 min", and its French translation were kept after review. The message belongs to its probe,
  and goes with the row's status. No notification: the person did not ask for one, and the row is
  where they look next. Any other ending clears the row's status.
- **Monitoring survives the app's process.** The service is sticky, and keeps on disk the probes
  it monitors and whether the person tapped "Got it". When Android restarts it without an intent,
  it monitors them again; a fresh core has lost the cook's time to target, which comes back with
  the probe's next estimate. The core the cook started from, which the progress bar counts
  from, is kept with the probe and given back to the core, which keeps it for the cook carried
  on, not for a new one. A restart Android refuses
  (`ForegroundServiceStartNotAllowedException`) ends it quietly. Android does not always restart
  it: on a phone, after the process was killed with the probe out of reach, it never came back.
  So the app also monitors the kept probes again when its process starts, and when the
  companion-device service hears that a watched charger appeared, whatever "Follow automatically"
  says. Each path starts only the probes no service monitors yet, so they can overlap.
- **One object per monitored probe, in the core.** `add-cook-events` leaves its tracker out of the
  bindings until this change. The bindings give one object per monitored probe that groups the
  session, the link tracker, the cook progress and the cook events: the app passes it each frame,
  each end of connection and the time on its timer, and reads back a snapshot, the link state, the
  remaining time and the events raised. The object holds no clock and reads none; the client's
  monotonic clock stays the one source of time (`core-bindings` › Time given by the client). The
  service holds one such object per monitored probe, so that several cooks are monitored at once,
  each with its notification (E9).
- **Reconnection.** On a lost link, the app asks Android to connect again with `autoConnect`, so
  that the system reconnects when the charger is back in reach, without a scan of the app's own.
  D5 shows from the loss, and D6 from the core's probe-lost event. A connection asked for while
  Bluetooth is off dies with it, so the service listens for Bluetooth coming back on and has each
  link that still wants its probe, neither waiting for the person (D8) nor ended, connect
  again; a connection object left from before is dropped, as it would never complete. A probe
  asked for again while monitored, opened from the list or its charger appearing, wakes its
  link instead of starting a second one: one waiting for the person tries again, one that
  wants its probe without a connection asked for asks now, and one already connecting stays as it
  is.
- **Bluetooth off.** While Bluetooth is off, the cook screen shows D1 in place of the link state:
  the probe cannot be heard whatever the link says, and the person's way out is to turn Bluetooth
  on, as on the list. The core's link state and its probe-lost event are left as they are.
- **Slot refused.** A connection that fails while the charger still advertises reads as the
  charger refusing the phone, D8. Retrying stays the person's choice, or waits for the charger
  to appear again: the companion-device service hears it, and a slot may have come free.
  Open: D8 should show only on a real refusal, both slots taken; which failure codes a busy
  charger gives is to be measured with a second phone, during the real cook grouped after
  `add-android-release`, before this is narrowed.
- **The list after docking.** The row of a probe whose monitoring ended on docking says it is in
  its charger until its charger is seen later; the later sighting then shows, as the charger
  advertises with the lid open or the probe out again.
- **States from the link state.** The cook screen's chip, the dimmed values of D5 and D6, and the
  list's B3 row come from the link state and the remaining time the core gives; the app keeps no
  timer of its own besides the one that calls the core.
- **Signal on the cook screen.** The tile shows two links with the scan signal levels of
  `probe-listing`: the phone to the charger, from the connection's signal strength read when the
  link state is updated, and the charger to the probe, from the strength the probe reports in its
  frames. The top bar shows the weaker of the two; the thresholds, open in `docs/UX.md`, are
  settled with this change.

## Risks / Trade-offs

- [Vendors kill background services despite the foreground service] → the battery hint in the
  wizard (A6), and the test on a physical phone with the screen locked for 30 minutes.
- [The charger's second slot is taken by another phone] → the slot explanation (D8), and the
  gateway (stage 4).
- [`autoConnect` reconnects slowly on some phones] → measured on the phone of the exit check,
  against the 60 s after which the core raises probe lost.
- [The service, or its timer, is held back with the screen locked] → open until the one real
  cook on a physical phone, grouped after this change, `add-android-cook-notifications` and
  `add-android-release`: a wake lock or alarms, decided from its 30 minutes with the screen
  locked.
