# Spec Delta

## ADDED Requirements

### Requirement: Frame problem through the probe monitor

The probe monitor of the bindings SHALL give the frame problem, equal to what the core's frame
problems give for the same frames, with its code, its kind of error, its content, its count and its
text. A frame it rejects SHALL still be returned to the client as an error.

#### Scenario: Cut frames through the bindings

- **GIVEN** a probe monitor of the bindings for a supported probe
- **WHEN** three of its cook status frames arrive cut short in a row
- **THEN** each is rejected with its error, as the core rejects it, and the monitor gives the frame
  problem "F1 · status · 3", with its code, its kind of error, its content and its count

#### Scenario: No problem through the bindings

- **GIVEN** a probe monitor of the bindings for a supported probe
- **WHEN** its frames arrive whole
- **THEN** the monitor gives no frame problem
