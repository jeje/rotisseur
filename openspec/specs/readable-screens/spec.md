# readable-screens Specification

## Purpose

Keeps every screen of the app whole and readable on the phones it runs on, from a folded phone's
outer screen to an unfolded one, at the person's system font size.

## Requirements

### Requirement: Folded and unfolded phones

Every screen SHALL keep its words whole and its actions within reach on a folded phone's outer
screen, about 369 × 905 dp, and on an unfolded phone, about 707 × 823 dp, as on phones from 360
to 411 dp wide.

#### Scenario: Cook screen on an unfolded phone

- **GIVEN** a cook heard with a countdown
- **WHEN** the cook screen is rendered at 707 × 823 dp, in French, in screenshot tests
- **THEN** the ambient and elapsed tiles show whole without scrolling, and the top bar shows the
  signal of both links, the phone to the charger and the charger to the probe

#### Scenario: Probe names on a folded phone

- **GIVEN** three saved probes named after their probe type and a number, two of them monitored
- **WHEN** the probe list is rendered at 369 × 905 dp, in French, in screenshot tests
- **THEN** each probe's name holds on one line

### Requirement: System font size followed

Text SHALL follow the person's system font size. At 200 %, every screen SHALL keep its words whole
and every action reachable, by scrolling when the screen is full.

#### Scenario: Large text on the cook screen

- **GIVEN** a cook heard with a countdown, and the notifications turned off
- **WHEN** the cook screen is rendered at 360 × 800 dp with the system font size at 200 %, in
  French, in screenshot tests
- **THEN** no word breaks across two lines, and the values scroll above "Stop following"

### Requirement: Stop following in view

The cook screen SHALL keep "Stop following" pinned at its bottom, above the system's navigation
bar, on every screen size and at every system font size; the values SHALL scroll above it, and
never under it.

#### Scenario: Stop following without scrolling

- **GIVEN** a cook heard with a countdown, and the notifications turned off
- **WHEN** the cook screen is rendered in French, in screenshot tests, at 369 × 905 dp, at
  707 × 823 dp, and at 360 × 800 dp with the system font size at 200 %
- **THEN** "Stop following" shows at the bottom of the screen without scrolling
