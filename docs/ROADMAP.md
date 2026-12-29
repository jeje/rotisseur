# Roadmap

Rotisseur is built in stages. Each stage ends with an exit check that must pass before the next
one starts. Dates are not promised.

## Principles

- **One app for every supported probe.** A probe is supported by adding a driver, never a new app.
- **One protocol description per probe.** The layout of every frame lives once, in
  machine-readable form under `probes/`, next to real recorded frames (golden fixtures). Every
  decoder in the project is checked against the same fixtures.
- **Decode once per path.** In direct Bluetooth mode the app decodes. In gateway mode the gateway
  decodes and every client receives values, not frames.
- **Read-only by default.** A driver writes to a probe only when the probe requires it and the
  write is documented (see `docs/PROTOCOL.md`, safety rules).
- **No personal data in the repository**: no home, person, network, device serial or schedule.

## Architecture

```mermaid
flowchart LR
  probe["Probe and charger"]
  app["Android app<br/>direct mode: decodes"]
  gw["ESP32 gateway<br/>ESPHome component: decodes"]
  ha["Home Assistant"]
  mqtt["MQTT broker"]
  sse["HTTP event stream<br/>/events"]
  clients["Android app, macOS app<br/>gateway mode: values only"]

  probe -- "Bluetooth LE" --> app
  probe -- "Bluetooth LE" --> gw
  gw -- "native API" --> ha
  gw --> mqtt
  gw --> sse
  mqtt --> clients
  sse --> clients
```

A Thermomix Sensor charger accepts two Bluetooth clients. With a TM7 connected, only one slot is
left: either one phone in direct mode, or the gateway for everyone.

## Repository layout

| Path | Contents |
| --- | --- |
| `probes/` | Golden fixtures that every decoder is tested against, one folder per probe |
| `core/` | Shared core: brand-free model, drivers, sources, estimator |
| `android/` | The Android app |
| `esphome/components/rotisseur/` | Generic ESPHome gateway component |
| `macos/` | Menu bar app and widget |
| `tools/` | Reverse-engineering bench |
| `docs/` | Protocol, research logs, roadmap, UX, release |

One repository: the app, the gateway and the docs share the same specs and fixtures, and
ESPHome loads `esphome/components/` from a git repository natively
(`external_components: source: github://<owner>/rotisseur@<tag>`).

## Stage 0 — Protocol discovery ✅

- Thermomix Sensor read protocol: core, ambient, signal, CRC.
- Coexistence with a TM7, target, cook state, remaining time computed by the charger.
- Exit check met: [`PROTOCOL.md`](PROTOCOL.md) version 0.2, two research logs.

## Stage 1 — Repository foundation ✅

Practices and their origin: [`decisions/0001-repository-practices.md`](decisions/0001-repository-practices.md).

- Git repository with its Apache-2.0 license file, private until it went public on 2026-12-24.
- `AGENTS.md` as the canonical instruction file, `CLAUDE.md` as a pointer only. Hard rules: no
  probe writes outside documented drivers, no personal data, captures never committed.
- `justfile` for every task: `just check` now, `just core-test` and `just android-check` with
  their stages. Tool versions pinned in `mise.toml`.
- OpenSpec: `openspec/` initialised, one change per upcoming stage (2, 3, 4) holding the decisions
  taken so far as requirements with scenarios; `openspec validate --all --strict` in `just check`.
- Conventional Commits, one branch and one pull request per change, pull request and issue templates.
- CI on every pull request: gitleaks, typos, markdownlint, link check, EditorConfig, actionlint,
  shellcheck, OpenSpec validation. A pre-commit hook runs gitleaks and the hygiene check, with a
  private personal-data denylist kept outside the repository.
- `probes/thermomix-sensor/fixtures/`: anonymized frames extracted from the two recorded sessions.
- Exit check: CI green on `main`; the denylist check passes on the whole history. Met on
  2026-12-16 with the fixtures merged.

## Stage 2 — Core library ✅

- Opens with a short spike that decided the core technology: a **Rust core**, exposed to Kotlin
  through UniFFI and to the ESPHome component as a C library prebuilt per chip family. The other
  option was Kotlin Multiplatform with a generated C++ decoder. See
  [`docs/decisions/0002-core-technology.md`](decisions/0002-core-technology.md).
- Brand-free model: a device has channels (core, ambient, food probe, oven air), an optional cook
  status (state, target, remaining and elapsed time), battery and signal, and declared capabilities.
