# Roadmap

What is left to build, and the checks that wait for a real cook or a gesture. What Rotisseur
already does is in the README's [What it does](../README.md#what-it-does); how each piece was
decided is in the archived changes under [`openspec/changes/archive/`](../openspec/changes/archive/)
and in [`decisions/`](decisions/). Rotisseur is built in stages, each closed by an exit check.
Dates are not promised.

## Principles

- **One app for every supported probe.** A probe is supported by adding a driver, never a new app.
- **One protocol description per probe.** The layout of every frame lives once, under `probes/`,
  next to real recorded frames that every decoder is tested against.
- **Decode once per path.** In direct Bluetooth mode the app decodes; in gateway mode the gateway
  decodes, and every client receives values, not frames.
- **Read-only by default.** A driver writes to a probe only when the probe requires it and the
  write is documented ([`PROTOCOL.md` § 5](PROTOCOL.md#5-safety-rules-for-any-experiment)).
- **No personal data in the repository**: no home, person, network, device serial or schedule.

## Architecture

```mermaid
flowchart LR
  probe["Probe and charger"]
  app["Android app<br/>direct mode: decodes"]
  watch["Wear OS watch<br/>values from the phone"]
  gw["ESP32 gateway<br/>ESPHome component: decodes"]
  ha["Home Assistant"]
  mqtt["MQTT broker"]
  sse["HTTP event stream<br/>/events"]
  clients["Android app, macOS app<br/>gateway mode: values only"]

  probe -- "Bluetooth LE" --> app
  probe -- "Bluetooth LE" --> gw
  app -- "Wear OS Data Layer" --> watch
  gw -- "native API" --> ha
  gw --> mqtt
  gw --> sse
  mqtt --> clients
  sse --> clients
```

A Thermomix Sensor charger accepts two Bluetooth clients. With a TM7 connected, only one slot is
left: either one phone in direct mode, or the gateway for everyone. The watch never opens a link
of its own: it shows what the phone relays.

## Where things stand

- ✅ **Stages 0 to 2**: the probe's protocol ([`PROTOCOL.md`](PROTOCOL.md) 0.2), the repository's
  foundation ([decision 0001](decisions/0001-repository-practices.md)) and the core library, in
  Rust ([decision 0002](decisions/0002-core-technology.md)).
- 🚧 **Stage 3, the Android app in direct mode**: built; what its exit check still needs waits for
  the next real cook.
- 🚧 **The Wear OS companion**, a bonus outside the stages: built; a whole cook on a watch waits
  for the next real cook.
- 🚧 **Stage 4, the gateway**: Home Assistant, the package and the event stream built, waiting for
  a board and a real cook; MQTT and the app's gateway mode to build.
- 🚧 **Stage 5, a second probe**: the ThermoPro TP904 decoded in the core, with documented writes
  in the driver contract; the app, the ESPHome platform and the estimator to build.
- 🔜 **Stage 6**, macOS.
- 🚧 **Stage 7, publication**: the repository is public; the rest is to do.

## Stage 3 — Android app v1, direct mode

Exit check: a complete real cook followed on a physical phone, with the notification and the
alerts. The brioche, on 2026-12-27 ([log][brioche-cook]), passed it for the release, following
in the background and the Live Update ([`add-android-release`][release] 2.2,
[`add-android-background-following`][following] 3.2, [`enrich-android-live-update`][live-update]
3.3). The duck, on 2026-12-31 ([log][duck-cook]), was followed on a watch too, but it ended
before its target and the watch was not read at its end. Left: the phone's alerts on the watch,
"Got it" and a swipe there reaching the phone ([`add-android-cook-notifications`][notifications]
3.2, [on the watch](#at-the-next-real-cook-on-the-watch)), and the phone's
[pending checks](#at-the-next-real-cook-on-the-phone).

## Stage 4 — Gateway

An ESPHome external component, `rotisseur`, that links the Rust core through its C interface, in
five steps, each its own OpenSpec change. Built: 4a, Home Assistant
([`add-esphome-home-assistant`][home-assistant]), and 4b, the package imported from a release tag
([`add-esphome-package`][package]); their exit checks wait on a board
([Pending checks](#pending-checks)).

### 4c — MQTT (`add-esphome-mqtt`)

- The same values on ESPHome's MQTT state topics.

### 4d — Event stream (`add-esphome-event-stream`)

- ✅ The same values on the web server's event stream, `/events`, which the device turns on with
  its own password; the package leaves it off.
- ✅ Thirteen entities, each a raw value: six more than step 4a's, the estimate before smoothing,
  the elapsed cooking time, the probe's battery, the probe's and the link's signals, and the
  driver. Their names are held in the core, the contract a client reads back.
- ✅ Several probes on one gateway, each on an ESPHome sub-device of its own, under the standard
  names.
- Exit check: a board updated to the release that brings the six entities, its free memory
  measured with the Bluetooth proxy and the web server on, and a real cook followed on its event
  stream ([Pending checks](#pending-checks)).

### 4e — App gateway mode (`add-android-gateway-mode`)

- The app reads an MQTT source or the ESPHome event stream, found on the local network.
- ✅ The core half of the event-stream source, with step 4d: the probe monitor reads a gateway's
  event stream through the relay, into the same snapshot, link state and cook events as frames
  give.
- Exit check: one ESP32 board serves Home Assistant, an MQTT client and the app at the same time
  during a real cook, with its free memory measured.

## Pending checks

A field check, such as a real cook or a gesture on the probe months later, is never a task of an
OpenSpec change: it is listed here with a link to the change it checks, and does not hold back
that change's archive ([`WORKFLOW.md`](WORKFLOW.md#openspec)). Changes archived before that rule
with tasks still open have those tasks here too, as does a fix that changes no spec. Once a check
passes, its evidence goes to a research log, its task, when it has one, is ticked in the archived
`tasks.md`, and it leaves this list. What the real cooks have shown so far is in their logs: the
[brioche][brioche-cook] and the [duck][duck-cook].

### At the next real cook, on the phone

Read by adb from the release build, the frame log enabled before the probe leaves its charger
([`DIAGNOSTICS.md`](DIAGNOSTICS.md#raw-frame-log)), the moments noted as T+m:ss.

- [ ] **Started by taking the probe out, app closed**:
  [`add-android-background-following`][following] 2.5. On the brioche, following started with the
  app closed, but Bluetooth had just restarted.
- [ ] **Phone locked for 30 minutes**: [`add-android-background-following`][following] 2.2. The
  automatic lock was off on both cooks.
- [ ] **The Live Update during a cook**: [`enrich-android-live-update`][live-update] 2.1 and 3.1,
  [`refine-android-live-update-text`][live-update-text],
  [`color-android-live-update-bar`][color-bar] and [`add-android-app-logo`][app-logo]: the
  promotion; the bar in the accent moving with real values, the logo riding it at the core and the
  bull's-eye at its end; the chip in the status bar; the screen locked; the probe's name in the
  header with two cooks; the logo as the small icon of the ongoing notification and of each alert,
  in both themes. Its text was seen on the brioche; the rest, with a simulated cook only.
- [ ] **The other alerts**: [`add-android-cook-notifications`][notifications] 3.3, the items of
  [#24][pr-24] not seen yet: the refused promotion, E7, the taps on E6, E7 and E8, the restart
  after "Got it", and the probe gestures 2 to 5.
- [ ] **The cool-down**: [`follow-cook-cool-down`][cool-down]: the notification titled "Cooling",
  the core falling with the peak, silently; the "Cooling" chip; no probe-lost alert; following
  ending 2 hours after the cook, or once the probe is docked; the `cook_ended` channel at the
  default importance, vibrating and silent.
- [ ] **Status frames whole, no incomplete data**: the MTU fix, [#34][pr-34], and
  [`surface-link-errors`][link-errors]: the MTU granted, the out-of-reach mark once the probe
  leaves the charger's reach, and the cook screen without the "Incomplete data" chip.
- [ ] **The TM7 switched off**: [`PROTOCOL.md`](PROTOCOL.md) § 4.7 and § 6 question 12, and
  [`follow-cook-cool-down`][cool-down]: the state the charger sends just after the TM7 switches
  off in the middle of a cook, and at its restart; after a cook, when the TM7 switches off, and
  whether the link still brings the core as it cools. On the duck, the charger kept the link with
  the TM7 off.
- [ ] **Raw frames of a real cook**: [`add-frame-log`][frame-log]: the capture read for the
  states, the remaining-time field and the charger's battery, and a fixture candidate made from it
  for the maintainer's review. It answers the
  [protocol follow-ups](#protocol-follow-ups-any-time) that need frames.

### At the next real cook, on the watch

The watch app installed from a release's APK over wireless debugging
([`RELEASE.md`](RELEASE.md#on-a-watch)), after the maintainer's go-ahead for adb to the watch.
On the duck, a debug build showed the start of the cook: the cook screen, the tile and the flame
on the watch face.

- [ ] **The bridged alerts**: [`add-android-cook-notifications`][notifications] 3.2 and 3.3,
  [`follow-cook-cool-down`][cool-down] and [`add-wear-os-companion`][wear-companion]: at the cook's
  end, one vibration and the E8 card, and none more when E8 is updated; E6 and E8 swiped away on
  one side gone from the other; "Got it" on the watch silencing E6 on the phone; each alert once;
  the Live Update absent from the watch. Note that the watch is connected at the cook's end, so
  that a missing card is not taken for a fault.
- [ ] **The watch app through a whole cook**: [`add-wear-os-companion`][wear-companion]:
  - it installs from the release's APK and opens from the watch's app list;
  - opened before the cook, it shows "No cook under way", then the cook within 30 seconds of the
    probe leaving its charger;
  - the time left follows the phone's, the end time reads in the watch's 12 or 24 hour clock, and
    the ongoing activity's status turns to the minutes left;
  - the ring fills as the core climbs, and reads at a glance on the wrist;
  - the cool-down, then "No cook under way" and the logo gone from the watch face;
  - "Phone out of reach", dimmed on the cook screen and the tile, 2 minutes after the phone leaves,
    and the values back when it returns;
  - the tile, added from the watch's list, opens the cook screen;
  - with two probes: a page each under its probe's short label, turned by the crown only;
    "13 min · Thermomix (2)" read whole in the system UI's list of ongoing activities, or where
    it cuts; with one at rest ahead of one cooking, the logo and the tile show the one cooking;
  - the complication, set aside by the maintainer for now: on the duck it was not seen on the watch
    face, which may offer no slot to another app.

### The maintainer's gestures, no cook needed

- [ ] **Type scale unfolded and from across the kitchen**:
  [`reduce-android-type-scale`][type-scale]: the cook screen on the unfolded phone, and the
  readout read from about 1.8 m, fed a simulated cook.

### On the gateway

Each after the maintainer's go-ahead for an update over the air; the board's own configuration is
flashed back afterwards.

- [ ] **Step 4a exit check**: [`add-esphome-home-assistant`][home-assistant] 5.2: a real cook
  monitored in Home Assistant through a Bluetooth proxy updated over the air, its free memory
  measured before and during the cook. Two trials without a cook passed.
- [ ] **Step 4b exit check**: [`add-esphome-package`][package]: a Bluetooth proxy imports the
  package from a release tag, `esphome-1` or later, keeps its proxy and shows the probe's seven
  entities in Home Assistant; an ESP32-C3 or C6 the same way, once one is at hand.
- [ ] **Step 4d exit check**: [`add-esphome-event-stream`][event-stream], with step 4a's real
  cook: a Bluetooth proxy imports the package from the first release tag after `esphome-3`, with
  the `web_server` block and its password, keeps its proxy and shows the thirteen entities in Home
  Assistant, its free memory measured with the proxy and the web server on, before and during the
  cook; a client on the local network follows the cook on `/events`, the same values as Home
  Assistant's. Seen so far: compiled for the ESP32 with the web server, 48 KB more, 34 % of its app
  partition and 41.8 % of its static RAM left free.
- [ ] **Incomplete data on the gateway**: [`surface-link-errors`][link-errors]: the
  `incomplete_data` entity reads `none` in Home Assistant.
- [ ] **Frames logged during a cook**: [`add-gateway-frame-log`][gateway-frame-log], with the
  package from `esphome-2` or later: `rotisseur_dump_frames: true`, and the log read with
  `esphome logs` from before the probe leaves its charger until the cook ends
  ([`esphome/README.md`](../esphome/README.md#frame-log)), the TM7's time left noted a few times
  as T+m:ss; then a fixture candidate for the maintainer's review.

## Stage 5 — Second probe

- ✅ Documented writes in the driver contract (`add-driver-writes`): a driver writes only bytes
  its probe's README documents, audited in the tests; read-only stays the rule for any other
  probe. The Android client carries out no write yet.
- ✅ The ThermoPro TP904's driver in the core (`add-thermopro-tp904-driver`), written from its
  recordings in a clean room: its login, its two probes, a refused login reported as such.
- The TP904 in the app: its icon and screens, among them the refused login (task 5.5). Until
  then it stays out of the app's scan, by the maintainer's choice (D-131).
- `measured_by_probe` removed, in an OpenSpec change of its own: every channel of both drivers is
  measured by the probe since the food and oven air kinds went (D-144, D-214). The change removes
  the field, the filter in `LinkTracker::update` and the `probe-model` requirement "Ambient
  measured by the probe".
- The ESPHome platform for the ThermoPro TP90x family.
- Remaining-time estimator in the core for probes that do not compute one.
- Cook progress rules checked against a second source of estimates: set on the Thermomix Sensor's
  estimator alone, they replay its recorded cook and the core estimator's output, and whatever
  depends on the source leaves the shared rules, in an OpenSpec change.
- The core with two drivers: a macro generates `AnyDriver` and `AnySession`, test helpers that
  depend only on the driver contract move to `rotisseur-testkit`, and the `probe-drivers` tests
  run on each probe's own fixtures.
- Exit check: the same app and the same gateway monitor both probes.

## Stage 6 — macOS

Before the Mac app, so that it writes none of them a second time:

- The decisions of the Android `:monitoring` module (cook stage, link view, signal levels, the end
  of monitoring) and the cook notification's logic (what it says, when an alert is raised or
  withdrawn) move into the Rust core, with the duration helpers duplicated in Kotlin.
- The request for a larger ATT MTU moves into the connection script, a `GattOperation::RequestMtu`
  step before the subscriptions ([`PROTOCOL.md`](PROTOCOL.md) § 3), in an OpenSpec change: the
  script is part of the driver contract.
- A Diagnostic screen in the Android app, with "Copy the report", never an address or a serial
  number, and the codes for link failures: a failed read (L1), a failed subscription (L2), a
  refused MTU (M1), a probe forgotten for want of a driver (P1). In an OpenSpec change.

Then:

- Menu bar app with a widget, client of the gateway (values only, no decoding).
- Exit check: a real cook monitored from a Mac out of Bluetooth range.

## Stage 7 — Publication

- `SECURITY.md`, `CONTRIBUTING.md` and a code of conduct.
- CodeRabbit's GitHub App, advisory, never blocking a merge; configured in `.coderabbit.yaml`
  ([`WORKFLOW.md`](WORKFLOW.md#coderabbit)).
- A documentation site; Google Play closed testing.
- Before Google Play, a search of the name and the logo in the trademark registers, INPI and
  TMview: a search only, whose findings go to the maintainer, who decides.
- iOS, left to a contributor with an iPhone: the core is already multiplatform, and the fixtures
  define the expected behaviour.
- A store that refuses non-free dependencies, F-Droid's main repository among them, would need a
  build without the Wearable library of the watch relay. "Nothing for now", the maintainer
  answered; the relay stays in `WatchRelay` alone, so that a build flavour or an optional module
  stays possible.

## Later

### Probe and charger batteries

Kept for after stage 4. Both values arrive, `ProbeBattery` and `M+Battery`, but their scale is a
hypothesis ([`PROTOCOL.md`](PROTOCOL.md) § 4.4, § 6 question 5), so the driver withholds the
battery and the app has no battery tile.

- A measurement campaign: several cooks with the probe out of its charger, then a recharge,
  recorded until the values move, the docked state telling the two phases apart; a research log,
  then `PROTOCOL.md`. The raw frame log records `M+Battery`; the connection script does not
  subscribe to `ProbeBattery`.
- Then an OpenSpec change: the driver declares the battery, and the app and the gateway show both,
  the charger's with a value and a capability of its own.

### Renaming a probe

An OpenSpec change of its own, as the maintainer decided on 2026-12-30: a name the person gives a
probe, "Oven" for instance, shown on the phone and on the watch in place of its label.

### E6 at the cook's end

E6 is withdrawn when the cook ends, on the idea that the dish is out by then
([`UX.md`](UX.md), E6). On the brioche, the cook ended 18 s after the target, the dish still in
the oven ([log][brioche-cook], "App consequences"). To confirm on another cook before deciding
anything.

### Probes brought by other people

Kept for after stage 7: someone who owns an unsupported probe, not necessarily a developer, gives
everything needed to write its driver, without sending personal data.

- A guide to what to record with nRF Connect for Mobile: the advertising packet and the scan
  response apart, the address type, the GATT table, and the notifications during a cook next to
  what the vendor app shows; and what to mask before sending anything.
- A read-only survey command on the Bluetooth bench (`tools/ble-lab`), in the fixture format,
  identifiers masked; a survey mode for an ESP32 running ESPHome; much later, a survey screen in
  the Android app, exporting a masked report.

## Protocol follow-ups (any time)

The ones that need frames are recorded with the app's raw frame log
([`DIAGNOSTICS.md`](DIAGNOSTICS.md#raw-frame-log)).

- A meat cook: states `03`-`05`, resting time.
- Calibration of core and ambient against a reference thermometer with an air probe.
- The probe without its charger.
- What `ChargerTemp` measures ([`PROTOCOL.md`](PROTOCOL.md) § 6, question 7).
- What the Thermomix screen shows once a cook ends (§ 6, question 8).
- Whether the probe or its charger signals a core far past the target (§ 6, question 9), and
  whether a target raised once `06` shows sends the cook back to `02` (question 10), on the bench.
- Where the TM7's early estimate comes from: on the brioche it showed 50 min left, close to the
  truth, 10 minutes before the charger's field held one (§ 6, question 11).
- What sends the charger from `06` back to `00`: 18 s after the target on the brioche, against
  2.5 min on the fish (§ 4.7). Next cook: whether anything is done on the TM7 at the target.
- The remaining-time field during a real cook: on the brioche, the charger's estimate ended at
  least 8 min early ([log][brioche-cook], "Seen and supposed").
- Cooking Center APK, only if a question cannot be answered by captures.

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
[event-stream]: ../openspec/changes/archive/2026-12-29-add-esphome-event-stream/tasks.md
[wear-companion]: ../openspec/changes/archive/2026-12-31-add-wear-os-companion/proposal.md
[brioche-cook]: research/2026-12-27-brioche-cook.md
[duck-cook]: research/2026-12-31-duck-cook.md
[pr-24]: https://github.com/jeje/rotisseur/pull/24
[pr-34]: https://github.com/jeje/rotisseur/pull/34
