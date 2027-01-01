# watch-companion Specification

## Purpose

Shows the cooks a phone follows on a paired watch, without unlocking the phone: the phone relays
the values it already computed, and the watch's companion app lays them out on its cook screen,
ongoing activity, tile and complication.

## Requirements

### Requirement: The phone stays the probe's only client

The watch companion SHALL NOT open a Bluetooth link to a probe or a charger, scan for one, or ask
for a Bluetooth permission. Everything it shows of a cook SHALL come from the phone.

#### Scenario: A cook followed with a watch paired

- **GIVEN** a probe followed on the phone and a paired watch with the companion installed
- **WHEN** the watch shows the cook
- **THEN** the charger has one client from Rotisseur, the phone, and the watch's app declares no
  Bluetooth permission

### Requirement: Values computed once, on the phone

For each cook it follows, the phone SHALL send the values of its own notification: the core, the
target, the stage, the minutes left and the time the dish will be ready, the progress to the
target, the ambient, the elapsed time and, once the cook ended, its summary and the cooling core.
The watch SHALL put them in words and lay them out without computing a value of its own.

#### Scenario: A countdown on the watch

- **GIVEN** a cook whose phone notification reads "52 °C → 65 °C" and "13 min left · ready around
  19:42"
- **WHEN** the phone relays it
- **THEN** the watch shows 52 °C, the target 65 °C, 13 min left and ready around 19:42, in the
  watch's language and time format

#### Scenario: Minutes left between two messages

- **GIVEN** a countdown relayed with 13 minutes left
- **WHEN** a minute passes on the watch and no message arrives
- **THEN** the watch still shows 13 minutes left: it never counts down on its own

#### Scenario: The cool-down on the watch

- **GIVEN** a cook that ended, its core heard while it cools
- **WHEN** the phone relays it
- **THEN** the watch shows "Cooling" and the core next to the peak, "76 °C, peak 96 °C"

### Requirement: Watches in reach, with the companion

The phone SHALL send only to watches that have the companion installed and that it reaches
directly, over Bluetooth or the local network. It SHALL NOT send through a cloud relay, nor keep
any copy of a cook outside the phone and those watches.

#### Scenario: A watch reached only through the cloud

- **GIVEN** a watch with the companion that the phone reaches only through a cloud relay
- **WHEN** the phone has a cook to relay
- **THEN** it sends nothing to that watch

#### Scenario: No watch

- **GIVEN** no watch with the companion in reach
- **WHEN** a cook is followed
- **THEN** the phone sends nothing, and follows the cook as without a watch

### Requirement: When the phone sends

The phone SHALL send its cooks when what it would send changes, at least every 30 seconds while it
follows a cook, when a watch asks for them, and when a watch with the companion comes into reach.
When its last cook ends, it SHALL send once that no cook is followed. After its process restarts
in the middle of a cook, it SHALL NOT send that no cook is followed, a watch's request included,
until its cooks are back or 10 seconds have passed.

#### Scenario: Nothing changes

- **GIVEN** a cook whose values stay the same, on a deterministic clock
- **WHEN** 30 seconds pass after the last message
- **THEN** the phone sends the same values again, and not before

#### Scenario: Monitoring ends

- **GIVEN** one cook followed and relayed
- **WHEN** its monitoring ends, by "Done", "Stop following" or the probe back in its charger
- **THEN** the phone sends that no cook is followed, then nothing more until a cook is followed
  again or a watch asks

#### Scenario: The watch app opens

- **GIVEN** a cook followed and a watch that has received nothing yet
- **WHEN** the watch's companion starts
- **THEN** it asks the phone, and the phone sends its cooks

#### Scenario: The phone's process restarts during a cook

- **GIVEN** a cook followed and relayed, then the phone's process restarted
- **WHEN** a watch asks for the cooks before the cook is restored
- **THEN** the phone sends nothing until the cook is back, then sends it; if it is not back within
  10 seconds, the phone sends that no cook is followed

