# probe-model Specification

## Purpose

Describes any supported probe in brand-free terms, so that every client shows and forwards the
same values whatever the probe.

## Requirements

### Requirement: Readings as typed channels

The model SHALL represent each temperature as a channel with a kind (core, ambient, food, oven
air), a value in degrees Celsius and the time it was received.

#### Scenario: Thermomix Sensor frame

- **GIVEN** the Thermomix Sensor fixture frame recorded at rest
- **WHEN** it is decoded into the model
- **THEN** the model holds a core channel and an ambient channel, both in degrees Celsius

### Requirement: Ambient measured by the probe

The model SHALL record that an ambient channel is measured by the probe itself, so that no
client presents it as the oven temperature.

#### Scenario: Ambient source

- **WHEN** a Thermomix Sensor ambient value is decoded
- **THEN** its channel is marked as measured by the probe

### Requirement: Optional cook status

The model SHALL carry an optional cook status: a state (idle, target set, cooking, target
reached, resting, ended, unknown), a target temperature, a remaining time or no estimate, and the
elapsed cooking time.

#### Scenario: No estimate yet

- **GIVEN** a cook in progress for which the probe has no estimate yet
- **WHEN** the status is read
- **THEN** the remaining time is absent, never zero

#### Scenario: Unknown state value

- **GIVEN** a frame whose state value no driver mapping knows
- **WHEN** it is decoded
- **THEN** the state is unknown and the raw value is kept for diagnostics

### Requirement: Declared capabilities

The model SHALL expose which values a probe provides (ambient, target, remaining time, battery,
signal), so that clients hide what a probe cannot provide instead of showing empty values. A
driver SHALL declare a value only once `docs/PROTOCOL.md` establishes its scale.

#### Scenario: Thermomix Sensor capabilities

- **WHEN** a client asks the Thermomix Sensor driver for its capabilities
- **THEN** it lists core, ambient, target, remaining time, elapsed time and signal, and not the
  battery, whose scale is still a hypothesis

### Requirement: Model independent from drivers

The shared model SHALL NOT depend on any driver, so that adding a probe never changes it.

#### Scenario: Architecture check

- **WHEN** the architecture test inspects the dependencies of the shared model
- **THEN** it finds no reference to any driver
