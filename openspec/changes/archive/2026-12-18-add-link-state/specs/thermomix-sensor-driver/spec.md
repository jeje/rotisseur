# Spec Delta

## ADDED Requirements

### Requirement: Probe out of the charger's reach

A status frame in which the charger reports the probe out of its reach (`docs/PROTOCOL.md` § 4.2,
byte 0) SHALL bring no reading: the core and ambient temperatures, and the times they were
received, SHALL stay as they were, the signal SHALL no longer be reported, and the cook status
SHALL stay as last reported. The charger then repeats its last values, so taking them would report
a probe that is no longer heard. Such a frame still counts as a valid status frame for the
`ProbeTemp` fallback.

#### Scenario: Probe out of the charger's reach

- **GIVEN** the recording of the probe taken out of its charger's reach
- **WHEN** it is replayed through the status frames in which the charger reports the probe out of
  its reach
- **THEN** the core and ambient stay at 23.5 °C, received at the time of the last status frame
  before them, the signal is no longer reported, and the cook status is unchanged

#### Scenario: Probe back within reach

- **GIVEN** the same recording, replayed to the end of those frames
- **WHEN** the next status frame is decoded
- **THEN** the core and ambient are 20.1875 °C, received at the time of that frame
