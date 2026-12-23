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

When Android may promote the app's notifications, the app SHALL request promotion so the cook
shows as a Live Update. When it may not, on a version before Android 16 or because the person
turned live notifications off for the app, it SHALL post the classic ongoing notification, with
the same values and its expanded details.

#### Scenario: Promotion allowed

- **GIVEN** fixture frames of a cook with a precise estimate, on a phone where Android may promote
  the app's notifications
- **WHEN** the notification is handed to Android
- **THEN** it requests promotion and carries the Live Update's progress bar and chip

#### Scenario: Promotion refused by the person

- **GIVEN** fixture frames of a cook with a precise estimate, on Android 16 or later, where the
  person turned live notifications off for the app
- **WHEN** the notification is handed to Android
- **THEN** it does not request promotion, shows the same values with a classic progress bar, and
  its expanded text keeps the ambient and the elapsed cooking time

#### Scenario: Before Android 16

- **GIVEN** fixture frames of a cook with a precise estimate, on a version before Android 16
- **WHEN** the notification is handed to Android
- **THEN** it is the same classic ongoing notification, its expanded text keeping the ambient and
  the elapsed cooking time

### Requirement: Ambient labelled as measured by the probe

Wherever the app shows the ambient value, it SHALL label it "ambient (probe)", never "oven".

#### Scenario: Expanded notification

- **WHEN** the expanded notification of a cook whose probe declares an ambient channel is built
- **THEN** its ambient line reads "ambient (probe)"

### Requirement: Live Update marks the core and the target

The Live Update's progress bar SHALL mark the core with a tracker icon, the app's thermometer, and
the target with a point at the end of the bar.

#### Scenario: Core on its way to the target

- **GIVEN** fixture frames of a cook between its starting core and the target, on a phone where
  Android may promote the app's notifications
- **WHEN** the notification is handed to Android
- **THEN** its progress bar carries the thermometer as its tracker icon at the core's progress,
  and one point at the end of the bar, where the target is

#### Scenario: Point kept inside the bar

- **GIVEN** a progress segment from the starting core to the target
- **WHEN** the target's point is placed
- **THEN** it sits one tenth of a degree before the end of the bar, a position Android keeps,
  since it drops points at either end

### Requirement: Notification in the app's accent

The ongoing cook notification SHALL take the app's accent, aubergine, as its colour, and SHALL NOT
be colorized, since Android does not promote a colorized notification.

#### Scenario: Accent without colorizing

- **GIVEN** fixture frames of a cook under way
- **WHEN** the notification is handed to Android, promoted or not
- **THEN** its colour is the app's aubergine accent and it is not colorized
