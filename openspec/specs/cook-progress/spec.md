# cook-progress Specification

## Purpose

Turns a probe's remaining-time estimates into what a person sees: an approximate time while the
estimates settle, then a time that counts down smoothly, identical on every client.

## Requirements

### Requirement: Countdown between estimates

Between two estimates, the displayed remaining time SHALL count down with the clock, across
reconnections and through a frame in a state no mapping knows. A new connection that has reported
no cook yet SHALL leave the display as it was. An estimate equal to the previous one is no new
estimate: the probe repeats its estimate in every status, so one recomputed to the same value
cannot be told from a repetition, and the display SHALL keep counting down.

#### Scenario: No new estimate for 30 seconds

- **GIVEN** a precise display of 10 min 00 s at time T
- **WHEN** the clock reaches T + 30 s without a new estimate
- **THEN** the display shows 9 min 30 s

#### Scenario: Reconnection mid-cook

- **GIVEN** a precise display of 10 min 00 s at time T
- **WHEN** a new connection reports the cook as cooking, with neither an estimate nor an elapsed
  time, at T + 5 s
- **THEN** the display stays precise and shows 9 min 55 s

#### Scenario: Recorded cook with a reconnection

- **GIVEN** the recorded cook, replayed on the test clock
- **WHEN** the connection drops and a new one opens at 1000 s, during the precise display
- **THEN** the display stays precise from the estimate at 739 s on, and never goes up

#### Scenario: Estimate unchanged

- **GIVEN** a precise display of 10 min 00 s at time T, whose last estimate was 10 min 32 s
- **WHEN** the same estimate arrives at T, T + 30 s and T + 60 s
- **THEN** the display shows 9 min 00 s at T + 60 s

#### Scenario: Unknown state mid-cook

- **GIVEN** a precise display of 10 min 00 s at time T
- **WHEN** a frame in a state no mapping knows arrives at T + 5 s, and cooking resumes at T + 6 s
  with the same estimate
- **THEN** the display shows no cook under way at T + 5 s, then a precise 9 min 54 s at T + 6 s

### Requirement: Approximate while estimates settle

From the first estimate until an estimate lands within 2 minutes of the countdown, and again after
any larger correction, clients SHALL show the remaining time as approximate: "about", rounded to
the nearest 5 minutes and never below 5, without seconds. The precise display that follows SHALL
start from the countdown under way.

#### Scenario: First estimate

- **GIVEN** a cook with no estimate yet
- **WHEN** a first estimate of 44 min 31 s arrives
- **THEN** the display shows about 45 min

#### Scenario: Recorded cook settling

- **GIVEN** the estimates of the recorded cook, replayed on the test clock
- **WHEN** the display is computed after each estimate
- **THEN** it is approximate from the first estimate, 547 s after setup, until the estimate at
  739 s, and precise from then on

#### Scenario: Switch to precise from the countdown

- **GIVEN** an approximate display whose countdown stands at 16 min 10 s at time T
- **WHEN** an estimate of 18 min 07 s arrives at T
- **THEN** the display is precise, shows 16 min 10 s, and never goes up

#### Scenario: Large correction during a precise display

- **GIVEN** a precise display of 20 min 00 s
- **WHEN** an estimate of 15 min 00 s arrives
- **THEN** the display shows about 15 min

### Requirement: Smoothed small corrections

During a precise display, an estimate within 2 minutes of the countdown SHALL be reached smoothly,
the display never going up and never running slower than half the clock's speed: over the next 30
seconds when the estimate is below the display, and at half the clock's speed when it is above, so
that the display never reaches zero before the estimate's countdown.

#### Scenario: Estimate lower than the countdown

- **GIVEN** a precise display of 8 min 00 s at time T
- **WHEN** an estimate of 7 min 00 s arrives at T
- **THEN** the display decreases at every second and shows 6 min 30 s at T + 30 s

#### Scenario: Estimate higher than the countdown

- **GIVEN** a precise display of 5 min 00 s at time T
- **WHEN** an estimate of 5 min 30 s arrives at T
- **THEN** the display never goes up, shows 4 min 45 s at T + 30 s and 4 min 30 s at T + 60 s,
  then counts down with the clock

