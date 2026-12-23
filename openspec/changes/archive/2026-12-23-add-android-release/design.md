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
- **The key never meets the build.** The APK is built unsigned, in a job that receives no secret;
  a second job, alone in the `android-release` environment, runs no code of the project, signs
  the APK with `apksigner` and publishes it. The build has no signing config, so `apksigner` is
  the only way to sign, in the workflow as locally. A leaked key cannot be replaced without every
  person uninstalling the app, and the build runs much third-party code: Gradle plugins, crates'
  build scripts, the NDK.
- **Release after each merge that changes the app.** The same path filter as CI's `android` job
  decides; the version code grows with each release, so that the APK installs over the previous.
  Releases run one at a time, and GitHub keeps one waiting run: when merges land faster than
  releases, the waiting run is replaced, and the next release carries every merge it skipped.
- **A semver name, a run-numbered code.** The version name is a semver that only a pull request
  raises; the version code is a base plus the release workflow's run number. Settings shows
  `0.1.0 (N)`; `docs/RELEASE.md` holds the details.
- **Licence texts from the dependency graph.** The texts of the crates the core links come from
  the Cargo dependency graph by an established tool, not by hand, and are packed into the APK
  next to the theme's licences (Sora, Lucide).

## Risks / Trade-offs

- [A lost release key stops every update: a new key means uninstalling the app and its saved
  probes] → the key is backed up outside GitHub, and `docs/RELEASE.md` says where to look, never
  the key itself.
- [A release job that runs on a fork or a pull request could expose the secrets] → the job runs
  only on pushes to `main`.
- [Third-party code in the build could read the key] → the build job receives no secret; the job
  that signs runs only the runner's Android tools.
