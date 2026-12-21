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