#### Scenario: A watch back in reach

- **GIVEN** a cook that ended while the watch was out of reach, so that the watch missed that no
  cook is followed
- **WHEN** the watch comes back in reach, the phone's app still running
- **THEN** the phone sends that no cook is followed

### Requirement: The watch keeps the latest message

Of two messages, the watch SHALL keep the one the phone sent last: by their order within one run
of the phone's app, whatever the phone's clock did meanwhile, and by the phone's clock across
runs. Once what it holds is stale, it SHALL take any message, so that a phone whose clock went
back across a restart is heard again.

#### Scenario: Messages out of order

- **GIVEN** a watch holding the phone's latest message
- **WHEN** an earlier message of the same run arrives after it
- **THEN** the watch keeps the latest

#### Scenario: The phone's clock set back across a restart

- **GIVEN** a watch holding a message, and the phone's process restarted with its clock set back
- **WHEN** a message of the new run arrives once the one the watch holds is stale
- **THEN** the watch takes it

### Requirement: No identifier leaves the phone

A message to the watch SHALL carry no probe address, serial or other device identifier. It SHALL
carry a probe's short label (`probe-listing` › Short labels) only when the phone follows several
cooks, as the phone's notification names a probe only then.

#### Scenario: One cook

- **GIVEN** one cook followed
- **WHEN** the phone relays it
- **THEN** the message carries no address and no label

#### Scenario: Two cooks

- **GIVEN** two cooks followed, of two probes of the same driver
- **WHEN** the phone relays them
- **THEN** the first carries its driver's short name, the second the short name followed by " (2)",
  and neither an address

### Requirement: Cook screen

The watch's cook screen SHALL show, for each cook relayed, the core in large figures, the target,
and the stage's text of the phone's notification. With no cook relayed, it SHALL say that no cook
is followed.

#### Scenario: Estimating

- **GIVEN** a cook relayed while the core estimates, cooking for 3 minutes
- **WHEN** the person opens the cook screen
- **THEN** it shows the core, the target and "Estimating · cooking for 3 min"

#### Scenario: Nothing followed

- **GIVEN** the phone sent that no cook is followed
- **WHEN** the person opens the cook screen
- **THEN** it says that no cook is followed and that one starts from the phone

### Requirement: Cook pages

With several cooks relayed, the cook screen SHALL show one cook a page, in the order of the phone's
notifications, each page naming its probe by the label the phone relayed, before the time at the
top, and telling how many pages there are and which one shows. The person SHALL turn the pages with
a swipe or the crown; a page SHALL NOT turn by itself, and SHALL stay on its probe when a cook
before it comes or goes.

#### Scenario: Two cooks

- **GIVEN** two cooks relayed, each with its probe's label
- **WHEN** the person opens the cook screen, then swipes to the next page
- **THEN** it shows the first cook under its label and the time, then the second under its own, and
  tells two pages

#### Scenario: A cook before the page shown ends

- **GIVEN** three cooks relayed, and the person on the second page
- **WHEN** the phone stops relaying the first cook
- **THEN** the screen still shows the second cook, now on the first page of two

### Requirement: The cook the surfaces show

The ongoing activity, the tile and the complication SHALL show the first cook under way, in the
phone's order. A cook is under way while the phone shows it as ongoing without saying "No cook
under way" of it: a probe at rest is not, nor a cook that has ended. With no cook under way, the
tile and the complication SHALL show the first cook relayed, and the ongoing activity SHALL go
away.

#### Scenario: A probe at rest before a cook

- **GIVEN** two probes followed, the first at rest, the second in a countdown with 13 minutes left
- **WHEN** a watch face shows the ongoing activity and the complication, and the person swipes to
  the tile
- **THEN** all three show the second probe's cook: "13 min", its core and its target

#### Scenario: Nothing cooks any more

