# Spec Delta

## MODIFIED Requirements

### Requirement: Docking ends monitoring

When the driver reports the probe as docked, the app SHALL end the monitoring, without alerting
a lost probe. The ongoing notification and the probe's alerts SHALL go; the summary of a cook that
had ended SHALL stay, until the person dismisses it.

#### Scenario: Probe back in its charger

- **GIVEN** a cook monitored after the target was reached
- **WHEN** the probe is docked and the charger closes the link
- **THEN** monitoring ends quietly and the notification is removed

#### Scenario: Probe back in its charger after its cook ended

- **GIVEN** a cook that ended, its summary shown
- **WHEN** the probe is docked and the charger closes the link
- **THEN** monitoring ends quietly, the ongoing notification gives way to the summary, and the
  person can dismiss the summary

#### Scenario: Charger seen after docking

- **GIVEN** a probe whose monitoring ended because it was docked
- **WHEN** the list shows, then its charger is seen later
- **THEN** its row says it is in its charger until then, and gives the later sighting after

### Requirement: The summary ends monitoring

When the cook's summary has shown for 30 minutes and the probe is still not docked, the app SHALL
end the monitoring, so that a probe left out of its charger does not hold the link for good. The
summary SHALL stay, until the person dismisses it.

#### Scenario: Summary left on screen

- **GIVEN** a cook that ended, its summary shown, and the probe left out of its charger
- **WHEN** 30 minutes pass
- **THEN** monitoring ends quietly, the ongoing notification gives way to the summary, and the
  person can dismiss the summary
