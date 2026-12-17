# Proposal

## Why

Roadmap stage 3 pairs a probe through the Android companion device manager, which must be handed
a scan filter before any core code runs, and saves the paired probe for later sessions. Stage 4
follows the same probe from passive scans, which never receive a scan response. Today a driver
only answers `claims()` over one merged advertisement: no platform can translate that into a
system filter, and the fixtures merge both packets, so nothing proves a probe is recognised from
what a passive scanner receives. The contract must change before the app and the gateway build on
it, and it must already fit the second probe planned for stage 5, the ThermoPro TP904, whose name
is in its advertising packet and whose service is only in its scan response.

## What Changes

- **BREAKING** (core API): a driver declares its discovery filter as data instead of answering
  `claims()`. The filter is a list of rules, any of which recognises the probe; a rule matches
  when all its conditions hold. Conditions are an exact local name or an advertised service. One
  evaluator in the driver contract applies every filter, and `claimant()` keeps its meaning.
- Every driver is recognised from its advertising packet alone, so passive scanners and active
  scanners list the same probes.
- The discovery filters of the registered drivers never claim the same recorded advertisement.
- Each driver carries a stable key, also the name of its folder under `probes/`, that a saved
  probe refers to and that never changes or gets reused.
- Advertisement fixtures record the advertising packet and the scan response separately.
- The Thermomix Sensor driver recognises the charger by the service in its advertising packet; its
  name, only in the scan response, is no longer a discovery criterion.

## Capabilities

### New Capabilities

None.

### Modified Capabilities

- `probe-drivers`: the discovery filter becomes declarative and must recognise the advertising
  packet alone; filters must not overlap; each driver gets a stable key.
- `thermomix-sensor-driver`: charger discovery relies on the service in the advertising packet.

## Out of scope

- Translating the filter into Android scan filters and companion device filters, and saving the
  paired probe (`add-android-direct-mode`, stage 3).
- Following the claimed device from the gateway's passive scans (`add-esphome-gateway`, stage 4).
- The ThermoPro TP904 driver and its positive discovery test (stage 5). This change only checks
  that no registered driver claims its recorded advertisement.
- A device identity read from the advertisement for probes whose address rotates. Both measured
  probes keep a fixed address (a public one, and a random static one that survives a power
  cycle); a rotating address would need bonding, which stays forbidden. Such a probe brings its
  identity through its own change.
- Filter conditions on manufacturer data or service data: they arrive with the first driver that
  needs one.

## Impact

- `core/driver`: `claims()` leaves the `Driver` trait; discovery filter types, evaluator and
  driver key join it.
- `core/drivers/thermomix-sensor` and `core/rotisseur` (`DRIVERS`, `claimant()`), with their tests.
- `core/testkit` and every `probes/*/fixtures/advertisement-*.json`: new fixture format with
  `advertising` and `scan_response`.
- `add-android-direct-mode` and `add-esphome-gateway` build on this change.
