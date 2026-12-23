# cook-notification Specification

## Purpose

Shows a cook in progress at a glance, from the lock screen and the status bar, without opening
the app.

## Requirements

### Requirement: Readable figures

Temperatures and times SHALL use tabular figures, so every digit has the same width and values
do not shift as they change.

#### Scenario: Screenshot test

- **WHEN** 11 °C, 19 °C and 88 °C are rendered in each figure style of the theme in screenshot
  tests
- **THEN** the three values have the same width

### Requirement: Ongoing cook notification

While a cook is followed, the app SHALL show one ongoing notification with the core temperature
against the target, the remaining time from `cook-progress`, and the progress from the start of
cooking to the target.

#### Scenario: Cooking with an estimate

- **GIVEN** fixture frames of a cook at 30 °C core, target 65 °C, 16 min remaining
- **WHEN** the notification content is built
- **THEN** it shows 30 °C / 65 °C, 16 min, and a progress bar between the starting core and 65 °C

#### Scenario: Cooking before the first estimate

- **GIVEN** fixture frames of a cook without an estimate yet
- **WHEN** the notification content is built
- **THEN** it shows "estimating" with the elapsed cooking time

#### Scenario: Estimates still settling

- **GIVEN** fixture frames of a cook right after the charger's first estimate
- **WHEN** the notification content is built
- **THEN** it shows the approximate time ("about 45 min") and no countdown to an end time

#### Scenario: Countdown shown as an end time

- **GIVEN** a cook with a precise estimate, its end 12 min 34 s away
- **WHEN** the notification is handed to Android
- **THEN** it shows the time the cook should end ("ready around 19:42") and a chronometer that
  Android counts down to that end itself
- **AND** it is posted again only when the estimated end moves, not every second

### Requirement: Live Update where supported

On Android versions that support promoted ongoing notifications, the app SHALL request promotion
so the cook shows as a Live Update; elsewhere it SHALL show the same content as a classic ongoing
notification.

#### Scenario: Promotion refused by the person

- **GIVEN** a phone where the person refused promoted notifications for the app
- **WHEN** a cook is followed
- **THEN** the classic ongoing notification shows the same values

### Requirement: Ambient labelled as measured by the probe

Wherever the app shows the ambient value, it SHALL label it "ambient (probe)", never "oven".

#### Scenario: Expanded notification

- **WHEN** the expanded notification of a cook whose probe declares an ambient channel is built
- **THEN** its ambient line reads "ambient (probe)"
