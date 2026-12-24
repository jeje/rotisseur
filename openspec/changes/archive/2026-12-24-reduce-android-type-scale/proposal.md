# Proposal

## Why

Roadmap stage 3, Android app v1, direct mode. The theme's type scale was drawn on 411 dp phones.
Rendered on a folded phone's outer screen (369 × 905 dp) and on an unfolded one (707 × 823 dp),
it fails three ways: "Stop following" falls below the bottom of the cook screen while the
notifications banner shows, probe names wrap onto two lines in the list at 369 dp, and the signal
tile is cut at 707 dp. A smaller scale fixes the last two and keeps the core temperature
readable from about 1.8 m on the outer screen, as long as each role keeps its weight and figures.
It does not fix the first on the phone itself: the status and navigation bars take about 84 dp of
the outer screen, and the cook screen with the banner still runs about 40 dp too long. "Stop
following" is pinned at the bottom instead, so that it is in view whatever the screen and the
font size.

## What Changes

- The theme's type scale, every role smaller, in sp (current → new): readout 112 → 88, countdown
  46 → 36 and 34 → 28 when it is a word, display 30 → 24, title 26 → 22, sheet title 22 → 20,
  tile value 24 → 20, top bar 18 → 16, body 16 → 15, caption 13.5 → 13, label 11.5 → 11.
- The cook screen's "Stop following", pinned at the bottom of the screen, above the navigation
  bar, the values scrolling above it, as the list's "Pair a probe" already is.
- The cook screen's signal, from its tile to the top bar, which shows both links instead of the
  weaker one: the charger's icon with how well the phone hears the charger, then the probe's icon
  with how well the charger hears the probe, each with its bars; TalkBack reads both links in one
  sentence. The elapsed tile, alone, goes wide. The two icons are original drawings taken from
  the probe illustrations: the Thermomix Sensor's upright charger, and the slanted probe that
  every illustration draws.
- Unchanged: Sora and its weights (400 for the readout and sentences, 600 elsewhere), tabular
  figures in the figure styles, the colours, the spacing, and the person's system font size,
  which the app still follows up to 200 %.
- `docs/UX.md`: the typography table, the screen sizes every screen is checked at, and the cook
  screen's signal in the top bar.
- Screenshot references at the two screen sizes of a folded and unfolded phone, for the probe
  list and the cook screen.

## Capabilities

### New Capabilities

- `readable-screens`: every screen whole on a folded phone's outer screen and on an unfolded
  phone, readable at the person's system font size, and the cook screen's "Stop following" in
  view on all of them.

### Modified Capabilities

None. `cook-notification` › Readable figures holds as it is: the figure styles keep their tabular
figures at their new sizes.

## Impact

- `android/ui`: the theme's typography, "Stop following" pinned on the cook screen, its signal in
  the top bar with two new icons and their strings, and screenshot tests at two more screen sizes
  with their references.
- `docs/UX.md`, `README.md` and `docs/ROADMAP.md`.
- No change to the core, the bindings, the app module or any dependency.

## Out of scope

- A migration to Material 3 Expressive, its typography or its colours.
- The wavy progress ring (`CircularWavyProgressIndicator`), a separate decision.
- The Live Update and the notification's content.
- Any other layout change: spacing, the order of a screen's parts other than the signal, a wider
  layout for an unfolded phone.
- Lowering the system font size, or scaling the whole interface down by one factor.
