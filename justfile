set shell := ["bash", "-euo", "pipefail", "-c"]

# List the recipes.
default:
    @just --list

# Install the pinned tools (mise.toml) and the pinned Rust (core/rust-toolchain.toml, through
# rustup), and enable the git hooks.
setup:
    mise install
    @command -v rustup >/dev/null || { echo "rustup is missing: install it from https://rustup.rs, then run just setup again." >&2; exit 1; }
    cd core && rustup toolchain install --no-self-update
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

# Generated from the host library and tested against the probe fixtures (JDK pinned in mise.toml,
# Gradle through its wrapper, docs/decisions/0004-core-bindings.md).
# Android build: the core's Kotlin bindings, tested on a JDK.
[working-directory('android')]
android-check:
    ./gradlew --warning-mode fail :core:test
