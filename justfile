set shell := ["bash", "-euo", "pipefail", "-c"]

# The Android SDK: ANDROID_HOME, else Android Studio's once its licences are accepted, else
# Homebrew's (android-commandlinetools).
export ANDROID_HOME := env("ANDROID_HOME", if path_exists(home_directory() / "Library/Android/sdk/licenses/android-sdk-license") == "true" { home_directory() / "Library/Android/sdk" } else { "/opt/homebrew/share/android-commandlinetools" })

# The NDK that the Android build names.
android_ndk := `sed -nE 's/^android-ndk = "(.*)"$/\1/p' android/gradle/libs.versions.toml`

# The screenshot tests of the theme and of the watch's cook screen. Text renders a little
# differently on each system, and the reference images are recorded on Linux, in CI: there they are
# verified, and a difference fails. Elsewhere they are only compared, into each module's
# build/outputs/roborazzi, without failing.
ui_screenshots := if os() == "linux" { ":ui:verifyRoborazziDebug :wear:verifyRoborazziDebug" } else { ":ui:compareRoborazziDebug :wear:compareRoborazziDebug" }

# List the recipes.
default:
    @just --list

# Install the pinned tools (mise.toml), the pinned Rust (core/rust-toolchain.toml, through rustup)
# and, when an Android SDK is there, the pinned NDK; enable the git hooks.
setup:
    mise install
    @command -v rustup >/dev/null || { echo "rustup is missing: install it from https://rustup.rs, then run just setup again." >&2; exit 1; }
    just rust-toolchain
    @if [[ -f "$ANDROID_HOME/licenses/android-sdk-license" ]]; then just android-ndk; else echo "No Android SDK with accepted licences in $ANDROID_HOME, which android-check needs: install Android Studio, or run brew install --cask android-commandlinetools then sdkmanager --licenses (or set ANDROID_HOME), then run just setup again." >&2; fi
    git config core.hooksPath .githooks
    @echo "Hooks enabled. See docs/commit-hygiene.md to add your private denylist."

# CI runs it in three jobs: `repository` runs `repository-check`, `android` runs `android-check`
# and `esphome` runs `esphome-check` once per chip, the last two on pull requests only when they
# change their inputs (.github/workflows/ci.yml).
# Repository quality gate: every check.
check: repository-check android-check esphome-check

# Every check but the Android build: what the CI's `repository` job runs.
repository-check: hygiene typos lint-md check-links check-editorconfig lint-actions lint-shell spec-validate secrets esphome-entities core-test

# Forbidden paths and personal data in tracked files.
hygiene:
    scripts/check-repository-hygiene.sh

# Personal data in every commit of the history (needs your private denylist to be meaningful).
hygiene-history:
    scripts/check-repository-hygiene.sh --history

# Spell-check the repository.
typos:
    typos

# Lint all Markdown (exclusions in .markdownlint-cli2.jsonc).
lint-md:
    markdownlint-cli2 "**/*.md"

# Check that links between files, and their anchors, resolve. Offline: no network flakiness.
# Android's XML resources hold no links, and lychee warns about each XML file without one.
check-links:
    lychee --no-progress --offline --include-fragments --exclude-path '^\./\.(agents|claude)/' --exclude-path '\.xml$' .

# Verify files obey .editorconfig.
check-editorconfig:
    editorconfig-checker

# Lint GitHub Actions workflows.
lint-actions:
    actionlint

