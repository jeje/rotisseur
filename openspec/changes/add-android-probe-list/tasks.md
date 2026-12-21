# Tasks

Starts once `add-android-pairing-wizard` is archived.

## 1. List of saved probes

- [ ] 1.1 The list's state in `:pairing`: rows from the saved probes and the core's labels and
  presence, forgetting, the empty state, and the scan restarted every 4 minutes — verify: tests on
  the JDK on a deterministic clock for every `probe-pairing` scenario of this change
- [ ] 1.2 Screens B1, B2 and B4 and Settings (`docs/UX.md`), with their view models, in English and
  French; "Pair a probe" opens the wizard; the temporary pairing screen and its button are
  removed — verify: screenshot tests of each screen in both themes and both languages
- [ ] 1.3 A probe kept in reach for 15 minutes with the list showing, on a physical phone, reads
  "Nearby" throughout — verify: the run recorded in `docs/research/`

## 2. Integration

- [ ] 2.1 `just check` passes — verify: CI gate green on the pull request
- [ ] 2.2 Stage 3 exit check (a complete real cook followed on a physical phone, with the
  notification and alerts): not reachable from the list alone; `add-android-release` owns it —
  verify: the pull request description says so
