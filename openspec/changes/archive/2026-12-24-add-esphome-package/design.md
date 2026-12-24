# Design

## Context

Stage 4a ([archived change](../2026-12-23-add-esphome-home-assistant/design.md)) left a
component that links the core as a static library which `just esphome-build` writes into the
component's `lib/esp32/`, ignored by git. A device gets the gateway by copying the example's
blocks and building the core itself, for the classic ESP32 only. See proposal.md for why that has
to change.

Facts this design rests on, checked against ESPHome 2026.12.2 and the pinned toolchains:

- ESPHome resolves `packages:` first, then substitutions, then `external_components:`. A package
  can therefore name its component's source through a substitution, and the importing
  configuration's own `substitutions:` override the package's defaults.
- A substitution may hold a mapping: `source: ${rotisseur_component_source}` takes a full source
  (`type: git`, `url`, `ref`, `username`, `password`) as well as the `github://` shorthand or a
  local path. The importing configuration resolves its own `!secret` tags before the merge.
- A remote package can carry `username` and `password`, the `github://` shorthand cannot. The
  repository is private today, so an import needs a token until it turns public.
- Built with `--emit=link,obj=<path>` under the `firmware` profile (LTO, one codegen unit),
  `rotisseur-c` is one ELF object of about 20 KB per target, holding the crate and what it uses
  of `core`. The static archive of the same build weighs 0.9 to 6 MB, since it also carries
  `compiler_builtins`. The object defines only the `rotisseur_gateway_*` functions; it leaves
  `memcpy`, `memset`, `memcmp`, `strlen` and the 64-bit and float helpers to the firmware's
  runtime.
- The crates `rotisseur-c` links are the same for every supported target: `cargo tree` gives one
  list for `riscv32imc-unknown-none-elf` and, through the `esp` toolchain, for the Xtensa targets.
- ESP-IDF's CMake takes the object as a source of the component's library
  (`target_sources(${COMPONENT_LIB} PRIVATE …)`) and links it on all four chips.
- The Android release workflow marks each APK release as the latest one, and the install guide
  sends the phone to the latest release.

## Goals / Non-Goals

**Goals:**

- A device compiles the gateway with ESPHome alone: no Rust, no espup, no clone.
- What a tag holds is what was merged into `main`, plus the builds, and nothing else.
- Every check runs in CI without a board: builds per chip, symbol and licence audits, the
  release tree.

**Non-Goals:**

- Reproducible builds: a rebuild of the same commit may differ by a byte; the published checksums
  vouch for the builds a tag carries, not for a rebuild.
- Signed release commits: the workflow's commits are the bot's, outside any branch.
- Running the release workflow before this change merges: it is written and linted, and its first
  run is the merge's.

## Decisions

### The package holds what every gateway needs, and nothing the device owns

`esphome/rotisseur.yaml` holds the component's source, `esp32_ble.max_connections: 4`,
`esp32_ble_tracker:`, `esphome.min_version` and one `thermomix_sensor` probe with the seven entities
of the example, under the example's names. It holds no `bluetooth_proxy:` and no `debug:`: the
first is the device's own choice, and the second a diagnostic for a cook under watch. Mappings
merge with the device's and the device's values win, so a device with a proxy of more than three
slots sets its own `max_connections`.

Alternative: one package per use (with or without proxy, with debug). Rejected: the variants
differ by blocks the device already writes itself.

### Two substitutions, prefixed

| Substitution | Default on `main` | At a release tag |
| --- | --- | --- |
| `rotisseur_mac_address` | `""` | `""` |
| `rotisseur_component_source` | `github://jeje/rotisseur` | `github://jeje/rotisseur@<tag>` |

Substitutions share one namespace across a configuration, hence the prefix. The address takes the
device's `!secret`; the source takes a mapping with credentials while the repository is private,
or a local path for the checks. No secret appears in the package.

Alternative for the address: the device extends the package's probe with `!extend`. Rejected:
three nested lines and an id to know, against one substitution.

### An empty address is no address

The component's schema maps an empty `mac_address` to an absent one before validating it, so the
package's default monitors the device the core claims, and the rule for several probes keeps
working: an empty address counts as missing there too.

### One relocatable object per Rust target, joined to the component's library

`scripts/build-core-c.sh` emits the LTO object, keeps `rotisseur_*` as its only globals with
`rust-objcopy`, then runs the `nm` audits of 4a on it. The component adds it to its library's
sources, which CMake treats as an external object and archives with the chip's own toolchain.

| Chip (ESPHome variant) | Rust target | Build path under `esphome/components/rotisseur/lib/` |
| --- | --- | --- |
| ESP32 | `xtensa-esp32-none-elf` | `xtensa-esp32-none-elf/rotisseur_c.o` |
| ESP32-S3 | `xtensa-esp32s3-none-elf` | `xtensa-esp32s3-none-elf/rotisseur_c.o` |
| ESP32-C3, ESP32-C6 | `riscv32imc-unknown-none-elf` | `riscv32imc-unknown-none-elf/rotisseur_c.o` |

