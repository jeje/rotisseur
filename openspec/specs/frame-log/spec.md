# frame-log Specification

## Purpose

Lets the maintainer record every raw frame a client receives from a probe during a real cook,
from the build the person uses, so that protocol questions are settled from frames rather than
from what the app showed.

## Requirements

### Requirement: Off unless enabled from outside the app

A client SHALL write no frame line unless its frame log is enabled from outside the app, by a
developer command on the device it runs on, and SHALL offer no setting or screen for it. The log
SHALL be off by default and in every build, release included, until that command enables it.

#### Scenario: Log off

- **GIVEN** a client whose frame log is off
- **WHEN** it connects, receives recorded frames and disconnects
- **THEN** it writes no line to its frame log

#### Scenario: Log enabled

- **GIVEN** a client whose frame log is enabled
- **WHEN** it receives a recorded frame
- **THEN** it writes exactly one line for that frame

### Requirement: One line per frame

Each frame line SHALL give, as one JSON object on one line, the time since the link first
connected, the name the probe's driver gives the characteristic, the frame's length in bytes and
its bytes in lowercase hex, so that a capture reads like a recorded fixture.

#### Scenario: Frame of a named characteristic

- **GIVEN** a client whose frame log is enabled, its link first connected at a clock reading of
  10 000 ms
- **WHEN** it receives a recorded 4-byte frame `0a1b2c3d` of a characteristic its driver names
  `Example` at 557 215 ms
- **THEN** it writes `{"t":547.215,"char":"Example","len":4,"hex":"0a1b2c3d"}`

#### Scenario: Characteristic the driver does not name

- **WHEN** a frame arrives from a characteristic the driver does not name
- **THEN** its line gives the characteristic's UUID in place of the name

### Requirement: Time since the first connection

The time of every line SHALL be the seconds, to the millisecond, since the link of the probe being
followed first connected, read from a clock that the time of day does not move, and SHALL keep
counting across reconnections, so that a capture holds no time of day and its frames stay in
order.

#### Scenario: Reconnection

- **GIVEN** a link that first connected at a clock reading of 1 000 ms, then disconnected and
  reconnected
- **WHEN** a frame arrives at 61 500 ms
- **THEN** its line's time is `60.500`

### Requirement: Link events

The frame log SHALL write one line when the link connects, `{"t":…,"event":"connected"}`, one when
it disconnects, `{"t":…,"event":"disconnected"}`, and one with the MTU the device grants,
`{"t":…,"event":"mtu","mtu":…}`, so that a capture shows where each connection starts and ends.

#### Scenario: Connection, MTU and disconnection

- **GIVEN** a client whose frame log is enabled
- **WHEN** its link connects at 0 ms, is granted an MTU of 247 at 120 ms and disconnects at
  2 000 ms
- **THEN** it writes, in that order, the connected line at `0.000`, the MTU line with `247` at
  `0.120`, and the disconnected line at `2.000`

### Requirement: Nothing personal, nothing leaves the device

A frame line SHALL hold no device address, device name, serial or time of day, and the frame log
SHALL write only to the system log of the device it runs on: no file, no upload, no share.

#### Scenario: Fields of a line

- **WHEN** the client writes any line of its frame log
- **THEN** the line holds only the fields `t`, `char`, `len`, `hex`, `event` and `mtu`, and goes
  to the system log under the frame log's tag alone
