# Tasks

## 1. Type scale

- [x] 1.1 The theme's typography at the new sizes, each role keeping its weight, figures, letter
  spacing and line height — verify: `TabularFiguresTest` passes, and the specimen sheet's
  references show the new sizes
- [x] 1.2 `docs/UX.md`: the typography table at the new sizes, and the screen sizes every screen
  is checked at, 369 × 905 dp and 707 × 823 dp among them — verify: the table matches the
  theme's typography, role by role
- [x] 1.3 The cook screen's "Stop following" pinned at the bottom, out of the values' scroll,
  above the navigation bar; `docs/UX.md` says so — verify: the screenshots of 2.1 show it at the
  bottom at 369 × 905 dp, 707 × 823 dp and 360 dp at 200 %
- [x] 1.4 The cook screen's signal in the top bar, both links each with its device's icon and its
  bars, read by TalkBack in one sentence, the elapsed tile wide; the charger and probe icons
  recorded in `PROVENANCE.md`; `docs/UX.md` says so — verify: the screenshots of 2.1 show both
  links in the top bar at 369 × 905 dp, 707 × 823 dp and 360 dp at 200 %

## 2. Screenshots

- [x] 2.1 Screenshot tests at 369 × 905 dp and 707 × 823 dp, 420 dpi, in French, light and dark:
  the probe list while two probes are monitored (B3), the cook screen with a countdown (C5) and
  with the notifications banner (D3); and the cook screen itself (D3) at 360 × 800 dp and 200 %,
  beside the sheets already captured at 360 dp — verify: `just android-check` runs them
- [x] 2.2 References recorded on CI and checked by eye: every screen at 411 dp (the list,
  Settings, the wizard, the cook screen from C1 to C7 and D1 to D8, the sheets), the cook screen
  and the sheets at 360 dp and 200 %, and the new sizes — verify: `just ui-references <run>`;
  "Stop following" at the bottom on every cook screen, names on one line at 369 dp, the ambient
  and elapsed tiles whole at 707 dp with a countdown and both links in the top bar, as the
  scenarios of `readable-screens` say

## 3. Phone checks

- [x] 3.1 The debug build installed by adb on a folded phone, over the installed app, never
  uninstalled nor its data cleared; the list, the cook screen and Settings captured on the outer
  screen — verify: the checks listed in the pull request description
- [ ] 3.2 The person's gestures: the phone unfolded, and the readout read from about 1.8 m —
  verify: each item in the pull request description, run or left with its reason
  Open: both gestures need the person at the phone; they are grouped with the stage 3 real
  cook. The renders cover the unfolded screen meanwhile: C5 and D3 at 707 × 823 dp.

## 4. Documentation

- [x] 4.1 The README's status table and stage 3 of `docs/ROADMAP.md` name the type scale —
  verify: `just repository-check` passes its Markdown and link checks

## 5. Integration

- [x] 5.1 `just check` passes — verify: CI gate green on the pull request
- [ ] 5.2 Stage 3 exit check (a complete real cook monitored on a physical phone, with the
  notification and alerts): not reached by this change; `add-android-release` owns it — verify:
  the pull request description says so
  Open: the real cook is grouped later with the stage 3 exit check; the pull request that runs it
  ticks this task and 3.2, then archives this change.
