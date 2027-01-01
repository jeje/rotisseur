# probe-listing Specification

## Purpose

Gives every client the same rules to list probes: when two addresses are one probe, how probes of
the same type are told apart, how strong a scan heard a probe, and whether a saved probe is nearby,
so that the Android app, the gateway and the Mac app name and describe a probe alike.

## Requirements

### Requirement: Address key

The core SHALL give the form in which clients compare Bluetooth addresses, the address key: the
address in upper case. Two addresses that differ only in case SHALL be the same probe, so that an
address saved in one spelling still finds the probe and its system association in another.

#### Scenario: Same address in another case

- **GIVEN** a made-up address, once in upper case and once in lower case
- **WHEN** their address keys are compared
- **THEN** the keys are equal, and equal to the upper-case spelling

#### Scenario: Different addresses

- **GIVEN** two made-up addresses that differ in one digit
- **WHEN** their address keys are compared
- **THEN** the keys differ

### Requirement: Probe labels

The core SHALL name each probe of a list of driver keys with its probe label: its driver's display
name, or the key itself when no registered driver has it, followed by " (2)", " (3)" and so on from
the second probe of the same key on. Clients SHALL pass saved probes first, in the order of
pairing, then nearby probes not saved yet, so that a nearby probe never goes by a saved probe's
label. Once saved, a probe takes its number among the saved probes.

#### Scenario: Two probes of one type

- **GIVEN** the key of a registered driver, a key that no registered driver has, then the first key
  again
- **WHEN** their labels are asked
- **THEN** the first is the driver's name, the second the other key without a number, and the third
  the driver's name followed by " (2)"

#### Scenario: Nearby probe after the saved ones

- **GIVEN** the key of a saved probe, followed by the key of a nearby probe of the same driver
- **WHEN** their labels are asked
- **THEN** the nearby probe's label ends in " (2)"

#### Scenario: Retired driver

- **GIVEN** a key that no registered driver has, twice
- **WHEN** their labels are asked
- **THEN** the first is the key itself, and the second the key followed by " (2)"

### Requirement: Scan signal level

The core SHALL turn the signal strength at which a scan received a probe's advertisement, in dBm,
into a scan signal level: good from -70 dBm up, fair from -85 dBm up to below -70 dBm, weak below
-85 dBm. The thresholds, measured with a charger at known distances from a phone, SHALL be held
in the core alone, so that every client changes with them.

#### Scenario: Either side of each threshold

- **WHEN** the levels of -70, -71, -85 and -86 dBm are asked
- **THEN** they are good, fair, fair and weak

### Requirement: Presence

The core SHALL infer, without connecting, the presence of a saved probe from the time a client last
heard it and the current time, both in milliseconds since the Unix epoch: nearby when heard less
than 30 seconds ago, away since its last-seen time otherwise, unseen when never heard. A last-seen
time later than the current time SHALL count as away. The 30 seconds, measured, hold while the
client's scan runs at full rate.

#### Scenario: Heard within the window

- **GIVEN** a probe last heard at time T
- **WHEN** its presence is asked at T, and at T + 29 999 ms
- **THEN** it is nearby both times

#### Scenario: Window elapsed

- **GIVEN** a probe last heard at time T
- **WHEN** its presence is asked at T + 30 000 ms
- **THEN** it is away, last seen at T

#### Scenario: Never heard

- **GIVEN** a probe with no last-seen time
- **WHEN** its presence is asked
- **THEN** it is unseen

#### Scenario: Clock set back

- **GIVEN** a probe last heard at time T
- **WHEN** its presence is asked at T - 1 ms
- **THEN** it is away, last seen at T

### Requirement: Short labels

Each driver SHALL carry a short name, the word a person knows its probe by, for a narrow screen
such as a watch's; a driver without a shorter one gives its display name. The core SHALL turn a
probe label and its driver key into its short label: the short name in place of the display name,
the number kept. A label that is not its driver's display name, alone or followed by its number,
or whose key no registered driver has, SHALL stay as it is.

#### Scenario: Second probe of a type

- **GIVEN** the key of a registered driver, with its display name followed by " (2)", then with its
  display name alone
- **WHEN** their short labels are asked
- **THEN** the first is the driver's short name followed by " (2)", and the second the short name
  alone

#### Scenario: Label without the driver's name

- **GIVEN** the key of a registered driver with its display name run on into a longer word, then
  a number, and a key that no registered driver has with its probe label
- **WHEN** their short labels are asked
- **THEN** each is its label, unchanged
