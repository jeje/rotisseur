# Spec Delta

## MODIFIED Requirements

### Requirement: Probe named only with several cooks

The ongoing notification of a cook in progress SHALL name its probe only while more than one cook
is followed; with a single cook it SHALL NOT name the probe. The cook-ended summary SHALL name its
probe, a single cook's too, and so SHALL the ongoing notification while it follows the cool-down.

#### Scenario: One cook

- **GIVEN** a single probe followed through a cook
- **WHEN** its ongoing notification is handed to Android
- **THEN** it does not name the probe

#### Scenario: A second cook

- **GIVEN** a probe followed through a cook, its notification shown without the probe's name
- **WHEN** a second probe is followed
- **THEN** both ongoing notifications name their probe

#### Scenario: Back to one cook

- **GIVEN** two probes followed, both notifications naming their probe
- **WHEN** following one of them ends
- **THEN** the other's ongoing notification no longer names its probe

#### Scenario: Cook ended

- **GIVEN** a single probe followed through a cook
- **WHEN** its cook ends while monitoring goes on, its summary posted and its ongoing notification
  following the cool-down
- **THEN** the summary and the ongoing notification both name the probe
