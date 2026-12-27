# Spec Delta

## MODIFIED Requirements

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
