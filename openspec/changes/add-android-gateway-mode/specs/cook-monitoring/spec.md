# Spec Delta

## ADDED Requirements

### Requirement: Monitoring through a gateway

A probe saved through a gateway SHALL be monitored as a probe in direct mode is: in the background,
with the same ongoing notification, alerts, summary and endings, from its gateway's event stream in
place of the Bluetooth link. The app SHALL open one stream per gateway, whatever number of its
probes it monitors.

#### Scenario: Recorded cook through a gateway

- **GIVEN** the recorded cook, replayed through a gateway on a deterministic clock and served as
  its web server's event stream by a test server
- **WHEN** the app monitors the probe saved through that gateway
- **THEN** the ongoing notification, the target-reached alert and the cook's summary are those
  that the same cook gives in direct mode

#### Scenario: Two probes of one gateway

- **GIVEN** two probes saved through the same gateway, both monitored
- **WHEN** the gateway's stream is served by a test server
- **THEN** the app opens a single stream, and each probe shows its own values

#### Scenario: Phone locked during a cook through a gateway

- **GIVEN** a cook monitored through a gateway
- **WHEN** the phone is locked for 30 minutes
- **THEN** the cook's values keep updating, at least once per value the gateway publishes

### Requirement: Reconnection to a gateway

When a gateway's stream closes, or its web server cannot be reached, while one of its probes is
monitored, the app SHALL open it again on its own after 1, 2, 5 and 10 seconds, then every 30
seconds, and at once when the phone joins a network again, keeping the cook where it was.

#### Scenario: Stream closed during a cook

- **GIVEN** a cook monitored through a gateway, on a deterministic clock
- **WHEN** the test server closes the stream, then refuses connections for 20 seconds
- **THEN** the app asks again 1, 3, 8 and 18 seconds after the close, then at 48 seconds, and
  once the stream opens again shows the cook's current values without any action

#### Scenario: Network back

- **GIVEN** a cook monitored through a gateway, and the phone off every network
- **WHEN** the phone joins a network again
- **THEN** the app opens the gateway's stream at once, without waiting for its next attempt

#### Scenario: Password refused during a cook

- **GIVEN** a cook monitored through a gateway
- **WHEN** its web server refuses the stored password
- **THEN** the app stops asking, the cook screen says that the gateway refused the password and
  offers to enter it again, and the cook stays monitored until the person enters it or stops

## MODIFIED Requirements

### Requirement: Monitoring starts on its own

When a probe saved for direct mode is taken out of its charger, the app SHALL start monitoring it
on its own, even with the app closed and the phone locked, unless the person turned off "Follow
automatically" in Settings. The setting is on until the person turns it off. A probe whose
monitoring the person ended away from its charger SHALL NOT start on its own again until it went
back in its charger. A probe saved through a gateway SHALL start only when the person opens it.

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

#### Scenario: Probe saved through a gateway

- **GIVEN** a probe saved through a gateway, "Follow automatically" on, and the app closed
- **WHEN** the gateway reads the probe out of its charger
- **THEN** the app does not monitor it until the person opens it from the list
