# Spec Delta

## Purpose

Calls for attention when something has to be done: take the dish out, or check a lost probe.

## ADDED Requirements

### Requirement: Target reached alert

When the cook reaches its target, the app SHALL raise an alert that makes sound and vibration,
separate from the ongoing notification, until the person acknowledges it.

#### Scenario: Target reached

- **GIVEN** the fixture sequence of a cook reaching its 65 °C target
- **WHEN** the frame in the target reached state is processed
- **THEN** one target-reached alert is raised, and no second one for the following frames

### Requirement: Probe lost alert

When the link stays lost for more than 60 seconds during a cook, the app SHALL alert that the
probe is lost; a docked probe SHALL NOT raise it.

#### Scenario: Link lost during cooking

- **GIVEN** a cook in the cooking state on the test clock
- **WHEN** the link stays lost for 61 seconds
- **THEN** a probe-lost alert is raised

#### Scenario: Probe docked

- **GIVEN** a cook whose probe the driver reports as docked
- **WHEN** the charger closes the link
- **THEN** no probe-lost alert is raised

### Requirement: Cook ended

When the charger ends the cook, the app SHALL replace the ongoing notification with a short
summary: time to target and final core temperature.

#### Scenario: Cook reset after the target

- **GIVEN** the fixture sequence after the target, ending with the idle state
- **WHEN** the idle frame is processed
- **THEN** the summary shows the cooking time and the final core temperature
