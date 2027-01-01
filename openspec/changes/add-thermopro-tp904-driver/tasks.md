# Tasks

Implemented in this pull request: the model without the food and oven air kinds (2.1, 2.2), the
driver behind `AnyDriver` and through the bindings (3.2, 3.4), the refused login, the frame
contents and the characteristic names (3.6 to 3.8), with CI green (4.1). The boxes left empty are
not code to write: the captures need the maintainer's gestures on the probe (1.1 to 1.4, and a
review of the logs of 1.1 and 1.2); the protocol section (1.5) and the names (3.5) wait for the
maintainer's review; the driver's crate (3.1), written and decoding, waits for the frames of 1.3,
and its silence threshold (3.3) for the recording of 1.4; the stage 5 exit check (4.2) needs the
next changes of section 5.

Captures need the maintainer's TP904 and the Mac bench (`tools/ble-lab/README.md`); raw captures
stay outside the repository. The list follows
`docs/research/2026-12-23-thermopro-tp90x-sources.md`, "Captures to make on the TP904".

This change is archived once every task below is done, after `add-driver-writes`: both modify
`core-bindings`, each a different requirement, and the login on connection is the write that
change brings into `probe-drivers` › Read-only connection.

## 1. Captures

- [ ] 1.1 GATT table of the TP904 from the bench, read-only — verify: a research log lists its
  services, characteristics and properties, with no serial or identifier, reviewed by the
  maintainer
- [ ] 1.2 Silent subscription: every notifying characteristic subscribed, nothing written, 2
  minutes with both probes plugged in — verify: the research log says whether readings arrive.
  **Gate**: if none arrive, stop here; the handshake waits for the maintainer's decision and a
  change that brings a documented write into the driver contract, then resume at 1.3
  *2026-12-23: gate reached, no reading without a write and the link ends after about 29 s
  ([log](../../../docs/research/2026-12-23-tp904-silent-subscription.md)); 1.1 and 1.2 wait for
  the maintainer's review. Same day: the vendor app's exchange could not be observed from the
  phone, whose HCI log holds no ATT; the write stays unknown.*
- [ ] 1.3 Readings with no probe, one, then two plugged in; each probe in iced, then boiling
  water, against a reference thermometer; display in °C, then °F — verify: reviewed frame
  fixtures under `probes/thermopro-tp904/fixtures/`, each with its expected values
- [ ] 1.4 Cadence over 15 minutes at a steady temperature, battery with fresh and worn cells, the
  end of the link (switched off, out of reach), and whether a second client can connect — verify:
  the research log's findings, and a frame file recorded within reach
- [ ] 1.5 The TP904's protocol section in `probes/thermopro-tp904/README.md`, each fact with its
  status and evidence, and a pointer from `docs/PROTOCOL.md` — verify: maintainer review

## 2. Model

- [x] 2.1 Probe 2 as the ambient channel, and the food channel kind removed from
  `rotisseur-domain` and the bindings — verify: the `probe-model` scenarios of this change, and
  the Thermomix Sensor's capabilities unchanged
  *2026-12-23: decided by the maintainer (D-144): core inside the food, ambient around it.*
- [x] 2.2 The oven air channel kind removed from `rotisseur-domain` and the bindings, until a
  device measures the oven air — verify: `probe-model` › Readings as typed channels
  *2026-12-28: decided by the maintainer in review (D-214): no driver produced it, no client read
  it.*

## 3. Driver

