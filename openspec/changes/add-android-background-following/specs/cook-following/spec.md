# Spec Delta

## Purpose

Keeps a cook followed while the phone is locked or the app is in the background, and recovers
from link losses without losing the cook.

## ADDED Requirements

### Requirement: Background following

While a cook is followed, the app SHALL hold the probe link with the screen off and the app in the
background, until the cook ends or the person stops following it.

#### Scenario: Phone locked during a cook

- **GIVEN** a cook followed in direct mode
- **WHEN** the phone is locked for 30 minutes
- **THEN** the cook's values keep updating, at least once per estimate update of the probe

### Requirement: Automatic reconnection

After an unexpected link loss, the app SHALL reconnect to the probe on its own and resume the cook
where it was.

#### Scenario: Charger briefly out of range

- **GIVEN** a cook followed, and the link lost while the probe still cooks
- **WHEN** the charger is reachable again
- **THEN** the app reconnects without any action and shows the cook's current values

### Requirement: Charger slots explained

When the charger does not accept the phone, the app SHALL explain that the charger serves two
devices at once and that a Thermomix and another phone may already use both slots.

#### Scenario: Connection refused

- **GIVEN** a charger that advertises but does not accept the connection
- **WHEN** the connection attempt fails
- **THEN** the app shows the two-slot explanation and suggests the gateway

### Requirement: Docking ends following

When the driver reports the probe as docked, the app SHALL end the following, without alerting
a lost probe.

#### Scenario: Probe back in its charger

- **GIVEN** a cook followed after the target was reached
- **WHEN** the probe is docked and the charger closes the link
- **THEN** following ends quietly and the notification is removed
