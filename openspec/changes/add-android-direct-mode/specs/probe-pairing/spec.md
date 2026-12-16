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

#### Scenario: Other Bluetooth devices around

- **GIVEN** a charger and unrelated Bluetooth devices advertising
- **WHEN** the scan runs
- **THEN** only the charger is listed, as a Thermomix Sensor

### Requirement: System pairing dialog

The app SHALL associate a probe through the system's companion-device dialog, without bonding, so
that it can reconnect in the background later.

#### Scenario: Association

- **WHEN** the person confirms a probe in the wizard
- **THEN** the system dialog appears, and after approval the probe is saved without a bond

### Requirement: Saved probes

The app SHALL list saved probes with their type and last-seen time, and let the person forget one.

#### Scenario: Forget a probe

- **GIVEN** a saved probe
- **WHEN** the person forgets it
- **THEN** it leaves the list and the app releases its system association
