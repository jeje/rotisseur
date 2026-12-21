# probe-pairing Specification

## Purpose

Lets a person find their probe, pair it once through the system dialog, and find it again among
their saved probes.

## Requirements

### Requirement: Supported probes only

The app's own scan SHALL list only devices that a driver claims, each under the name of its probe
type. The scan SHALL be filtered by the drivers' discovery filters, translated without code
specific to a probe, and the app SHALL still ask the core which driver claims each device it
lists.

#### Scenario: Other Bluetooth devices around

- **GIVEN** the recorded advertisement of a supported probe and synthetic advertisements of
  unrelated devices
- **WHEN** the scan results are checked
- **THEN** only the probe is listed, under the name of its probe type

#### Scenario: Scan filters from the discovery filters

- **GIVEN** the discovery filters of the registered drivers
- **WHEN** the app builds its scan filters
- **THEN** it holds one scan filter per rule, requiring exactly that rule's name and service,
  whichever it holds

### Requirement: System pairing dialog

The app SHALL associate the probe the person picked through the system's companion-device dialog,
asking for that device alone, without bonding, so that it can reconnect in the background later.

#### Scenario: Request for the picked device

- **GIVEN** a probe picked in the list, at a made-up address
- **WHEN** the app builds its companion device request
- **THEN** the request holds a single device filter, on that address alone, and asks for a single
  device

#### Scenario: Association

- **WHEN** the person confirms a probe picked in the app's list
- **THEN** the system dialog appears, and after approval the probe is saved without a bond

### Requirement: Saved probes

The app SHALL save a probe as its driver key, its Bluetooth address, its address type when the
system gives it, and the time it was last heard, and SHALL let the person forget one. A saved
probe whose system association is gone SHALL leave the saved probes when the app starts.

#### Scenario: Forget a probe

- **GIVEN** a saved probe
- **WHEN** the person forgets it
- **THEN** it leaves the saved probes and the app releases its system association

#### Scenario: Association removed outside the app

- **GIVEN** a saved probe whose system association was removed from the system settings
- **WHEN** the app starts
- **THEN** the probe leaves the saved probes

#### Scenario: Saved probe after an app update

- **GIVEN** a probe saved by the previous version of the app, under its driver key
- **WHEN** the updated app starts
- **THEN** the probe is kept with the same driver, without pairing again

### Requirement: Permissions without location

The app SHALL ask only for the nearby-devices and notification permissions, never for location,
and SHALL declare that its Bluetooth scan is never used to derive a location. Once the system no
longer shows a permission's request, the app SHALL lead the person to its system settings instead
of asking again.

#### Scenario: No location permission

- **GIVEN** the permissions the app declares
- **WHEN** they are checked
- **THEN** none is a location permission, and the scan permission is declared as never used to
  derive a location

#### Scenario: Permission refused for good

- **GIVEN** the nearby-devices permission refused twice
- **WHEN** the person starts pairing again
- **THEN** the app leads them to its system settings instead of asking again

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

### Requirement: List of saved probes

The app SHALL list saved probes under their probe labels, SHALL let the person forget one from the
list after confirming, and SHALL lead from the list to the first-run wizard to pair another. Once
the last probe is forgotten, the app SHALL say that no probe is saved and offer to pair one.

#### Scenario: Two probes of the same type

- **GIVEN** two saved probes of the same driver
- **WHEN** the list shows
- **THEN** they are listed under their numbered probe labels, as the core gives them

#### Scenario: Last probe forgotten

- **GIVEN** a single saved probe
- **WHEN** the person forgets it
- **THEN** the app says that no probe is saved and offers to pair one, without showing the
  first-run wizard again

### Requirement: Presence of saved probes

The list of saved probes SHALL show each probe nearby or with its last-seen time, as the core
infers its presence, without connecting to it. While the list shows, the app SHALL scan, and update
the last-seen time of each saved probe that the scan hears. The app SHALL stop that scan and start
it again every 4 minutes, before Android slows down a scan that lasts longer than its scan timeout,
so that a probe in reach stays nearby.

#### Scenario: Saved probe heard by the list's scan

- **GIVEN** a saved probe last heard at time T, on a deterministic clock
- **WHEN** the list's scan receives its advertisement at T + 10 min
- **THEN** its last-seen time becomes T + 10 min, and it is shown nearby

#### Scenario: List's scan restarted

- **GIVEN** the list showing, its scan started at time T, on a deterministic clock
- **WHEN** the clock reaches T + 4 min, then T + 8 min
- **THEN** the app stops the scan and starts it again each time

### Requirement: List that cannot scan

When the list cannot scan, because Bluetooth is off, the Nearby devices permission is missing or
Android refused the scan twice in a row, the list SHALL say why with a way out, and SHALL NOT show
any probe nearby. The app SHALL start the scan again as soon as the cause goes, and SHALL try a
refused scan again within a minute.

#### Scenario: Bluetooth turned off, then on, with the list showing

- **GIVEN** the list showing a saved probe nearby
- **WHEN** Bluetooth is turned off
- **THEN** the list says Bluetooth is off, with a way to turn it on, and no probe shows nearby
- **AND WHEN** Bluetooth is turned on again
- **THEN** the banner goes and the scan starts at once, not at its next 4-minute turn

#### Scenario: List's scan refused by Android

- **GIVEN** the list showing, on a deterministic clock
- **WHEN** Android refuses the scan at time T, then again at T + 10 s
- **THEN** the app tries it again at T + 10 s and T + 40 s, and from the second refusal the list
  says the search was interrupted, with a way to try again at once
- **AND WHEN** a scan then runs without being refused
- **THEN** the banner goes
