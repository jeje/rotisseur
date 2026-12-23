# Spec Delta

## ADDED Requirements

### Requirement: Live Update marks the core and the target with icons

The Live Update's progress bar SHALL mark the core with a tracker icon, the app's thermometer, and
the target with an icon at the end of the bar, a bull's-eye in the theme's target-reached green.
The bar SHALL carry no point.

#### Scenario: Core on its way to the target

- **GIVEN** fixture frames of a cook between its starting core and the target, on a phone where
  Android may promote the app's notifications
- **WHEN** the notification is handed to Android
- **THEN** its progress bar carries the thermometer as its tracker icon at the core's progress,
  the target's bull's-eye as its end icon, and no point

## MODIFIED Requirements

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

## REMOVED Requirements

### Requirement: Live Update marks the core and the target

**Reason**: The target's point gives way to an icon at the end of the bar, and the point's place
one tenth of a degree before that end has nothing left to hold.
**Migration**: See "Live Update marks the core and the target with icons".
