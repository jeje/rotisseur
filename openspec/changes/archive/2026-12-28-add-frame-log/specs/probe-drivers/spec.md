# Spec Delta

## ADDED Requirements

### Requirement: Characteristic names

Each driver SHALL name each characteristic it knows by the name the protocol document gives it,
at least every characteristic of its connection script and every one it names a content for, with
no name or characteristic given twice, so that a client names the characteristic of a frame in a
diagnostic and a recording without knowing the probe.

#### Scenario: Characteristics a driver uses

- **WHEN** the test lists every characteristic of a driver's connection script
- **THEN** the driver names each of them, no name or characteristic appears twice in its list, and
  no name holds a character that JSON escapes

#### Scenario: Names of the recordings

- **GIVEN** every recorded frame file under a driver's probe folder
- **WHEN** the characteristic of each recorded frame is looked up by its name in the driver's list
- **THEN** the driver knows it, so every characteristic whose frames it decodes in a recording is
  named