The C6's cores add atomics to the C3's instruction set; the core uses none, so one RISC-V object
serves both. The licence texts sit next to the builds, as `lib/Rust-crates.txt`.

Alternatives: keep the static archive, which costs up to 6 MB per chip and per tag and carries
helpers the firmware already has; or an archive of the object, which needs an `ar` for ELF that
neither macOS nor the pinned Rust provides.

### Builds live at release tags only

`lib/` stays ignored on `main`. A release commit, made on top of the merge and reachable only from
its tag, adds the builds and sets the package's source to that tag. Importing the package from
`main` or a branch reaches a component without builds, which the component refuses with an error
that names the missing build, the release tags and `just esphome-build`.

Alternatives:

- Builds committed to `main`: binary churn in every pull request, and builds that lag their
  sources between a merge and its rebuild.
- Builds downloaded from the release by the component, checked against a pinned checksum: the
  checksum is known only after the build, so pinning it needs a second commit, and ESPHome offers
  no download step to a component's validation.

### A release workflow beside the APK's

`.github/workflows/release-esphome.yml` follows `release.yml`:

```mermaid
flowchart TD
  merge["Merge into main that changes core/, esphome/,<br/>the build or licence scripts, justfile or mise.toml"] --> build
  build["build job, no secret:<br/>just esphome-build for each target,<br/>SHA256SUMS, Rust-crates.txt"] --> publish
  publish["publish job, contents: write:<br/>check the sums, prepare the release tree,<br/>commit on top of the merge"] --> tag["push the tag esphome-N only"]
  tag --> release["gh release create --verify-tag --latest=false<br/>builds, SHA256SUMS, Rust-crates.txt attached"]
```

- `scripts/esphome-release-tree.sh <tag> <builds>` copies the builds and `Rust-crates.txt` into
  `lib/`, rewrites the package's source line, stages both, then fails unless the tree differs
  from the merge by that line and `lib/` alone. `just esphome-check` runs it on a scratch copy of
  the working tree, so CI tests the release tree on every change.
- `SHA256SUMS` lists each build and `Rust-crates.txt` under its path in `lib/`; the publish job
  checks the downloaded builds against it, then the release tree's `lib/`. It is a release asset,
  not a file of the tag.
- The publish job's checkout keeps no credentials and its git commands run no hooks; the token
  reaches git only in the step that pushes the tag, as an HTTP header.
- The release carries `SHA256SUMS`, `Rust-crates.txt` and one `rotisseur_c-<target>.o` per target,
  with notes that name the merge, the chips and the `ref:` to import.
- The tag is `esphome-<run number>`, the counterpart of the APK's `android-v<version>-<code>`.
- `--latest=false` keeps the APK as the latest release, where the phone looks for it.
- Concurrency `release-esphome`, never cancelled once started, as for the APK.
- A tag pushed with the workflow's token starts no other workflow, so a release cannot loop.

### Licence texts from cargo-about, checked against cargo tree

`esphome/core-licences/about.toml` and `about.hbs` follow the app's, for `rotisseur-c` and every
target (`targets = []`), so that no chip's crate is left out. A shared
`scripts/check-crate-licences.sh <file> <package> <target>...` checks that every crate `cargo
tree` lists for each target appears under its version before a licence text; the APK's check
calls it on the file it extracts.

### Checks per chip, cheap where they can be

`esphome/tests/device.yaml` takes its board from a `board` substitution, which `esphome -s board`
sets. `just esphome-check [chip...]` builds the core for every target, makes a release tree from
a copy of the working tree, then for each chip given, all four by default, compiles the package
from that tree on the stand-in device with a Bluetooth proxy. On the ESP32 it also compiles the
example and validates the `# Expect:` cases with `config --show-secrets`: the probe cases of 4a,
an empty address, the address from secrets, a component without builds, a proxy with more slots
than the package counts, and an ESP32-C2 board, refused. CI runs one leg per chip, each building
every target, since the release tree carries them all.

## Risks / Trade-offs

- [The repository is private: an import needs a token, in the package's and the source's
  credentials] → `esphome/README.md` shows both forms; turning the repository public is the
  maintainer's decision.
- [A RISC-V object built for `imc` warns or fails on the C6's `imac` link] → the C6 links it
  today, and CI compiles the C6 on every change; a separate `riscv32imac` build is the fallback.
- [Four CI legs each cache an ESP-IDF toolchain, and the repository's cache may evict them] →
  the legs share the cache key prefix of 4a, and a cold run fits within the job's timeout.
- [Every gateway change makes a tag] → tags cost a few tens of kilobytes each; a version scheme
  comes with the first release worth naming.
- [The release commit is unsigned and outside `main`] → its tree differs from the signed merge by
  the source line and the builds, which the release tree script checks, and `docs/RELEASE.md`
  says so.

## Migration Plan

A device on 4a's blocks keeps working from a clone: after pulling, `just esphome-build` writes the
builds at their new paths, and the component's error says so until then. After the first release,
the device replaces the example's blocks with the package import from `esphome/README.md`. A bad
release is withdrawn by deleting its GitHub release and tag, a maintainer gate; devices pinned to
an earlier tag are unaffected.
