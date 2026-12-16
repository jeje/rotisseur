# Spec Delta

## Purpose

Turns a probe's remaining-time estimates into what a person sees: an approximate time while the
estimates settle, then a time that counts down smoothly, identical on every client.

## ADDED Requirements

### Requirement: Countdown between estimates

Between two estimates, the displayed remaining time SHALL count down with the clock.

#### Scenario: No new estimate for 30 seconds

- **GIVEN** a precise display of 10 min 00 s at time T
- **WHEN** the clock reaches T + 30 s without a new estimate
- **THEN** the display shows 9 min 30 s

### Requirement: Approximate while estimates settle

From the first estimate until an estimate lands within 2 minutes of the countdown, and again after
any larger correction, clients SHALL show the remaining time as approximate: "about", rounded to
the nearest 5 minutes and never below 5, without seconds.

#### Scenario: First estimate

- **GIVEN** a cook with no estimate yet
- **WHEN** a first estimate of 44 min 31 s arrives
- **THEN** the display shows about 45 min

#### Scenario: Recorded cook settling

- **GIVEN** the estimates of the recorded cook, replayed on the test clock
- **WHEN** the display is computed after each estimate
- **THEN** it is approximate from the first estimate, 547 s after setup, until the estimate at
  739 s, and precise from then on

#### Scenario: Large correction during a precise display

- **GIVEN** a precise display of 20 min 00 s
- **WHEN** an estimate of 15 min 00 s arrives
- **THEN** the display shows about 15 min

### Requirement: Smoothed small corrections

During a precise display, an estimate within 2 minutes of the countdown SHALL be reached over the
next 30 seconds, the display moving faster or slower than the clock and never going up.

#### Scenario: Estimate lower than the countdown

- **GIVEN** a precise display of 8 min 00 s at time T
- **WHEN** an estimate of 7 min 00 s arrives at T
- **THEN** the display decreases at every second and shows 6 min 30 s at T + 30 s

#### Scenario: Estimate higher than the countdown

- **GIVEN** a precise display of 5 min 00 s at time T
- **WHEN** an estimate of 5 min 20 s arrives at T
- **THEN** the display never goes up and shows 4 min 50 s at T + 30 s

### Requirement: Estimating

While the probe has no estimate, clients SHALL show that the remaining time is being estimated,
never a number.

#### Scenario: Cooking before the first estimate

- **GIVEN** a cook in the cooking state with no estimate
- **WHEN** the display value is computed
- **THEN** it is "estimating", with the elapsed cooking time

### Requirement: Estimated end time

During a precise display, the core SHALL give the estimated end as a clock time, the current time
plus the displayed remaining time; during an approximate display it SHALL give none.

#### Scenario: End time

- **GIVEN** a precise display of 12 min 00 s at 18:00:00 on the test clock
- **WHEN** the end time is requested
- **THEN** it is 18:12:00

#### Scenario: No end time while approximate

- **GIVEN** an approximate display of about 45 min
- **WHEN** the end time is requested
- **THEN** none is given

### Requirement: Target reached

When the target is reached, the countdown SHALL stop and the display SHALL show that the cook
is done.

#### Scenario: Target reached during a countdown

- **GIVEN** a precise display of 0 min 40 s
- **WHEN** a frame in the target reached state arrives
- **THEN** the display shows done and no longer counts
