# Tasks

Starts once `add-android-cook-notifications` is archived.

## 1. Release

- [ ] 1.1 Signed sideload APK attached to a GitHub release after each merge that changes the app,
  the process in `docs/RELEASE.md`; the release key and its secrets set up by the maintainer —
  verify: the APK of a release installs over the previous one on a physical phone
- [ ] 1.2 The licence texts of the Rust crates the core links, gathered into the APK from the
  dependency graph and shown from Settings (decision 0003) — verify: a test that every crate the
  core links has its licence text in the APK

## 2. Integration

- [ ] 2.1 `just check` passes — verify: CI gate green on the pull request
- [ ] 2.2 Stage 3 exit check: a complete real cook followed on a physical phone with the released
  APK, with the notification and the alerts — verify: the cook recorded in `docs/research/`, and
  the pull request description says so
