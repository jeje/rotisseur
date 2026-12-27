# Design

## Context

`add-android-cook-notifications` maps the ongoing notification built on the JDK
(`CookNotification.Ongoing`) onto `NotificationCompat.Builder`: on Android 16 and later it always
requests promotion and draws a `ProgressStyle` of one segment, from the starting core to the
target; before Android 16 it uses `BigTextStyle` and a classic progress bar. Three facts of
Android 16 (AOSP `android-16.0.0_r1`, androidx.core 1.19.0) shape this change:

- `Notification.ProgressStyle` drops any point at position 0 or at the bar's total length.
- SystemUI loads the tracker icon as it is, without tinting it.
- A notification that requests promotion but may not be promoted is shown as an ordinary one
  built from the `ProgressStyle`, without the `BigTextStyle` that carries the expanded details.

## Goals / Non-Goals

**Goals:**

- The scenarios of `cook-notification` tested without a device: the point's position on the JDK,
  both forms of the notification under Robolectric.

**Non-Goals:**

- Following the person's promotion setting as it changes: the next post picks it up.
- A tracker icon or point per theme.

## Decisions

- **The point's position is decided on the JDK.** `NotificationProgress` gives the target's point
  one tenth of a degree before the end of the bar, where Android keeps it; at a tenth from the
  end it is drawn at the end. Rejected: a bar running a little past the target, which would no
  longer end where the cook screen's segment does; the position computed in `:app`, which would
  take it out of the JDK tests (D-104).
- **A tracker icon that carries its own colours.** Since SystemUI does not tint it, the tracker
  is a vector drawable in `:app`: an aubergine disc, a white ring that keeps it apart from the bar
  in either theme, and Lucide's thermometer in white, the same path as the theme's icon. It is
  drawn once, in fixed colours. Rejected: a monochrome icon, which Android would draw black on
  some skins.
- **The target's point in the target-reached green.** The point takes `ok` (`#0E7A57`), the
  colour of the target reached, so it stands apart from the aubergine bar; Android raises the
  contrast of a point's colour on a dark background itself.
- **Accent through `setColor`, never `setColorized`.** One value, the light theme's aubergine
  `#6B4FD8`, on the ongoing notification in both forms; Android adapts it to a dark background.
  Android refuses to promote a colorized notification.
- **Ask Android before each post.** `NotificationManagerCompat.canPostPromotedNotifications()`
  decides the form: true gives the Live Update, false, and always before Android 16, the classic
  form, which requests no promotion. The call is cheap and the setting may change during a cook.
  `CookNotifications` takes the decision as a function, defaulting to that call, because
  Robolectric does not model the setting: the tests pass both answers.
- **Coloured segments left out.** A segment for the rise and one for the last degrees before the
  target would need an "almost ready" threshold, a cook rule that belongs to the core
  (`cook-progress`), not to the app. See the proposal's Out of scope.

## Risks / Trade-offs

- [The maintainer's phone draws the Live Update its own way: the accent, the tracker and the point
  may not show as on Android's reference] → checked on a phone by adb, in the light and dark themes,
  before the merge; screenshots in the pull request.
- [A person turning live notifications back on during a cook sees the Live Update only at the
  next post] → a post follows every change of a value, down to a tenth of a degree of progress,
  so it comes soon while the core rises.
- [The tracker's fixed aubergine may look heavy in the dark theme] → its white ring keeps it
  apart from the bar; the phone check decides whether it needs a dark variant.

## Open Questions

- Should the target's point be green or aubergine? Green is chosen for now; the phone check in
  both themes can settle it without changing the specs.
