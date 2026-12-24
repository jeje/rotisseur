# frame-problems Specification

## Purpose

Turns the frames a driver keeps rejecting into one frame problem, with a short code, that every
client shows the same way, so that a chronic decoding failure never passes in silence.

## Requirements

### Requirement: Problem after three rejections in a row

The core SHALL report a frame problem once a driver has rejected three frames in a row of one
content: temperatures, cook status, cook setup or battery. Each content SHALL be counted apart, so
that frames of another content, accepted between them, neither count nor break the run.

#### Scenario: Cut status frames among whole temperature frames

- **GIVEN** a monitored supported probe
- **WHEN** three of its cook status frames arrive cut short, each followed by a whole temperatures
  frame
- **THEN** a frame problem is reported for the cook status, after the third cut frame and not
  before

#### Scenario: Two rejections

- **GIVEN** a monitored supported probe
- **WHEN** two of its cook status frames arrive cut short, then none
- **THEN** no frame problem is reported

### Requirement: Cleared by an accepted frame

A frame problem SHALL last until the driver accepts a frame of the same content, and only that
clears it. A new connection SHALL not clear it, nor reset the count.

#### Scenario: Whole status frame

- **GIVEN** a frame problem for the cook status
- **WHEN** a whole cook status frame arrives
- **THEN** no frame problem is reported, and the next cut frame starts a new count from one

#### Scenario: Reconnection

- **GIVEN** a frame problem for the cook status after five cut frames, then the connection closed
  and opened again
- **WHEN** the next cook status frame arrives cut short
- **THEN** the frame problem is still reported, with six frames rejected in a row

### Requirement: Only decoded frames count

A frame of a characteristic its driver does not decode SHALL neither count nor clear anything. A
frame that a client drops before its driver decodes it, as the gateway does while its connection
is not open, SHALL neither count nor clear anything either.

#### Scenario: Unknown characteristic

- **GIVEN** a frame problem for the cook status
- **WHEN** frames of a characteristic the driver does not decode arrive
- **THEN** the frame problem is still reported, with the same count

### Requirement: Stable problem codes

A frame problem SHALL carry a code that never changes meaning: F1 for a frame of the wrong length,
F2 for a frame whose checksum does not match. Its text SHALL read the code, the content and the
count, as "F1 · status · 3", the same in every language, with no device address, serial or name.
`docs/PROBLEM-CODES.md` SHALL list the codes.

#### Scenario: Cut frames

- **GIVEN** a monitored supported probe
- **WHEN** three of its cook status frames arrive cut short in a row
- **THEN** the frame problem reads "F1 · status · 3"

#### Scenario: Damaged frames

- **GIVEN** a monitored supported probe whose cook status carries a checksum
- **WHEN** four of its cook status frames arrive whole, each with one byte altered
- **THEN** the frame problem reads "F2 · status · 4"

#### Scenario: Latest rejection names the code

- **GIVEN** two cook status frames cut short
- **WHEN** a third arrives whole but damaged
- **THEN** the frame problem reads "F2 · status · 3"

### Requirement: One problem at a time

When frames of several contents are rejected, the core SHALL report one frame problem: that of the
longest run, and for runs of the same length the first in the order temperatures, cook status, cook
setup, battery.

#### Scenario: Two contents rejected

- **GIVEN** a monitored supported probe
- **WHEN** four cook status frames and three temperatures frames arrive cut short
- **THEN** the frame problem reads "F1 · status · 4"
