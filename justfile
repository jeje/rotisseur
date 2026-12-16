set shell := ["bash", "-euo", "pipefail", "-c"]

# List the recipes.
default:
    @just --list

# Install the pinned tools (mise.toml) and enable the git hooks.
setup:
    mise install
    git config core.hooksPath .githooks
    @echo "Hooks enabled. See docs/commit-hygiene.md to add your private denylist."

# Repository quality gate. CI runs exactly this.
check: hygiene typos lint-md check-links check-editorconfig lint-actions lint-shell spec-validate secrets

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
