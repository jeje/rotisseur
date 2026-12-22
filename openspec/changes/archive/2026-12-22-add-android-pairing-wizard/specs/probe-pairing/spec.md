# Spec Delta

## ADDED Requirements

### Requirement: First-run wizard

When no probe is saved at start, the app SHALL welcome the person, naming the supported probe
types and saying that the probe connects to the phone over Bluetooth, then guide them through
scanning, selecting a probe and confirming.

#### Scenario: Supported probes on the welcome screen

- **GIVEN** no saved probe
- **WHEN** the app starts
- **THEN** it first shows a welcome screen that names each probe type a registered driver
  supports, under the name its driver gives, and says that the probe connects over Bluetooth

#### Scenario: First launch with a charger nearby

- **GIVEN** no saved probe and a charger advertising nearby
- **WHEN** the app starts
- **THEN** after the welcome screen it shows the scan step, lists that charger, and saves it after
  selection and confirmation

#### Scenario: Scan that waits its turn

- **GIVEN** a scan that the system would drop if it started at once, and must wait
- **WHEN** the scan step shows
- **THEN** it says that the search is being prepared, and the search's time limit and progress
  count only from the moment the scan starts

#### Scenario: Last association removed outside the app

- **GIVEN** a single saved probe whose system association was removed outside the app
- **WHEN** the app starts
- **THEN** the probe leaves the saved probes and the welcome screen shows

### Requirement: Scan list

The scan step SHALL list each probe under its probe label, with its scan signal level as the core
gives it. A probe already saved SHALL be listed under its saved label, dimmed and marked as
already among the person's probes, and SHALL NOT be picked again. The step SHALL show its way to
continue from the start, disabled until a probe is picked.

#### Scenario: Probe already saved

- **GIVEN** a saved probe, and the scan receiving its recorded advertisement
- **WHEN** the scan list shows
- **THEN** the probe is listed under its saved label, dimmed, as already among the person's
  probes, and picking it does nothing

#### Scenario: Signal of a probe

- **GIVEN** the recorded advertisement of a supported probe, received at -60 dBm
- **WHEN** the scan list shows
- **THEN** the probe is listed with a good signal

#### Scenario: Signal not measured

- **GIVEN** the recorded advertisement of a supported probe, received with the signal reported as
  127 dBm, the Bluetooth Core's "not available"
- **WHEN** the scan list shows
- **THEN** the probe is listed without a signal level

#### Scenario: Nothing picked yet

- **GIVEN** probes listed in the scan step, none picked
- **WHEN** the step shows
- **THEN** its way to continue is shown and disabled, and turns enabled once a probe is picked
