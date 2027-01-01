# link-state Specification

## Purpose

Tells every client whether a probe is heard, across connections, and why not when it is not: not
yet, silent on an open connection, lost, or docked, with the time it was last heard.

## Requirements

### Requirement: Heard means new readings

The probe SHALL count as heard only when a frame brings new readings from it: a channel measured
by the probe is received again, even at the same value. A damaged frame, or a frame that carries
no reading measured by the probe, SHALL NOT count, so that a charger that keeps answering while
the probe is out of its reach is never taken for the probe.

#### Scenario: Damaged frames only

- **GIVEN** a connection on which the probe was last heard at time T
- **WHEN** only damaged frames arrive after T
- **THEN** the probe was last heard at T, and the link turns silent at T plus the driver's silence
  threshold

#### Scenario: Frame from the charger alone

- **GIVEN** a connection on which the probe was last heard at time T
- **WHEN** a recorded frame that carries no reading measured by the probe, such as the charger's
  battery report, arrives at T + 1 s
- **THEN** the probe was last heard at T

### Requirement: Waiting for the first readings

Before the probe has ever been heard and before any connection has ended, the link state SHALL be
waiting, with no time last heard, until an open connection turns silent.

#### Scenario: Before the first readings

- **GIVEN** a link followed from the opening of its first connection
- **WHEN** the state is asked before any new reading arrives, within the driver's silence threshold
- **THEN** the link is waiting, and the probe has never been heard

### Requirement: Connected while heard

While a connection is open and has brought new readings within the driver's silence threshold, the
link state SHALL be connected, unless the probe is reported docked.

#### Scenario: First readings

- **GIVEN** a link waiting on an open connection
- **WHEN** the first new readings arrive at time T
- **THEN** the link is connected, and the probe was last heard at T

### Requirement: Silent connection

While a connection is open and the probe is not reported docked, the link state SHALL be silent
once that connection has brought no new readings for the driver's silence threshold, counted from
the later of its opening and its last new readings, and SHALL carry that time, so that a client
can drop a connection that stays silent.

#### Scenario: Connection goes quiet

- **GIVEN** an open connection on which new readings last arrived at time T
- **WHEN** the state is asked at T plus the threshold minus 1 ms, then at T plus the threshold
- **THEN** the link is connected, then silent since T

#### Scenario: Connection that never brings readings

- **GIVEN** a first connection opened at time T
- **WHEN** no new reading arrives until T plus the threshold
- **THEN** the link is silent since T, and the probe has never been heard

### Requirement: Docked

The link state SHALL be docked from the moment the driver reports the probe in its charger,
whatever readings still arrive, and after a connection the driver reports as ended by docking. A
probe reported docked SHALL never be reported silent or lost, so that no client takes the end of a
cook for a failure.

#### Scenario: Every recorded session ends docked

- **GIVEN** each recorded frame file under the probe fixtures in which the probe stays within
  reach, replayed on the test clock
- **WHEN** the link is followed to the end of the file
- **THEN** it is connected from the first new readings until the driver reports the probe docked,
  docked from then on through the disconnection, and never silent or lost

#### Scenario: Probe taken out of reach on an open connection

- **GIVEN** the recorded frame file in which the probe is taken out of reach while the connection
  stays open, then brought back and docked, replayed on the test clock
- **WHEN** the link is followed to the end of the file
- **THEN** it is connected from the first new readings, silent from the driver's silence
  threshold after the last new readings before the probe left, since those readings, connected
  again from the first new readings after its return, then docked through the disconnection, and
  never lost

#### Scenario: Reconnection while docked

- **GIVEN** a link docked by its last connection
- **WHEN** a new connection opens at time T, on which the driver reports the probe still docked
  and no new reading arrives
- **THEN** the link is docked at T plus the threshold, and later

### Requirement: Leaving the charger

After docking, the link state SHALL stay docked until a new connection brings new readings, which
makes it connected, or turns silent without the probe being reported docked on it.

#### Scenario: Probe taken out again

- **GIVEN** a link docked by its last connection
- **WHEN** a new connection opens and new readings arrive at time T
- **THEN** the link is connected, and the probe was last heard at T

#### Scenario: Reconnection that brings nothing after docking

- **GIVEN** a link docked by its last connection
- **WHEN** a new connection opens at time T, and neither a reading nor a docked report arrives
- **THEN** the link stays docked until T plus the threshold, then is silent since T

### Requirement: Lost link

When a connection ends without the driver reporting the probe docked, the link state SHALL be lost
until the probe is heard again or reported docked. A new connection that brings neither SHALL leave
it lost until that connection turns silent.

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

### Requirement: Last heard across connections

The link SHALL keep the time the probe was last heard across connections, and only new readings
SHALL change it, so that a client measures how long the probe has gone unheard however often it
reconnects.

#### Scenario: Reconnections without readings

- **GIVEN** a probe last heard at time T, whose connection then ends
- **WHEN** two new connections open and end, at T + 20 s and T + 40 s, without new readings
- **THEN** the probe was last heard at T throughout

### Requirement: Time given by the client

The link state SHALL be computed only from the times the client gives it, never from a clock of its
own, so that it is the same on every client and can be replayed.

#### Scenario: Same answers on replay

- **GIVEN** a recorded frame file replayed twice on the test clock
- **WHEN** the link state is asked at the same times in both runs
- **THEN** both runs give the same answers

### Requirement: Link state independent from drivers

The link state SHALL rely only on the probe model and the driver contract, never on a particular
driver, so that adding a probe never changes it.

#### Scenario: Architecture check

- **WHEN** the architecture test inspects the dependencies of the link state
- **THEN** it finds no reference to any driver

### Requirement: Silence threshold given by the client

A link followed without a driver's session SHALL take its silence threshold from the client, and
SHALL then follow every rule of the link state with that threshold in place of the driver's.

#### Scenario: Threshold of 30 seconds

- **GIVEN** a link followed with a threshold of 30 s, on a connection opened at time T, on which new
  readings last arrived at T + 5 s
- **WHEN** the state is asked at T + 34.999 s, then at T + 35 s
- **THEN** the link is connected, then silent since T + 5 s
