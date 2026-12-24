# Spec Delta

## MODIFIED Requirements

### Requirement: Readings as typed channels

The model SHALL represent each temperature as a channel with a kind (core, ambient), a value in
degrees Celsius and the time it was received. Core is the temperature inside the food; ambient, the
temperature around it, measured by the probe. A probe with a second wired probe reports it as
ambient, whatever it is placed in. The model has no kind for the oven air until a device measures
it.

#### Scenario: Thermomix Sensor frame

- **GIVEN** the Thermomix Sensor fixture frame recorded at rest
- **WHEN** it is decoded into the model
- **THEN** the model holds a core channel and an ambient channel, both in degrees Celsius

#### Scenario: TP904 frame

- **GIVEN** a recorded TP904 frame with both probes plugged in
- **WHEN** it is decoded into the model
- **THEN** the model holds probe 1 as a core channel and probe 2 as an ambient channel, both in
  degrees Celsius

### Requirement: Declared capabilities

The model SHALL expose which values a probe provides (ambient, target, remaining time, battery,
signal), so that clients hide what a probe cannot provide instead of showing empty values.
A driver SHALL declare a value only once its probe's protocol document establishes its scale:
`docs/PROTOCOL.md` for the Thermomix Sensor, its folder's README under `probes/` for another
probe.

#### Scenario: Thermomix Sensor capabilities

- **WHEN** a client asks the Thermomix Sensor driver for its capabilities
- **THEN** it lists core, ambient, target, remaining time, elapsed time and signal, and not the
  battery, whose scale is still a hypothesis
