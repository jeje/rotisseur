# Spec Delta

## ADDED Requirements

### Requirement: Cooling chip

Once the cook ended and while the app follows its cool-down, the cook screen's state chip and the
probe's row in the list SHALL read "Cooling", in the normal tone while the probe is heard and
dimmed while it is unheard.

#### Scenario: Cook ended, probe heard

- **GIVEN** a cook screen whose cook ended, the probe heard
- **WHEN** the cook screen is shown
- **THEN** the state chip reads "Cooling", in the normal tone, above the core

#### Scenario: Cook ended, probe unheard

- **GIVEN** a cook screen whose cook ended, the probe unheard
- **WHEN** the cook screen is shown
- **THEN** the state chip reads "Cooling", dimmed

#### Scenario: French cooling chip

- **GIVEN** the phone set to French, and a cook screen whose cook ended
- **WHEN** the cook screen is shown
- **THEN** the state chip reads « Refroidit »
