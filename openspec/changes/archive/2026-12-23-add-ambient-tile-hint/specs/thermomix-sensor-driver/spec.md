# Spec Delta

## ADDED Requirements

### Requirement: Ambient never below the core

The Thermomix Sensor computes its ambient and never reports it below its core (`docs/PROTOCOL.md`
§ 4.1): this is the driver's statement that `cook-screen` › Ambient tile hint relies on. The
driver SHALL pass both temperatures as the probe sends them, without raising, lowering or hiding
an ambient equal to the core.

#### Scenario: Recorded fixtures

- **GIVEN** the recordings on a desk, of a cook and out of the charger's reach
- **WHEN** each is replayed
- **THEN** no reading has its ambient below its core

#### Scenario: Ambient equal to the core

- **GIVEN** the recording out of the charger's reach
- **WHEN** it is replayed
- **THEN** some readings have their ambient equal to their core, and both are reported as sent
