# Tasks

Implemented in this pull request: the bench trial (1.1), the write of documented bytes in the
driver contract (2.1), with CI green (3.1). The boxes left empty are not code missing here: the
pointer from `docs/PROTOCOL.md` waits for the TP904's protocol section and the maintainer's
review (1.2); the write by the Android client is another change, the app's TP904 screens
(2.2, D-131); the stage 5 exit check needs the next changes (3.2).

This change is archived once every task below is done, and before `add-thermopro-tp904-driver`:
both modify `core-bindings`, each a different requirement, and that change's login is the write
this one brings into `probe-drivers` › Read-only connection.

## 1. Bench trial

- [x] 1.1 Trial (a), a replayed login, then (b), a constant login, each followed by the five
  documented commands, from the Mac bench with no other client — verify: a research log gives each
  login's answer, the readings and how long the link held, with no captured login and no address
- [ ] 1.2 The documented frames, with the trial's outcome, in `probes/thermopro-tp904/README.md`
  and a pointer from `docs/PROTOCOL.md` — verify: maintainer review
  *2026-12-23: the login, its answers and the replay after a power cycle are in the README's
  "Login" section; the pointer from `docs/PROTOCOL.md` waits for the TP904's protocol section
  (`add-thermopro-tp904-driver` 1.5).*

## 2. Contract

- [x] 2.1 A write of documented bytes in `GattOperation`, and the connection script audit against
  each probe's documented frames — verify: `probe-drivers` › Connection script audit and
  Read-only probe
- [ ] 2.2 The write through the bindings, carried out by the Android client like a read — verify:
  `core-bindings` › Operations a client can be asked to perform, and `just android-check`
  *2026-12-23: left for the app's TP904 screens (`add-thermopro-tp904-driver` › 5.5), by the
  maintainer's choice (D-131). Until then the app leaves out of its scan every driver whose
  connection script writes, and ends a connection asked for a write.*

## 3. Integration

- [x] 3.1 `just check` passes — verify: CI gate green on the pull request
  *2026-12-23: CI gate green on [#30](https://github.com/jeje/rotisseur/pull/30).*
- [ ] 3.2 Stage 5 exit check, "the same app and the same gateway follow both probes": not met by
  this change alone — verify: the pull request names the changes still needed