- **GIVEN** an ongoing activity for the one cook under way, and a probe at rest before it
- **WHEN** that cook ends
- **THEN** the ongoing activity goes away, and the tile and the complication show the probe at rest

### Requirement: Ongoing activity

While a cook is under way and the phone was heard within 2 minutes, the watch SHALL keep an
ongoing activity: the app's icon on the watch face, its status the minutes left or the core of the
cook it shows (The cook the surfaces show), followed by that cook's label when the phone sent one,
with several cooks, and a touch opening the cook screen. It SHALL be silent, and SHALL go away once
no cook is under way or the phone has gone unheard for 2 minutes.

#### Scenario: A cook starts

- **GIVEN** no cook relayed
- **WHEN** the phone relays a cook under way
- **THEN** the watch shows the ongoing activity, without a sound or a vibration, its status
  without a label, such as "13 min"

#### Scenario: Several cooks

- **GIVEN** a probe at rest labelled "Thermomix", then a cook under way labelled "Thermomix (2)"
  with 13 minutes left
- **WHEN** the watch shows the ongoing activity
- **THEN** its status is the time, then the label, "13 min · Thermomix (2)"

#### Scenario: The phone goes out of reach

- **GIVEN** an ongoing activity
- **WHEN** 2 minutes pass without a message from the phone
- **THEN** the ongoing activity goes away

### Requirement: Tile

The watch SHALL offer a tile that shows a cook (The cook the surfaces show): its core, its target
and its stage's text, and its progress to the target as an arc. A touch SHALL open the cook
screen. With no cook relayed, the tile SHALL say that no cook is followed.

#### Scenario: A cook relayed

- **GIVEN** a countdown relayed
- **WHEN** the person swipes to the tile
- **THEN** it shows the core, the target, the minutes left and the progress arc

### Requirement: Complication

The watch SHALL offer a complication that a watch face can show, of a cook (The cook the surfaces
show): as short text, its minutes left as the phone's Live Update chip writes them, or its core
when the chip is empty; as a ranged value, the progress to the target. With no cook relayed, or
the phone unheard for 2 minutes, it SHALL show a dash.

#### Scenario: A countdown

- **GIVEN** a countdown relayed with 13 minutes left
- **WHEN** a watch face shows the complication as short text
- **THEN** it shows "13 min"

#### Scenario: Estimating

- **GIVEN** a cook relayed while the core estimates, the core at 41 °C
- **WHEN** a watch face shows the complication as short text
- **THEN** it shows "41 °C"

### Requirement: Stale values say so

When the phone has not been heard for 2 minutes, measured on the watch's clock from the last
message, the cook screen and the tile SHALL dim the last values relayed and say that the phone is
out of reach. A message from the phone SHALL lift it.

#### Scenario: Out of reach

- **GIVEN** a cook relayed, on a deterministic clock
- **WHEN** 2 minutes pass without a message
- **THEN** the cook screen and the tile show the last values dimmed, and say that the phone is out
  of reach

#### Scenario: Back in reach

- **GIVEN** stale values
- **WHEN** a message arrives from the phone
- **THEN** the values show as fresh again

### Requirement: The alerts stay the phone's

The watch companion SHALL NOT post an alert of its own for a target reached, a probe lost or a cook
ended: those reach the watch as the phone's notifications, bridged by the system, so that each
rings once.

#### Scenario: Target reached with the companion installed

- **GIVEN** a cook relayed to a watch with the companion
- **WHEN** the core hands out a target-reached event
- **THEN** the watch shows the phone's alert once, and the companion's surfaces show the target
  reached without ringing

### Requirement: The phone without the watch's services

On a phone without the services the relay needs, the app SHALL follow cooks as without a watch:
the relay does nothing, and no error shows.

#### Scenario: Services missing

- **GIVEN** a phone without the services the relay needs
- **WHEN** a cook is followed
- **THEN** the app follows it, its notifications and alerts unchanged, and shows no error
