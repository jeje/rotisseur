# Design

## Context

Stage 3 ships the app outside Google Play: a person installs the APK by hand, and installs each
new one over the previous. Android accepts an update only when it carries the same signature, so
one release key signs every APK from the first release on.

## Goals / Non-Goals

**Goals:**

- One signed APK per merge that changes the app, found in a GitHub release.
- Each APK installs over the previous one.
- The licences of everything the APK links, readable from the app.

**Non-Goals:**

- Store distribution, staged rollouts, in-app updates.

## Decisions

- **Release key held by the maintainer.** The keystore and its passwords live as repository
  secrets and in the maintainer's own backup; the workflow reads them only on `main`. Creating
  the key and setting the secrets is a human gate (`AGENTS.md`, hard rule 7).
- **Release after each merge that changes the app.** The same path filter as CI's `android` job
  decides; the version code grows with each release, so that the APK installs over the previous.
- **Licence texts from the dependency graph.** The texts of the crates the core links come from
  the Cargo dependency graph by an established tool, not by hand, and are packed into the APK
  next to the theme's licences (Sora, Lucide).

## Risks / Trade-offs

- [A lost release key stops every update: a new key means uninstalling the app and its saved
  probes] → the key is backed up outside GitHub, and `docs/RELEASE.md` says where to look, never
  the key itself.
- [A release job that runs on a fork or a pull request could expose the secrets] → the job runs
  only on pushes to `main`.
