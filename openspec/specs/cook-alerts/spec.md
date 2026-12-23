# cook-alerts Specification

## Purpose

Calls for attention when something has to be done: take the dish out, or check a lost probe. The
core decides when, once for every client (`cook-events`); the app decides how.

## Requirements

### Requirement: Target reached alert

On each target-reached event of the core, the app SHALL raise an alert that makes sound and
vibration, separate from the ongoing notification, until the person acknowledges it or the core
hands out the cook-ended event, which withdraws it.

#### Scenario: Target reached

- **GIVEN** a cook under way, followed in the background
- **WHEN** the core hands out a target-reached event
- **THEN** the app raises one alert that rings and vibrates until the person acknowledges it,
  and the ongoing notification stays

#### Scenario: Cook ended before "Got it"

- **GIVEN** a target-reached alert the person has not acknowledged
- **WHEN** the core hands out a cook-ended event
- **THEN** the app withdraws the alert, and the cook's summary shows

### Requirement: Probe lost alert

On each probe-lost event of the core, the app SHALL alert that the probe is lost; on the
probe-found event that follows, it SHALL withdraw that alert.

#### Scenario: Probe lost then found

- **GIVEN** a cook under way, followed in the background
- **WHEN** the core hands out a probe-lost event, then a probe-found event
- **THEN** the app raises a probe-lost alert, then withdraws it

### Requirement: Cook ended

On the cook-ended event of the core, the app SHALL replace the ongoing notification with a short
summary from the event: the time to target when the event gives one, and the peak core
temperature.

#### Scenario: Cook ended after the target

- **GIVEN** a cook-ended event whose summary gives a 65 °C target, reached, in 26 min 34 s, with a
  peak core of 69.8 °C
- **WHEN** the app processes it
- **THEN** the ongoing notification gives way to a summary showing 27 min to target and a 70 °C
  peak core

#### Scenario: Cook ended without a time to target

- **GIVEN** a cook-ended event whose summary gives no time to target and a peak core of 52 °C
- **WHEN** the app processes it
- **THEN** the summary shows the peak core and no time to target
