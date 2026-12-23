# Proposal

## Why

Roadmap stage 3, Android app v1, direct mode. Out of its charger, away from any heat, the
Thermomix Sensor shows an "Ambient (probe)" equal to its core on the cook screen, which reads as a
bug. It is not one: the probe computes its ambient and never reports it below the core
(`docs/PROTOCOL.md` § 4.1). In the three recordings the ambient is never below the core, and it
equals the core in 614 of the 1,608 frames on a desk and in 458 of the 475 frames out of the
charger's reach. The cook screen says nothing of this, so the person cannot tell an expected value
from a fault.

## What Changes

- The cook screen's ambient tile carries a one-line hint under its label and value, for a probe
  whose ambient never reads below its core: "The probe never reports it below the core." /
  « La sonde ne la donne jamais sous le cœur. »
- The Thermomix Sensor driver's spec states that property of the probe, and a test checks it
  against every recorded fixture.
- The ambient value, its label and the notification stay as they are.

## Capabilities

### New Capabilities

- `cook-screen`: what the cook screen shows of a cook beyond the link and the notification,
  starting with the ambient tile and its hint.

### Modified Capabilities

- `thermomix-sensor-driver`: the probe never reports an ambient below its core, and the driver
  passes both values as the probe sends them.

## Out of scope

- The notification, its ambient line and the Live Update: unchanged.
- Hiding the ambient, or showing anything other than the probe's own value.
- A driver declaration in the core of how a probe's ambient behaves: the hint is a sentence for
  one probe type, keyed by its driver key as `docs/UX.md` requires (see design.md).
- The other probes: the TP904 (pull request 30) has no ambient channel.
- Calibration of the ambient against a reference thermometer (`docs/ROADMAP.md`, later).

## Impact

- `android/ui`: the wide tile takes an optional supporting line; the cook screen gives the ambient
  tile its hint for the Thermomix Sensor's driver key; new English and French strings; the cook
  screen's reference screenshots, re-rendered in CI.
- `core/drivers/thermomix-sensor`: a fixture test that no reading has its ambient below its core.
- `docs/UX.md`: the hint in the cook screen's zones and in the English and French texts.
