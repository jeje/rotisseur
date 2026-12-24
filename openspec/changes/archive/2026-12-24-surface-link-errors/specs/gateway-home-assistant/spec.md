# Spec Delta

## ADDED Requirements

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
