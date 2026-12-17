# Tasks

## 1. Protocol facts

These come first: the fixtures and the code follow them (no behaviour change).

- [ ] 1.1 Record in `docs/PROTOCOL.md` § 2 the packet each advertised field travels in and the
  charger's address type (public, fixed), without the address — verify: maintainer review
- [ ] 1.2 Write `docs/research/2026-12-17-advertising.md`: both probes from passive and active
  scans, TP904 packets and address type, no address and no identifier — verify: maintainer review
- [ ] 1.3 Add "advertising packet", "scan response", "passive scan", "driver key" and "saved
  probe" to `CONTEXT.md` — verify: `just check` passes

## 2. Fixtures

- [ ] 2.1 Testkit: advertisement fixtures hold `advertising` and `scan_response`; a test receives
  the advertising packet alone or both merged — verify: testkit tests, including a fixture with an
  unknown field rejected
- [ ] 2.2 Split the Thermomix Sensor advertisement fixtures by packet, following § 2 — verify:
  maintainer review of the fixture diff
- [ ] 2.3 Add `probes/thermopro-tp904/` with a README (no driver yet) and its recorded
  advertisement, no address and no identifier — verify: maintainer review before the commit

## 3. Driver contract

- [ ] 3.1 Discovery filter as rules of conditions (exact local name, advertised service) with one
  evaluator in `rotisseur-driver`; `claims()` leaves the trait and `claimant()` uses the
  evaluator — verify: tests for the `probe-drivers` scenarios "Supported probe found", "Unrelated
  device ignored", "Probe without a driver ignored", "Well-formed filters" and "Advertising
  packet alone"
- [ ] 3.2 Overlap test over every `probes/*/fixtures/advertisement-*.json`, as the advertising
  packet alone and merged — verify: test for the scenario "Every recorded advertisement"
- [ ] 3.3 Driver key in the contract, with the frozen list of keys in the tests; update the
  `rotisseur-driver` row of `docs/ARCHITECTURE.md` — verify: tests for the scenarios "Keys match
  the probe folders" and "Keys are frozen"

## 4. Thermomix Sensor driver

- [ ] 4.1 One rule on the service UUID of § 2, key `thermomix-sensor` — verify: tests for the
  `thermomix-sensor-driver` scenarios "Charger advertising" and "Charger advertising packet alone"

## 5. Integration

- [ ] 5.1 `just core-test` and `just check` pass — verify: CI gate green on the pull request
- [ ] 5.2 Stage 3 exit check: not reachable from the core alone; `add-android-direct-mode` builds
  on this change and owns it — verify: its proposal and tasks name this change as a prerequisite

## Workflow follow-up

- Archive this change before `add-android-direct-mode` and `add-esphome-gateway` start their code.
