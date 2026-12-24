# Proposal

## Why

Roadmap stage 3, Android app v1, direct mode. The app has no logo yet. Its launcher icon is a
placeholder, the same drawing serves as the small icon of every notification, and Android opens it
on a blank screen. The Live Update's tracker is a thermometer drawn from Lucide, a third-party
glyph that `NOTICE` must credit. The maintainer has chosen the logo: a flame with a rooster cut out
of it, in the flame's orange on a teal ground. This change puts it everywhere the app shows itself
outside its own screens.

## What Changes

- An adaptive launcher icon: the flame on a plain teal background, with a monochrome layer, so
  that Android can draw the app's icon in the system's colours when the person turns on themed
  icons.
- A small icon of its own for every notification of the app: the flame, drawn in white for 24 dp,
  in place of the launcher icon's foreground.
- A splash screen: at a cold or warm start, the flame lights up once, in 0.8 s, on a plain teal
  background, then the app. The app lets the lighting finish, but never holds the splash for
  anything else, such as the probe's connection. When the phone removes animations, the logo stands
  still and the app shows as soon as it is ready.
- The Live Update's tracker becomes the logo: the flame in white on a disc in the app's accent,
  instead of Lucide's thermometer. `NOTICE` drops the tracker's Lucide entry; the bull's-eye at the
  bar's end does not change.
- The app's theme stays as it is: the accent remains its violet, and the logo keeps its own colours
  outside the app's screens.

## Capabilities

### New Capabilities

- `app-identity`: how the app shows itself outside its own screens: its launcher icon and themed
  icon, the small icon of its notifications, and its splash screen.

### Modified Capabilities

- `cook-notification`: the Live Update's tracker icon is the app's logo, a flame in white on a disc
  in the accent, instead of the app's thermometer.

## Out of scope

- Animated moments inside the app (the search, the target reached, the rest, the empty list): a
  change of their own.
- The logo in the README and GitHub's social preview: a later pull request.
- The header of the notification preview in `android/ui`, whose app icon is still Lucide's
  thermometer, and the probe list's empty state, which draws the same glyph: neither is the
  launcher icon, and both stay as they are here.
- A pose of the tracker when the target is reached: the bar already ends on the green bull's-eye.
- A trademark search for the name and the logo: a step before publication, in the roadmap's stage 7.
- A real cook. The flame riding the bar during one is listed in the roadmap's Pending checks, not a
  task of this change.

## Impact

- `android/app`: launcher icon resources (foreground, monochrome, teal background), the small icon,
  the tracker drawable redrawn, the splash's animated vector and a theme of the app's own that
  carries it, set in the manifest. `MainActivity` keeps the splash until the logo is lit.
  `CookNotifications` and `MonitorService` name the small icon. No new dependency: the splash uses
  the platform's API, available from the app's minimum SDK.
- `NOTICE`: the tracker's Lucide entry removed.
- `CONTEXT.md`: logo, launcher icon, small icon, splash screen and tracker.
- `docs/UX.md`: the logo, the splash screen and the Live Update's tracker. `README.md`'s status
  table and `docs/ROADMAP.md`: stage 3, its Pending checks, and the trademark search in stage 7.
