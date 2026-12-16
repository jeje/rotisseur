# Spec Delta

## Purpose

Turns a probe's remaining-time estimates into what a person sees: a time that counts down
smoothly, identical on every client.

## ADDED Requirements

### Requirement: Countdown between estimates

Between two estimates, the displayed remaining time SHALL count down with the clock.

#### Scenario: No new estimate for 30 seconds

- **GIVEN** an estimate of 10 min 00 s received at time T
- **WHEN** the clock reaches T + 30 s without a new estimate
- **THEN** the displayed remaining time is 9 min 30 s

### Requirement: Smoothed corrections

A new estimate that differs from the countdown by at most 2 minutes SHALL be reached gradually
over the next 30 seconds; a larger difference SHALL be applied at once.

#### Scenario: Small correction

- **GIVEN** a countdown showing 8 min 00 s
- **WHEN** an estimate of 7 min 00 s arrives
- **THEN** the display never jumps by more than the elapsed time plus 2 s per second, and shows
  the estimate counted down 30 s later

#### Scenario: Large correction

- **GIVEN** a countdown showing 30 min 00 s
- **WHEN** an estimate of 20 min 00 s arrives
- **THEN** the display shows 20 min 00 s at once

### Requirement: Estimating

While the probe has no estimate, clients SHALL show that the remaining time is being estimated,
never a number.

#### Scenario: Cooking before the first estimate

- **GIVEN** a cook in the cooking state with no estimate
- **WHEN** the display value is computed
- **THEN** it is "estimating", with the elapsed cooking time

### Requirement: Estimated end time

The core SHALL give the estimated end as a clock time, the current time plus the displayed
remaining time, for clients that count down to a time.

#### Scenario: End time

- **GIVEN** a displayed remaining time of 12 min 00 s at 18:00:00 on the test clock
- **WHEN** the end time is requested
- **THEN** it is 18:12:00

### Requirement: Target reached

When the target is reached, the countdown SHALL stop and the display SHALL show that the cook
is done.

#### Scenario: Target reached during a countdown

- **GIVEN** a countdown showing 0 min 40 s
- **WHEN** a frame in the target reached state arrives
- **THEN** the display shows done and no longer counts
