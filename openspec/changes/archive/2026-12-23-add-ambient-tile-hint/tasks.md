# Tasks

## 1. The probe's property

- [x] 1.1 A fixture test in `core/drivers/thermomix-sensor/tests/fixtures.rs`: every frame of the
  three recordings decoded, no reading with its ambient below its core, and readings with both
  equal in the recording out of the charger's reach — verify: `just core-test` passes, and the
  test fails when its comparison is reversed

## 2. The hint on the cook screen

- [x] 2.1 `WideTile` takes an optional supporting line, drawn under the label and the value across
  the tile, in the caption style and the secondary text colour — verify: the specimen sheet's
  references, which pass no supporting line, are unchanged
- [x] 2.2 The cook screen gives the ambient tile its hint for the Thermomix Sensor's driver key, in
  English and French (`ambient_hint_thermomix_sensor`), and a screenshot test of a cook from
  another probe — verify: the cook screen's screenshots show the hint in both languages and both
  themes, and none on the other probe's
- [x] 2.3 `docs/UX.md`: the hint in the cook screen's zones and rules, and in the English and
  French texts; `docs/ROADMAP.md` stage 3 — verify: `just repository-check` passes

## 3. Integration

- [x] 3.1 The cook screen's new references, rendered by CI and fetched with
  `just ui-references <run id>` once looked at — verify: CI gate green on the pull request
- [x] 3.2 Phone check by adb, on the debug build (`org.rotisseur.debug`): the cook screen with the
  hint under the ambient, a screenshot — verify: the list in the pull request description, each
  item run
- [x] 3.3 `just check` passes — verify: the command exits 0 locally

## Outside this change

- Stage 3 exit check (a complete real cook followed on a physical phone, with the notification
  and alerts): not a task of this change, which neither reaches nor moves it. It is tracked in
  `docs/ROADMAP.md`, stage 3.

## Workflow follow-up

- Archive the change once every task above is done: in the branch before the merge if they all
  are by then, otherwise in the pull request that does the last one.
