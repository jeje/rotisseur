# cook-events Specification

## Purpose

Decides once, for every client, when a cook calls for attention: the target reached, the probe
lost and found again, and the cook ended with its summary. Each client only decides how to alert.

## Requirements

### Requirement: Each event handed out once

The core SHALL hand each cook event to the client once, from the snapshots, the link and the time
the client gives, across connections. A tracker started afresh, as after the app restarts, SHALL
judge the cook from what it receives from then on, so that an alert lost with the app is raised
again once.

#### Scenario: Called again

- **GIVEN** a tracker that has just handed out a target-reached event
- **WHEN** the client calls it again at the same time, with the same snapshot, then with none
- **THEN** it hands out no event

#### Scenario: Restart after the target

- **GIVEN** a tracker started afresh during a cook that already reached its target
- **WHEN** its first snapshot reports the cook in the target reached state
- **THEN** it hands out one target-reached event, and none for the following snapshots

### Requirement: Target reached

When the cook state reaches the target, the core SHALL raise one target-reached event for that
cook. Snapshots that follow in the target reached, resting, ended or an unknown state SHALL raise
none; the cook going idle, target set or cooking SHALL arm the event again, so that a cook taken
back to cooking alerts again when it reaches its target.

#### Scenario: Recorded cook reaching its target

- **GIVEN** the recorded cook, replayed on the test clock
- **WHEN** the tracker is given every snapshot
- **THEN** it hands out exactly one target-reached event, at the first snapshot in the target
  reached state

#### Scenario: Unknown state after the target

- **GIVEN** a cook that reached its target and raised its event
- **WHEN** snapshots in an unknown state, then in the target reached state, follow
- **THEN** no second target-reached event is raised

#### Scenario: Back to cooking after the target

- **GIVEN** a cook that reached its target and raised its event
- **WHEN** a snapshot in the cooking state, then one in the target reached state, follow
- **THEN** a second target-reached event is raised

### Requirement: Probe lost

While a cook is under way, from its target being set until it is idle or ended, the core SHALL raise
one probe-lost event once the probe has gone unheard for more than 60 seconds, counted from the
latest of the first snapshot that reported the cook, the last time the probe was heard and the last
time the link was found docked. It SHALL raise none while the link is docked: a probe in its charger
is put away, not lost.

#### Scenario: Probe unheard during cooking

- **GIVEN** a cook in the cooking state, whose probe was last heard at time T
- **WHEN** the tracker is called at T + 60 s, T + 61 s and T + 120 s with no new readings
- **THEN** it hands out nothing at T + 60 s, one probe-lost event at T + 61 s, and nothing at
  T + 120 s

#### Scenario: Silent on an open connection

- **GIVEN** a cook in the cooking state, whose probe was last heard at time T on a connection
  that stays open
- **WHEN** only snapshots without new readings arrive until T + 61 s
- **THEN** a probe-lost event is raised at T + 61 s

#### Scenario: Probe heard before the cook

- **GIVEN** a probe last heard at time T, with no cook under way
- **WHEN** a snapshot first reports a cook in the target set state at T + 300 s, and no new
  reading arrives
- **THEN** no probe-lost event is raised at T + 360 s, and one is raised at T + 361 s

#### Scenario: Probe never heard

- **GIVEN** a tracker started afresh that receives at time T a snapshot reporting a cook in the
  cooking state, with no reading measured by the probe
- **WHEN** no new reading arrives until T + 61 s
- **THEN** a probe-lost event is raised at T + 61 s

#### Scenario: Probe docked

- **GIVEN** a cook in the cooking state, whose probe was last heard at time T
- **WHEN** the link is docked from T + 1 s, and the tracker is called at T + 120 s
- **THEN** no probe-lost event is raised

#### Scenario: Probe taken out of its charger

- **GIVEN** a cook in the cooking state whose probe is docked, the tracker last finding the link
  docked at time D
- **WHEN** the probe leaves its charger, and its new connection brings no reading
- **THEN** no probe-lost event is raised at D + 60 s, and one is raised at D + 61 s

#### Scenario: Probe out of reach without a cook

- **GIVEN** the recording of the probe taken out of its charger's reach, in which no cook is
  under way and the probe goes unheard for more than 60 seconds
