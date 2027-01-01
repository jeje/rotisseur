# Contributing

Thank you for wanting to help. A bug report, the protocol of another probe, a fix, a screen that
reads better: all of it is welcome. Everyone who takes part follows the
[code of conduct](CODE_OF_CONDUCT.md).

## Three rules that come first

1. **No personal data, ever**, in an issue, a commit or a pull request: no name, home, network
   address, device address or serial number. A raw Bluetooth capture holds some: keep it to
   yourself, say what it shows, and the maintainer will tell you what is needed from it.
2. **Read-only towards probes.** Rotisseur reads and subscribes. It never changes a probe's
   settings and never bonds with it
   ([safety rules](docs/PROTOCOL.md#5-safety-rules-for-any-experiment)).
3. **Clean room.** Nothing from a vendor's SDK, a proprietary document or decompiled code, not even
   as a hint. What you observed on your own probe, and public documentation, are fine.

[`AGENTS.md`](AGENTS.md#hard-rules) holds the full list, for people and coding agents alike.

## Without writing code

[Open an issue](https://github.com/jeje/rotisseur/issues/new/choose) with the form that fits: a
bug, a new probe, a question or an idea. The [roadmap](docs/ROADMAP.md) says what is already
planned. If the app or the gateway shows "Incomplete data", give
[the code beside it](docs/PROBLEM-CODES.md).

A security flaw never goes into an issue: [`SECURITY.md`](SECURITY.md) says how to report it.

## With code

1. **Agree first on what changes.** New or changed behaviour starts as a proposal under
   `openspec/changes/`, which the maintainer reviews before any code is written. A fix, the docs,
   CI and tooling go straight to a pull request. [`docs/WORKFLOW.md`](docs/WORKFLOW.md#which-path)
   has the whole table. Unsure: open an issue and ask.
2. **Set up.** Install [mise](https://mise.jdx.dev/), [activated in your
   shell](https://mise.jdx.dev/getting-started.html#activate-mise), and
   [rustup](https://rustup.rs/), then:

   ```bash
   mise install   # the pinned tools, just among them
   just setup     # Rust, the Android NDK and the git hooks
   ```

   Building the app also takes the Android SDK; `just setup` says so when it is missing.
3. **Commit with your GitHub noreply address**: the pre-commit hook refuses any other
   ([`docs/commit-hygiene.md`](docs/commit-hygiene.md#before-every-commit)).
4. **Check.** `just check` runs what CI runs. It builds the app and the gateway, which takes a
   while: `just repository-check`, without them, is enough for the docs, and for a first look at
   the core.
5. **Open one pull request per change**, titled as a
   [Conventional Commit](https://www.conventionalcommits.org/), such as
   `fix(android): keep the target after a reconnection`. Its template carries the checklist.

English for everything in the repository, the app's French strings aside.

## After you open it

CI waits for the maintainer's approval on a pull request from outside the project. CodeRabbit
comments on it on its own; its review is advisory. The maintainer reviews, and squash-merges once
CI passes.

Your contribution is licensed under the [Apache License 2.0](LICENSE), as section 5 of the licence
says. There is no other agreement to sign.
