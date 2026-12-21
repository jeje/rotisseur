# Proposal

## Why

Roadmap stage 3 (Android app v1, direct mode) alerts when the target is reached, when the probe is
lost during a cook and when the cook ends (step 9). The ESPHome gateway of stage 4 and the macOS
app of stage 6 need the same moments, at the same times. Today `cook-alerts` gives these rules to
the Android app: each client would write its own, and they would drift. This change decides
*when* once, in the core, checked against the recorded fixtures on a deterministic clock; each
client keeps *how* it alerts.

Writing the rules down showed that the probe lost rule as stated, the link lost for more than
60 seconds, never fires on the recorded case: a probe taken out of its charger's reach leaves the
client connected and the link silent, never lost (`docs/PROTOCOL.md` § 1, established by two
out-of-reach tests). The rule rests here on the time the probe was last heard instead.

## What Changes

- A new crate, `rotisseur-cook-events` in `core/cook-events/`, `no_std` and allocation-free: a
  tracker follows one probe's cooks across connections. The client passes it each snapshot, and
  calls it on the timer it already runs; each call returns the events it raised, each event once:
  - **target reached**, once per cook, when the cook state reaches the target; a new cook, or
    the cook going back to cooking, arms it again;
  - **probe lost**, once per loss, when a cook is under way and the probe has not been heard for
    more than 60 seconds; never while the probe is docked;
  - **probe found**, when the probe is heard again, docked, or its cook is over after a probe
    lost event;
  - **cook ended**, when a cook that started cooking returns to idle or ends, with a summary: the
    target, whether it was reached, the time to target counted from the start of cooking, and the
    peak core temperature. The time to target of the cook under way is also there to read, for
    the target screen.
- The rule that keeps a cook done through the states that follow the target, written today
  inside `cook-progress`, moves to `rotisseur-model` so that both crates share it. No behaviour
  of `cook-progress` changes.
- `rotisseur-core` re-exports the crate as `cook_events`.
- `docs/PROTOCOL.md` § 6 gains an open question: does the probe or its charger signal a core
  far past the target, or does the Thermomix compute it, and from what threshold? It records what
  the recorded cook shows, and the bench test that would answer it.
- `docs/UX.md`: the cook ended summary shows the peak core, "cœur max" in French, instead of the
  final core, and its example takes the recorded cook's figures.
- `CONTEXT.md` names the cook event.
- `add-android-cook-notifications`'s `cook-alerts` delta is cut down to how the app alerts, and
  refers to `cook-events` for when.

## Capabilities

### New Capabilities

- `cook-events`: when a cook calls for attention, decided once for every client: target reached,
  probe lost and found, cook ended with its summary.

### Modified Capabilities

None. `cook-alerts` is not in `openspec/specs/` yet: its delta lives in the open change
`add-android-cook-notifications`, edited in place.

## Out of scope

- An alert when the core goes far past the target. The Thermomix shows a red warning then; what
  the probe sends at that moment was never recorded, and the alert may come from the device
  rather than from a threshold of ours. It waits for the bench test this change describes.
- The tracker across the bindings: added with background following (step 7 of stage 3), whose
  per-probe object groups the session, the link state, the cook progress and the cook events, so
  that the app only feeds frames, connections and time. Until then no client calls the tracker.
- How a client alerts: sound, vibration, acknowledgement, notification channels and the summary's
  wording stay in `cook-alerts`, task 2.1 of `add-android-cook-notifications`, and in the
  gateway's stage 4 change.
- Probes that report no cook state, which would compare the core with a target the app holds:
  added with the first such driver (stage 5).
- What the charger sends about a running cook while it has lost the probe (`docs/PROTOCOL.md`
  § 6, question 4): the cook stays as last reported, as in `link-state`.
- States 03 to 05 (resting is a hypothesis): no recording has them, and they keep the cook done
  without arming the target reached event again.

## Impact

- New crate `core/cook-events/`, a workspace member; it depends on `rotisseur-model` and
  `rotisseur-link`, never on a driver, so the architecture test holds unchanged. The RISC-V build
  of `rotisseur-core` takes it in and stays `no_std`.
- `core/model`: the shared rule for a cook that reached its target.
- `core/cook-progress`: uses that rule; its tests stay unchanged and green.
- `core/rotisseur`: re-exports `cook_events`.
- `docs/PROTOCOL.md` § 6, `docs/UX.md` (C7, E8), `CONTEXT.md`, `docs/ARCHITECTURE.md` (crate
  graph and table).
- `openspec/changes/add-android-cook-notifications/specs/cook-alerts/spec.md`. A parallel session
  edits other files of that change and `docs/UX.md`; whichever pull request merges second rebases.
