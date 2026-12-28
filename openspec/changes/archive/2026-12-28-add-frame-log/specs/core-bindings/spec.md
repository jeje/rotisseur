# Spec Delta

## ADDED Requirements

### Requirement: Same frame log as the core

The bindings SHALL give a client a frame log, made from a driver's key, whose lines are the ones
the core writes for the same driver, events and clock readings, so that every client writes the
same lines without formatting them itself. A key that no driver has SHALL give a frame log that
names no characteristic.

#### Scenario: Recorded frames through the bindings

- **GIVEN** every recorded frame file under a driver's probe folder
- **WHEN** a test writes the frame log of its connection and its frames through the bindings and
  through the core
- **THEN** both give the same lines, in the same order

#### Scenario: Unknown driver key

- **WHEN** a client makes a frame log from a key that no driver has, and a frame arrives
- **THEN** its line gives the characteristic's UUID in place of a name
