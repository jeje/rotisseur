# Spec Delta

## ADDED Requirements

### Requirement: Login refused

The link state SHALL be login refused from the moment the driver reports that the device refused
its login on the open connection, through the end of that connection, and until a new connection
brings new readings, reports the probe docked, or turns silent. A refused login SHALL never be
reported lost or silent on its own connection, so that no client takes a device that will not talk
to Rotisseur for one out of reach.

#### Scenario: Login refused on an open connection

- **GIVEN** a link that has never heard the probe
- **WHEN** a connection opens at time T, and the driver reports the login refused on it
- **THEN** the link is login refused at T, and at T plus the threshold

#### Scenario: Connection that ends after a refused login

- **GIVEN** a connection on which the driver reported the login refused
- **WHEN** it ends, as the driver says, with the login refused
- **THEN** the link is login refused, and the probe has never been heard

#### Scenario: Readings after a refused login

- **GIVEN** a link login refused by its last connection
- **WHEN** a new connection opens and new readings arrive at time T
- **THEN** the link is connected, and the probe was last heard at T

## MODIFIED Requirements

### Requirement: Lost link

When a connection ends without the driver reporting the probe docked or the login refused, the link
state SHALL be lost until the probe is heard again or reported docked. A new connection that brings
neither SHALL leave it lost until that connection turns silent.

#### Scenario: Disconnection mid-cook

- **GIVEN** the recorded cook, replayed on the test clock
- **WHEN** the connection drops at 1000 s
- **THEN** the link is lost from 1000 s, and the probe was last heard at the last new readings
  before 1000 s

#### Scenario: Connection that ends before any reading

- **GIVEN** a link that has never heard the probe
- **WHEN** its connection opens and ends
- **THEN** the link is lost, and the probe has never been heard

#### Scenario: Reconnection that brings nothing

- **GIVEN** a lost link
- **WHEN** a new connection opens at time T and brings no new readings
- **THEN** the link stays lost until T plus the threshold, then is silent since T

#### Scenario: Readings resume

- **GIVEN** a lost link
- **WHEN** a new connection opens and new readings arrive at time T
- **THEN** the link is connected, and the probe was last heard at T

#### Scenario: Probe docked after a loss

- **GIVEN** a lost link
- **WHEN** a new connection opens at time T, on which the driver reports the probe docked and no
  new reading arrives
- **THEN** the link is docked at T, and at T plus the threshold
