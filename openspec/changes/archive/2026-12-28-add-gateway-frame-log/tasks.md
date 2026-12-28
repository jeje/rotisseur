# Tasks

## 1. The frame log

- [x] 1.1 In the component's frame handler, before the frame goes to the core, a `DEBUG` line
  with the first 8 hex digits of the characteristic's UUID, the length and the bytes in hex,
  through `ESP_LOGD_HEX` and capped at 64 bytes, with no address — verify: `just esphome-check`
  compiles the package for each supported chip
- [x] 1.2 A `dump_frames` key on each probe, off by default, that gates the line, shown in the
  probe's configuration lines; in the package, a `rotisseur_dump_frames` substitution, `false`,
  that feeds it — verify: `just esphome-check` validates a case with the substitution on, whose
  probe shows `dump_frames: true`, and the package's default, which shows `dump_frames: false`
- [x] 1.3 A "Frame log" section in `esphome/README.md`: how to turn the log on from the package
  and from a clone, an example line taken from a recorded frame, the volume and how to read the
  log with the serial port off; the substitution among the package's settings; the package's
  header comments name it, and no longer speak of a private repository — verify:
  `just repository-check` passes, and the substitution line the release rewrites is unchanged

## 2. The cook that uses it

- [x] 2.1 A Pending check in `docs/ROADMAP.md`, linked to this change: what the log captures, the
  protocol follow-ups it serves, what it waits for, how to record it on the day and how it
  becomes a fixture — verify: the Markdown and link checks of `just repository-check` pass

## 3. Checks

- [x] 3.1 `just check` passes — verify: the command exits 0 locally

## Outside this change

- The next real cook monitored by the gateway, with the log recorded: a field check, not a task,
  tracked in the Pending checks of `docs/ROADMAP.md`. It waits for the maintainer's go-ahead for
  the update over the air.

## Workflow follow-up

- Archive the change once every task above is done: in the branch before the merge if they all
  are by then.
