# Tasks

Starts once `add-android-cook-notifications` is merged.

## 1. Release

- [ ] 1.1 Signed sideload APK attached to a GitHub release after each merge that changes the app,
  the process in `docs/RELEASE.md`; the release key and its secrets set up by the maintainer —
  verify: the APK of a release installs over the previous one on a physical phone
  Open: the first release comes out when this change is merged; the second comes with the next
  merge that changes `android/` (#29), and the install over the first is checked then, by adb.
  By adb on 2026-12-23, the debug build of this change installed over the previous one, its saved
  probe kept, Settings showing "0.1.0 (1)" and the crates' licence.
  - [x] 1.1.1 The release workflow, the release APK built unsigned then signed by a separate job
    from the environment, its version name a semver and its version code a base plus the
    workflow's run number, and `docs/RELEASE.md` — verify: actionlint, `just android-release 1`
    building the unsigned release APK of the whole stage 3 app, then the signing job's
    `zipalign`, `apksigner sign` and `apksigner verify` on it with a throwaway key outside the
    repository, deleted after
  - [x] 1.1.2 The release key created, its secrets and certificate fingerprint set in the
    `android-release` environment, by the maintainer (human gate) — 4 secrets and the variable
    present in `android-release`, checked by `gh` on 2026-12-23 (names only)
- [x] 1.2 The licence texts of the Rust crates the core links, gathered into the APK from the
  dependency graph and shown from Settings (decision 0003) — verify: a test that every crate the
  core links has its licence text in the APK
  - [x] 1.2.1 Gathered into the APK by cargo-about, as `assets/licenses/Rust-crates.txt` —
    verify: `scripts/check-apk-licences.sh`, run by `just android-check` and
    `just android-release`, finds every crate `cargo tree` lists
  - [x] 1.2.2 Shown from Settings, after the theme's licences, through the list the app hands to
    the Settings screen — verify: Roborazzi captures of Settings and of the crates' licence, in
    English and French, light and dark

## 2. Integration

- [x] 2.1 `just check` passes — verify: CI gate green on the pull request
  - [x] 2.1.1 On the whole stage 3 chain, stacked on `add-android-cook-notifications` — verify:
    `just check` and `openspec validate --all --strict` pass locally
  - [x] 2.1.2 CI gate green on the pull request
- [ ] 2.2 Stage 3 exit check: a complete real cook followed on a physical phone with the released
  APK, with the notification and the alerts — verify: the cook recorded in `docs/research/`, and
  the pull request description says so
  Open: it needs the phone and a real cook; it is grouped in one session with the real cook of
  the earlier stage 3 changes, after this change is archived; the pull request description says
  so.
