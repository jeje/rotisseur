# Spec Delta

## ADDED Requirements

### Requirement: Probe monitor

The bindings SHALL give a client one object per monitored probe, opened from a driver key, that
takes each frame, each end of connection and the time, and gives back the snapshot, the link state,
the remaining time and the cook events raised, each equal to what the core's session, link tracker,
cook progress and cook events give for the same inputs. A client that restarts SHALL be able to
give it back the core the cook under way started from, which it keeps for that cook and not for a
new one.

#### Scenario: Recorded cook through the bindings

- **GIVEN** the recorded cook of a supported probe, replayed on a test clock
- **WHEN** each frame is passed to a probe monitor of the bindings and to the core
- **THEN** both give the same snapshots, link states, remaining times and cook events

#### Scenario: Starting core given back after a restart

- **GIVEN** a probe monitor opened again after a restart, and given back the core a cook started
  from
- **WHEN** the next frames show that cook carried on
- **THEN** its progress counts from the core given back
- **AND WHEN** a new cook starts instead
- **THEN** its progress counts from its own starting core
