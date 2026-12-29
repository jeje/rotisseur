# gateway-relay Specification

## Purpose

Lets a client follow a cook from the entities that a gateway publishes instead of from the probe's
own frames: what it rebuilds from them, the snapshot, the link, its signal and the frame problem,
what it reads as unknown, and which probes a gateway follows, so that its cook progress and cook
events run as they do on frames.

## Requirements

### Requirement: Snapshot rebuilt from the entities

A client SHALL rebuild the probe's snapshot from the latest value of each entity that the gateway
published: the core and ambient temperatures as channels measured by the probe; the cook's state,
target, estimate and elapsed cooking time as its status; the probe's battery and signal strength.
It SHALL read each value as the gateway published it, with no rounding undone.

#### Scenario: Recorded cook through a gateway

- **GIVEN** the recorded cook, replayed through a gateway on the test clock, each entity it
  publishes passed on to a relay at the same time
- **WHEN** the relay's snapshot, remaining time and cook events are compared with those of the
  same frames given directly to the core
- **THEN** the cook state, target, estimate, elapsed cooking time, battery and signal strength are
  equal at every step, the temperatures within 0.005 °C, the remaining time is equal, and the cook
  events are the same, their time to target equal and their temperatures within 0.005 °C

#### Scenario: Elapsed time as published

- **GIVEN** a relay whose cook is in the cooking state
- **WHEN** the elapsed cooking time's event carries 739
- **THEN** the cook's elapsed cooking time is 739 s

### Requirement: Unknown never zero

A value the client cannot read SHALL be unknown, never zero: a number that is missing, null or not
a number, a text that is empty or reads `unknown`, and a value of an entity the gateway has not
published yet. An unknown temperature SHALL remove its channel from the snapshot; an unknown cook
state SHALL leave the snapshot with no cook.

#### Scenario: Temperature unknown

- **GIVEN** a relay whose core temperature reads 54.5 °C
- **WHEN** the core temperature's event carries a null value, then the text `NA`
- **THEN** the snapshot has no core channel after each, and no channel reads 0 °C

#### Scenario: Cook state unknown

- **GIVEN** a relay that has received a core temperature and no cook state
- **WHEN** the cook state's event carries an empty text, then `unknown`
- **THEN** the snapshot has no cook

#### Scenario: Estimate unknown

- **GIVEN** a relay whose cook is in the cooking state with an estimate of 1200 s
- **WHEN** the estimate's event carries a null value
- **THEN** the cook has no remaining seconds, and the remaining time reads estimating

#### Scenario: Battery and signals unknown

- **GIVEN** a relay that has received no probe battery, no probe signal and no link signal
- **WHEN** its snapshot and its link signal are read
- **THEN** the snapshot has no battery level and no signal strength, and the link signal is unknown

### Requirement: Link signal relayed

A client SHALL keep the latest link signal that the gateway published, apart from the snapshot, as
the signal strength of the link through which it follows the probe. It SHALL be unknown until the
gateway publishes it, when the gateway publishes it unknown, and once the stream closes.

#### Scenario: Link signal read

- **GIVEN** a relay on an open stream
- **WHEN** the link signal's event carries -60, then a null value
- **THEN** the link signal reads -60 dBm, then unknown

#### Scenario: Stream closes with a link signal

- **GIVEN** a relay whose link signal reads -60 dBm
- **WHEN** the stream closes
- **THEN** the link signal is unknown

### Requirement: Heard while the gateway hears the probe

The probe SHALL count as heard each time an event arrives, of any kind, while the gateway's link
state reads connected: a value, a state unchanged, or the stream's keep-alive. While the gateway's
link reads anything else, no event SHALL count, so that a stream alive with a probe out of reach is
never taken for the probe.

#### Scenario: Keep-alive while connected

- **GIVEN** a stream on which the gateway's link state read connected at time T
- **WHEN** only keep-alive events arrive, the last at T + 25 s
- **THEN** the link is connected, and the probe was last heard at T + 25 s

#### Scenario: Events while the gateway hears nothing

- **GIVEN** a stream on which the gateway's link state read connected, then silent at time T
- **WHEN** keep-alive events arrive after T
- **THEN** the probe was last heard before T

### Requirement: Silent stream

The link SHALL turn silent as soon as the gateway's link state reads silent, and once the probe has
not been heard for 30 seconds, counted from the later of the stream's opening and the last time it
was heard: three missed keep-alives of the gateway's web server, so that a stream that stops
bringing anything is noticed before it closes. Silent SHALL carry the time the probe was last heard.

#### Scenario: Stream goes quiet

