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

### Requirement: Incomplete data chip

While the core reports a frame problem for the probe followed, the cook screen SHALL show an amber
chip under its state chip, reading "Incomplete data" and the problem's code, whatever the cook's
stage and the link's state. Without a frame problem, the chip SHALL not show.

#### Scenario: Cut status frames

- **GIVEN** a cook screen whose probe has the frame problem "F1 · status · 122"
- **WHEN** the cook screen is shown
- **THEN** a chip under the state chip reads "Incomplete data · F1"

#### Scenario: No frame problem

- **GIVEN** a cook screen whose probe has no frame problem
- **WHEN** the cook screen is shown
- **THEN** no incomplete data chip shows

#### Scenario: French chip

- **GIVEN** the phone set to French, and the frame problem "F1 · status · 122"
- **WHEN** the cook screen is shown
- **THEN** the chip reads « Données incomplètes · F1 »

### Requirement: Incomplete data sheet

Tapping the incomplete data chip SHALL open a sheet that says what goes wrong with the frames,
what the person misses, and gives the problem's text to copy for the developer. The copied text
SHALL be the problem's text alone, with no device address, serial or name.

#### Scenario: Status frames cut short

- **GIVEN** the frame problem "F1 · status · 122"
- **WHEN** the person taps the chip
- **THEN** a sheet reads "Incomplete data", "Frames from the probe arrive cut short.", "Following
  goes on; the remaining time, the elapsed time and the probe's signal are missing.", "Report this
  code to the developer:", "F1 · status · 122" and a "Copy the code" button

#### Scenario: Damaged frames

- **GIVEN** the frame problem "F2 · status · 4"
- **WHEN** the person taps the chip
- **THEN** the sheet reads "Frames from the probe arrive damaged."

#### Scenario: Copy the code

- **GIVEN** the sheet open on the frame problem "F1 · status · 122"
- **WHEN** the person taps "Copy the code"
- **THEN** the clipboard holds "F1 · status · 122" and nothing else

#### Scenario: Copy confirmed where the system does not

- **GIVEN** a phone on Android 12L or earlier, and the sheet open on a frame problem
- **WHEN** the person taps "Copy the code"
- **THEN** the sheet closes and a snackbar "Code copied" shows a few seconds over "Stop following";
  on Android 13 and later, which confirm a copy themselves, the app shows no message

#### Scenario: French sheet

- **GIVEN** the phone set to French, and the frame problem "F1 · status · 122"
- **WHEN** the person taps the chip
- **THEN** the sheet reads « Données incomplètes », « Des trames de la sonde arrivent coupées. »,
  « Le suivi continue ; il manque le temps restant, le temps écoulé et le signal de la sonde. »,
  « Signalez ce code au développeur : », "F1 · status · 122" and « Copier le code »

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
