# Proposal

## Why

Roadmap stage 5, second probe. Rotisseur must follow a second probe family to prove that its
core, app and gateway are not built around the Thermomix Sensor. The ThermoPro TP904 (also sold
under the TempPro brand), a thermometer with two wired probes, is that family's first model: its
advertisement is already recorded under `probes/thermopro-tp904/`, and the discovery filters are
tested so that no driver claims it.

The community protocol for the TP90x family rests on a decompiled vendor app
(`docs/research/2026-12-23-thermopro-tp90x-sources.md`), so the driver can only be written from
the TP904's own recordings. This change therefore starts with captures, and gates the driver on
what they show.

## What Changes

- Captures of a real TP904 from the Mac bench, read-only first, as the research log lists them,
  and a protocol section for the TP904 built from them alone.
- A driver for the TP904, core side only, keyed `thermopro-tp904`: discovery by its exact name,
  its two probe temperatures, a probe that is not plugged in, its checksum, its silence threshold,
  and the end of its link.
- The TP904's second probe, hung on the rack, reports the ambient channel; the model's food
  channel, which no driver used, goes (D-144), and so does the oven air channel, which no driver
  produced and no client read (D-214): it comes back the day a device measures the oven air.
- If the silent subscription shows that the TP904 sends nothing until a client writes to it, the
  driver waits for a separate change that brings a documented write into the driver contract
  (`probe-drivers` › Read-only connection), and for the maintainer's decision on how that write
  is learned.

## Capabilities

### New Capabilities

- `thermopro-tp904-driver`: reads the TP904 and its two probes, following its own recordings.

### Modified Capabilities

- `probe-model`: the channel kinds are core and ambient; a second wired probe is ambient.
- `link-state`: a device that refuses its driver's login is login refused, never a lost link.
- `core-bindings`: the bindings report a refused login, at disconnection and on the snapshot.
- `probe-drivers`: a characteristic the connection script only writes to carries no frame.
- `gateway-relay`: the relay reads the gateway's login refused back as the link state.

## Out of scope

- Writing to the TP904: no unit change, no alarm, no clock sync, no backlight. A write the
  captures prove necessary comes through its own change first.
- Other TP90x models (TP902, TP920) and the TP938, TP25 siblings: each gets its own rule once a
  recording of it exists.
- The remaining-time estimator for probes that do not compute one, and the cook progress rules
  checked against it: the next stage 5 changes.
- The macro that generates `AnyDriver` and `AnySession`, test helpers moved to
  `rotisseur-testkit`, and the `probe-drivers` tests run on each probe's own fixtures: a stage 5
  change of their own, once this driver shows what a second probe needs.
- The ESPHome platform for the TP90x family: after `add-esphome-gateway`.
- The app: the TP904's icon and its screens.

## Impact

- `probes/thermopro-tp904/`: frame fixtures, and a protocol section in its README.
- `core/drivers/thermopro-tp904/`: a new driver crate, depending on `rotisseur-domain` only.
- `core/rotisseur/`: the driver behind `AnyDriver` and `AnySession`, its key in the driver tests;
  the probe folder without a driver that `probe_without_a_driver_ignored` needs.
- `core/domain/src/model.rs` and `core/uniffi/`: the food and oven air channel kinds removed.
- `CONTEXT.md`: a name for the TP904's unit, which holds the radio but is no charger.