- **GIVEN** a stream on which the probe was last heard at time T
- **WHEN** the link state is asked at T + 29.999 s, then at T + 30 s
- **THEN** the link is connected, then silent since T

#### Scenario: Gateway link silent

- **GIVEN** a stream on which the gateway's link state read connected, the probe last heard at T
- **WHEN** the gateway's link state reads silent at T + 10 s, and the link state is asked then
- **THEN** the link is silent since T

### Requirement: Lost with the gateway or the stream

The link SHALL turn lost when the gateway's link state reads lost or waiting, and when the stream
closes, unless the gateway last read the probe docked, in which case it SHALL turn docked. A link
lost this way SHALL turn connected again once the gateway reads connected on an open stream.
Before the gateway has read connected, docked or silent on any stream, waiting and the stream
closing SHALL leave the link waiting: a gateway that has not found its probe yet loses nothing.

#### Scenario: Gateway loses the probe

- **GIVEN** a stream on which the gateway's link state read connected
- **WHEN** it reads lost
- **THEN** the link is lost

#### Scenario: Stream closes

- **GIVEN** a stream on which the gateway's link state read connected
- **WHEN** the stream closes
- **THEN** the link is lost, and the probe was last heard when it last was on that stream

#### Scenario: Stream reopens

- **GIVEN** a link lost when the stream closed
- **WHEN** a new stream opens and the gateway's link state reads connected
- **THEN** the link is connected

#### Scenario: Waiting before any connection

- **GIVEN** a new relay on an open stream
- **WHEN** the gateway's link state reads waiting, then the stream closes
- **THEN** the link is waiting after each

### Requirement: Docked through the gateway

The link SHALL be docked while the gateway's link state reads docked, and after a stream that
closed while it read docked, so that a cook that ends in the charger is never reported lost.

#### Scenario: Probe back in its charger

- **GIVEN** a stream on which the gateway's link state read connected
- **WHEN** it reads docked, then the stream closes
- **THEN** the link is docked after each

### Requirement: Frame problem relayed

The client SHALL read the gateway's incomplete-data entity back as the frame problem it names, with
its code and content, and with the number of rejections in a row that raises a problem; `none`, an
empty text or a text it cannot read SHALL mean no frame problem.

#### Scenario: Cut status frames on the gateway

- **GIVEN** a relay with no frame problem
- **WHEN** the incomplete-data entity reads `F1 · status`
- **THEN** the frame problem is F1, for status content, with three rejections in a row

#### Scenario: Problem cleared

- **GIVEN** a relay whose frame problem is F1 for status content
- **WHEN** the incomplete-data entity reads `none`
- **THEN** there is no frame problem

### Requirement: One probe's standard entities

A relay SHALL follow one probe: the gateway's own device, or the ESPHome device it is given. It
SHALL read only the events of that probe's entities under their standard names, each of the domain
it belongs to, as the entity's id names them: `{domain}/{name}` on the gateway's own device,
`{domain}/{device}/{name}` on a device. An event of any other entity, device, domain or type SHALL
change no value, and SHALL still count as an event of the stream.

#### Scenario: Another entity

- **GIVEN** a relay whose core temperature reads 54.5 °C, on a stream where the gateway's link
  state read connected at time T
- **WHEN** an event of an entity with another name arrives at T + 5 s, carrying 0
- **THEN** the core temperature still reads 54.5 °C, and the probe was last heard at T + 5 s

#### Scenario: Two probes on one gateway

- **GIVEN** a gateway that follows two probes, one on its own device and one on a device of its own,
  each under the standard names, and a relay for each probe on the same stream
- **WHEN** the second probe's device sends a core temperature of 80 °C, a cook state and a link
  state of lost
- **THEN** the first relay's values and link do not change, and the second relay's core temperature
  reads 80 °C and its link is lost

### Requirement: Probes of a gateway listed

A client SHALL find the probes that a gateway follows from the driver entity's events: each gives
the probe's device, the gateway's own or a sub-device, and the key of the driver that follows it.
An event of any other entity, or a key that no driver of the core has, SHALL name no probe.

#### Scenario: Two probes listed

- **GIVEN** the states that a gateway following two probes sends when a client connects, one probe
  on the gateway's own device and one on a device named "Second probe", both Thermomix Sensors
- **WHEN** each event is read for the probe it names
- **THEN** exactly two probes are found, the gateway's own device and "Second probe", each with
  the driver key `thermomix-sensor`, and every other event names none

#### Scenario: Driver the core does not have

- **WHEN** a driver event carries the key `unknown-probe`
- **THEN** it names no probe
