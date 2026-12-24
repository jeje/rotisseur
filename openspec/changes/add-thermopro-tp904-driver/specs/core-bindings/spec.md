# Spec Delta

## MODIFIED Requirements

### Requirement: Disconnection reported as the core does

When the client reports the end of a connection, the bindings SHALL say whether the probe was
docked, the link was lost, or the device refused the login, as the core does, and the snapshot SHALL
say whether the login was refused on the open connection.

#### Scenario: Every recorded disconnection

- **GIVEN** every disconnection in the recorded frame files
- **WHEN** it is reported through the bindings at its recorded time, after the frames before it
- **THEN** the bindings say docked or lost as the core does

#### Scenario: Refused login

- **GIVEN** a TP904 session opened through the bindings
- **WHEN** it receives the answer the TP904's protocol section documents for a refused login, then
  the connection ends
- **THEN** the snapshot says the login was refused, and the bindings report the end as a refused
  login
