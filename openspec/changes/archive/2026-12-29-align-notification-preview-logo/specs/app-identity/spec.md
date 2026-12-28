# Spec Delta

## ADDED Requirements

### Requirement: Notification preview with the logo

The preview that the screenshot tests draw of each notification SHALL carry the logo's flame in
its header, in the theme's accent, drawn from the same flame as the notifications' small icon, so
that its reference images show the logo the notifications carry.

#### Scenario: Preview of a cook's notification

- **GIVEN** a cook's notification, E3 to E9 or the cool-down, in the light or the dark theme, in
  English or in French
- **WHEN** its preview is rendered in screenshot tests
- **THEN** its header shows the logo's flame in the theme's accent, and no thermometer
