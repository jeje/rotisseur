# 0001 — Repository practices

**Status:** accepted. Each practice arrives with the roadmap stage that needs it: see "When each
practice arrives" at the end.

**Source:** the public repositories of Erik Sutton's OpenCapture apps (OpenPocketCine,
OpenInstaCine, OpenCine), read on 2026-12-16 at their `main` branch. Rotisseur adopts their
practices where they fit a single Android-first app with an ESPHome component, and skips the rest.

## Adopted

### Hygiene: nothing private ever reaches the repository

| Practice | In Rotisseur |
| --- | --- |
| `docs/commit-hygiene.md`: golden rule "unsure, do not commit", checklist before every commit | yes, extended to personal data: no home, person, network, device serial or schedule |
| `scripts/check-repository-hygiene.sh`: forbidden paths (`captures/`, `.local/`, keys, keystores, `*.pcap`, `*.btsnoop`, `local.properties`…), run on staged files and on the whole tree | yes |
| Pre-commit hook in `.githooks/`, enabled by `just setup` through `core.hooksPath`: hygiene check, forbidden author e-mail pattern, `gitleaks protect --staged` | yes |
| The forbidden e-mail pattern lives in local git config, so the private value itself never leaks | yes, and the same for a **personal-data denylist** (names, identifiers): kept in local git config or `.local/`, never committed |
| `.gitleaks.toml` extending the default rules, with a narrow allowlist | yes |

### One entry point: `just`

- `just setup` installs tools and enables the hooks.
- `just check` is the repository quality gate: hygiene, typos, markdownlint, offline link check
  (lychee), EditorConfig, actionlint, gitleaks.
- One recipe per platform gate: `just core-test`, `just android-check`, later `just esphome-check`.

### Continuous integration

- PR tier on every pull request and every merge to `main`: fast, path-filtered, every job bounded
  by `timeout-minutes`, one required check named **CI gate** (a skipped job counts as passed).
- Actions pinned by commit SHA, read-only default `GITHUB_TOKEN`, no secrets in `pull_request`
  workflows, hosted runners only.
- Dependabot weekly for GitHub Actions, Cargo and Gradle, commit prefixes `ci` and `build`.
- A test that flakes twice is quarantined the same day, with an issue.

### Branches, commits, releases

- No `develop` branch: one branch and one pull request into `main` per change, squash merge,
  linear history, head branch deleted on merge.
- Conventional Commits (`feat:`, `fix:`, `docs:`, `chore:`, `ci:`, `build:`, `test:`).
- `main` protected by a GitHub ruleset: changes through a pull request, squash merge only, no
  force-push or deletion, the CI gate required. No bypass actor: the solo maintainer merges once
  CI is green.
- Version trains as annotated `v*` tags. After each merge that changes the app, a signed sideload
  APK attached to a GitHub release (`sideload-v<versionName>-<n>`), `versionCode` bumped in
  `gradle.properties`. Keystore kept locally under `.local/`, never committed.
- Going public is scripted, as in `scripts/go-public.sh`: confirm the history is safe, verify
  branch protection and Actions policy, require approval for first-time contributors, flip the
  visibility, enable secret scanning, push protection and private vulnerability reporting, verify CI.

### Instructions for coding agents

- `AGENTS.md` is canonical. `CLAUDE.md` (and any other client file) is a pointer only.
- Sections: stack and paths, hard rules, "before you edit", a "read when" table routing each
  topic to its document, how to write tests, verification commands.
- `docs/WORKFLOW.md`: split work only into independent file sets, verify in a fresh context, one
  owner merges. Human gates where a mistake is expensive: merge to `main`, force-push, tags and
  releases, store publication, secrets.
- Tests at contract boundaries, driven by golden data or recorded device output, deterministic
  clocks, no sleeps; no test of private helpers or call order.

### Documentation and community files

- `docs/ARCHITECTURE.md`, `docs/UX.md` (voice, first run, empty and error states),
  `docs/RELEASE.md`, `docs/ci.md`, `CONTEXT.md` (glossary of names), `CHANGELOG.md`.
- Pull request template with a checklist (`just check` passes, Conventional Commits, no captures
  or secrets, docs updated); issue forms; discussion templates (ideas, Q&A, show and tell);
  `CODEOWNERS`; `CONTRIBUTING.md`, `SECURITY.md`, code of conduct, `NOTICE`, third-party notices.
- CodeRabbit, advisory, never blocking a merge: automatic reviews for contributors' pull
  requests, the maintainer's on request (`@coderabbitai review`), pre-merge checks that only
  warn; review text treated as untrusted input.

### Android stack (as of their December 2026 `main`)

Gradle version catalog (`gradle/libs.versions.toml`), Kotlin 2.5, Android Gradle Plugin 9.5,
Compose BOM 2026.12, JVM target 17, minSdk 29, targetSdk 36, configuration cache on, official
Kotlin code style, Android lint as the only linter. Rotisseur started from the same versions and
checked them again at stage 3: minSdk 31, so the Bluetooth scan needs no location permission, and
targetSdk 37 (`openspec/changes/archive/2026-12-21-add-android-direct-mode/design.md`).

## Adapted

- **One app for every probe.** OpenCapture ships one app per camera brand on a shared platform
  repository; Rotisseur ships a single app with one driver per probe, in one repository.
- **Personal-data denylist**, on top of the secret scan (see above).
- **ESPHome checks** in CI from stage 4: compile the example configurations.
- **Fixture checks**: every decoder is tested against `probes/` fixtures.

## Not adopted for now

- Crash reporting (Sentry), Xcode Cloud, TestFlight, iOS parity tables: no iOS app.
- Nightly CI tier: added when the test suite outgrows the PR tier.
- Public documentation site, Play closed testing, Discussions: at publication (stage 7).
- Repository-local agent skills and a code-map MCP server: only if the repository grows enough
  to need them.

## When each practice arrives

| Stage | Practices |
| --- | --- |
| 1 (done) | Hygiene script, pre-commit hook, pre-push hook refusing direct pushes to `main`, noreply e-mail, private denylist, gitleaks; `just setup` and `just check`; CI with one CI gate, pinned actions, read-only token, timeouts; Actions limited to GitHub's own and `jdx/mise-action`, SHA pinning required by GitHub; Dependabot for actions, Dependabot alerts and security updates; squash merge only, branch deleted on merge; Conventional Commits; `AGENTS.md`, `CLAUDE.md`, `docs/WORKFLOW.md`, `docs/commit-hygiene.md`, `CONTEXT.md`; pull request template, issue forms, `CODEOWNERS`, `NOTICE`, licence |
| 2 | `docs/ARCHITECTURE.md`, with the core technology decision; `docs/RUST.md`; `docs/ci.md` once CI has more than one job; `just core-test`, with `cargo deny`; Dependabot for Cargo |
| 3 | `docs/UX.md`, `docs/RELEASE.md`, `CHANGELOG.md`, version tags, sideload APK releases, Dependabot for Gradle; `just android-check` |
| 4 | `just esphome-check` |
| 7 | `main` protected with CI gate required (not available on a free private repository), `scripts/go-public.sh`, Discussions and their templates, `CONTRIBUTING.md`, `SECURITY.md`, code of conduct, CodeRabbit, automatic tool updates for `mise.toml` (Renovate reads it, Dependabot does not) |

Until the repository went public on 2026-12-24, the CI gate was required by convention only: no
pull request was merged while it was red. A ruleset on `main` has required it since.
