# Tasks

Starts once `add-android-pairing-wizard` is merged.

## 1. List of saved probes

- [x] 1.1 The list's state in `:pairing`: rows from the saved probes and the core's labels and
  presence, forgetting, the empty state, the scan restarted every 4 minutes, and what stops it,
  with its retry after a refusal — verify: tests on the JDK on a deterministic clock for every
  `probe-pairing` scenario of this change
- [x] 1.2 Screens B1, B2 and B4, the list's banners (D1, D2, D2b, D10) and Settings
  (`docs/UX.md`), stateless in `:ui` over `:pairing`'s state, in English and French; "Pair a
  probe" opens the wizard; the temporary pairing screen and its button are removed — verify:
  screenshot tests of each screen in both themes and both languages
- [x] 1.3 A probe kept in reach for 15 minutes with the list showing, on a physical phone, reads
  "Nearby" throughout — verify: the pull request records the run

## 2. Integration

- [x] 2.1 `just check` passes — verify: CI gate green on the pull request