#### Scenario: Never slower than half the clock

- **GIVEN** a precise display of 5 min 00 s at time T
- **WHEN** an estimate between 5 min 00 s and 7 min 00 s arrives at T
- **THEN** the display drops by at least 1 second every 2 seconds until it meets the estimate's
  countdown

#### Scenario: Estimate much higher than the countdown

- **GIVEN** a precise display of 5 min 00 s at time T
- **WHEN** an estimate of 6 min 30 s arrives at T
- **THEN** the display never goes up, shows 4 min 30 s at T + 60 s and 3 min 30 s at T + 180 s,
  then counts down with the clock

#### Scenario: Estimate higher near the end

- **GIVEN** a precise display of 0 min 10 s at time T
- **WHEN** an estimate of 0 min 18 s arrives at T
- **THEN** the display never goes up and shows 0 min 02 s at T + 16 s, and 0 min 00 s only at
  T + 18 s

#### Scenario: Estimate under 30 seconds

- **GIVEN** a precise display of 0 min 52 s at time T
- **WHEN** an estimate of 0 min 20 s arrives at T + 32 s
- **THEN** the display shows 0 min 10 s at T + 42 s and 0 min 00 s at T + 52 s

### Requirement: Estimate out of reach

During a precise display, an estimate within 2 minutes of the countdown but more than twice the
display SHALL be shown at once: at half the clock's speed, the display would reach zero before
meeting it, while the probe still counts time. This is the one way a precise display goes up.

#### Scenario: Estimate more than twice the display

- **GIVEN** a precise display of 0 min 40 s at time T
- **WHEN** an estimate of 1 min 40 s arrives at T
- **THEN** the display shows 1 min 40 s at T and 0 min 20 s at T + 80 s

#### Scenario: Countdown at zero before the target

- **GIVEN** a precise display that reached 0 min 00 s before the target is reached
- **WHEN** an estimate of 0 min 30 s arrives
- **THEN** the display shows 0 min 30 s and counts down from there

### Requirement: Estimating

While the probe has no estimate, clients SHALL show that the remaining time is being estimated,
never a number. A cooking status with neither an estimate nor an elapsed time, as a new connection
reports before its first status, SHALL leave the display as it was.

#### Scenario: Cooking before the first estimate

- **GIVEN** a cook in the cooking state with no estimate
- **WHEN** the display value is computed
- **THEN** it is "estimating", with the elapsed cooking time

#### Scenario: Reconnection before the first estimate

- **GIVEN** a cook in the cooking state with no estimate, "estimating" with 10 min elapsed
- **WHEN** a new connection reports the cook as cooking, with neither an estimate nor an elapsed
  time
- **THEN** the display still shows "estimating" with 10 min elapsed

#### Scenario: New cook without an estimate

- **GIVEN** a precise display of 10 min 00 s
- **WHEN** a cooking status arrives with an elapsed cooking time and no estimate
- **THEN** it is "estimating", with the elapsed cooking time

### Requirement: Estimated end time

During a precise display, the core SHALL give the estimated end on the monotonic clock it is given,
the current time plus the displayed remaining time; during an approximate display it SHALL give
none. Clients SHALL show the end as a time of day by adding the time until it to their wall clock,
which can be set or synchronised during a cook and never drives the countdown.

#### Scenario: End time

- **GIVEN** a precise display of 12 min 00 s at time T
- **WHEN** the end time is requested
- **THEN** it is T + 12 min 00 s

#### Scenario: No end time while approximate

- **GIVEN** an approximate display of about 45 min
- **WHEN** the end time is requested
- **THEN** none is given

### Requirement: Target reached

When the target is reached, the countdown SHALL stop and the display SHALL show that the cook
is done, through the states that follow (resting, ended or a state no mapping knows) until the
cook is idle or a new one starts.

#### Scenario: Target reached during a countdown

- **GIVEN** a precise display of 0 min 40 s
- **WHEN** a frame in the target reached state arrives
- **THEN** the display shows done and no longer counts

#### Scenario: Resting after the target

- **GIVEN** a cook that reached its target
- **WHEN** frames in the resting, ended or an unknown state follow
- **THEN** the display still shows done, until a frame in the idle state arrives
