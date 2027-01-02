# Spec Delta

## ADDED Requirements

### Requirement: No probe lost before the first connection

The core SHALL raise no probe-lost event before the link's first connection, whatever cook the
snapshots report: a gateway that lost its probe before the client joined it still gives that
probe's last cook.

#### Scenario: Cook reported before any connection

- **GIVEN** a tracker started afresh, whose link has not had a connection yet
- **WHEN** a snapshot at time T reports a cook in the cooking state, and the tracker is called at
  T + 61 s and T + 600 s
- **THEN** no probe-lost event is raised
