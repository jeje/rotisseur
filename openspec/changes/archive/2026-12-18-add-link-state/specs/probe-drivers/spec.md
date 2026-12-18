# Spec Delta

## ADDED Requirements

### Requirement: Silence threshold

Each driver SHALL declare its silence threshold: how long a connection may go without new readings
from its probe before it counts as silent. The threshold SHALL be longer than any gap between two
new readings in the recordings of its probe while it stays within reach, so that a quiet probe is
told from a lost one the same way on every client.

#### Scenario: Every recorded frame file

- **GIVEN** every recorded frame file under the probe fixtures in which the probe stays within
  reach
- **WHEN** its frames are decoded by the driver of the probe it was recorded from, up to its
  disconnection
- **THEN** no gap between two new readings of the probe reaches that driver's silence threshold
