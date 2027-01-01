# Spec Delta

## ADDED Requirements

### Requirement: Estimate entity

The gateway SHALL expose the probe's latest estimate of the remaining time, in seconds, as the
driver decoded it, before the smoothing and rounding of the remaining-time entity, as a diagnostic
entity disabled by default, since it would otherwise show a second remaining time. It SHALL read
unknown while the probe has no estimate, and SHALL be published when the estimate changes.

#### Scenario: Estimates of the recorded cook

- **GIVEN** the recorded cook, replayed through the gateway on the test clock
- **WHEN** the estimate entity is read at each step
- **THEN** it reads the remaining seconds of the core's snapshot at that step, unknown when the
  snapshot has none, and was published once per new estimate

#### Scenario: No estimate yet

- **GIVEN** a cook under way for which the probe has no estimate yet
- **WHEN** the estimate entity is read
- **THEN** it reads unknown

### Requirement: Elapsed cooking time entity

The gateway SHALL expose the probe's elapsed cooking time in seconds, as the driver decoded it, as
a duration entity enabled by default, with no state class. It SHALL read unknown while the probe
gives none, and SHALL be published when it changes, before the cook state of the same frame.

#### Scenario: Elapsed time of the recorded cook

- **GIVEN** the recorded cook, replayed through the gateway on the test clock
- **WHEN** the elapsed cooking time entity is read at each step
- **THEN** it reads the snapshot's elapsed cooking seconds, unknown when the snapshot has none, and
  was published once per new value

### Requirement: Probe battery entity

The gateway SHALL expose the probe's battery level, in percent, as a diagnostic battery entity. It
SHALL read unknown while the driver gives none, as the Thermomix Sensor's withholds it while its
scale is a hypothesis, and SHALL be published when it changes.

#### Scenario: Battery of the recorded cook

- **GIVEN** the recorded cook, replayed through the gateway on the test clock
- **WHEN** the probe battery entity is read at each step
- **THEN** it reads unknown, as the snapshot does, and was never published

#### Scenario: A new battery level

- **GIVEN** a probe's entities with no battery level, then 80 %, then 70 %
- **WHEN** each is compared with the one before
- **THEN** the battery entity changed at each new level, and not when the level stays the same

### Requirement: Probe signal entity

The gateway SHALL expose the probe's signal strength as the charger hears it, in dBm, as a
diagnostic signal-strength entity disabled by default, since it changes at most status frames. It
SHALL read unknown while the probe gives none, and SHALL be published when it changes.

#### Scenario: Signal of the recorded cook

- **GIVEN** the recorded cook, replayed through the gateway on the test clock
- **WHEN** the probe signal entity is read at each step
- **THEN** it reads the snapshot's signal strength, unknown when the snapshot has none, and was
  published once per new value

### Requirement: Link signal entity

The gateway SHALL expose the signal strength of its own connection to the device it joins, the
charger for the Thermomix Sensor, in dBm, as a diagnostic signal-strength entity disabled by
default. It SHALL read it every 5 seconds while connected and publish it when it changes. It SHALL
read unknown without a connection, and for a reading that is no measure, such as 127.

#### Scenario: Read while connected

- **GIVEN** a gateway that opened a connection at time T
- **WHEN** it asks when to read the link's signal at T, T + 4.999 s and T + 5 s, and the board
  reports -60 dBm
- **THEN** a reading is due at T and T + 5 s only, and the link signal entity reads -60 dBm,
  published once

#### Scenario: Unknown without a connection

- **GIVEN** a gateway whose link signal entity reads -71 dBm
- **WHEN** the connection closes, then a reading arrives
- **THEN** the entity reads unknown, published once, no reading is due, and the late reading
  changes nothing

#### Scenario: No measure

- **GIVEN** a gateway with an open connection
- **WHEN** the board reports 127
- **THEN** the link signal entity reads unknown

### Requirement: Driver entity

The gateway SHALL expose, for each probe, the key of the driver that follows it, such as
`thermomix-sensor`, as a diagnostic text entity published once, at the probe's first publication,
so that a client tells which rules apply to the probe's other entities.

#### Scenario: Driver at start-up

- **GIVEN** a gateway that follows a Thermomix Sensor and has never heard it
- **WHEN** its entities are published for the first time, then again
- **THEN** the driver entity reads `thermomix-sensor` and was published once

## MODIFIED Requirements

### Requirement: Stable entity names

Entities SHALL follow one naming scheme per probe platform, documented in the component's
README, so that dashboards and automations survive updates. The core SHALL hold each entity's name,
and the package, the example and the README SHALL give exactly those names, so that a client that
reads the gateway's entities by name finds them. The ambient temperature SHALL be named as measured
by the probe, never as the oven temperature.

#### Scenario: Names match the README

- **WHEN** the example's blocks are checked against the README
- **THEN** the identifiers and names of its Rotisseur entities are exactly those the README lists,
  and no entity name mentions an oven

#### Scenario: Names match the core

- **WHEN** the names the core holds for the thirteen entities are checked against the README
- **THEN** they are exactly the names the README lists, one per entity, all different
