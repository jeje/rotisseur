# gateway-home-assistant Specification

## Purpose

Shows a cook the gateway monitors in Home Assistant, through the ESPHome native API, as values a
dashboard or an automation reads without knowing the probe.

## Requirements

### Requirement: Cook entities

For each probe it monitors, the gateway SHALL expose through the ESPHome native API the core
temperature, the ambient temperature, the target temperature, the remaining time, the cook state
and the link state, as decoded values, never raw frames.

#### Scenario: Recorded cook

- **GIVEN** the recorded cook, replayed through the gateway on the test clock
- **WHEN** its entities are read at each step
- **THEN** the core, ambient and target temperatures and the cook state are those of the core's
  snapshot at that step

### Requirement: Unknown, never zero

An entity whose value the core does not have SHALL read unknown, never zero, so that an
automation never takes a missing value for a measured one.

#### Scenario: Before any target

- **GIVEN** a probe heard with no cook set
- **WHEN** the target temperature and remaining time entities are read
- **THEN** both read unknown

#### Scenario: Before the first readings

- **GIVEN** a gateway that has never heard the probe
- **WHEN** its entities are read
- **THEN** every temperature reads unknown, and the link state reads waiting

### Requirement: Remaining time as the app shows it

The remaining-time entity SHALL follow the core's cook progress: its remaining time in whole
minutes, rounded up, published when that number changes; zero once the target is reached; and
unknown while there is no cook under way or no estimate yet.

#### Scenario: Countdown between estimates

- **GIVEN** a cook progress showing a precise 10 min 00 s at time T
- **WHEN** the clock reaches T + 30 s, then T + 60 s, without a new estimate
- **THEN** the entity reads 10 min, then 9 min, and was published twice

#### Scenario: Approximate while estimates settle

- **GIVEN** a cook progress showing about 15 min
- **WHEN** the entity is read
- **THEN** it reads 15 min

#### Scenario: Estimating

- **GIVEN** a cook under way for which the probe has no estimate yet
- **WHEN** the entity is read
- **THEN** it reads unknown

### Requirement: Link state entity

The gateway SHALL expose the link state, waiting, connected, silent, lost or docked, so that a
dashboard or an automation tells a finished cook from a failure.

#### Scenario: Probe docked

- **GIVEN** a recorded frame file in which the probe goes back into its charger, replayed through
  the gateway on the test clock
- **WHEN** the link state entity is read to the end of the file
- **THEN** it reads docked from the driver's report on, and never lost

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

### Requirement: Incomplete data entity

The gateway SHALL expose the probe's frame problem as a diagnostic entity reading its code and
content, as "F1 · status", the same in every language, or "none" without a problem. It SHALL be
published when the problem appears, changes code or content, or clears, never for a new count
alone.

#### Scenario: Cut status frames through the gateway

- **GIVEN** a gateway with an open connection to a supported probe
- **WHEN** three of its cook status frames arrive cut short in a row, then a fourth
- **THEN** the incomplete data entity reads "F1 · status" and was published once
- **AND WHEN** a whole cook status frame arrives
- **THEN** it reads "none"

#### Scenario: Frames while not connected

- **GIVEN** a gateway with the incomplete data entity reading "F1 · status"
- **WHEN** a whole cook status frame arrives while its connection is not open
- **THEN** the entity still reads "F1 · status"

#### Scenario: Before any frame

- **GIVEN** a gateway that has never heard the probe
- **WHEN** its entities are read
- **THEN** the incomplete data entity reads "none"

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
