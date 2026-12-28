# Proposal

## Why

Roadmap stage 3, Android app v1, direct mode. Since `add-android-app-logo`, every notification of
a cook carries the logo's flame as its small icon, but the notification preview that the screenshot
tests draw still shows Lucide's thermometer in its header. That change kept it on purpose, until
the maintainer chose. The maintainer has now chosen the flame: the preview's reference images are
shown outside the repository, and they show a logo the app no longer has.

## What Changes

- The notification preview in `android/ui` draws the logo's flame in its header, in the theme's
  accent, in place of Lucide's thermometer.
- The flame comes from the drawable the notifications already carry as their small icon,
  `ic_notification`, which moves from `android/app` to `android/ui` so that both draw the same
  file. The app names it from `:ui`'s resources; the drawable itself does not change.
- The 36 reference images of the notification preview are recorded again: E3 to E9 and the
  cool-down, in both themes and both languages. Their header is all that changes.

## Capabilities

### New Capabilities

None.

### Modified Capabilities

- `app-identity`: the notification preview carries the logo's flame in its header, from the same
  drawable as the notifications' small icon.

## Out of scope

- The probe list's empty state, which draws the same thermometer: a moment inside the app, left to
  the change that brings the logo into the app's own screens.
- The colour of the preview's header icon: it keeps the theme's accent, as before.
- The Live Update's tracker, the launcher icon and the splash screen: unchanged.
- Any new drawing of the logo: the existing drawable is reused as it is.
- A phone check: the real notifications already carry the flame, and their check during a real
  cook stays in the roadmap's Pending checks under `add-android-app-logo`.

## Impact

- `android/ui`: `NotificationPreview` draws the flame; `res/drawable/ic_notification.xml` moves in
  from `android/app`; 36 reference images under `src/test/screenshots/`.
- `android/app`: `CookNotifications`, `MonitorService` and `MonitorServiceTest` name the small icon
  through `:ui`'s resources. What Android receives does not change.
- No new dependency.
