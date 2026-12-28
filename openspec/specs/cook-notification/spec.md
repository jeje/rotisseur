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

While a cook is followed, the app SHALL show one ongoing notification whose title is the core
temperature on its way to the target, whose text is one line with the remaining time from
`cook-progress`, and with the progress from the start of cooking to the target. It SHALL NOT show
a chronometer nor a time of day in its header.

#### Scenario: Cooking with an estimate

- **GIVEN** fixture frames of a cook at 30 °C core, target 65 °C, 16 min remaining
- **WHEN** the notification content is built
- **THEN** its title reads 30 °C → 65 °C, its text the 16 min left and the time the cook should
  end, and it has a progress bar between the starting core and 65 °C

#### Scenario: Cooking before the first estimate

- **GIVEN** fixture frames of a cook without an estimate yet
- **WHEN** the notification content is built
- **THEN** it shows "estimating" with the elapsed cooking time

#### Scenario: Estimates still settling

- **GIVEN** fixture frames of a cook right after the charger's first estimate
- **WHEN** the notification content is built
- **THEN** it shows the approximate time ("about 45 min left") and no end time

#### Scenario: Countdown shown as an end time

- **GIVEN** a cook with a precise estimate at 19:29:10, its end 12 min 34 s away
- **WHEN** the notification is handed to Android
- **THEN** its text reads "13 min left · ready around 19:42", the minutes rounded up and the end
  13 min from now, with no chronometer and no time in its header

#### Scenario: Long cook

- **GIVEN** a cook with a precise estimate, its end 64 min 10 s away
- **WHEN** the notification is handed to Android
- **THEN** its text reads the time left as "1 h 05 min"

#### Scenario: Last minute

- **GIVEN** a cook with a precise estimate, its end 40 s away
- **WHEN** the notification content is built
- **THEN** it shows 1 min left, never 0 min

#### Scenario: The end time agrees with the minutes left

- **GIVEN** a cook with a precise estimate, on a deterministic clock
- **WHEN** its notification content is built at any second of a minute
- **THEN** the minute of the clock plus the minutes left give the minute of the end time shown

#### Scenario: Posted again as the text changes

- **GIVEN** a cook with a precise estimate whose notification is shown, on a deterministic clock
- **WHEN** a second passes and neither the minutes left nor the minute of the end time changes
- **THEN** the notification is not posted again
- **AND** it is posted again once the minutes left change, or once the end time turns to another
  minute

### Requirement: Live Update where supported

When Android may promote the app's notifications, the app SHALL request promotion so the cook
shows as a Live Update, without a details line: the ambient and the elapsed time stay on the cook
screen. When it may not, on a version before Android 16 or because the person turned live
notifications off for the app, it SHALL post the classic ongoing notification, with the same values
and its expanded details.

#### Scenario: Promotion allowed

- **GIVEN** fixture frames of a cook with a precise estimate, on a phone where Android may promote
  the app's notifications
- **WHEN** the notification is handed to Android
- **THEN** it requests promotion and carries the Live Update's progress bar and chip, and its text
  is the one line of the time left and the end time, without the ambient or the elapsed time

#### Scenario: Chip with the minutes left

- **GIVEN** a cook with a precise estimate, its end 13 min 20 s, then 64 min 10 s away
- **WHEN** the Live Update's chip is built
- **THEN** it reads "14 min", then "1 h 05", seven characters at most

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

### Requirement: Live Update marks the core and the target with icons

The Live Update's progress bar SHALL mark the core with a tracker icon, the app's logo, its flame
in white on a disc in the theme's accent, and the target with an icon at the end of the bar, a
bull's-eye in the theme's target-reached green. The bar SHALL carry no point.

#### Scenario: Core on its way to the target

- **GIVEN** fixture frames of a cook between its starting core and the target, on a phone where
  Android may promote the app's notifications
- **WHEN** the notification is handed to Android
- **THEN** its progress bar carries the logo as its tracker icon at the core's progress, the
  target's bull's-eye as its end icon, and no point

### Requirement: Notification in the app's accent

The ongoing cook notification SHALL take the app's accent, read from its theme, as its colour and
as the colour of its progress bar, and SHALL NOT be colorized, since Android does not promote a
colorized notification.

#### Scenario: Accent without colorizing

- **GIVEN** fixture frames of a cook under way
- **WHEN** the notification is handed to Android, promoted or not
- **THEN** its colour is the light theme's accent and it is not colorized

#### Scenario: Bar in the accent

- **GIVEN** fixture frames of a cook between its starting core and the target, on a phone where
  Android may promote the app's notifications
- **WHEN** the notification is handed to Android
- **THEN** the one segment of its progress bar has the light theme's accent as its colour

#### Scenario: Estimate's bar in the accent

- **GIVEN** a cook still estimating whose starting core is not known yet, so that its bar cannot
  count from it, on a phone where Android may promote the app's notifications
- **WHEN** the notification is handed to Android
- **THEN** its progress bar runs with no end, and its segment has the light theme's accent as its
  colour

### Requirement: Probe named only with several cooks

The ongoing notification of a cook in progress SHALL name its probe only while more than one cook
is followed; with a single cook it SHALL NOT name the probe. The cook-ended summary SHALL name its
probe, a single cook's too, and so SHALL the ongoing notification while it follows the cool-down.

#### Scenario: One cook

- **GIVEN** a single probe followed through a cook
- **WHEN** its ongoing notification is handed to Android
- **THEN** it does not name the probe

#### Scenario: A second cook

- **GIVEN** a probe followed through a cook, its notification shown without the probe's name
- **WHEN** a second probe is followed
- **THEN** both ongoing notifications name their probe

#### Scenario: Back to one cook

- **GIVEN** two probes followed, both notifications naming their probe
- **WHEN** following one of them ends
- **THEN** the other's ongoing notification no longer names its probe

#### Scenario: Cook ended

- **GIVEN** a single probe followed through a cook
- **WHEN** its cook ends while monitoring goes on, its summary posted and its ongoing notification
  following the cool-down
- **THEN** the summary and the ongoing notification both name the probe
