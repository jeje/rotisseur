# Design

## Context

See proposal.md for the motivation. `android/app` hands the cook to Android in
`CookNotifications`. Once promoted, the notification is a `ProgressStyle` with one segment from
the starting core to the target: the thermometer drawable `ic_live_update_tracker` rides the
segment, and a point marks the target at `NotificationProgress.targetPoint`, one tenth of a degree
before the end. While the cook is still estimating and the bar has no starting core, the style
runs with no end. Two hex constants carry the colours: `ACCENT`, given to `setColor`, and
`TARGET`, given to the point. The tracker drawable writes the accent in its own XML. The theme's
tokens live in `android/ui`, in `LightColors` and `DarkColors`.

On Android 16, a segment's colour, like a point's, goes through `sanitizeProgressColor` in
`Notification.ProgressStyle`. That function keeps the hue and lightens or darkens the colour
until it contrasts 1.3:1 with the card's background, which is established from the AOSP source.
For a bar with no end, Android takes the colour of the first segment. Android draws the tracker
and the end icon as they are, with no tint. A trial on the maintainer's phone, on 2026-12-23, with
a local build never committed, drew the accent segment, the tracker and a green bull's-eye at the
bar's end, in both themes. It drew the bar with no end in its own grey, though, the segment's
colour left aside.

## Goals / Non-Goals

**Goals:**

- A new accent, or a new target-reached green, changes in one place: the theme's tokens.
- A glyph from the next series of logos can replace the target's icon by swapping one drawable.

**Non-Goals:**

- Following the phone's dark mode with the dark tokens.
- Any change to the classic notification's bar below Android 16, which Android draws in the
  notification's colour.

## Decisions

### The light theme's tokens, for every colour handed to Android

`setColor` and the bar's segment both take `LightColors.accent`, converted from the theme's token
when the notification is built. No hex value is written in `CookNotifications`. A notification
carries one colour and the card's background is Android's. Android already adapts the accent to a
dark background, so the light token is the right input in both themes. Decided by the maintainer
on 24 December.

Rejected: picking `DarkColors.accent` when the phone is in dark mode. The colour would be wrong
until the notification is posted again after the mode changes. While the cook is still
estimating, that post can be minutes away.

### Colour resources for the drawables, held equal to the tokens by a test

A vector drawable cannot read a Compose token. Tinting the icon cannot recolour it either: Android
draws the end and tracker icons untinted. No `PorterDuff` mode recolours the disc while keeping
both the white glyph and the transparent corners.

`android/ui` therefore declares two colour resources, `theme_accent` and `theme_ok`, beside the
tokens. The tracker and the target drawables refer to them. A Robolectric test in `android/ui`
checks that each resource equals its `LightColors` token. The values are written twice, but CI
fails the moment they diverge. A new accent is then one token and one resource line in the same
module, and the failing test names the resource that was forgotten. Decided by the maintainer
on 24 December.

Rejected: drawing both icons into bitmaps at run time from the tokens. It would be a true single
source, but it means a path parser, a canvas and a bitmap of about 28 KB in every post of the
notification, for two colours.

### A bull's-eye at the bar's end, drawn by hand

The new drawable `ic_live_update_target` is a 24 dp vector on the same pattern as the tracker:
a white disc, a disc in `theme_ok` inside a white ring, two white rings and a white dot. It is
drawn by hand from circles, so it owns no third-party glyph and adds nothing to `NOTICE`.
`CookNotifications` refers to the target and the tracker drawables in one place each. A glyph
from a logo replaces the file without touching the code.

### The point goes, with `targetPoint`

The end icon already marks the target, and the point the bar used to carry sat one tenth of a
degree inside it. `NotificationProgress.targetPoint` and its JDK test are removed, along with the
scenario "Point kept inside the bar": its requirement is removed and comes back under a new
name, "Live Update marks the core and the target with icons", without it. `NotificationProgress`
keeps `max`, `current` and `reached`.

### The bar with no end gets the same segment

While the cook is still estimating and the starting core is not known yet, the style keeps
`setProgressIndeterminate(true)` and gains one segment in the accent. Android draws a bar with no
end in the colour of the first segment, so the bar keeps the app's colour before the start core
is known as after. The maintainer's phone does not: its bar with no end stays in its own grey, while
the bar of the countdown takes the accent. The segment is kept for Android itself and the skins that
follow it, and costs nothing on the maintainer's phone.

### The notification preview stays as it is

`NotificationPreview` in `android/ui` draws the words, the progress and the action, in the
theme's colours. It never drew the tracker or the point. Its screenshot references therefore do
not change.

## Risks / Trade-offs

- [The icons keep the light colours in dark mode, while Android lightens the segment] → The
  white ring of each icon keeps it apart from the bar. The dark-theme trial showed the tracker and
  the bull's-eye readable on the lighter bar.
- [A skin may ignore the segment's colour or tint the icons] → The maintainer's phone honours both
  on the countdown's bar, and draws the bar with no end in its own grey. Another skin falls back to
  its own colours, and the card stays readable.
- [The resource and the token are written twice] → The test fails on the first divergence.
