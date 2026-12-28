# Design

## Context

`NotificationPreview` in `android/ui` draws its header from `RotisseurIcons.Thermometer`, a
Lucide icon that Valkyrie generates into Compose code, tinted in the theme's accent. The
notifications themselves hand Android `ic_notification`, a white vector drawable of the logo's
flame with the rooster cut out, which lives in `android/app`. `:app` depends on `:ui`, so `:ui`
cannot name a resource of `:app`: the preview could not draw the flame without a copy or a move.
`add-android-app-logo` kept the thermometer on purpose until the maintainer chose; see
proposal.md.

The preview's 36 reference images are rendered by Roborazzi under Robolectric and verified on
Linux only, where CI renders them.

## Goals / Non-Goals

**Goals:**

- One file for the flame that the notifications and their preview both draw.
- Reference images whose only change is the header's icon.

**Non-Goals:**

- Matching the rest of the system's header: the preview keeps its own layout, and its icon keeps
  the theme's accent, which the alerts' real header does not have.
- Any change to what Android receives: same drawable, same tint, same notifications.

## Decisions

**Move `ic_notification.xml` from `android/app` to `android/ui`, unchanged.** `:app` names it as
`org.rotisseur.ui.R.drawable.ic_notification`, as it already names `:ui`'s strings and
`@color/theme_accent`. Alternatives:

- A copy in `:ui`: two paths to keep equal by hand, and a resource name that `:app` would shadow.
- An SVG in `valkyrieResources/` turned into an `ImageVector`: the same path written twice, and a
  non-Lucide icon among the Lucide ones, against their `PROVENANCE.md`.

**The preview reads the drawable with `ImageVector.vectorResource`** and passes it to the
existing `Icon` component, tinted in `colors.accent`. The flame is a single even-odd path, which
Compose's vector parser draws as Android does. `Icon`'s KDoc no longer says its icon is always a
Lucide one.

**Reference images come from a linux/amd64 container**, `eclipse-temurin:21-jdk` on the same
Gradle and SDK as CI, recording only `NotificationScreenshotTest`, then `verifyRoborazziDebug` in
the same container over every reference. CI's `android` job verifies them again on the pull
request.

## Risks / Trade-offs

- [Lint on the moved file] `:ui` has `warningsAsErrors` and no baseline; the drawable keeps its
  `tools:ignore="VectorPath"`. → `just android-check` runs lint on both modules.
- [A container render that differs from CI's] → CI verifies every reference on the pull request;
  a mismatch fails the `android` job, and its `ui-screenshots` artifact gives the images to take
  instead (`just ui-references`).
- [`:ui` holds an app resource] The flame's file sits with the theme rather than the app. → It is
  the logo's monochrome mark, which the design system now draws too; the launcher icon and the
  tracker stay in `:app`.
