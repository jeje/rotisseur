# Design

## Context

See proposal.md for the motivation. The logo arrives as vector drawables, drawn for each place
the app shows itself: the adaptive icon's foreground and its monochrome layer, a 24 dp small icon,
a 24 dp tracker and a 432 dp animated vector for the splash screen. The app's minimum SDK is 31,
the release of Android's splash screen API. Today the manifest names the platform's
`Theme.Material.NoActionBar`, the adaptive icon is a placeholder whose foreground also serves as
the small icon of every notification, and the tracker draws Lucide's thermometer.

`MainActivity` draws an empty surface first: its first screen comes from the store a moment
later. Android removes the splash screen as soon as the activity draws its first frame, so without
any work in the app, the logo would be cut at the empty surface, well before 0.8 s.

## Goals / Non-Goals

**Goals:**

- One logo, drawn once per place, with no dependency added.
- The splash screen lets the lighting finish, and never waits for anything but it.
- No third-party glyph in the app's notifications.

**Non-Goals:**

- The logo inside the app's own screens: the notification preview's header and the probe list's
  empty state keep their thermometer here.
- The app's theme: its accent stays violet.
- A density of PNG launcher icons: the app's minimum SDK reads adaptive icons as vectors.

## Decisions

### The platform's splash screen, through a theme of the app's own

A new `Theme.Rotisseur`, child of the platform's `Theme.Material.NoActionBar`, sets the splash
screen's background to the logo's teal, its animated icon to the splash's animated vector, and its
animation duration to 800 ms. The manifest names it in place of the platform theme. Android 12
reads the duration from the theme; Android 13 and later read it from the animated vector, which
also lasts 800 ms.

Rejected: AndroidX's `core-splashscreen`. It brings the same API to releases before Android 12,
which the app does not support, for one more dependency. Rejected: a `values-v31` folder. The
minimum SDK is 31, so the attributes belong in `values`.

### The app lets the lighting finish, through the exit listener

`MainActivity` sets the splash screen's exit listener in `onCreate`, before its content. When
Android hands it the splash screen's view, at the activity's first frame, the app reads when the
icon's animation started and how long it lasts, and keeps the view until the lighting ends. It then
fades the view out in the platform's short animation time and removes it. The lit logo is drawn
on a surface of its own, which the view's fade does not reach, so the icon's view fades alongside:
without it, the logo stayed whole on an emulator until the view was removed. A pure function computes
the time left: the animation's duration minus the time since it started, never below zero. When
the phone removes animations, or when Android gives no start or no duration, the time left is zero.
The function takes the current instant from a `java.time.Clock`, so its tests run on a
deterministic clock. Android stamps the start with the wall clock, `Instant.now()` in
`SplashScreenView`, which is established from the AOSP source, so the function compares it with
the same clock.

The app's first screen still waits for nothing: the splash screen covers the activity while the
store loads it, and leaves at the end of the lighting whatever the probe does.

Rejected: letting Android remove the splash screen at the first frame. The logo would be cut at
the empty surface. Rejected: holding the splash screen until the first screen is known, or until
the probe connects, with `setKeepOnScreenCondition` or a pre-draw listener. A slow store or an
absent probe would hold the app behind its logo.

### The splash screen's logic stays in the app

The time left depends on Android's splash screen view and on the phone's animation setting, and
neither the gateway nor the Mac app has a splash screen. The function lives in `android/app`,
beside `MainActivity`, with its JDK test.

### A small icon of its own

`ic_notification` draws the flame alone, white on transparent, at 24 dp, the rooster cut out of
it. Android reads only a small icon's alpha, so the launcher icon's foreground, a coloured drawing
on a 108 dp canvas, came out as a blurred silhouette. `CookNotifications` and `MonitorService`
name the new drawable in every notification they post.

### The tracker redrawn from the logo, in the theme's accent

The tracker keeps its shape, a white ring around a disc in `@color/theme_accent`, the resource
that `:ui` holds equal to the light theme's accent. The flame replaces the thermometer, in white.
The drawable owns no third-party path, so `NOTICE` drops its entry.

### The logo's teal as a colour of the app, not a token of the theme

`ic_launcher_background`, the logo's teal, is a colour resource of `android/app`. It colours the
adaptive icon's background and the splash screen's. The theme's tokens in `:ui` describe the
app's screens, which the logo does not enter in this change.

### The notification preview's header stays a thermometer

The preview in `android/ui` draws an app icon in its header, Lucide's thermometer, and 32 of its
reference images show it. Changing it to the flame is the maintainer's call, and new reference
images can only come from CI. Until then, the header does not change.

## Risks / Trade-offs

- [Risk] Android removes the splash screen before the logo is lit, at the activity's first frame
  → The exit listener keeps it for the time left, measured on a phone by `adb shell screenrecord`.
- [Risk] A launcher's mask cuts the flame → The foreground stays inside the adaptive icon's safe
  zone, 27 of 33 units from the centre at most; checked on a phone with its launcher's icon mask.
- [Risk] The exit listener replaces Android's own exit animation with the app's fade → The fade
  takes the platform's short animation time, and none when the phone removes animations.
- [Risk] Android 12 and Android 13 read the duration from different places → Both say 800 ms.
- [Trade-off] Themed icons exist only from Android 13; on Android 12 the monochrome layer is
  ignored, and the launcher shows the coloured icon.
- [Trade-off] A warm start shows the splash screen again, a hot start does not: Android's rule,
  not the app's.
