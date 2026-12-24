# Tasks

## 1. Core builds per chip

- [x] 1.1 `scripts/build-core-c.sh <target> <object>` emits the LTO object of `rotisseur-c`
  under the `firmware` profile, keeps `rotisseur_*` as its only globals, and runs the symbol
  audits on it — verify: the script fails on an object exporting another global or defining a
  memory or arithmetic helper, and passes on the core's
- [x] 1.2 `just esphome-build [target...]` writes each object at its path under the component's
  `lib/`, the three targets by default, the Xtensa ones through Espressif's toolchain — verify:
  `just esphome-build` leaves the three objects, each passing the audits of 1.1

## 2. Component

- [x] 2.1 The component takes the build of the device's chip from the variant table, adds it to
  its sources, and refuses another chip with an error that names the supported ones — verify:
  the example compiles for the classic ESP32, and an ESP32-C2 board is refused by a `# Expect:`
  case
- [x] 2.2 An empty `mac_address` counts as no address, alone and beside other probes — verify:
  `# Expect:` cases for an empty address alone and next to a probe with an address
- [x] 2.3 A component tree without the chip's build is refused with an error that names the
  missing build, the release tags and `just esphome-build` — verify: a `# Expect:` case run on a
  copy of the component without its builds
- [x] 2.4 `esphome/README.md`: the supported chips and their builds, the connection budget per
  chip — verify: `just repository-check`

## 3. Package

- [x] 3.1 `esphome/rotisseur.yaml`: the component's source and the probe's address as prefixed
  substitutions, `esp32_ble.max_connections: 4`, `esp32_ble_tracker:`, the minimum ESPHome
  version, one probe and the seven entities under the example's names — verify: the entity check
  compares the package's names with the README's table, as it does the example's
- [x] 3.2 `esphome/tests/device.yaml` takes its board from a `board` substitution, and
  `just esphome-check <chip>...` compiles the package for each chip on that stand-in device with
  a Bluetooth proxy, its source set to the local component — verify: the package compiles for
  the classic ESP32 and the ESP32-C3
- [x] 3.3 The address cases through the package: set from the device's own `secrets.yaml`, and
  not set — verify: `esphome config` shows the synthetic address in the first case and no
  address in the second
- [x] 3.4 `esphome/README.md`: importing the package from a release tag next to
  `external_components:`, the substitutions, the token a private repository needs, and the
  4a blocks as the way to build from a clone — verify: `just repository-check`, and the README's
  import is the one the check compiles but for its source

## 4. Licence texts

- [x] 4.1 `esphome/core-licences/about.toml` and `about.hbs` for `rotisseur-c`, and
  `just esphome-licences` writing `lib/Rust-crates.txt` — verify: the file lists each crate
  `rotisseur-c` links, with its licence text
- [x] 4.2 `scripts/check-crate-licences.sh <file> <package> <target>...`, and the APK's
  `scripts/check-apk-licences.sh` calling it on the file it extracts — verify: the check passes on
  the generated file, fails on one with a crate removed, and the APK's check still passes on an
  APK whose file is complete

## 5. Release

- [x] 5.1 `scripts/esphome-release-tree.sh <tag> <builds>`: the builds and licence texts into
  `lib/`, the package's source set to the tag, then a check that the tree differs from the merge
  by that line and `lib/` alone — verify: `just esphome-check` runs it on a scratch copy and
  compiles the package from that tree
- [x] 5.2 `.github/workflows/release-esphome.yml`: build without secret, then publish with
  `contents: write`, the tag `esphome-<run number>` pushed alone, the release created with
  `--verify-tag --latest=false`, the builds, `SHA256SUMS` and `Rust-crates.txt` attached —
  verify: actionlint passes in `just repository-check`
- [x] 5.3 `docs/RELEASE.md`: the gateway's releases, their tags, the unsigned release commit and
  how to withdraw a release — verify: `just repository-check`

## 6. CI

- [x] 6.1 The `esphome` job runs one leg per chip, each calling `just esphome-check <chip>`, under
  the CI gate — verify: actionlint passes, and the gate needs every leg

## 7. Roadmap and status

- [x] 7.1 README status table and `docs/ROADMAP.md` step 4b: what is done, the step's exit check
  and the trials on a board among the pending checks, waiting for the maintainer's go-ahead for
  the update over the air — verify: `just repository-check`

## 8. Exit

- [x] 8.1 `just check` passes — verify: CI gate green on the pull request

The step's exit check, a trial on one of the maintainer's Bluetooth proxies from the first release
tag, is a field check rather than a task: it is listed in the Pending checks of `docs/ROADMAP.md`
and does not hold back the archive.
