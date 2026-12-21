# probe-pairing Specification

## Purpose

Lets a person find their probe, pair it once through the system dialog, and find it again among
their saved probes.

## Requirements

### Requirement: Supported probes only

The app's own scan SHALL list only devices that a driver claims, each under the name of its probe
type. The scan SHALL be filtered by the drivers' discovery filters, translated without code
specific to a probe, and the app SHALL still ask the core which driver claims each device it
lists.

#### Scenario: Other Bluetooth devices around

- **GIVEN** the recorded advertisement of a supported probe and synthetic advertisements of
  unrelated devices
- **WHEN** the scan results are checked
- **THEN** only the probe is listed, under the name of its probe type

#### Scenario: Scan filters from the discovery filters

- **GIVEN** the discovery filters of the registered drivers
- **WHEN** the app builds its scan filters
- **THEN** it holds one scan filter per rule, requiring exactly that rule's name and service,
  whichever it holds

### Requirement: System pairing dialog

The app SHALL associate the probe the person picked through the system's companion-device dialog,
asking for that device alone, without bonding, so that it can reconnect in the background later.

#### Scenario: Request for the picked device

- **GIVEN** a probe picked in the list, at a made-up address
- **WHEN** the app builds its companion device request
- **THEN** the request holds a single device filter, on that address alone, and asks for a single
  device

#### Scenario: Association

- **WHEN** the person confirms a probe picked in the app's list
- **THEN** the system dialog appears, and after approval the probe is saved without a bond

### Requirement: Saved probes

The app SHALL save a probe as its driver key, its Bluetooth address, its address type when the
system gives it, and the time it was last heard, and SHALL let the person forget one. A saved
probe whose system association is gone SHALL leave the saved probes when the app starts.

#### Scenario: Forget a probe

- **GIVEN** a saved probe
- **WHEN** the person forgets it
- **THEN** it leaves the saved probes and the app releases its system association

#### Scenario: Association removed outside the app

- **GIVEN** a saved probe whose system association was removed from the system settings
- **WHEN** the app starts
- **THEN** the probe leaves the saved probes

#### Scenario: Saved probe after an app update

- **GIVEN** a probe saved by the previous version of the app, under its driver key
- **WHEN** the updated app starts
- **THEN** the probe is kept with the same driver, without pairing again

### Requirement: Permissions without location

The app SHALL ask only for the nearby-devices and notification permissions, never for location,
and SHALL declare that its Bluetooth scan is never used to derive a location. Once the system no
longer shows a permission's request, the app SHALL lead the person to its system settings instead
of asking again.

#### Scenario: No location permission

- **GIVEN** the permissions the app declares
- **WHEN** they are checked
- **THEN** none is a location permission, and the scan permission is declared as never used to
  derive a location

#### Scenario: Permission refused for good

- **GIVEN** the nearby-devices permission refused twice
- **WHEN** the person starts pairing again
- **THEN** the app leads them to its system settings instead of asking again
