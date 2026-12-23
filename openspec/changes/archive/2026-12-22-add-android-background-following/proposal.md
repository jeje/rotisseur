# Proposal

## Why

Roadmap stage 3, Android app v1, direct mode. The point of Rotisseur is to monitor a cook without
staying next to the oven or the Thermomix: with the phone locked, in a pocket, in another room.
Android stops an app in the background unless it holds a foreground service, and a Bluetooth link
drops when the person walks out of reach. This change keeps the cook monitored through both.

## What Changes

- A foreground service of type `connectedDevice` holds the probe link while a cook is monitored,
  with the screen off and the app in the background, and stops when monitoring ends.
- Monitoring starts on its own when a saved probe is taken out of its charger, even with the app
  closed, unless the person turns off "Follow automatically" in Settings.
- When Android ends the app's process during a cook, the service comes back with its probes.
- After an unexpected link loss, the app reconnects on its own and resumes the cook where it was
  (D5, D6 in `docs/UX.md`).
- When the charger refuses the phone, the app explains its two slots (D8).
- When the probe is docked, monitoring ends quietly (D7).
- The cook screen of `docs/UX.md`, C1 to C7, and the cooking row of the list of saved probes (B3).
- The bindings give one object per monitored probe, which groups its session, its link state, its
  cook progress and its cook events, so that the app only passes it frames, connections and time.

## Capabilities

### New Capabilities

- `cook-monitoring`: keeping a cook monitored in the background, starting it when a probe comes out
  of its charger, surviving the app's process, reconnection, the slot explanation, and its end.

### Modified Capabilities

- `core-bindings`: a probe monitor through the bindings, with its link state, cook progress and
  cook events, as the core gives them.

Builds on `link-state`, `cook-progress` and `core-bindings`, on `cook-events` of `add-cook-events`,
on the app of `add-android-direct-mode`, and on the list of `add-android-probe-list`, from which a
probe is monitored; each is archived before this change merges.

## Out of scope

- The content of the ongoing notification, the Live Update and the alerts:
  `add-android-cook-notifications`. The foreground service shows the notification Android requires
  for it, with the probe's label alone, until that change gives it its content.
- The signed APK and the stage 3 exit check: `add-android-release`.
- Gateway mode (stage 4). D8 suggests the gateway only once it exists, with a link to its page.
- Setting a target from the phone: the target comes from the Thermomix.

## Impact

- `core/uniffi`: the probe monitor, tested against the core on the recorded fixtures.
- `android/app`: the foreground service, the Bluetooth connection and its reconnection, the
  companion-device service that starts monitoring, the cook screen and the B3 row; both services
  and the permissions to observe probes and start from the background, in the manifest.
- `android/ui`: the cook screen, and "Follow automatically" in Settings.
- `android/pairing` or a new JVM module: the monitoring state, tested on the JDK on a
  deterministic clock, replaying fixture sessions.
- `docs/UX.md` points to this change for the C screens, B3 and D5 to D8, and settles the signal
  thresholds of the cook screen it leaves open.
