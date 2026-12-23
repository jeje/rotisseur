# Spec Delta

## MODIFIED Requirements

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

## ADDED Requirements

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
