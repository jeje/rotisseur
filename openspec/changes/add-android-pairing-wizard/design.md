# Design

## Context

`add-android-direct-mode` holds the pieces: the app's own scan with the drivers' discovery
filters, Android's dialog for the picked probe alone, saved probes in DataStore, the permissions
without location, and the listing rules in the core (probe labels, scan signal level). This
change puts screens on them, one decision per screen, as `docs/UX.md` draws them.

## Goals / Non-Goals

**Goals:**

- A first probe paired from a fresh install without help, in English or French.
- Every way out of the wizard leads somewhere: a refused permission, Bluetooth off, nothing in
  reach, Android's dialog cancelled.

**Non-Goals:**

- The list of saved probes, and what it shows of each (`add-android-probe-list`).
- A second probe from the list of saved probes: the wizard runs from the temporary button until
  that list lands.

## Decisions

- **Wizard state in `:pairing`.** The steps and their transitions (welcome, permissions, scan,
  dialog, paired, battery hint, and the error states) are a state machine tested on the JDK; the
  app's view models feed it Android's answers and draw its state. The navigation is Compose
  Navigation, one destination per screen.
- **First screen.** The app shows the wizard when no probe is saved at start (`firstScreen` in
  `:pairing`), and its current screen otherwise.
- **Waiting scan.** Android drops a scan started as the sixth within 30 s; `ScanStarts` makes such
  a scan wait its turn. "Preparing the search…" shows meanwhile, and the 30 s of `SEARCH_TIMEOUT`
  and the progress bar start with the scan itself.
- **Already saved.** The scan list matches each result against the saved probes by the core's
  address key, and shows a saved one under its saved label, dimmed, without a way to pick it, so
  that D9 does not mislead when it is the only probe in reach.
- **Continue disabled.** `PrimaryButton` gains a disabled state, drawn from the theme's tokens,
  with its own screenshot tests.
- **Probe illustrations.** One line drawing per driver key, and a generic probe for a key without
  one. Drawn by hand as SVG in Lucide's style (24 px grid, 1.8 stroke, round caps and joins), with
  no logo, brand or generated image. They live in `:ui`, turned into Compose vectors like the
  icons, and are recorded in its `PROVENANCE.md`. A1 shows them.
- **Battery hint.** A6 shows only when Android still reports the app as battery-optimised. On the
  phone checked with `add-android-direct-mode`, the association already exempts the app; A6
  remains a safety net for phones that behave otherwise.
- **Permissions screen.** A2's title follows the number of cards it shows, and a permission the
  phone already grants hides its card, so that Android 12, which has no notification permission,
  reads one card under a matching title.

## Risks / Trade-offs

- [The person forgets the last probe in the app, then restarts it] → the wizard shows again, as
  `add-android-probe-list` decides; the empty list (B1) shows only while the app runs.
- [A5 cuts its body's last line in landscape on a folded phone, seen on the phone checked with
  `add-android-direct-mode`] → the wizard's screens get a landscape screenshot test.