- [ ] 3.1 `core/drivers/thermopro-tp904/`, depending on `rotisseur-domain` only, following the
  README's protocol section — verify: every `thermopro-tp904-driver` scenario against the
  fixtures of 1.3, and `probe-drivers` › Damaged frames rejected if the frames carry a checksum
  *2026-12-23: the crate decodes the temperature frame, tested against the login trial's
  recording (both probes plugged in, °C) and its key frames; frames cut at their checksum are
  checked in every fixture, so that no left-over byte of the login enters the repository. The
  scenarios with one or no probe plugged in use that frame with a slot emptied, until 1.3
  records them. The connection script subscribes, then writes the login documented in the probe's
  README, once (requirement "Login on connection"): the maintainer chose a constant, provided it
  held after the TP904 was switched off and on, which the replay of the same day established
  ([log](../../../docs/research/2026-12-23-tp904-login-trial.md#replay-after-a-power-cycle)).*
- [x] 3.2 The driver behind `AnyDriver` and `AnySession` and in `DRIVERS`; `thermopro-tp904` in
  `KEYS`; a probe folder without a driver for `probe_without_a_driver_ignored` — verify: the
  `probe-drivers` tests, the TP904's advertisement now claimed by its driver alone
  *2026-12-23: no recorded probe is left without a driver, and none can be recorded without new
  hardware: `probe_without_a_driver_ignored` now checks each recorded probe against the other
  drivers, as a probe whose driver is absent, and still checks every driver on any probe folder
  that has none. `corrupted_frame` damages a frame of each driver's own probe.*
- [ ] 3.3 The silence threshold from the frame file of 1.4 — verify: `probe-drivers` › Silence
  threshold on every recorded frame file
  *2026-12-23: 25 s for now, above the 18 s gap of the login trial's recording; 1.4 settles it.*
- [x] 3.4 The TP904 through the bindings: the core's Kotlin tests open a session from its scan and
  decode a fixture frame — verify: `just android-check`
  *2026-12-23: `ThermoproTp904Test` finds the driver from the advertising packet alone, decodes
  every key frame of `expected.json` in a session it opened, and checks the connection script:
  subscribe, then the login, whose length byte and checksum it checks too.*
- [ ] 3.5 `CONTEXT.md` names the TP904's unit, and `docs/ARCHITECTURE.md` lists the crate —
  verify: maintainer review
  *2026-12-23: "base unit", never "unit" alone, which names °C or °F; a session connects to a
  charger or a base unit. `ARCHITECTURE.md` lists the crate, and "Adding a probe" follows what
  this change did: the reworked `probe_without_a_driver_ignored`, the characteristic tables of the
  tests, the Kotlin test. Awaiting the maintainer's review.*

- [x] 3.6 A refused login reported as such: the snapshot's `login_refused`, the disconnection
  `LoginRefused` and the link state `LoginRefused`, in the core and the bindings — verify:
  `thermopro-tp904-driver` › Login refused, `link-state` › Login refused, `core-bindings` ›
  Disconnection reported as the core does, `just core-test`, `just android-check`
  *2026-12-23: decided by the maintainer (D-123). No fixture holds a refusal: the tests feed the
  answer the README documents, `01 02 0F 26 38`. That `0F` means a refusal stays a hypothesis.
  The text the app shows, D13 in `docs/UX.md`, was chosen by the maintainer (D-127), with no
  Try again. The app's TP904 screens are out of this change: its strings, and the link view
  that shows them, wait for 5.5. 2026-12-28, after the maintainer's review: the `link-state`
  scenarios of a refused login go through the TP904's driver, fed that answer, instead of a
  hand-made snapshot. 2027-01-02, rebased on the gateway's event stream (#52): the relay reads the
  gateway's `login_refused` link state back as the link state login refused, `gateway-relay` ›
  Login refused through the gateway.*
- [x] 3.7 Frame contents for the TP904: REPLY carries temperatures, COMMAND, only written to,
  has none — verify: `probe-drivers` › Frame contents named, on the TP904's recordings
  *2026-12-24: decided in review: the requirement, from `surface-link-errors`, now covers
  only the characteristics the connection script reads or subscribes to. REPLY also carries the
  answers to commands, in frames of the same format: a cut or damaged login answer counts with the
  temperatures. `tests/frame_problems.rs` feeds the login trial's temperature frames cut or
  damaged.*
- [x] 3.8 The TP904's characteristics named for the frame log: `fff1` and `fff2`, as its README
  names them — verify: `probe-drivers` › Characteristic names, on the TP904 too
  *2026-12-28: added on the rebase onto `add-frame-log` (#47), whose requirement covers every
  driver in `DRIVERS`.*

## 4. Integration

- [x] 4.1 `just check` passes — verify: CI gate green on the pull request
  *2026-12-23: CI gate green on [#30](https://github.com/jeje/rotisseur/pull/30).*
- [ ] 4.2 Stage 5 exit check, "the same app and the same gateway follow both probes": not met by
  this change alone — verify: the pull request names the changes still needed

## 5. Next changes (outside this change)

Not tasks of this change, which is archived without them: each gets its own proposal, and keeps
its number here because other files point to it.

- 5.1 `add-driver-writes`, only if 1.2 finds the TP904 silent: a documented write in the driver
  contract and in `probe-drivers` › Read-only connection; open beside this change
  ([roadmap][stage-5]: "Documented writes in the driver contract")
- 5.2 Drivers generated by a macro: `AnyDriver`, `AnySession` and `DRIVERS` from one list, the
  contract-only test helpers moved to `rotisseur-testkit`, the `probe-drivers` tests run on each
  probe's own fixtures ([roadmap][stage-5]: "The core with two drivers")
- 5.3 A remaining-time estimator in the core for probes that compute none, then the cook progress
  rules checked against it with the Thermomix Sensor's recorded cook ([roadmap][stage-5]:
  "Remaining-time estimator" and "Cook progress rules checked against a second source")
- 5.4 The ESPHome platform for the TP90x family, after `add-esphome-gateway` ([roadmap][stage-5]:
  "The ESPHome platform for the ThermoPro TP90x family")
- 5.5 The app: the TP904's icon, chosen by the maintainer, and its screens, among them D13, the
  refused login, in `strings.xml` and `values-fr/strings.xml` ([roadmap][stage-5]: "The TP904 in
  the app")
  *2026-12-23: until then the TP904 stays out of the app's scan, by the maintainer's choice
  (D-131). The app offers only the drivers whose connection script writes nothing (`appDrivers`
  in `android/pairing`), since it carries out no write yet (`add-driver-writes` › 2.2).*

[stage-5]: ../../../docs/ROADMAP.md#stage-5--second-probe
