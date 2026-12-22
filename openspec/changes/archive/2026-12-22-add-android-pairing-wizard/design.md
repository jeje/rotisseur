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
  app feeds it Android's answers and draws its state. The screens hold that state themselves,
  saved across a configuration change, rather than in AndroidX view models: the state is a few
  immutable values, and what Android owns (the scan, the Bluetooth state, the permissions) is
  followed by the screen that shows it. The navigation is Navigation 3, one entry per step, over
  a back stack the app keeps; A5 and A6 start a stack of their own, so that going back after
  pairing ends the wizard instead of returning to the search.
- **First screen.** The app shows the wizard when no probe is saved at start (`firstScreen` in
  `:pairing`), and its current screen otherwise.
- **Waiting scan.** Android drops a scan started as the sixth within 30 s; `ScanStarts` makes such
  a scan wait its turn. "Preparing the search…" shows meanwhile, and the 30 s of `SEARCH_TIMEOUT`
  and the progress bar start with the scan itself. A search that leaves the screen (another app,
  the screen off) stops its scan, and its time starts over when it comes back, rather than end in
  D9 while nobody looks. The bar shows only while that time runs with nothing listed: once a
  probe is listed, or while Android's dialog looks for it, there is no end to show, and an
  indeterminate bar would be the spinner that never ends which `docs/UX.md` rules out.
- **Cancelled dialog.** Cancelling Android's dialog returns to the search with its list and its
  pick, so that Continue is one tap away; Android not finding the picked probe again shows D9.
- **Already saved.** The scan list matches each result against the saved probes by the core's
  address key, and shows a saved one under its saved label, dimmed, without a way to pick it, so
  that D9 does not mislead when it is the only probe in reach: such a probe counts as found, and
  the search goes on rather than end in D9.
- **Signal not measured.** Android reports 127 when the controller could not measure a
  result's signal; the Bluetooth core specification reserves 127 for "not available" in HCI
  advertising reports. 127 is the controllers' convention rather than Android's: NimBLE and
  Bluedroid on the ESP32 report it the same way, and ESPHome passes it on unfiltered. The rule
  therefore lives in the core, as `measured_rssi` in `rotisseur-domain`, which the gateway
  already uses without the standard library: any value outside -127 to 126 dBm is no measure.
  The app's scan hands Android's value on as it is, `:pairing` asks the core when it lists the
  probes, and the scan list then shows no signal line rather than a "Good" one. The follow-up of
  a paired probe applies the same rule in a later change.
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
  reads one card under a matching title. A2 shows while Nearby devices is missing, or while
  notifications are missing and were never refused; refused once, they are not asked again in
  the wizard, as D3 says it on the cook screen. Nearby devices refused shows D2, and D2b once
  Android no longer asks.
- **Battery settings, not Android's request.** Rotisseur is meant for the Play Store, whose
  policy keeps `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` for few apps, so the manifest does not ask
  for it. A6's Allow opens the system's battery-optimisation settings
  (`ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS`, or the app's own page on a phone without that
  list), and its text tells the person to turn the optimisation off for Rotisseur. Back from the
  settings, the app checks `isIgnoringBatteryOptimizations` again: exempt, the wizard ends;
  still optimised, A6 stays, its Not now ending the wizard. Decided by the maintainer.
- **Landscape.** A wizard step on a screen less than 480 dp high draws its large icon and title
  side by side, so that A5's text fits a folded phone on its side.

## Risks / Trade-offs

- [The person forgets the last probe in the app, then restarts it] → the wizard shows again, as
  `add-android-probe-list` decides; the empty list (B1) shows only while the app runs.
- [A5 cuts its body's last line in landscape on a folded phone, seen on the phone checked with
  `add-android-direct-mode`] → the wizard's screens get a landscape screenshot test.
- [A person leaves the battery settings without turning the optimisation off] → A6 stays, with
  its text saying what to change, and Not now ends the wizard.
- [The phone rotates during the search] → the search keeps its step, the probe picked and D9,
  but not what the scan saw: the list empties and fills again from a new scan, and the
  30-second wait starts over. Continue comes back once the new scan sees the probe picked
  again. Accepted as a known limit: no view model holds the scan, as `add-android-probe-list`
  goes without one for the probe list too.
