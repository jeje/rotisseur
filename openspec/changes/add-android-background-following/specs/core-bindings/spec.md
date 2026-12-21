# Spec Delta

## ADDED Requirements

### Requirement: Followed probe

The bindings SHALL give a client one object per followed probe, opened from a driver key, that
takes each frame, each end of connection and the time, and gives back the snapshot, the link state,
the remaining time and the cook events raised, each equal to what the core's session, link tracker,
cook progress and cook events give for the same inputs.

#### Scenario: Recorded cook through the bindings

- **GIVEN** the recorded cook of a supported probe, replayed on a test clock
- **WHEN** each frame is passed to a followed probe of the bindings and to the core
- **THEN** both give the same snapshots, link states, remaining times and cook events
