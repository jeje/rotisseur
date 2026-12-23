# cook-screen Specification

## Purpose

What the app's cook screen shows of a cook in progress, value by value, so that the person reads
each one for what it is.

## Requirements

### Requirement: Ambient tile hint

When the probe's driver states that the probe never reports its ambient below its core, the cook
screen SHALL say so in one line on the ambient tile, under its label and value, whatever the
cook's stage and the link's state. The ambient value and its label SHALL stay as the probe gives
them. For any other probe, the tile SHALL show its label and value only.

#### Scenario: Probe whose ambient never reads below the core

- **GIVEN** a cook screen whose probe's driver states that its ambient never reads below its
  core, with an ambient of 182 °C
- **WHEN** the cook screen is shown
- **THEN** the ambient tile reads "Ambient (probe)" and "182 °C", and under them "The probe never
  reports it below the core."

#### Scenario: Ambient equal to the core

- **GIVEN** the same probe, with no cook under way, a core of 27 °C and an ambient of 27 °C
- **WHEN** the cook screen is shown
- **THEN** the ambient tile reads "27 °C" with the same hint under it

#### Scenario: Other probe

- **GIVEN** a cook screen whose probe's driver states nothing about its ambient, with an ambient
  of 182 °C
- **WHEN** the cook screen is shown
- **THEN** the ambient tile reads "Ambient (probe)" and "182 °C", with no line under them

#### Scenario: French

- **GIVEN** the phone set to French, and a probe whose driver states that its ambient never reads
  below its core
- **WHEN** the cook screen is shown
- **THEN** the hint reads « La sonde ne la donne jamais sous le cœur. »
