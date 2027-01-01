# Spec Delta

## ADDED Requirements

### Requirement: Login refused through the gateway

The link SHALL be login refused once the gateway's link state reads login refused, and SHALL stay so
when the stream closes, so that a device that refuses its driver's login is never reported as a
lost probe. It SHALL turn connected again once the gateway reads connected on an open stream.

#### Scenario: Gateway reads the login refused

- **GIVEN** a stream on which the gateway's link state read connected
- **WHEN** it reads login refused, then the stream closes, then a new stream opens and it reads
  connected
- **THEN** the link is login refused after the first two, and connected after the last
