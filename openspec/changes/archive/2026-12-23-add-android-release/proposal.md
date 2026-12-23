# Proposal

## Why

Roadmap stage 3, Android app v1, direct mode. The app reaches a phone only as an APK built on a
developer's machine. Stage 3 ends when anyone can install a signed APK from a GitHub release and
follow a complete real cook with it.

## What Changes

- A signed sideload APK attached to a GitHub release after each merge that changes the app, unless
  a later merge's release already carries it, the process written in `docs/RELEASE.md`.
- The licence texts of the Rust crates the core links, gathered into the APK, as MIT and
  Apache-2.0 ask (decision 0003), and shown from Settings next to the theme's licences.
- The stage 3 exit check: a complete real cook followed on a physical phone, with the
  notification and the alerts.

## Capabilities

### New Capabilities

None: this change adds no behaviour of the app, only how it ships, and adds no delta spec.

### Modified Capabilities

None.

Builds on every change of stage 3: `add-android-direct-mode`, `add-android-pairing-wizard`,
`add-android-probe-list`, `add-android-background-following` and `add-android-cook-notifications`,
each archived before this change starts its code.

## Out of scope

- Google Play publication (stage 7).
- Releases of the gateway firmware (stage 4) and of the macOS app (stage 6).
- Automatic updates from inside the app.

## Impact

- `.github/workflows/`: a release job, on merges that change the app, that signs the APK and
  attaches it to a GitHub release.
- The signing key and its passwords as repository secrets, set up by the maintainer; no key or
  keystore enters the repository (`docs/commit-hygiene.md`).
- New `docs/RELEASE.md`; `android/app` gains the release signing configuration and the gathered
  licence texts.
