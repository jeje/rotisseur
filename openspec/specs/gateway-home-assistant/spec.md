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
README, so that dashboards and automations survive updates. The ambient temperature SHALL be
named as measured by the probe, never as the oven temperature.

#### Scenario: Names match the README

- **WHEN** the example's blocks are checked against the README
- **THEN** the identifiers and names of its Rotisseur entities are exactly those the README lists,
  and no entity name mentions an oven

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
