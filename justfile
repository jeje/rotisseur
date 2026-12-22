set shell := ["bash", "-euo", "pipefail", "-c"]

# The Android SDK: ANDROID_HOME, else Android Studio's once its licences are accepted, else
# Homebrew's (android-commandlinetools).
export ANDROID_HOME := env("ANDROID_HOME", if path_exists(home_directory() / "Library/Android/sdk/licenses/android-sdk-license") == "true" { home_directory() / "Library/Android/sdk" } else { "/opt/homebrew/share/android-commandlinetools" })

# The NDK that the Android build names.
android_ndk := `sed -nE 's/^android-ndk = "(.*)"$/\1/p' android/gradle/libs.versions.toml`

# The theme's screenshot tests. Text renders a little differently on each system, and the reference
# images are recorded on Linux, in CI: there they are verified, and a difference fails. Elsewhere
# they are only compared, into android/ui/build/outputs/roborazzi, without failing.
ui_screenshots := if os() == "linux" { ":ui:verifyRoborazziDebug" } else { ":ui:compareRoborazziDebug" }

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

# CI runs it in two jobs: `repository` runs `repository-check`, and `android` runs
# `android-check`, on pull requests only when they change its inputs (.github/workflows/ci.yml).
# Repository quality gate: every check.
check: repository-check android-check

# Every check but the Android build: what the CI's `repository` job runs.
repository-check: hygiene typos lint-md check-links check-editorconfig lint-actions lint-shell spec-validate secrets core-test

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
check-links:
    lychee --no-progress --offline --include-fragments --exclude-path '^\./\.(agents|claude)/' .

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

# Shared core: formatting, lints, tests on every fixture, documentation, the licences and sources
# of its dependencies (core/deny.toml), and a build without the standard library, as the ESPHome
# gateway needs (Rust pinned in core/rust-toolchain.toml, rules in docs/RUST.md).
[working-directory('core')]
core-test:
    cargo fmt --check
    cargo clippy --locked --all-targets -- -D warnings
    cargo test --locked
    RUSTDOCFLAGS="-D warnings" cargo doc --locked --no-deps
    cargo fetch --locked
    cargo deny --locked --offline check licenses bans sources
    cargo build --locked --release --target riscv32imc-unknown-none-elf -p rotisseur-core

# Android build: the core's Kotlin bindings, generated from the host library and tested on a JDK
# against the probe fixtures (docs/decisions/0004-core-bindings.md); the pairing and monitoring
# logic over them, tested on a JDK too; the theme, its screenshot tests and lint; then the app, with the core built
# for Android by cargo-ndk: its build, unit tests and lint. JDK pinned in mise.toml, Gradle through
# its wrapper. The pinned Rust is installed first: Gradle builds the core for the host and for
# Android at once, and two rustup installs of one toolchain at once collide.
[working-directory('android')]
android-check: android-ndk rust-toolchain
    ./gradlew --warning-mode fail :core:test :pairing:test :monitoring:test {{ ui_screenshots }} :ui:lintDebug :app:assembleDebug :app:testDebugUnitTest :app:lintDebug

# Make the screenshots that a CI run rendered the new reference images. When a change alters the
# theme's look, CI fails and keeps what it rendered as the run's `ui-screenshots` artifact: look at
# the images, run this with the run's id (it needs the GitHub CLI), and commit
# android/ui/src/test/screenshots.
ui-references run_id:
    #!/usr/bin/env bash
    set -euo pipefail
    work=$(mktemp -d)
    trap 'rm -rf "$work"' EXIT
    gh run download "{{ run_id }}" --name ui-screenshots --dir "$work"
    mkdir -p android/ui/src/test/screenshots
    count=0
    while IFS= read -r -d '' actual; do
        name=$(basename "$actual" _actual.png)
        cp "$actual" "android/ui/src/test/screenshots/$name.png"
        count=$((count + 1))
    done < <(find "$work" -name '*_actual.png' -print0)
    echo "$count reference images updated in android/ui/src/test/screenshots."

# Install the Rust that core/rust-toolchain.toml pins, with its targets, unless it is there.
[working-directory('core')]
rust-toolchain:
    rustup toolchain install --no-self-update

# Install the NDK that the Android build names into the Android SDK, unless it is there.
android-ndk:
    @[[ -d "$ANDROID_HOME/ndk/{{ android_ndk }}" ]] || "$(command -v sdkmanager || echo "$ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager")" --sdk_root="$ANDROID_HOME" --install "ndk;{{ android_ndk }}"
