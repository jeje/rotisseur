# Design

## Context

A driver's `Session::on_frame` returns a `FrameError` when it cannot decode a frame: `WrongLength`
or `BadChecksum`. The bindings' probe monitor passes it on as `FrameException`, and `CookMonitor`
(`android/monitoring`) drops it. The gateway (`core/rotisseur/src/gateway.rs`) returns it to the
ESPHome component, which writes one warning line to the board's log. Neither keeps a count, so a
rejection that repeats on every frame, as the cut status frames did before the MTU fix, looks the
same as a single one: it does not show at all.

Decision D-164 picked two parts now, and one later: the counts and the threshold in the core,
shared by the app and the gateway (B), shown as an amber chip with a code to copy (A), plus a log
line for adb; the diagnostic screen with its report waits for stage 6 (C).

The gateway lives in a fixed buffer of the C ABI: `ROTISSEUR_GATEWAY_WORDS` = 192 words, 768
bytes. `Gateway` measures 568 bytes on a 64-bit host today, less on the board.

## Goals / Non-Goals

**Goals:**

- One count, one threshold and one code, computed in the core and read the same way by every
  client, without a heap.
- A code a person can read out or paste, that says what failed and on which content, and carries
  nothing personal.
- Tested at the contract boundaries: the driver on cut and damaged fixture frames, the tracker on a
  sequence of results, the bindings and the C ABI on a probe monitor and a gateway.

**Non-Goals:**

- Codes for link failures (L1, L2, M1, P1) and the diagnostic screen: stage 6.
- Any change to what a rejected frame does to the snapshot, the link state or the cook progress.
- Counting on a timer: a problem is a run of rejections, not a rate.

## Decisions

- **Counted per content, not per characteristic.** `FrameContent` (temperatures, cook status, cook
  setup, battery) is a domain enum without a brand, in the driver contract, with a stable English
  name for codes: `temperatures`, `status`, `setup`, `battery`. Rejected: a count per
  characteristic UUID, which would show a UUID in the code; a single count across contents, in
  which the whole temperature frames between cut status frames would reset the run.
- **A required `Driver::frame_content(&self, characteristic) -> Option<FrameContent>`.** Each
  driver names the content of the characteristics it decodes, and `None` for the others, which
  then neither count nor clear. `AnyDriver` forwards it. Rejected: a default method returning
  `None`, which would let a new driver hide every rejection in silence; reading the content from
  the connection script, which has no name for it; a content returned by `on_frame` itself, which
  would change the session's signature and meet pull request 30 in every file it touches. Pull
  request 30 (TP904) must implement the method before it merges; the compiler says so.
- **A heap-free tracker in the domain, `frame_problems::FrameHealth`.** Four runs, one per
  content, each with its count of rejections in a row and its latest error. `record(content,
  result)` counts a rejection and clears the run on an accepted frame; `problem()` gives the
  longest run of three or more, ties going to the order temperatures, status, setup, battery, as
  a `FrameProblem { content, error, rejected_in_a_row }`. Connections do not reset it: a
  reconnection is no proof that frames now arrive whole. The threshold, three, is a constant: one
  rejection can be noise, three in a row are not. Rejected: one tracker per client, which would
  give the app and the gateway two thresholds.
- **The code's text in the core.** `FrameError::code()` gives `F1` (wrong length) or `F2` (bad
  checksum), and `FrameProblem`'s `Display` gives `F1 · status · 122`, the same in every
  language: it is read by the developer, not translated. The latest rejection names the code, so
  a run that changes error shows the current one.
- **Recorded where each client meets the session.** The bindings' `ProbeMonitor::on_frame` records
  the result before it returns the error. The gateway records only past its guard on the
  connection: a frame that arrives while no connection is open, which it accepts and ignores,
  must not clear a run.
- **The bindings.** A record `FrameProblem { code, kind, content, rejected_in_a_row, text }` and
  `ProbeMonitor::frame_problem() -> Option<FrameProblem>`, with `code` `F1`, `kind` an enum
  (`WrongLength`, `BadChecksum`), `content` the `FrameContent` enum, and `text` the core's
  `Display`. The app shows the text as the core writes it.
- **The gateway's entity.** `Entity::IncompleteData`, bit 64, text `F1 · status` or `none`, a
  static C string chosen among the eight combinations. It leaves the count out, so that a cook
  with a lasting problem publishes it once rather than on every frame; `changed_since` compares
  the text. Rejected: the count in the entity, which would write Home Assistant's history on every
  rejected frame. In the C ABI: `ROTISSEUR_CHANGED_INCOMPLETE_DATA` and an `incomplete_data`
  field in `RotisseurEntities`; the component publishes a diagnostic text sensor,
  `incomplete_data`, "Incomplete data".
- **The chip on the cook screen.** An amber chip with the warning icon, "Incomplete data · F1",
  under the state chip, whatever the stage and the link, while the core reports a problem. Amber,
  not red: following goes on. It is a button ("Show details"), which opens a bottom sheet in the
  model of the forget sheet: what arrives wrong, what is missing as a result, the full code, and
  "Copy the code", which puts the core's text on the clipboard. The sheet's consequence sentence
  depends on the content; the text names neither the device's address nor its serial.
- **The log line in the app.** `CookMonitor` takes a callback for each rejected frame, with the
  characteristic, the frame's length, the error and the problem; `GattProbeLink` writes it with
  `Log.w`. `:monitoring` stays without Android. One line per rejected frame: with the MTU fixed,
  they are rare, and adb is where a developer looks.

## Risks / Trade-offs

- [The tracker grows `Gateway` past the C ABI's buffer] → four runs of a count and an error add
  about 130 bytes on a 64-bit host, leaving some 60 bytes of the 768; the ABI's const assertion
  fails the build on any target that overflows, and the error could then shrink to its kind.
- [Pull request 30 fails to compile once rebased] → expected: the required method is the point.
  Its driver names its characteristics then.
- [Overlap with stage 4b's ESPHome package] → this change touches the component's `__init__.py`,
  C++ and README, and two lines of `example.yaml`, which the entity check requires; none of the
  packaging.
- [Overlap with pull request 33 in `values-fr/strings.xml`] → new strings only, added at the end of
  the file's cook screen section; the conflict, if any, is resolved when either merges.
- [A probe whose frames are always rejected floods adb] → one line per frame, in logcat's ring
  buffer; accepted until stage 6's diagnostic screen.
- [New reference screenshots] → rendered by CI on Linux and fetched with `just ui-references`; no
  existing reference changes, since the chip shows only with a problem.

## Open Questions

- The English and French wording of the chip and the sheet, and the consequence sentence for each
  content.
- The copied code in stable English (`status`), the same as the gateway's, rather than in the
  app's language.
- The entity's value without the count (`F1 · status`, `none`).
