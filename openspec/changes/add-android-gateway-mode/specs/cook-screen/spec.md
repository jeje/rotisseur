# Spec Delta

## ADDED Requirements

### Requirement: Links through a gateway

For a probe followed through a gateway, the cook screen's top bar SHALL show three links: the phone
to the gateway, as the state of its stream, open or not; the gateway to the charger, as the level
of the link signal it publishes; and the charger to the probe, as in direct mode. The spoken
description SHALL name the three.

#### Scenario: Gateway heard

- **GIVEN** a cook followed through a gateway on an open stream, whose link signal reads -60 and
  whose probe signal reads -70, rendered in screenshot tests
- **WHEN** the cook screen shows
- **THEN** the top bar shows the gateway reached, the charger link at the level that -60 gives in
  direct mode, and the probe link at the level that -70 gives

#### Scenario: Stream closed

- **GIVEN** a cook followed through a gateway whose stream closed
- **WHEN** the cook screen shows
- **THEN** the gateway link reads unreachable, and the charger and probe links read no signal, not
  their last level

#### Scenario: Spoken description

- **GIVEN** a cook followed through a gateway on an open stream, its link signal and probe signal
  both good
- **WHEN** the person explores the top bar with a screen reader
- **THEN** it reads, in one sentence, that the phone reaches the gateway, and the signal from the
  gateway to the charger and from the charger to the probe

#### Scenario: Three links on a folded phone

- **GIVEN** a cook followed through a gateway, heard with a countdown
- **WHEN** the cook screen is rendered at 369 × 905 dp, in French, in screenshot tests
- **THEN** the top bar shows its three links and the probe's name whole
