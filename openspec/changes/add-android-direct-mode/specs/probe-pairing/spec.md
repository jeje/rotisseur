# Spec Delta

## Purpose

Lets a person find their probe, pair it once through the system dialog, and find it again among
their saved probes.

## ADDED Requirements

### Requirement: First-run wizard

On first launch, the app SHALL guide the person through scanning, selecting a probe and
confirming, before showing the list of saved probes.

#### Scenario: First launch with a charger nearby

- **GIVEN** no saved probe and a charger advertising nearby
- **WHEN** the app starts
- **THEN** it shows the scan step, lists that charger, and saves it after selection and
  confirmation

### Requirement: Supported probes only

The scan SHALL list only devices that a driver claims, each under the name of its probe type.
The system dialog SHALL receive the drivers' discovery filters, translated without code specific
to a probe, and the app SHALL still ask the core which driver claims the device the person picks.

#### Scenario: Other Bluetooth devices around

- **GIVEN** the recorded advertisement of a supported probe and synthetic advertisements of
  unrelated devices
- **WHEN** the scan results are checked
- **THEN** only the probe is listed, under the name of its probe type

#### Scenario: System filter from the discovery filters

- **GIVEN** the discovery filters of the registered drivers
- **WHEN** the app builds its companion device request
- **THEN** it holds one device filter per rule, requiring exactly that rule's name and service,
  whichever it holds

### Requirement: System pairing dialog

The app SHALL associate a probe through the system's companion-device dialog, without bonding, so
that it can reconnect in the background later.

#### Scenario: Association

- **WHEN** the person confirms a probe in the wizard
- **THEN** the system dialog appears, and after approval the probe is saved without a bond

### Requirement: Saved probes

The app SHALL save a probe as its driver key, its Bluetooth address and its address type, list
saved probes with their type and last-seen time, and let the person forget one.

#### Scenario: Forget a probe

- **GIVEN** a saved probe
- **WHEN** the person forgets it
- **THEN** it leaves the list and the app releases its system association

#### Scenario: Saved probe after an app update

- **GIVEN** a probe saved by the previous version of the app, under its driver key
- **WHEN** the updated app starts
- **THEN** the probe is listed with the same driver, without pairing again
