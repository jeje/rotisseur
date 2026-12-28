# cook-monitoring Specification

## Purpose

Keeps a cook monitored while the phone is locked or the app is in the background, and recovers
from link losses without losing the cook.

## Requirements

### Requirement: Background monitoring

While a cook is monitored, the app SHALL hold the probe link with the screen off and the app in the
background, until the cook ends or the person stops monitoring it.

#### Scenario: Phone locked during a cook

- **GIVEN** a cook monitored in direct mode
- **WHEN** the phone is locked for 30 minutes
- **THEN** the cook's values keep updating, at least once per estimate update of the probe

### Requirement: Monitoring starts on its own

When a saved probe is taken out of its charger, the app SHALL start monitoring it on its own, even
with the app closed and the phone locked, unless the person turned off "Follow automatically" in
Settings. The setting is on until the person turns it off. A probe whose monitoring the person
ended away from its charger SHALL NOT start on its own again until it went back in its charger.

#### Scenario: Probe taken out of its charger

- **GIVEN** a saved probe in its charger, "Follow automatically" on, and the app closed
- **WHEN** the probe is taken out of its charger
- **THEN** the app monitors it, with the notification that names it

#### Scenario: Follow automatically turned off

- **GIVEN** a saved probe in its charger, and "Follow automatically" off
- **WHEN** the probe is taken out of its charger
- **THEN** the app does not monitor it until the person opens it from the list

#### Scenario: Monitoring ended away from the charger

- **GIVEN** a saved probe out of its charger, "Follow automatically" on, and the person tapped
  "Stop following" or "Done"
- **WHEN** its charger appears again, without the probe having been back in it
- **THEN** the app does not monitor it until the person opens it from the list
- **AND WHEN** the probe goes back in its charger, then is taken out again
- **THEN** the app monitors it on its own

#### Scenario: Nearby devices refused

- **GIVEN** a saved probe in its charger, and the Nearby devices permission refused
- **WHEN** the probe is taken out of its charger
- **THEN** the app does not monitor it, and the list keeps explaining the permission

### Requirement: Monitoring survives the app's process

When Android ends the app's process while a cook is monitored, the app SHALL monitor the same probes
again, keeping the "Got it" the person gave to a reached target and the core the cook started
from, as soon as Android restarts its service, the app's process starts again, or the charger of a
probe it watches appears.

#### Scenario: Process ended during a cook

- **GIVEN** a cook monitored whose target is reached, and the person tapped "Got it"
- **WHEN** Android ends the app's process, then restarts its service
- **THEN** the app monitors the same probe again, the reached target stays acknowledged, and the
  progress still counts from the core the cook started from

#### Scenario: Service not restarted by Android

- **GIVEN** a cook monitored, and Android ends the app's process without restarting its service
- **WHEN** the person opens the app, or the charger of a probe the app watches appears
- **THEN** the app monitors the same probe again, even with "Follow automatically" off

### Requirement: Automatic reconnection

After an unexpected link loss, the app SHALL reconnect to the probe on its own and resume the cook
where it was.

#### Scenario: Charger briefly out of range

- **GIVEN** a cook monitored, and the link lost while the probe still cooks
- **WHEN** the charger is reachable again
- **THEN** the app reconnects without any action and shows the cook's current values

#### Scenario: Bluetooth turned off during a cook

- **GIVEN** a cook monitored
- **WHEN** Bluetooth is turned off
- **THEN** the cook screen says that Bluetooth is off and offers to turn it on, in place of waiting
  for the probe
- **AND WHEN** Bluetooth is on again
- **THEN** the app reconnects without any other action and shows the cook's current values

#### Scenario: Monitored probe asked for again

- **GIVEN** a cook monitored whose connection is not asked for: the charger refused the phone, or
  the connection was lost without being asked again
- **WHEN** the person opens the probe again, or its charger appears
- **THEN** the app asks for the connection again, and the probe stays monitored once

### Requirement: Charger slots explained

When the charger does not accept the phone, the app SHALL explain that the charger serves two
devices at once and that a Thermomix and another phone may already use both slots.

#### Scenario: Connection refused

- **GIVEN** a charger that advertises but does not accept the connection
- **WHEN** the connection attempt fails
- **THEN** the app shows the two-slot explanation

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

### Requirement: Nothing to monitor ends monitoring

When for 30 minutes the probe has no cook under way and no target set, or stays unheard, and no
cook's summary shows, the app SHALL end the monitoring, so that a probe left out of its charger
without a cook, or lost for good, does not hold the link.

#### Scenario: Probe out with no cook

- **GIVEN** a probe monitored, out of its charger, with no target set and no cook under way
- **WHEN** 30 minutes pass
- **THEN** monitoring ends and the notification is removed

#### Scenario: Probe lost during a cook

- **GIVEN** a cook monitored, and the probe unheard
- **WHEN** 30 minutes pass without the probe heard again
- **THEN** monitoring ends and the notification is removed

### Requirement: Person told why monitoring ended

When monitoring ends with nothing to monitor, the app SHALL tell the person why, no cook or no
signal from the probe: the probe's row in the list says so until the probe is monitored again or
forgotten, and the list shows a message once, the next time it is in view, even after the app's
process ended, unless the probe is monitored again or forgotten first.

#### Scenario: Person told when the list next shows

- **GIVEN** monitoring ended with nothing to monitor while the app was not in view, and its process
  ended since
- **WHEN** the person opens the app
- **THEN** the probe's row reads "Following stopped: no cook for 30 min", and a message says it
  once
- **AND** the row keeps saying it until the probe is monitored again or forgotten

#### Scenario: Person told the probe was unheard

- **GIVEN** monitoring ended with nothing to monitor, the probe unheard when it ended
- **WHEN** the list shows
- **THEN** the probe's row reads "Following stopped: no signal for 30 min", not "no cook"
