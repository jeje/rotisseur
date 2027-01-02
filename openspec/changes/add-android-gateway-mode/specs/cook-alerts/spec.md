# Spec Delta

## ADDED Requirements

### Requirement: Probe lost through a gateway

For a probe followed through a gateway, the probe-lost alert SHALL name the link that broke: the
gateway unreachable when its stream is closed or brings nothing, or the probe unheard by the
gateway when the stream is open and the gateway reads the probe lost or waiting. The app SHALL
raise it alone; it SHALL NOT tell the person to bring the phone closer to the charger. When another
link breaks while the alert is out, the app SHALL name that one in its place without ringing again.

#### Scenario: Gateway unreachable

- **GIVEN** a cook followed through a gateway, on a deterministic clock
- **WHEN** the stream closes, and the core hands out a probe-lost event
- **THEN** the alert reads "Gateway unreachable", and says that Rotisseur keeps trying to reach the
  gateway

#### Scenario: Gateway hears nothing from the probe

- **GIVEN** a cook followed through a gateway on an open stream, on a deterministic clock
- **WHEN** the gateway's link state reads lost, and the core hands out a probe-lost event
- **THEN** the alert reads "Probe lost", and says to bring the gateway closer to the charger

#### Scenario: Another link breaks while the alert is out

- **GIVEN** a "Probe lost" alert out, for a probe the gateway does not hear
- **WHEN** the stream closes
- **THEN** the alert reads "Gateway unreachable" without ringing again; one the person swiped away
  stays away

#### Scenario: Gateway reached again

- **GIVEN** a "Gateway unreachable" alert out
- **WHEN** the stream opens again and the core hands out a probe-found event
- **THEN** the app withdraws the alert
