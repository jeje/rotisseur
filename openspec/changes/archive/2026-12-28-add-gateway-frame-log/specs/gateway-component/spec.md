# Spec Delta

## ADDED Requirements

### Requirement: Frame log

When a probe's configuration turns `dump_frames` on, which is off by default, the gateway SHALL
write one `DEBUG` line into the device's log for each frame it receives from that probe, before
the core decodes it: the first 8 hexadecimal digits of the characteristic's UUID, as
`docs/PROTOCOL.md` names it, the frame's length, and its bytes in hexadecimal. The line SHALL
carry no device address and no identifier.

#### Scenario: No frame line by default

- **GIVEN** a probe whose configuration does not set `dump_frames`, on a device at the logger's
  default level, `DEBUG`
- **WHEN** the probe sends frames
- **THEN** the log shows no frame line
- **AND** the probe's configuration lines show `Dump frames: NO`

#### Scenario: Turned on from the package

- **GIVEN** a device that imports the package and sets `rotisseur_dump_frames: true` in its own
  `substitutions:`
- **WHEN** its configuration is validated
- **THEN** the package's probe has `dump_frames: true`

#### Scenario: Recorded frame in the log

- **GIVEN** a probe with `dump_frames` on, on a device at the logger's default level, `DEBUG`
- **WHEN** the probe sends a frame recorded in its driver's fixtures
- **THEN** the log shows one line for it, with the first 8 digits of its characteristic's UUID,
  its length and its bytes, the same as the fixture's
- **AND** the line holds no device address

#### Scenario: Dropped frame still logged

- **GIVEN** a probe with `dump_frames` on, on a device at the logger's default level
- **WHEN** the probe sends a frame that the core drops, such as one of the wrong length
- **THEN** the log shows the frame's line, then the warning that says why it was dropped

#### Scenario: Log hidden above DEBUG

- **GIVEN** a probe with `dump_frames` on, on a device whose `logger:` sets the gateway's level to
  `INFO`
- **WHEN** the probe sends frames
- **THEN** the log shows no frame line, and the gateway's other lines at `INFO` and above still
  show
