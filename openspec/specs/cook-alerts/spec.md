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
probe-found event that follows, it SHALL withdraw that alert. Once the cook ended, the core raises
no probe-lost event, so the app SHALL NOT alert a lost probe during the cool-down.

#### Scenario: Probe lost then found

- **GIVEN** a cook under way, followed in the background
- **WHEN** the core hands out a probe-lost event, then a probe-found event
- **THEN** the app raises a probe-lost alert, then withdraws it

#### Scenario: Probe unheard during the cool-down

- **GIVEN** a cook that ended, its cool-down followed
- **WHEN** the probe stays unheard for more than a minute
- **THEN** the app raises no probe-lost alert, and its summary goes on showing

### Requirement: Cook ended

On the cook-ended event of the core, the app SHALL post a short summary from the event, apart from
the ongoing notification: the time to target when the event gives one, and the peak core. The
summary SHALL vibrate once, without a sound nor a heads-up, and the person SHALL be able to dismiss
it; dismissed, it SHALL NOT come back. During the cool-down, the ongoing notification SHALL read
"Cooling", silently, and, while the probe is heard, the core, rounded to the degree, next to the
peak core.

#### Scenario: Cook ended after the target

- **GIVEN** a cook-ended event whose summary gives a 65 °C target, reached, in 26 min 34 s, with a
  peak core of 69.8 °C
- **WHEN** the app processes it
- **THEN** it posts a summary apart from the ongoing notification, showing 27 min to target and a
  70 °C peak core, which vibrates once without a sound and can be dismissed

#### Scenario: Cook ended without a time to target

- **GIVEN** a cook-ended event whose summary gives no time to target and a peak core of 52 °C
- **WHEN** the app processes it
- **THEN** the summary shows the peak core and no time to target

#### Scenario: Core followed during the cool-down

- **GIVEN** a cook that ended after a 65 °C target reached in 27 min with a peak core of 96 °C, and
  the probe heard with a core of 75.6 °C
- **WHEN** the ongoing notification shows
- **THEN** it reads "76 °C, peak 96 °C" under the title "Cooling", without a sound, and its
  expanded view adds "65 °C reached in 27 min"

#### Scenario: Core followed in French

- **GIVEN** the phone set to French, and the cool-down of the scenario above
- **WHEN** the ongoing notification shows
- **THEN** it reads « 76 °C, max 96 °C » under the title « Refroidit »

#### Scenario: Probe unheard during the cool-down, no core

- **GIVEN** a cook that ended, and the probe unheard
- **WHEN** the ongoing notification shows
- **THEN** it shows the summary, without a core, under the title "Cooling"

#### Scenario: Core falling, the summary unchanged

- **GIVEN** the summary posted at the cook's end, and the core heard
- **WHEN** the core falls by a degree
- **THEN** the ongoing notification shows the new core, and the summary is not posted again

#### Scenario: Cool-down over

- **GIVEN** a cook that ended, its summary shown, the core followed in the ongoing notification
- **WHEN** the monitoring ends, docked or once the cool-down is over
- **THEN** the ongoing notification goes, and the summary stays, reading "65 °C reached in 27 min ·
  peak core 96 °C", without a core and without vibrating again

#### Scenario: Summary dismissed during the cool-down

- **GIVEN** a cook that ended, its summary shown
- **WHEN** the person dismisses the summary, then the monitoring ends
- **THEN** the summary does not come back, neither during the cool-down nor when it ends

#### Scenario: New cook during the cool-down

- **GIVEN** a cook that ended, its summary shown
- **WHEN** a new cook starts on the same probe
- **THEN** the summary is withdrawn

#### Scenario: Summary on a watch

- **GIVEN** a watch paired with the phone, whose companion app skips notifications that cannot be
  dismissed and silent ones
- **WHEN** the summary is posted
- **THEN** it can be dismissed and is not silent, so the watch can show it, and dismissing it on
  one side takes it from the other