- Driver interface: discovery filter, connection script, frame decoding, capabilities.
- First driver: Thermomix Sensor (`ProbeTemp`, `EstimatorCookStatus`, `EstimatorCookSetup`,
  signal, CRC check). It withholds the batteries while their scale is a hypothesis: see
  [Later — Probe and charger batteries](#later--probe-and-charger-batteries).
- Display logic: an approximate time while the charger's estimates settle, then a local
  countdown between estimate updates that smooths small corrections.
- Tests at contract boundaries only, driven by the golden fixtures, deterministic clocks.
  An architecture test forbids the shared model from importing any driver.
- Exit check: `just core-test` green on every fixture.

## Stage 3 — Android app v1, direct mode

- ✅ Opened with a read-only measurement of the advertising, from the Mac bench and ESPHome
  Bluetooth proxies ([log](research/2026-12-17-advertising.md)). The charger's address is public
  and fixed, the TP904's random static and fixed, so a client finds a saved probe again by its
  address. `PROTOCOL.md` § 2 records the packet each field travels in, without the address.
- ✅ Driver contract additions for pairing (`add-pairing-contract`): a discovery filter given as
  data, which the Android app also turns into its scan filters.
  The app and the gateway each link the core and ask it, through `claimant()`, which driver a
  device belongs to: the gateway needs no app. It recognises the probe from the
  advertising packet alone, since passive scanners never receive the scan response. Each driver
  has a key that never changes, the name of its folder under `probes/`, under which a saved
  probe survives updates. No identifier is read from the advertisement: both addresses are
  fixed.
- ✅ Link state (`add-link-state`): whether the probe is heard, across connections, and why not
  when it is not: waiting, connected, silent, lost or docked, computed in the core from the times
  the client gives. A docked probe is the end of a cook, never a loss. Opened with a read-only
  measurement of the probe taken out of its charger's reach
  ([log](research/2026-12-18-out-of-reach.md)): the charger keeps the connection open and marks
  its status frames.
- ✅ Cook events (`add-cook-events`): the moments a client alerts on, target reached, probe lost
  and found again, and cook ended with its summary, decided once in the core from the snapshots
  and the link state. The app, and later the gateway, only show them.
- ✅ First-run pairing wizard (`add-android-pairing-wizard`, `add-android-probe-list`): scan
  filtered on supported probes, select, continue; then a list of saved probes. Android Companion
  Device Manager for the system pairing dialog and background start.
- ✅ Foreground service of type `connectedDevice` holding the Bluetooth link
  (`add-android-background-following`).
- ✅ Live Update notification (`add-android-cook-notifications`; Android 16 and later,
  `ProgressStyle`): core against target, remaining time, progress from start to target. Classic
  ongoing notification as a fallback.
- ✅ Live Update marks and colour (`enrich-android-live-update`): the app's thermometer, its logo
  since `add-android-app-logo`, rides the bar at the core and a point marked the target, a
  bull's-eye since `color-android-live-update-bar`; the notification takes the aubergine accent,
  never colorized.
  The classic notification, its details expanded, whenever Android may not promote the app's
  notifications, including when the person has turned live notifications off.
- ✅ Live Update text (`refine-android-live-update-text`): the core on its way to the target,
  "44 °C → 65 °C", and one line, "14 min left · ready around 15:38", with no chronometer nor time
  in the header. The ambient and the elapsed time stay on the cook screen; the probe is named only
  while several cooks are followed.
- ✅ Live Update bar and target (`color-android-live-update-bar`): the bar in the light theme's
  accent, read from its token rather than written in, and the target's bull's-eye, in the `ok`
  green, at the bar's end instead of a point; the estimate's bar, with no end, in the accent too.
  Tried by adb on the maintainer's phone with a simulated cook: it draws the countdown's bar in the
  accent with both icons, and the bar with no end in its own grey.
- ✅ Alerts (`add-android-cook-notifications`): target reached, probe lost, cook ended.
- ✅ The app's logo (`add-android-app-logo`): a flame with a rooster inside, orange on teal, as
  the launcher icon with its themed layer, as the small icon of every notification of a cook, on
  the splash screen, where it lights up once in 0.8 s, and as the Live Update's tracker, in white
  on the aubergine disc. The app leaves the splash screen once the logo is lit and its first
  screen is ready, never holding it for the probe. The README opens with it, drawn from the
  launcher icon in `docs/logo.svg`. Its moments inside the app come in their own pull request.
  Checked on a phone: the launcher icon and the splash screen; the themed icon and the small icon
  in the status bar wait ([Pending checks](#pending-checks)). The notifications' preview, which the
  screenshot tests draw, carries the same flame in its header, in the accent, instead of a
  thermometer (`align-notification-preview-logo`).
- ✅ Light and dark themes following the system setting, one accent colour, a geometric typeface
  and tabular figures for readouts. The ambient value is labelled "ambient (probe)", never
  "oven". Details in `docs/UX.md`.
- ✅ A type scale that holds on a foldable phone (`reduce-android-type-scale`): "Stop following"
  pinned at the bottom of the cook screen, and the signal of both links, phone to charger and
  charger to probe, in its top bar; folded, a probe's name on one line; unfolded, the cook screen's
  tiles whole during a countdown. The system's font size is still followed, up to 200 %. Checked
  on a folded phone; the phone unfolded and the readout read from about 1.8 m wait for the
  maintainer ([Pending checks](#pending-checks)).
- ✅ Ambient hint (`add-ambient-tile-hint`): for the Thermomix Sensor, a line under the ambient
  value says the probe never reports it below the core, so an ambient equal to the core out of
  the charger reads as the probe's rule rather than a fault.
- ✅ Status frames read whole (a fix): the app asks for a larger ATT MTU before its connection
  script. At the default MTU of 23 the 31-byte status frame arrived cut to 20 bytes and the driver
  dropped it, so a phone never had the time left, the elapsed time, the charger-to-probe signal or
  the out-of-reach mark (`docs/PROTOCOL.md` § 3). Checked on a phone with the probe docked; the
  values that move only during a cook wait for it ([Pending checks](#pending-checks)).
- ✅ Incomplete data (`surface-link-errors`): frames of one content that the driver rejects three
  times in a row, cut short or damaged, show as "Incomplete data · F1" under the cook screen's
  state, with a sheet that says what may be missing and a short code to copy; the gateway
  publishes the same text as its `incomplete_data` entity, and the app logs each rejected frame.
  The counts and the threshold live in the core. Codes in [`PROBLEM-CODES.md`](PROBLEM-CODES.md).
  Tested on recorded frames; on a phone and on the gateway it waits for the maintainer
  ([Pending checks](#pending-checks)).
- ✅ Release (`add-android-release`): signed sideload APK attached to a GitHub release after each
  merge that changes the app, with the licence texts of the Rust crates the core links (decision
  0003); Settings shows the version, `0.1.0 (N)`, and the crates' licences. Checked on a phone:
  the second release installed over the first, its paired probe kept ([`RELEASE.md`](RELEASE.md)).
- ✅ Raw frame log (`add-frame-log`): every frame the app receives from a probe, written in hex to
  logcat as one JSON line, with its characteristic, its length and its time since the first
  connection; off until adb raises the log tag, so that the release build keeps the frames of a
  cook. The core writes the lines, so the gateway and the Mac app can write the same ones.
  Commands in [`DIAGNOSTICS.md`](DIAGNOSTICS.md). Checked on a phone by adb, without a cook: the
  log tag raised, then put back to `INFO`, and nothing written under it while off. Its first cook
  waits ([Pending checks](#pending-checks)).
- ✅ Cool-down (`follow-cook-cool-down`): after the cook ends, the app goes on following the core for
  2 hours, until the probe is docked or the person ends following. C7 shows a "Cooling" chip, the
  ongoing notification, titled "Cooling" too, the core and the peak, silently, and no probe-lost
  alert rings meanwhile. E8 is posted apart on its own channel, "Cook ended": dismissible, it
  vibrates once, so that a watch can show it. Tested off the phone; on a phone on 2026-12-28, by adb
  and without a cook, the app's cold start and the release left as it was. A real cool-down, the
  "Cook ended" channel and the watch wait for a real cook ([Pending checks](#pending-checks)).
- Exit check: a complete real cook monitored on a physical phone, with the notification and alerts.
  Seen on a phone so far: pairing, the list, the start from the charger, reconnection, and the
  ongoing notification promoted to a Live Update with its text. Its bar and text during a cook,
  the alerts and a cook with the phone locked wait for it ([Pending checks](#pending-checks)).

## Stage 4 — Gateway

An ESPHome external component `rotisseur`, generic: one platform per probe type, with standard
entity names. It ships in five steps, each its own OpenSpec change and pull request.

- Choosing the charger needs no configuration: each probe-type platform follows the device its
  driver claims, since a home has a single Thermomix Sensor and possibly a probe of another
  type next to it; an optional `mac_address` pins one, and several probes of one type need one
  each. Each probe monitored takes one connection from the board's budget.
- The component links the Rust core through its C interface (decision 0002), one prebuilt object
  per chip: decoding, link state and cook progress stay in Rust, tested against the same fixtures
  as the app, and the C++ side only relays between ESPHome and the core.
- Builds with the ESP-IDF framework.
- Coexistence with `bluetooth_proxy` on the same board, a common setup: `esp32_ble.max_connections`
  is shared between proxy slots and the probe client, so the docs give the budget; the device's
  scan parameters are kept, since Wi-Fi and Bluetooth share one radio, with a short
  `connection_scan_window` when its scan window is long. The examples enable the `debug`
  component's heap sensors.

### 4a — Home Assistant (`add-esphome-home-assistant`)

- ✅ The component and its Thermomix Sensor platform, built locally, for a classic ESP32, with the
  M5Stack Atom Lite as reference board.
- ✅ Output through the ESPHome native API to Home Assistant.
- ✅ One example: the blocks to add to an existing device, next to its Bluetooth proxy.
- ✅ A seventh entity, `incomplete_data`, the same problem code as the app's (stage 3,
  `surface-link-errors`).
- Exit check: a real cook monitored in Home Assistant, with the board's free memory measured
  ([Pending checks](#pending-checks)).

### 4b — Package (`add-esphome-package`)

- ✅ A package that an existing device configuration imports with `packages:` from a release
  tag. Remote packages cannot look up secrets, so the package takes substitutions that the local
  configuration sets from its own `secrets.yaml`.
- ✅ The core prebuilt per chip at each tag `esphome-N`, made by the **Release ESPHome** workflow
  after each merge that changes the gateway ([`RELEASE.md`](RELEASE.md#the-esphome-gateway)): the
  ESP32 and ESP32-S3, and the RISC-V ESP32-C3 and C6, each compiled in CI. The licence texts of
  the crates the firmware links come with the builds (decision 0003).
- Exit check: one of the maintainer's Bluetooth proxies imports the package from the first
  release tag, updated over the air, and shows the probe's entities in Home Assistant
  ([Pending checks](#pending-checks)).

### 4c — MQTT (`add-esphome-mqtt`)

- The same values on ESPHome's MQTT state topics.

### 4d — Event stream (`add-esphome-event-stream`)

- The same values on the web server's event stream.

### 4e — App gateway mode (`add-android-gateway-mode`)

- App gateway mode: MQTT source and ESPHome event-stream source, with discovery on the local network.
- Exit check: one ESP32 board serves Home Assistant, an MQTT client and the app at the same time
  during a real cook, with its free memory measured.

## Pending checks

A change is archived only once all its tasks are done ([`WORKFLOW.md`](WORKFLOW.md#openspec)). A
field check, such as a real cook or a gesture on the probe months later, is never one of those
tasks: it is listed here straight away, with a link to the change it checks, and does not hold back
that change's archive. Some changes below were archived before that rule with tasks still open; they
stay archived, and those tasks are gathered here too. Each check says what it waits for: adb with
the phone on USB, a gesture of the maintainer's on the probe or the phone, or a real cook. Once a
check passes, its evidence is recorded, its task, when it has one, is ticked in the archived
`tasks.md`, and the check leaves this list. A fix that changes no spec lists its phone check here
too.

- [ ] **Probe taken out of its charger, app closed**:
  [`add-android-background-following`][following] 2.5, monitoring started when a probe is taken
  out of its charger, whose `cook-monitoring` scenario "Probe taken out of its charger" is left to
  run on a physical phone. Open: [#23][pr-23] recorded the start from the charger by adb; the run
  with the app closed was grouped with the real cook. Waits for: the maintainer closing the app,
  then taking the probe out of its charger; adb reads the companion-device appearance, the service
  in the foreground and the connection.
  - [x] 2026-12-27, real cook ([log][brioche-cook]): with the app closed, following started on
    its own 27 s after the link came up, the probe out of its charger, and held the link for
    1 h 42 min.
  - [ ] Not seen on 2026-12-27: that taking the probe out started it. Bluetooth restarted about
    15 s before the link came up, for the HCI log, and the order of the gestures was not noted.
- [ ] **Phone locked during a cook**: [`add-android-background-following`][following] 2.2,
  "Foreground service of type `connectedDevice`, the Bluetooth connection with `autoConnect` and
  its background start", whose `cook-monitoring` scenario "Phone locked during a cook" is left to
  run on a physical phone. Open: it needs a cook in progress. Waits for: a real cook, the phone
  locked for 30 minutes, then read by adb.
  - [ ] Not seen on 2026-12-27: the phone's automatic lock was off for the whole cook.
- [ ] **Phone checks of the cook notifications**:
  [`add-android-cook-notifications`][notifications] 3.3, "Phone checks of this change, by adb with
  the phone on USB, with the probe and watch gestures they need", for the items of the list in
  [#24][pr-24] not run yet: 2 Live Update, 3 refused
  promotion, 5 E6, 6 E6 at the end of the cook, 7 E7, 8 taps on E6, E7 and E8, 9 restart after
  "Got it", the probe gestures 2 to 5, and the watch. Open: E6 to E8 and the Live Update's bar
  come only during a cook, and the test phone shows no per-app switch for live notifications; 1,
  4, 10 and the taps on the ongoing notification passed by adb on 2026-12-23. Waits for: a real
  cook, with adb, the maintainer's gestures on the probe and a paired watch.
  - [x] 2026-12-27, real cook ([log][brioche-cook]): 2 the ongoing notification's text; 5 E6 rang
    at the target; 6 E6 withdrawn at the end of the cook, 18 s after the target, the dish still in
    the oven; E8 in place of the ongoing notification; on the watch, E6 shown 5 s after the phone
    and withdrawn from both within 0.1 s.
  - [ ] Not seen on 2026-12-27: 2 the promotion to a Live Update and its bar, 3 the refused
    promotion, 7 E7, 8 the taps on E6, E7 and E8, 9 the restart after "Got it", the probe gestures
    2 to 5, "Got it" on the watch, the Live Update's text on the watch, which the maintainer did
    not report. E8 did not reach the watch: it replaces the ongoing notification, which is not
    bridged. [`follow-cook-cool-down`][cool-down] posts E8 apart, checked below.
- [ ] **Tracker drawable on the phone**: [`enrich-android-live-update`][live-update] 2.1, "The
  tracker drawable, Lucide's thermometer in white on an aubergine disc with a white ring, its
  provenance in `NOTICE`", verified when the drawable renders in the phone check (3.1). Since
  [`add-android-app-logo`][app-logo] the tracker is the logo, its flame white on the same disc, and
  `NOTICE` no longer lists it. Open: lint
  passes and it renders off the phone. On 2026-12-23, `color-android-live-update-bar` saw it by
  adb ride the bar at the core in both themes, with a simulated cook from a local build never
  committed, its disc now read from the accent resource. Waits for: a real cook, the tracker
  moving with the core's real values, the phone locked included.
  - [ ] Not seen on 2026-12-27: the tracker during the real cook.
- [ ] **Live Update during a cook**: [`enrich-android-live-update`][live-update] 3.1, the phone
  check by adb of the Live Update promoted with its tracker, its target icon and the accent, in
  the light and dark themes, with a screenshot. Open: the promotion and the accent passed by adb
  on 2026-12-23 with no cook. The same day, with a simulated cook from a local build never
  committed, `color-android-live-update-bar` saw by adb the bar in the accent, the tracker at the
  core and the target's bull's-eye at the bar's end, in both themes, with screenshots. Waits for:
  a real cook, the bar moving with real values, the phone locked included.
  - [ ] Not seen on 2026-12-27: the promotion, the tracker and the bar during the real cook.
- [ ] **Live Update text during a cook**: [`refine-android-live-update-text`][live-update-text], its
  `cook-notification` scenarios "Countdown shown as an end time", "Chip with the minutes left" and
  "A second cook" on a real cook. The minutes left and the end time move on the card and its chip
  with the app open, in the background and with the screen locked, where the service's timer runs
  without a wake lock; and the probe's name shows in the header with two cooks. Seen so far: the
  text, by adb on 2026-12-23 with a simulated cook. On a phone, the time left behind that text, the
  chip and "About 15 min left" reaches the app only since the MTU fix
  ([#34](https://github.com/jeje/rotisseur/pull/34), "Status frames read whole on a phone" below):
  before it, the status frame arrived cut to 20 bytes and was dropped. The release 0.1.0 (5),
  tagged `android-v0.1.0-5`, carries that fix and this text ([#33][pr-33]), so the check can run
  on it. Waits for: a real cook, the phone locked for part of it and a second probe for the
  header, read by adb, with the bar of the check above.
  - [x] 2026-12-27, real cook ([log][brioche-cook]): the text moved with the real values, from
    "Estimating · cooking for 6 min" to "About 1 h 25 left", then "31 min left · ready around …"
    down to the target.
  - [ ] Not seen on 2026-12-27: the screen locked, the chip, the header with two cooks.
- [ ] **Live Update bar and target during a cook**: [`color-android-live-update-bar`][color-bar]:
  the bar in the accent, the tracker at the core and the bull's-eye at its end, the
  estimate's bar with no end, the phone locked included. Open: its phone checks (3.1) ran by adb
  on 2026-12-23 and 24, with a simulated cook from a local build never committed: the countdown's
  bar in the accent with both icons, in both themes, past an hour, approximate, with two cooks and
  on the locked screen with the test lock-screen activity bar on and off; the estimate's bar, which
  the maintainer's phone draws in its own grey. ❌ Not seen: the status bar's chip, the status bar
  showing icons only. Waits for: a real cook, read by adb: the bar moving with real values, the
  phone locked included, and the chip.
  - [ ] Not seen on 2026-12-27: the bar and the chip during the real cook.
- [ ] **The logo during a cook**: [`add-android-app-logo`][app-logo], its `cook-notification`
  scenario "Core on its way to the target" on a real cook: the logo riding the Live Update's bar
  at the core and moving with its real values, in both themes, on the locked screen included, and
  the logo's flame as the small icon of the ongoing notification and of each alert, in the status
  bar too. Open: the tracker and the small icon were tested off the phone; the launcher icon, its
  themed icon and the splash screen need no cook, and were seen on the phone by adb, the themed
  icon on 2026-12-28, the others at its phone check (3.1) on 2026-12-27. Waits for: a real cook,
  read by adb, with the Live Update checks above.
  - [ ] Not seen on 2026-12-27, phone check (3.1): `ic_notification` in the status bar, in the
    light and dark themes. The test notification was silent, and the system showed the app's icon
    in its place. Waits for: a real cook, its ongoing notification and alerts read by adb.
  - [x] 2026-12-28, by adb on the release app: the themed icon. With the launcher's themed icons
    setting turned on for the check, the launcher drew the monochrome layer, the flame with the
    rooster inside, in the palette's colours in place of the teal icon; with the setting turned
    off again, the icon came back in colour.
  - [ ] Not seen at the real cook of 2026-12-27: the logo on the bar and as the small icon.
- [ ] **Stage 3 exit check**: a complete real cook followed on a physical phone, with the
  notification and the alerts. [`add-android-release`][release] 2.2 owns it, with the released
  APK, and records the cook in `docs/research/`; [`add-android-background-following`][following]
  3.2, [`add-android-cook-notifications`][notifications] 3.2 and
  [`enrich-android-live-update`][live-update] 3.3 each list it too.
  `add-android-cook-notifications` adds what a paired Wear OS watch shows of the alerts and of the
  Live Update: its text, the minutes left and the end time, as the phone posts it again (a
  countdown until `refine-android-live-update-text`, whose check above joins this cook), "Got
  it" on the watch silencing E6 on the phone, an alert dismissed on one side gone from the other.
  Open: it needs a real cook. Waits for: a real cook, with a physical phone and a paired watch.
  - [x] 2026-12-27, real cook ([log][brioche-cook]): a brioche followed from the probe leaving
    its charger to the end of following, 1 h 42 min with no break, on release 0.1.0 (9),
    `android-v0.1.0-9`: the Live Update's text, E6 and E8; on the watch, E6, withdrawn with the
    phone's. Ticked from it: `add-android-release` 2.2, `add-android-background-following` 3.2
    and `enrich-android-live-update` 3.3; `add-android-cook-notifications` 3.2 waits for the
    watch.
  - [ ] Not seen on 2026-12-27: the Live Update's text on the watch, the same as the phone's
    ([`UX.md`](UX.md#ongoing-notification)), which the maintainer did not report; "Got it" on the
    watch, E7, and E8 on the watch, which is not bridged while following goes on. The Live Update
    is an ongoing notification too, which the watch bridge may skip as it skipped E8.
- [ ] **Status frames read whole on a phone**: the MTU fix, which has no OpenSpec change. Open:
  on 2026-12-23, with the probe docked in its open charger, adb read the MTU granted (517 asked,
  247 given), the subscriptions made after it, and the charger-to-probe bar filled for 30 seconds,
  a value that only a whole 31-byte status frame carries; the values that move only during a cook
  were not seen. Waits for: the real cook, read by adb: the state, the target, the time left and
  elapsed, and the out-of-reach mark when the probe leaves the charger's reach.
  - [x] 2026-12-27, real cook ([log][brioche-cook]): 517 asked, no frame rejected in 1 h 42 min;
    the state, the target, the time left and the elapsed time all reached the app.
  - [ ] Not seen on 2026-12-27: the out-of-reach mark; the MTU granted was not noted.
- [ ] **Type scale unfolded and from across the kitchen**:
  [`reduce-android-type-scale`][type-scale], its former task 3.2, moved here when [#36][pr-36]
  archived the change: the person's gestures on a foldable phone: the cook screen with the phone
  unfolded, and the readout read from about 1.8 m. Seen so far: the list, the cook screen and
  Settings on the folded phone's outer screen, by adb in [#29][pr-29]; the renders cover the
  unfolded screen meanwhile, C5 and D3 at 707 × 823 dp. A simulated cook is enough: no real cook is
  needed. Waits for: the maintainer at the phone, unfolding it and reading the readout from about
  1.8 m, with adb on USB and the cook screen fed a simulated cook.
- [ ] **Incomplete data on a phone and on the gateway**: [`surface-link-errors`][link-errors],
  whose `cook-screen` and `gateway-home-assistant` scenarios are tested on recorded frames only.
  Open: the phone was unplugged and the gateway not flashed while it was written. Waits for: adb
  with the phone on USB, `adb logcat -s GattProbeLink` showing no rejected frame and the cook
  screen no chip at the MTU granted; then the gateway, after the maintainer's go-ahead for the
  update over the air, its `incomplete_data` entity reading `none` in Home Assistant.
  - [x] 2026-12-27, real cook ([log][brioche-cook]): `GattProbeLink` logged no rejected frame
    during the whole cook, 517 asked.
  - [ ] Not seen on 2026-12-27: the cook screen read for the chip, and the gateway, not part of
    the cook.
- [ ] **Raw frames of a real cook**: [`add-frame-log`][frame-log], whose capture answers the
  [protocol follow-ups](#protocol-follow-ups-any-time) that need frames. Waits for: a real cook
  followed with the release build, the log enabled by adb before the probe leaves its charger and
  read to a file outside the repository until following ends
  ([`DIAGNOSTICS.md`](DIAGNOSTICS.md#raw-frame-log)); then the capture read for the states, the
  remaining-time field and the charger's battery, and a fixture candidate made from it for the
  maintainer's review.
- [ ] **The cool-down on a real cook**: [`follow-cook-cool-down`][cool-down], its `cook-monitoring`,
  `cook-notification` and `cook-screen` scenarios on a phone: after the cook ends, the ongoing
  notification, titled "Cooling", shows the core falling with the peak, silently; the cook screen
  and the list show the "Cooling" chip; no probe-lost alert rings; and following ends on its own 2
  hours after the cook ended, the notification gone and E8 left, or earlier once the probe is
  docked; the `cook_ended` channel, read by `dumpsys notification`, at the default importance,
  vibrating and silent. Seen so far: the JDK and Robolectric tests, the reference images, and on
  2026-12-28 the app's cold start on a phone, by adb, without a probe followed ([task
  4.1][cool-down]). Waits for: a real cook, read by adb, the probe left out of its charger after the
  cook.
- [ ] **The link once the TM7 switches off**: [`follow-cook-cool-down`][cool-down] and
  [`PROTOCOL.md`](PROTOCOL.md) § 6, question 12: whether the charger closes the link, or keeps
  sending the probe's temperatures, once the TM7 switches off after a cook, and after how long
  the TM7 switches off. Open: on the brioche, the app ended following before the TM7 switched off,
  and when it switched off was not noted. Waits for: a real cook followed through the cool-down,
  the moment the TM7 switches off noted as a time from the cook's end, and the link's state and
  the core's frames read by adb.
- [ ] **E8 on a watch**: [`follow-cook-cool-down`][cool-down], E8 posted apart, dismissible, so
  that a paired Wear OS watch can show it, and [`add-wear-os-companion`][wear-companion], whose
  watch app, of the phone's package, leaves the bridged alerts to the system. Open: on the brioche,
  the watch's companion left out the ongoing notification, which is not dismissible, and E8,
  posted in its place, never reached the watch. Waits for: a real cook, with a paired watch, read
  by adb, for these six checks:
  - [ ] One vibration and the E8 card on the watch at the cook's end.
  - [ ] No second vibration when E8 is updated.
  - [ ] E8 swiped away on the watch leaves the phone too, and the other way round.
  - [ ] E6 and its "Got it" work on the watch.
  - [ ] The Live Update is absent from the watch.
  - [ ] The watch is connected at the cook's end, so that a missing card is not taken for a
    fault.
- [ ] **The watch relay on a phone**: [`add-wear-os-companion`][wear-companion] 1.4, the phone
  app with the watch relay of its first pull request, before any watch has the companion. Open:
  the JDK and unit tests, lint and the debug build passed; on 2026-12-29, on the phone over adb
  with no cook, the debug build's process, started in the background, registered its two Data
  Layer listeners, stayed alive with no crash and wrote no `WatchRelay` line. Then, with the app
  on screen and still no cook, the "Google Play services" row of the licences in Settings opened
  its text, and the process kept the same pid with no crash and no `WatchRelay` line. Waits for:
  a cook, simulated or real: the cook followed as before, the process alive, at most one
  `WatchRelay` line in logcat.
- [ ] **A real cook followed on a watch**: [`add-wear-os-companion`][wear-companion], the watch
  app of its second pull request, whose `watch-companion` scenarios are left to run on a paired
  watch. Open: the store's Robolectric tests and the cook screen's reference images passed; no
  watch has run the app. Waits for: the watch app installed over wireless debugging, from a release
  as [`RELEASE.md`](RELEASE.md#on-a-watch) says, which needs the maintainer's go-ahead for adb to the
  watch, then a real cook, for these checks:
  - [ ] The watch app installs from the release's APK, and opens from the watch's app list.
  - [ ] Opened before the cook, it shows "No cook under way", then the cook within 30 seconds of
    the probe leaving its charger.
  - [ ] The core, the target and the time left follow the phone's, and the end time reads in the
    watch's 12 or 24 hour clock.
  - [ ] The ring fills as the core climbs, and reads at a glance on the wrist.
  - [ ] Several cooks, if two probes are at hand: each under its probe's name, between two
    half-rings.
  - [ ] The cool-down after the cook ends, then "No cook under way" once following ends.
  - [ ] "Phone out of reach", dimmed, 2 minutes after the phone leaves; the values back when it
    returns.
  - [ ] The bridged alerts still reach the watch, each once.
- [ ] **Step 4a exit check**: [`add-esphome-home-assistant`][home-assistant] 5.2, a real cook
  monitored in Home Assistant through an M5Stack Atom Lite Bluetooth proxy updated over the air,
  with its free memory measured before and during the cook, then its own configuration flashed
  back. Open: it needs a real cook; two over-the-air trials without one passed on 2026-12-23,
  each with the probe's values read in Home Assistant. Waits for: a real cook, grouped with the
  Android app's, and the maintainer's go-ahead for the update over the air.
  - [ ] Not seen on 2026-12-27: the gateway was not part of the phone's real cook.

- [ ] **Step 4b exit check**: [`add-esphome-package`][package], its `gateway-package` scenarios
  on a board. The **Release ESPHome** workflow made the first tag, `esphome-1`, on 2026-12-24:
  one of the maintainer's Bluetooth proxies, an ESP32, imports the package from that tag or a
  later one, as `esphome/README.md` shows, is updated over the air, keeps its proxy, and shows the
  probe's seven entities in Home Assistant; then its own configuration is flashed back. A RISC-V
  board, an ESP32-C3 or C6, the same way when one is at hand. Seen so far: the package compiled
  for the ESP32, ESP32-S3, ESP32-C3 and ESP32-C6 from a release tree made locally. Waits for: the
  maintainer's go-ahead for the update over the air; the probe out of its charger for the
  entities' values.
- [ ] **Frames logged by the gateway during a cook**: [`add-gateway-frame-log`][gateway-frame-log],
  its "Frame log" requirement. With `rotisseur_dump_frames: true` in the device's substitutions, the
  gateway logs each frame it receives, at the logger's default level, DEBUG: the characteristic by
  the first 8 digits of its UUID, the length, and the bytes in hex, such as
  `Frame from eebdfbf7, 31 bytes: 00:00:80:02:…`. It receives the four characteristics the driver
  subscribes to, `ProbeTemp`, `EstimatorCookSetup`, `EstimatorCookStatus` and `M+Battery`, which
  carry the protocol follow-ups this log is for: states `03`-`05` and the resting phase, bytes 10-13
  of the time left against the TM7's screen, and bytes 26-27, the batteries, over a long cook
  ([`PROTOCOL.md`](PROTOCOL.md) § 4.2, § 4.7, § 6 questions 1 and 5). Waits for: the next real cook
  monitored by the ESP32, Step 4a's, with the package from `esphome-2` or later and the maintainer's
  go-ahead for the update over the air. On the day: `esphome logs` with the device's configuration
  reads the log over the native API, the serial port being off, from before the probe leaves its
  charger until the cook ends, into a file kept outside the repository; the time left on the TM7's
  screen is noted a few times as T+m:ss, and for a meat cook its profile and resting time.
  Afterwards, the frames become a fixture once the maintainer has reviewed it: clock times turned
  into seconds from the first frame, the bytes in lowercase without colons, each characteristic by
  its name, as in `probes/thermomix-sensor/fixtures/`.

[release]: ../openspec/changes/archive/2026-12-23-add-android-release/tasks.md
[following]: ../openspec/changes/archive/2026-12-22-add-android-background-following/tasks.md
[notifications]: ../openspec/changes/archive/2026-12-23-add-android-cook-notifications/tasks.md
[live-update]: ../openspec/changes/archive/2026-12-23-enrich-android-live-update/tasks.md
[live-update-text]: ../openspec/changes/archive/2026-12-23-refine-android-live-update-text/tasks.md
[color-bar]: ../openspec/changes/archive/2026-12-24-color-android-live-update-bar/tasks.md
[gateway-frame-log]: ../openspec/changes/archive/2026-12-28-add-gateway-frame-log/tasks.md
[app-logo]: ../openspec/changes/archive/2026-12-27-add-android-app-logo/tasks.md
[cool-down]: ../openspec/changes/archive/2026-12-28-follow-cook-cool-down/tasks.md
[home-assistant]: ../openspec/changes/archive/2026-12-23-add-esphome-home-assistant/tasks.md
[type-scale]: ../openspec/changes/archive/2026-12-24-reduce-android-type-scale/tasks.md
[link-errors]: ../openspec/changes/archive/2026-12-24-surface-link-errors/tasks.md
[frame-log]: ../openspec/changes/archive/2026-12-28-add-frame-log/tasks.md
[package]: ../openspec/changes/archive/2026-12-24-add-esphome-package/proposal.md
[brioche-cook]: research/2026-12-27-brioche-cook.md
[wear-companion]: ../openspec/changes/add-wear-os-companion/proposal.md
[pr-23]: https://github.com/jeje/rotisseur/pull/23
[pr-24]: https://github.com/jeje/rotisseur/pull/24
[pr-29]: https://github.com/jeje/rotisseur/pull/29
[pr-33]: https://github.com/jeje/rotisseur/pull/33
[pr-36]: https://github.com/jeje/rotisseur/pull/36

## Stage 5 — Second probe

- Driver and ESPHome platform for the ThermoPro TP90x family (community-documented protocol;
  licences checked before any reuse).
- Remaining-time estimator in the core for probes that do not compute one.
- Cook progress rules checked against a second source of estimates. Their thresholds, smoothing
  time and new-estimate rule were set on the Thermomix Sensor's estimator alone. Replay its
  recorded cook and the core estimator's output through them. Then, in an OpenSpec change, move
  whatever depends on the source out of the shared rules.
- The core with two drivers: a macro generates `AnyDriver` and `AnySession`, test helpers that
  depend only on the driver contract move to `rotisseur-testkit`, and the `probe-drivers` tests
  run on each probe's own fixtures.
- Exit check: the same app and the same gateway monitor both probes.

## Stage 6 — macOS

- Before the Mac app: the decisions of the Android `:monitoring` module (cook stage, link view,
  signal levels, the end of monitoring) move down into the probe monitor of `rotisseur-uniffi`,
  so that the Mac does not write them a second time; the duration helpers duplicated between the
  core and Kotlin go with them.
- Before the Mac app: the cook notification's logic, kept in `:monitoring` by stage 3 (what the
  notification says, and when an alert is raised or withdrawn), moves into the Rust core too, so
  that the Mac shares it.
- Before the Mac app: the request for a larger ATT MTU moves into the connection script, as a
  `GattOperation::RequestMtu` step before the subscriptions, so that every client asks for it
  (`docs/PROTOCOL.md` § 3). Until then the Android app asks for it on its own. Needs an OpenSpec
  change, since the script is part of the driver contract.
- Before the Mac app: a Diagnostic screen in the Android app, with "Copy the report", never an
  address or a serial number. It completes the "Incomplete data" chip of `surface-link-errors`,
  whose short code is all a user copies until then, and brings the codes for link failures: a
  failed read (L1), a failed subscription (L2), a refused MTU (M1), a probe forgotten for want of
  a driver (P1). Needs an OpenSpec change.
- Menu bar app with a widget, client of the gateway (values only, no decoding).
- Exit check: a real cook monitored from a Mac out of Bluetooth range.

## Stage 7 — Publication

- Repository public under Apache-2.0 since 2026-12-24, with its third-party notices in `NOTICE`
  and `main` protected by a ruleset that requires the CI gate. Still to add: `SECURITY.md`,
  `CONTRIBUTING.md`, code of conduct.
- CodeRabbit, advisory, never blocking a merge: it reviews contributors' pull requests on its
  own, the maintainer's on request (`@coderabbitai review`), and its pre-merge checks only warn.
  Configured in `.coderabbit.yaml`, its GitHub App still to install
  ([`WORKFLOW.md`](WORKFLOW.md#coderabbit)).
- Documentation site; Google Play closed testing.
- A search of the name and the logo in the trademark registers, INPI and TMview, before the app
  reaches Google Play. A search only: what it finds goes to the maintainer, who decides.
- iOS left to a contributor with an iPhone: the core is already multiplatform, and the fixtures
  define the expected behaviour.
- Google Play services' Wearable library, which is not free software, is in the phone app since
  [`add-wear-os-companion`][wear-companion], for the watch relay: a store that refuses non-free
  dependencies, F-Droid's main repository among them, would need a build without it. Asked
  whether to plan a build flavour without the relay or an optional module for it, the maintainer
  answered: "Nothing for now." The relay stays in `WatchRelay` alone, so that either stays
  possible.

## Later — Probe and charger batteries

Kept for after stage 4, once the first gateway works: nothing of it goes into stages 3 and 4.
Both values arrive, `ProbeBattery` (2 bytes) and `M+Battery` (3 bytes), but their scale is still
a hypothesis ([`PROTOCOL.md`](PROTOCOL.md) § 4.4, § 6 question 5): 80 % in every capture,
unchanged even after a 30 min cook. The Thermomix Sensor driver withholds the battery for that
reason, so the app has no battery tile (`docs/UX.md`).

- A measurement campaign that settles both scales: several cooks with the probe out of its
  charger, then a recharge, recorded until the values move. The docked state, already
  established (§ 4.5), tells the two phases apart. A research log, then `PROTOCOL.md`. The app's
  raw frame log records `M+Battery` ([`DIAGNOSTICS.md`](DIAGNOSTICS.md#raw-frame-log)); its
  connection script does not subscribe to `ProbeBattery`.
- Once the scales are established, an OpenSpec change: the driver declares the battery, then the
  app and the gateway show both batteries. The model holds the probe's battery only, so the
  charger's needs a value and a capability of its own.

## Later — Wear OS companion

A bonus, first kept for after stage 4: the cook read on a watch, without unlocking the phone. Part of
it comes free with stage 3, from what Wear OS bridges from the phone.

- **Free with stage 3.** The alerts (target reached, probe lost, cook ended) are ordinary
  notifications, which Wear OS bridges to the watch. The ongoing cook notification is not
  bridged, and "cook ended" used to take its place: on the first real cook
  ([log][brioche-cook]), the watch showed "target reached" but not "cook ended", which
  [`follow-cook-cool-down`][cool-down] now posts apart. From Wear OS 7
  a Live Update may be, if the watch maker allows it; it then shows the card's text, the minutes
  left and the end time, refreshed as the phone posts it again, about once a minute.
- **What a Wear OS app adds**: an ongoing activity (an icon on the watch face), a tile, a
  complication and a cook screen, with core, target and remaining time. The phone sends them
  through the Wear OS Data Layer, in direct and gateway mode alike, as values its core already
  computed. The watch never opens its own Bluetooth link: the charger takes two clients, and a
  TM7 holds one.
- **Order.** During stage 3's real cook, note what a watch shows. The first, on 2026-12-27,
  showed the alerts above, and the bridged Live Update falls short: the watch's companion leaves
  out notifications that cannot be dismissed, with "Live Updates bridging: disabled"
  ([log][brioche-cook]), and the ongoing notification and its Live Update cannot be. So the app
  is under way, in [`add-wear-os-companion`][wear-companion], in three pull requests: the phone's
  relay and its messages, then the watch app with its cook screen, then the ongoing activity, the
  tile and the complication.
- **The watch app and its cook screen**, the second pull request: the app `android/wear`, of the
  phone's package, built and signed with it in each release ([`RELEASE.md`](RELEASE.md#on-a-watch)),
  keeps the last message the phone sent and shows each cook in the phone's words, as a dial whose
  ring fills on the way to the target, the dial the maintainer chose among three drafts: the core,
  the target, the time left and the end time, the cool-down, "No cook under way", and "Phone out
  of reach" 2 minutes after the last message ([`UX.md`](UX.md#on-a-paired-watch)). The phone, after
  its process restarts in the middle of a cook, waits 10 seconds for its cooks to come back before
  it sends "nothing followed". Tested off a watch, its screens drawn by Robolectric on a large and
  a small round watch; a watch has not run it yet ([Pending checks](#pending-checks)).

## Later — Following the cool-down

An idea from the first real cook followed on a phone ([log][brioche-cook]). In the maintainer's
words: "It will switch itself off after a while, so there is no way to watch it cool down. We
should make this possible from the app, even if it is optional." Taken up by
[`follow-cook-cool-down`][cool-down] in stage 3: the cool-down followed by default for 2 hours
after the cook ended, with no setting. What the charger sends once the TM7 switches off is still
open ([`PROTOCOL.md`](PROTOCOL.md) § 6, question 12), a [pending check](#pending-checks).

## Later — Probes brought by other people

An idea kept for after stage 7, once both probe families work in the app and the gateway.
Someone who owns an unsupported probe, not necessarily a developer, gives
everything needed to write its driver, without sending personal data.

- A guide to what to record with nRF Connect for Mobile: the advertising packet and the scan
  response apart, from a passive and an active scan; the address type; the GATT table; the
  notifications during a cook, next to what the vendor app shows. It says what to mask before
  sending anything: address, serial number, names.
- A survey command on the Bluetooth bench (`tools/ble-lab`): read-only, output in the fixture
  format, identifiers masked.
- A survey mode for an ESP32 running ESPHome: advertising packets from a passive scan, then the
  GATT table.
- Much later, a survey screen in the Android app, read-only, exporting a masked report.

## Protocol follow-ups (any time)

The ones that need frames are recorded with the app's raw frame log
([`DIAGNOSTICS.md`](DIAGNOSTICS.md#raw-frame-log)), the release build following the cook.

- A meat cook: states `03`-`05`, resting time.
- Calibration of core and ambient against a reference thermometer with an air probe.
- The probe without its charger.
- What `ChargerTemp` measures (`docs/PROTOCOL.md` § 6, question 7), from every new capture.
- What the Thermomix screen shows once a cook ends (`docs/PROTOCOL.md` § 6, question 8).
- Whether the probe or its charger signals a core far past the target (`docs/PROTOCOL.md` § 6,
  question 9), on the bench.
- Whether a target raised once `06` shows sends the cook back to `02` (`docs/PROTOCOL.md` § 6,
  question 10), on the bench.
- Where the TM7's early estimate comes from: on the brioche cook it showed 50 min left, close to
  the truth, 10 minutes before the charger's field held one, while a guided recipe ran
  (`docs/PROTOCOL.md` § 6, question 11).
- What sends the charger from `06` back to `00`: about 18 s after the target on the brioche cook,
  the dish still in the oven, against 2.5 min on the fish (`docs/PROTOCOL.md` § 4.7, § 6
  question 8). Not known: the maintainer does not remember whether the TM7 was touched then.
  Next cook: whether anything is done on the TM7 at the target, then when it switches off.
- What the charger sends once the TM7 switches off, and whether a client still connected keeps
  receiving the core as it cools (`docs/PROTOCOL.md` § 6, question 12).
- The remaining-time field recorded during a real cook: on the brioche, the charger's estimate
  ended at least 8 min early, the app's smoothing adding 2 min at most ([log][brioche-cook],
  "Seen and supposed"); needs a capture of the raw frame log.
- Cooking Center APK, only if a question cannot be answered by captures.

## App follow-ups from the first real cook

Each needs a decision before any OpenSpec change ([log][brioche-cook], "App consequences").

- E6 is withdrawn when the cook ends, on the idea that the dish is out by then (`docs/UX.md`, E6).
  On the brioche, the cook ended 18 s after the target, the dish still in the oven. To confirm on
  another cook before deciding anything.
- E8 did not reach the watch: it replaced the ongoing notification, which is not bridged.
  [`follow-cook-cool-down`][cool-down] posts it apart; the watch waits for a real cook
  ([Pending checks](#pending-checks)).
- Following the cool-down: [`follow-cook-cool-down`][cool-down], see
  [above](#later--following-the-cool-down).
