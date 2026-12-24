# Proposal

## Why

Roadmap stage 5, second probe. The ThermoPro TP904 sends no reading to a client that only
subscribes, and ends the link after about 29 seconds
(`docs/research/2026-12-23-tp904-silent-subscription.md`). The vendor app, observed on the
maintainer's Mac through an HCI log of its own exchange with the maintainer's TP904, writes a login
frame then a short sequence of command frames to `1086fff1-…` before any reading arrives. The
driver contract has no write (`probe-drivers` › Read-only connection), so the TP904 driver
(`add-thermopro-tp904-driver`, task 5.1) cannot follow its probe.

## What Changes

- The frames written to the TP904 are documented in this change's design, then in the TP904's
  protocol section, each with its evidence and status: the frame layout, the login and the five
  commands the vendor app sends on every connection.
- A bench trial from the Mac writes only these frames, to learn whether the TP904 checks the
  login: first a login replayed from a capture, then a login of nine zero bytes. Its outcome
  decides what the driver sends.
- The driver contract gains a write of documented bytes: `probe-drivers` › Read-only connection
  becomes Documented writes only. A driver still never bonds, and writes nothing that its probe's
  protocol document does not list.

## Capabilities

### New Capabilities

None.

### Modified Capabilities

- `probe-drivers`: a connection script may write the frames its probe's protocol document lists.
- `core-bindings`: the bindings carry a driver's writes, the same bytes as in the core, and still
  offer no bonding.

## Out of scope

- Any write that changes what the TP904 shows or does on its own: unit, alarms beyond what the
  vendor app sends on every connection, clock, backlight.
- Writes to the Thermomix Sensor: its connection script stays reads and subscriptions.
- The TP904's decoding, fixtures and silence threshold: `add-thermopro-tp904-driver`.
- Learning a login from decompiled material: if the TP904 checks a secret the bench trial cannot
  reproduce, the driver stops there.

## Impact

- `core/domain/src/driver.rs`: a write operation in `GattOperation`, built from documented bytes.
- `core/rotisseur/` and the bindings: clients carry the write out like a read.
- `probes/thermopro-tp904/README.md`: the documented frames, each with its evidence.
- Raw captures, including the captured logins, stay outside the repository.
