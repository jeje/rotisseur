# Design

## Context

The core has one driver, the Thermomix Sensor's, behind `AnyDriver` and `AnySession`
(`docs/ARCHITECTURE.md`, "Adding a probe"). The driver contract only reads and subscribes:
`GattOperation` has no write, and `probe-drivers` › Read-only connection asks a probe that needs
one to bring it through its own change.

What the repository knows of the TP904 is its advertisement, measured on 2026-12-17: the exact
name `TP904` in the advertising packet, the service `1086fff0-3343-4817-8bb2-b32206336ce8` in the
scan response, no measurement in either. Everything past the advertisement is unrecorded. The
community sources, and why none of them can be the driver's basis, are in
`docs/research/2026-12-23-thermopro-tp90x-sources.md`.

## Goals / Non-Goals

**Goals:**

- A TP904 driver decoded from the TP904's own recordings only.
- The same driver contract for both probes, so that clients follow a TP904 without naming it.

**Non-Goals:**

- Any write to the TP904 in this change.
- A remaining-time estimate: the TP904 computes none, and the core's estimator is its own change.

## Decisions

- **Recordings before code.** The driver's frame formats, scales and silence threshold come from
  bench captures of a TP904 (tasks 1.x). The research log's hypotheses only say where to look. A
  fixture enters `probes/thermopro-tp904/fixtures/` after the maintainer's review.
- **A gate on the first capture.** The silent subscription (research log, capture 2) decides the
  path. Readings arrive: the driver reads and subscribes, like the Sensor's. Nothing arrives: the
  driver stops at its captures, and a change of its own adds a write to the contract. That change
  says which bytes are sent, how they were learned and why, with the maintainer's approval of the
  route. No byte comes from a decompiled source.
- **One crate under `core/drivers/`.** The architecture keeps one crate per probe, which Cargo and
  the architecture test hold apart from the other drivers: this is the boundary that "Crates:
  module first" allows. Its key is the name of its folder, `thermopro-tp904`; its name is
  "ThermoPro TP904".
- **Discovery by the exact name.** One rule, the local name `TP904`, which the advertising packet
  carries. The service travels in the scan response only, which passive scanners never receive.
  A prefix such as `TP90` would claim siblings nobody has recorded; each gets its own rule once
  recorded (`add-pairing-contract` design).
- **Two probes, two channel kinds.** `Channels` holds one reading per kind. Probe 1 goes into
  the food: the core channel, which cook progress and cook events follow. Probe 2 hangs on the
  rack and measures the air around the food: the ambient channel, as the Sensor's ceramic end
  does, and declared as such. Both are measured by the probe, so no client calls probe 2 the oven
  temperature. A probe that is not plugged in leaves its channel empty, never a zero.
- **No food channel.** The model had a food kind that no driver used. Core already means the
  temperature inside the food, and ambient the temperature around it: probe 2 is ambient, and
  the food kind goes, from the model and the bindings. The pairing of a TP904 will warn that probe
  2 shows as ambient (`docs/UX.md`, task 5.5). Decided by the maintainer on 2026-12-23 (D-144).
- **No oven air channel.** The model also had an oven air kind that no driver produced and no
  client read: not the app, not the gateway, not the cook progress rules. It goes too, from the
  model and the bindings, and comes back with the first device that measures the oven air, through
  its own change. Decided by the maintainer on 2026-12-28 (D-214).
- **Degrees Celsius whatever the display shows.** If the recordings show that the frames follow the
  display unit, the driver converts; it never switches the display's unit.
- **Battery held back** until recordings with fresh and with worn cells establish its scale, as
  for the Sensor (`probe-model` › Declared capabilities).
- **No docking.** The TP904 has no charger: `on_disconnected` reports a lost probe, unless the
  TP904 refused the login.
- **A refused login is its own failure.** A TP904 that answers the login `01 02 0F …` sends no
  reading, then closes the link: without more, a client would show a silent, then lost probe, and
  tell the user to bring it closer. The snapshot says the login was refused, the disconnection
  says so, and the link state turns login refused, so that a client says the TP904 will not talk
  to Rotisseur. The model and the link state gain one field and one state each, for every driver
  that writes a login; drivers without one never set them. Decided by the maintainer on
  2026-12-23 (D-123), in this change rather than another.
- **One login for every TP904.** The driver writes the login the probe's README documents, a
  constant, computed from nothing. The TP904 sends no challenge, and the recordings show the
  login accepted in a later session and after a power cycle, so it does not depend on the time;
  whether another TP904 accepts it is not yet tried. A refused login, reported as such, is the
  safety net.
- **Silence threshold from the recordings**: longer than any gap between two new readings in the
  TP904's recordings within reach (`probe-drivers` › Silence threshold).
- **Its protocol next to its fixtures.** `docs/PROTOCOL.md` describes the Thermomix Sensor. The
  TP904's established facts go into `probes/thermopro-tp904/README.md`, which already holds its
  advertisement with the same status column; `docs/PROTOCOL.md` points to it.

```mermaid
flowchart TD
  A[Capture 1-2: GATT table, silent subscription] --> B{Readings without a write?}
  B -- yes --> C[Captures 4-8: readings, cadence, battery, end of link]
  C --> D[Fixtures reviewed by the maintainer]
  D --> E[Driver crate, registry, tests]
  B -- no --> F[Maintainer decides how the handshake may be learned]
  F --> G[Separate change: a documented write in the driver contract]
  G --> C
```

## Risks / Trade-offs

- [The TP904 needs a login write] → the driver waits for the contract change; this change's
  captures and fixtures still land, and the decision stays with the maintainer.
- [The TP904 accepts one client at a time] → while the app holds it, the vendor app cannot
  connect. Capture 8 says so, and the driver's README records it.
- [Probe 2 placed in a second piece of food] → it still shows as ambient: the TP904 cannot tell.
  The pairing warns of it (task 5.5); a later change may let the person say what probe 2
  measures.
- [The last probe folder without a driver] → `probe_without_a_driver_ignored` needs one; a
  recorded advertisement of another unsupported probe, or a synthetic one marked as such, takes
  its place.

## Open Questions

- Whether the TP904 sends readings without any write (capture 2).
- What the person calls the TP904's unit: it holds the radio and the display, but charges nothing.
