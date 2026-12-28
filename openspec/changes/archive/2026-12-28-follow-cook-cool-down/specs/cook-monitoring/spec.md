# Spec Delta

## RENAMED Requirements

- FROM: `### Requirement: The summary ends monitoring`
- TO: `### Requirement: The cool-down ends monitoring`

## MODIFIED Requirements

### Requirement: The cool-down ends monitoring

Once the cook ended, the app SHALL keep monitoring the probe while the dish cools down. When 2
hours have passed since the cook ended and the probe is still not docked, the app SHALL end the
monitoring, whatever the core reads, so that a probe left out of its charger does not hold the
link for good. The summary SHALL stay, until the person dismisses it.

#### Scenario: Cool-down followed

- **GIVEN** a cook that ended, its summary shown, and the probe left out of its charger
- **WHEN** 1 hour 59 minutes pass since the cook ended
- **THEN** the app still monitors the probe and its core

#### Scenario: Summary left on screen

- **GIVEN** a cook that ended, its summary shown, and the probe left out of its charger
- **WHEN** 2 hours pass since the cook ended, whatever the core reads
- **THEN** monitoring ends quietly, the ongoing notification goes, the summary stays, and the
  person can dismiss the summary

#### Scenario: Done during the cool-down

- **GIVEN** a cook that ended 20 minutes ago, the probe left out of its charger
- **WHEN** the person taps "Done"
- **THEN** monitoring ends and the summary goes with it

### Requirement: Docking ends monitoring

When the driver reports the probe as docked, the app SHALL end the monitoring, without alerting
a lost probe. The ongoing notification and the probe's alerts SHALL go; the summary of a cook that
had ended SHALL stay, until the person dismisses it.

#### Scenario: Probe back in its charger

- **GIVEN** a cook monitored after the target was reached
- **WHEN** the probe is docked and the charger closes the link
- **THEN** monitoring ends quietly and the notification is removed

#### Scenario: Probe back in its charger after its cook ended

- **GIVEN** a cook that ended, its summary shown, the cool-down followed
- **WHEN** the probe is docked and the charger closes the link
- **THEN** monitoring ends quietly, the ongoing notification goes, the summary stays, and the
  person can dismiss the summary

#### Scenario: Charger seen after docking

- **GIVEN** a probe whose monitoring ended because it was docked
- **WHEN** the list shows, then its charger is seen later
- **THEN** its row says it is in its charger until then, and gives the later sighting after
