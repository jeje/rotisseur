# AGENTS.md

Canonical instructions for coding agents working on Rotisseur. `CLAUDE.md` only points here.

## What this is

Rotisseur follows wireless cooking probes, starting with the Thermomix® Sensor, from one Android
app, an ESPHome gateway and later a macOS menu bar app. The probe protocol was reverse-engineered
read-only; [`docs/PROTOCOL.md`](docs/PROTOCOL.md) holds what is established and what is not.

## Stack and paths

| Path | Contents | Status |
| --- | --- | --- |
| `docs/` | Protocol, research logs, roadmap, decisions, workflow | active |
| `openspec/` | What Rotisseur must do: specs, and changes under review | active |
| `probes/` | Golden fixtures that every decoder is tested against, one folder per probe | active |
| `core/` | Shared core in Rust: model, driver contract, drivers, cook progress | active |
| `tools/ble-lab/` | Mac bench: read-only Bluetooth agent driven over JSON (Python, Swift) | active |
| `android/` | Gradle build: the core's Kotlin bindings, tested on a JDK, and the Android app | stage 3 |
| `esphome/`, `macos/` | Gateway component, Mac app | roadmap stages 4-6 |

Tool versions are pinned in `mise.toml`; `just setup` installs them and enables the git hooks.
Rust is pinned in `core/rust-toolchain.toml`, which rustup reads; `just setup` installs it through
rustup, and stops with a hint when rustup is missing. The JDK is pinned in `mise.toml` too; Gradle
comes through `android/gradlew`, whose wrapper checks the distribution against its checksum.
The Android SDK comes from Android Studio or Homebrew's `android-commandlinetools`, found through
`ANDROID_HOME` or their default places; `just setup` installs into it the NDK that
`android/gradle/libs.versions.toml` names, and mise brings cargo-ndk, which builds the core for it.

## Hard rules

1. **No personal data, ever**: no home, person, network address, device serial or identifier,
   schedule or inventory of someone's devices. Raw captures stay outside the repository. A
   fixture enters `probes/` only after the maintainer has reviewed it. Unsure: do not commit, ask.
2. **Read-only towards probes.** Never write to a probe characteristic outside a documented
   driver, never bond. See [`docs/PROTOCOL.md` § 5](docs/PROTOCOL.md#5-safety-rules-for-any-experiment).
3. **Clean room.** No vendor SDK, proprietary documentation or decompiled code (Vorwerk, Apption
   Labs or any other vendor). Community projects may be read for identifiers and formats; code is
   reused only under a compatible licence, with attribution in `NOTICE`.
4. **English** for everything in the repository: code, comments, docs, file names, commits. The
   one exception is the app's translated strings: `values-fr/strings.xml` under `android/`, and
   the French strings that `docs/UX.md` specifies.
5. **Behaviour changes go through OpenSpec**: a change under `openspec/changes/`, reviewed before
   any code, and archived only once all its tasks are done, even after its pull request merges
   ([`docs/WORKFLOW.md`](docs/WORKFLOW.md#openspec)). A field check, such as a real cook or a
   gesture on the probe months later, is never one of its tasks: it goes to the Pending checks of
   [`docs/ROADMAP.md`](docs/ROADMAP.md#pending-checks), linked to its change, and does not hold
   back the archive. Fixes, docs and CI go straight to a pull request. A pull request that ships
   or changes a feature of the README's status table updates its row, as it does
   `docs/ROADMAP.md`.
6. **One branch and one pull request per change** into `main`, Conventional Commits, squash merge.
7. **Human gates**: merge to `main`, force-push or history rewrite, tags and releases, repository
   visibility, anything touching a secret. Stop and ask.

## Before you edit

- Read the documents the "read when" table points to for your topic.
- Behaviour change: find or propose the OpenSpec change first (`openspec list`).
- Before writing a type, a format or an algorithm by hand, look for an established crate
  ([`docs/RUST.md`](docs/RUST.md)).
- Before adding a crate to `core/`, read "Crates: module first" in
  [`docs/ARCHITECTURE.md`](docs/ARCHITECTURE.md): new code goes into a module unless it brings a
  boundary that Cargo or the architecture test checks.
- Protocol claim: say whether it is established or a hypothesis, with its evidence.

## Read when

| You are about to… | Read |
| --- | --- |
| Name anything (code, spec, doc) | `CONTEXT.md` |
| Decode, display or document a probe value | `docs/PROTOCOL.md`, then `docs/research/` for evidence |
| Pick what to work on next | `docs/ROADMAP.md` |
| Question a technical choice | `docs/decisions/` |
| Change the core | `docs/ARCHITECTURE.md` |
| Write or review Rust code | `docs/RUST.md` |
| Change what Rotisseur does | `openspec/specs/`, `openspec/changes/` |
| Commit anything | `docs/commit-hygiene.md` |
| Split work between agents | `docs/WORKFLOW.md` |
| Read or add a problem code, such as F1 | `docs/PROBLEM-CODES.md` |
| Read the app's logs over adb, or record a cook's raw frames | `docs/DIAGNOSTICS.md` |
| Use the Bluetooth bench | `tools/ble-lab/README.md` |
| Publish the app, or touch its signing or licences | `docs/RELEASE.md` |

## Tests

- Test at contract boundaries: a decoder against recorded frames in `probes/*/fixtures/`, a
  display rule against a deterministic clock. No sleeps, no tests of private helpers or call order.
- A test that flakes twice is quarantined the same day, with an issue.

## Verify

```bash
just check              # every check below
just repository-check   # hygiene, typos, Markdown, links, EditorConfig, workflows, shell,
                        # OpenSpec, secrets, and the core
just core-test          # the core alone: format, lints, tests on every fixture, docs, dependency
                        # licences and sources, build without std
just android-check      # the core's Kotlin bindings, tested on a JDK; the theme, its screenshot
                        # tests and lint; the app, with the core built for Android: its build,
                        # unit tests and lint; the watch app: its tests, screenshots and lint
just esphome-check      # the gateway: the core built for every chip, its licences, the package
                        # compiled for each chip from a release tree, the example and its cases
just ui-references <id> # make the screenshots a CI run rendered the reference images of the
                        # theme and of the watch app
```

CI runs the same `just check` in three jobs: `repository` runs `just repository-check`, `android`
runs `just android-check` and `esphome` runs `just esphome-check`, one leg per chip. On pull
requests, the last two run only when they change what they build: `core/`, `probes/`, `android/`
or `esphome/` and `scripts/`, `mise.toml`, the `justfile` or the workflow. Its single required
check is **CI gate**, which needs all three.