# Lint shell scripts and hooks (tools/ble-lab/poll.sh is zsh, which shellcheck does not support).
lint-shell:
    shellcheck scripts/*.sh .githooks/*

# Validate OpenSpec specs and changes.
spec-validate:
    openspec validate --all --strict --no-interactive

# Scan the committed history for secrets (allowlist in .gitleaks.toml).
secrets:
    gitleaks git --redact --no-banner --config .gitleaks.toml

# The gateway's entities: the README's table against the component's schema and the example's
# names, which Home Assistant dashboards and automations rely on.
esphome-entities:
    python3 scripts/check-esphome-entities.py

# Shared core: formatting, lints, tests on every fixture, documentation, the licences and sources
# of its dependencies (core/deny.toml), the C header against what cbindgen generates, and a build
# without the standard library, as the ESPHome gateway needs, whose C library must export nothing
# but `rotisseur_*` (Rust pinned in core/rust-toolchain.toml, rules in docs/RUST.md).
[working-directory('core')]
core-test:
    cargo fmt --check
    cargo clippy --locked --all-targets -- -D warnings
    cargo test --locked
    RUSTDOCFLAGS="-D warnings" cargo doc --locked --no-deps
    cargo fetch --locked
    cargo deny --locked --offline check licenses bans sources
    cbindgen --quiet --config c/cbindgen.toml --crate rotisseur-c c | diff -u ../esphome/components/rotisseur/rotisseur.h - || { echo "esphome/components/rotisseur/rotisseur.h is stale: run just c-header." >&2; exit 1; }
    cargo build --locked --release --target riscv32imc-unknown-none-elf -p rotisseur-core
    ../scripts/build-core-c.sh riscv32imc-unknown-none-elf

# Regenerate the C header between the core and the ESPHome component (decision 0002).
[working-directory('core')]
c-header:
    cbindgen --quiet --config c/cbindgen.toml --crate rotisseur-c --output ../esphome/components/rotisseur/rotisseur.h c

# Write the fixture of a gateway's event stream again, from the recorded cook (core/uniffi/tests/).
# The core's tests compare it byte for byte; a fixture changes only with the maintainer's review.
[working-directory('core')]
gateway-stream-fixture:
    ROTISSEUR_WRITE_FIXTURES=1 cargo test --quiet --locked -p rotisseur-uniffi --test event_stream fixture_of_a_gateway_with_two_probes

# The Rust for the Xtensa chips (ESP32, ESP32-S3), which espup installs as the `esp` toolchain.
esp_toolchain := "1.100.0.0"

# The Rust targets the ESPHome component links, one per chip family (esphome/components/rotisseur).
esphome_targets := "xtensa-esp32-none-elf xtensa-esp32s3-none-elf riscv32imc-unknown-none-elf"

# Install the Rust for the Xtensa chips, unless it is there. One toolchain covers every Xtensa
# target; espup's `--targets esp32` only picks the GCC it installs, which the core's build never runs.
esp-toolchain:
    @rustc +esp -V 2>/dev/null | grep -qF '({{ esp_toolchain }})' && [[ -f "$HOME/export-esp.sh" ]] || espup install --targets esp32 --toolchain-version {{ esp_toolchain }}

# Build the core for the given Rust targets (default: all of them) into the ESPHome component,
# where its configuration links them: one audited object per target (scripts/build-core-c.sh).
[working-directory('core')]
esphome-build *targets:
    #!/usr/bin/env bash
    set -euo pipefail
    targets=({{ if targets == "" { esphome_targets } else { targets } }})
    for target in "${targets[@]}"; do
        output=../esphome/components/rotisseur/lib/$target/rotisseur_c.o
        case $target in
            xtensa-*)
                "{{ just_executable() }}" --justfile ../justfile esp-toolchain
                (source "$HOME/export-esp.sh" && CARGO_PREFIX=+esp CARGO_EXTRA=-Zbuild-std=core ../scripts/build-core-c.sh "$target" "$output") ;;
            *) ../scripts/build-core-c.sh "$target" "$output" ;;
        esac
    done

# The licence texts of the crates the core's builds link, next to the builds, checked against
# what `cargo tree` lists for every target (decision 0003).
[working-directory('core')]
esphome-licences:
    cargo fetch --locked
    cargo about generate --frozen --fail --config ../esphome/core-licences/about.toml --manifest-path c/Cargo.toml --output-file ../esphome/components/rotisseur/lib/Rust-crates.txt ../esphome/core-licences/about.hbs
    NOTICE_NAME=esphome/components/rotisseur/lib/Rust-crates.txt ../scripts/check-crate-licences.sh ../esphome/components/rotisseur/lib/Rust-crates.txt rotisseur-c all

# Check the gateway for the given chips (default: esp32 esp32s3 esp32c3 esp32c6): the package
# compiled from a release tree for each chip; on the ESP32, the example compiled and the
# configuration cases validated (scripts/check-esphome.sh).
esphome-check *chips: esphome-build esphome-licences
    scripts/check-esphome.sh {{ chips }}

# Android build: the core's Kotlin bindings, generated from the host library and tested on a JDK
# against the probe fixtures (docs/decisions/0004-core-bindings.md); the pairing and monitoring
# logic over them, tested on a JDK too; the theme, its screenshot tests and lint; then the app, with
# the core built for Android by cargo-ndk: its build, unit tests and lint, and the licence texts of
# the crates the core links, checked in the APK; the watch companion: its store and cook screen
# tested on Robolectric, its screenshots, build and lint, and the licence texts of Google Play
# services, checked in both APKs. JDK pinned in mise.toml, Gradle through its wrapper. The pinned
# Rust is installed first: Gradle builds the core for the host and for Android at once, and two
# rustup installs of one toolchain at once collide.
[working-directory('android')]
android-check: android-ndk rust-toolchain
    ./gradlew --warning-mode fail :core:test :pairing:test :monitoring:test :watch-message:test {{ ui_screenshots }} :ui:lintDebug :app:assembleDebug :app:testDebugUnitTest :app:lintDebug :wear:assembleDebug :wear:lintDebug
    ../scripts/check-apk-licences.sh app/build/outputs/apk/debug/app-debug.apk
    ../scripts/check-play-services-licences.sh wear/build/outputs/apk/debug/wear-debug.apk

# The release APKs, the phone's and the watch's, as the release workflow builds them with its run
# number (docs/RELEASE.md): the phone's version code is `release_number` plus the base in
# android/gradle.properties, the watch's that plus its offset. Always unsigned: apksigner signs them
# apart, without the build ever reading the key.
[working-directory('android')]
android-release release_number: android-ndk rust-toolchain
    ./gradlew --warning-mode fail -Protisseur.releaseNumber={{ release_number }} :app:assembleRelease :wear:assembleRelease
    ../scripts/check-apk-licences.sh app/build/outputs/apk/release/app-release-unsigned.apk
    ../scripts/check-play-services-licences.sh wear/build/outputs/apk/release/wear-release-unsigned.apk

# Make the screenshots that a CI run rendered the new reference images. When a change alters the
# look of the theme or of the watch's cook screen, CI fails and keeps what it rendered as the run's
# `ui-screenshots` and `wear-screenshots` artifacts: look at the images, run this with the run's id
# (it needs the GitHub CLI), and commit android/ui/src/test/screenshots and
# android/wear/src/test/screenshots.
ui-references run_id:
    #!/usr/bin/env bash
    set -euo pipefail
    work=$(mktemp -d)
    trap 'rm -rf "$work"' EXIT
    # A pattern puts each artifact in a folder of its name: <module>-screenshots.
    gh run download "{{ run_id }}" --pattern '*-screenshots' --dir "$work"
    count=0
    while IFS= read -r -d '' actual; do
        module=${actual#"$work"/}
        module=${module%%-screenshots/*}
        name=$(basename "$actual" _actual.png)
        mkdir -p "android/$module/src/test/screenshots"
        cp "$actual" "android/$module/src/test/screenshots/$name.png"
        count=$((count + 1))
    done < <(find "$work" -name '*_actual.png' -print0)
    echo "$count reference images updated in android/{ui,wear}/src/test/screenshots."

# Install the Rust that core/rust-toolchain.toml pins, with its targets, unless it is there.
[working-directory('core')]
rust-toolchain:
    rustup toolchain install --no-self-update

# Install the NDK that the Android build names into the Android SDK, unless it is there.
android-ndk:
    @[[ -d "$ANDROID_HOME/ndk/{{ android_ndk }}" ]] || "$(command -v sdkmanager || echo "$ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager")" --sdk_root="$ANDROID_HOME" --install "ndk;{{ android_ndk }}"
