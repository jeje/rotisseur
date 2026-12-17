# Spec Delta

## MODIFIED Requirements

### Requirement: Discovery filter

Each driver SHALL declare how its probe is recognised in Bluetooth advertisements as data that a
client can hand to a system scanner: a list of rules, any of which recognises the probe, each rule
holding conditions that must all match, at most one exact local name and at most one advertised
service. A scan SHALL list a device only when exactly one driver's filter matches it, so that it
lists supported probes only and never connects with the wrong driver.

#### Scenario: Supported probe found

- **GIVEN** a recorded advertisement of a supported probe, advertising packet and scan response,
  with its unit identifier masked
- **WHEN** the drivers' discovery filters are applied
- **THEN** exactly one driver claims it

#### Scenario: Unrelated device ignored

- **GIVEN** the synthetic advertisement of a device no driver supports
- **WHEN** the discovery filters are applied
- **THEN** no driver claims it

#### Scenario: Probe without a driver ignored

- **GIVEN** the recorded advertisement of a probe that has no driver yet
- **WHEN** the discovery filters are applied, to its advertising packet alone and with its scan
  response
- **THEN** no driver claims it

#### Scenario: Well-formed filters

- **WHEN** the test lists every registered driver's discovery filter
- **THEN** each filter has at least one rule, and each rule at least one condition, with at most
  one local name and one service

## ADDED Requirements

### Requirement: Recognised from the advertising packet alone

A driver's discovery filter SHALL recognise its probe from the advertising packet alone, without
the scan response, so that passive scanners, which never request a scan response, list the same
probes as active ones.

#### Scenario: Advertising packet alone

- **GIVEN** the advertising packet of a supported probe's recorded advertisement, without its scan
  response
- **WHEN** the drivers' discovery filters are applied
- **THEN** the driver of that probe claims it, and no other

### Requirement: Filters never overlap

The discovery filters of the registered drivers SHALL never claim the same recorded
advertisement, so that adding a driver cannot take over a probe that another driver supports.

#### Scenario: Every recorded advertisement

- **GIVEN** every recorded advertisement under the probe fixtures, as its advertising packet alone
  and with its scan response
- **WHEN** every registered driver's discovery filter is applied
- **THEN** at most one driver claims it, and only the driver of the probe it was recorded from

### Requirement: Stable driver key

Each driver SHALL carry a key, which is also the name of its folder under `probes/`, so that a
client can save a probe with it. A key SHALL never change and SHALL never be given to another
driver, so that a saved probe finds its driver again after an update.

#### Scenario: Keys match the probe folders

- **WHEN** the test lists every registered driver
- **THEN** their keys are unique, and each names a folder under `probes/`

#### Scenario: Keys are frozen

- **GIVEN** the list of every driver key ever recorded in the tests, and of the retired ones
  among them
- **WHEN** the registered drivers are listed
- **THEN** every registered driver's key is recorded and not retired, and every recorded key
  belongs to a registered driver or is retired
