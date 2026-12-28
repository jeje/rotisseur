# app-identity Specification

## Purpose

How the app shows itself outside its own screens: its launcher icon and themed icon, the small
icon of its notifications, and its splash screen, all drawn from one logo.

## Requirements

### Requirement: Adaptive launcher icon

The app's launcher icon SHALL be an adaptive icon: the logo, an orange flame with a rooster cut
out of it, on a plain teal ground, kept inside the icon's safe zone so that every launcher mask
shows it whole. It SHALL carry a monochrome layer, the flame alone, so that a phone with themed
icons draws the logo in the phone's own colours.

#### Scenario: Launcher icon loaded

- **GIVEN** the app installed on a phone
- **WHEN** Android loads the app's icon
- **THEN** it gets an adaptive icon with a plain teal background, the logo as its foreground, and
  a monochrome layer

### Requirement: Small icon of every notification

Every notification the app posts, the ongoing notification of a followed cook, its alerts and the
summary that groups them, SHALL carry the logo's flame as its small icon, drawn white on
transparent for 24 dp, which Android tints in the status bar and in the notification's header.

#### Scenario: Notifications of a cook

- **GIVEN** fixture frames of a followed cook that reaches its target, and then loses its probe
- **WHEN** the ongoing notification, the alerts and their summary are handed to Android
- **THEN** each of them carries the logo's flame as its small icon

### Requirement: Notification preview with the logo

The preview that the screenshot tests draw of each notification SHALL carry the logo's flame in
its header, in the theme's accent, drawn from the same flame as the notifications' small icon, so
that its reference images show the logo the notifications carry.

#### Scenario: Preview of a cook's notification

- **GIVEN** a cook's notification, E3 to E9 or the cool-down, in the light or the dark theme, in
  English or in French
- **WHEN** its preview is rendered in screenshot tests
- **THEN** its header shows the logo's flame in the theme's accent, and no thermometer

### Requirement: Logo lit once at launch

When the app opens on a cold or a warm start, its splash screen SHALL show the logo on plain teal,
lighting up once in 0.8 s. The app SHALL leave the splash screen once the logo is lit and its
first screen is ready, and SHALL never hold it for anything else, such as the probe's connection.
When the app is brought back while it still runs, no splash screen SHALL show.

#### Scenario: First screen ready while the logo lights up

- **GIVEN** the logo started lighting up 300 ms before the app's first screen is ready, on a phone
  that plays animations
- **WHEN** Android hands the splash screen over to the app
- **THEN** the app removes it 500 ms later, once the logo is lit

#### Scenario: First screen ready after the logo is lit

- **GIVEN** the logo started lighting up 900 ms before the app's first screen is ready, on a phone
  that plays animations
- **WHEN** Android hands the splash screen over to the app
- **THEN** the app removes it at once

### Requirement: Still logo when animations are removed

On a phone that removes animations, the splash screen SHALL show the logo whole and still, and the
app SHALL leave it as soon as its first screen is ready.

#### Scenario: Animations removed

- **GIVEN** a phone that removes animations, and the logo's lighting reported as just started
- **WHEN** Android hands the splash screen over to the app
- **THEN** the app removes it at once