- **WHEN** it is replayed on the test clock, and the tracker called every second
- **THEN** no probe-lost event is raised

### Requirement: Probe found

After a probe-lost event, the core SHALL raise one probe-found event at the first call that
hears the probe again, finds the link docked, or finds the cook no longer under way, so that a
client can withdraw its alert. A later loss of more than 60 seconds during a cook under way SHALL
raise a new probe-lost event.

#### Scenario: Probe heard again

- **GIVEN** a cook whose probe-lost event was raised at time T
- **WHEN** new readings arrive at T + 30 s
- **THEN** one probe-found event is raised, and a probe-lost event again if the probe then goes
  unheard for more than 60 seconds

#### Scenario: Probe docked after the loss

- **GIVEN** a cook whose probe-lost event was raised at time T
- **WHEN** the link is docked at T + 9 s, and the tracker is called then and later
- **THEN** one probe-found event is raised at T + 9 s, and no other event after it

#### Scenario: Cook ended during the loss

- **GIVEN** a cook that started cooking, whose probe-lost event was raised at time T
- **WHEN** a snapshot in the idle state arrives at T + 9 s, the probe still unheard, then a new
  cook is first reported at T + 19 s
- **THEN** the idle snapshot raises one probe-found event, then the cook-ended event, and the
  new cook raises a probe-lost event at T + 80 s, 61 s after it was first reported

### Requirement: Cook ended

When a cook that started cooking becomes idle or ended, the core SHALL raise one cook-ended event,
whether or not the target was reached. A cook that never started cooking SHALL end without an
event.

#### Scenario: Recorded cook ended

- **GIVEN** the recorded cook, replayed on the test clock
- **WHEN** the idle snapshot that follows the target is processed
- **THEN** one cook-ended event is raised, and none before it

#### Scenario: Target set then cleared

- **GIVEN** a cook in the target set state that never started cooking
- **WHEN** a snapshot in the idle state arrives
- **THEN** no cook-ended event is raised

#### Scenario: Ended then idle

- **GIVEN** a cook that started cooking
- **WHEN** a snapshot in the ended state, then one in the idle state, arrive
- **THEN** one cook-ended event is raised, at the ended snapshot

### Requirement: Cook summary

The cook-ended event SHALL carry the cook's target, whether the target was reached, the highest
core temperature received from the start of cooking to the end, and the time to target as the
probe counts it from the start of cooking. The time to target SHALL be given only when the
tracker saw the cook go from cooking to target reached, since the probe's count goes on after the
target; a cook taken back to cooking SHALL give the count at the last such change.

#### Scenario: Recorded cook summary

- **GIVEN** the recorded cook, replayed on the test clock
- **WHEN** the cook-ended event is raised
- **THEN** its summary gives a 65 °C target, reached, in 26 min 34 s, with a peak core of 69.8 °C,
  whereas the last core received is lower

#### Scenario: Back to cooking after the target, then the end

- **GIVEN** a cook that reached its target with the probe counting 1594 s, then went back to
  cooking
- **WHEN** it reaches its target again with the probe counting 1900 s, then a snapshot in the
  idle state arrives
- **THEN** the core gives no time to target while the cook is back to cooking, and the summary
  gives the target reached in 1900 s

#### Scenario: Cook stopped before the target

- **GIVEN** a cook in the cooking state whose core peaked at 52 °C, below its 65 °C target
- **WHEN** a snapshot in the idle state arrives
- **THEN** the summary gives the 65 °C target, not reached, no time to target, and a peak core of
  52 °C

#### Scenario: Restart after the target, then the end

- **GIVEN** a tracker started afresh whose first snapshot reports the cook in the target reached
  state
- **WHEN** a snapshot in the idle state arrives
- **THEN** the summary gives the target, reached, with no time to target

### Requirement: Time to target under way

The core SHALL give the time to target of the cook under way, once known, by the rule of the cook
summary, so that a client shows it at the target: none before the tracker sees the cook go from
cooking to target reached, and none while the cook is back to cooking.

#### Scenario: Recorded time to target at the target

- **GIVEN** the recorded cook, replayed on the test clock
- **WHEN** the first snapshot in the target reached state is processed
- **THEN** the core gives a time to target of 26 min 34 s, and gave none before it
