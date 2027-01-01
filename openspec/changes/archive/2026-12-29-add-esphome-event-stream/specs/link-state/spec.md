# Spec Delta

## ADDED Requirements

### Requirement: Silence threshold given by the client

A link followed without a driver's session SHALL take its silence threshold from the client, and
SHALL then follow every rule of the link state with that threshold in place of the driver's.

#### Scenario: Threshold of 30 seconds

- **GIVEN** a link followed with a threshold of 30 s, on a connection opened at time T, on which new
  readings last arrived at T + 5 s
- **WHEN** the state is asked at T + 34.999 s, then at T + 35 s
- **THEN** the link is connected, then silent since T + 5 s
