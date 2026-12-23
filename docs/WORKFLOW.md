# Workflow

How changes move from an idea to `main`, for people and coding agents alike.

## Which path

| Change | Path |
| --- | --- |
| New or changed behaviour of the app, the core or the gateway | OpenSpec change, reviewed, then code |
| New protocol knowledge | research log in `docs/research/`, then `docs/PROTOCOL.md` |
| Technical choice with lasting effects | decision record in `docs/decisions/` |
| Fix that restores specified behaviour, docs, CI, tooling | straight to a pull request |

## OpenSpec

The specs in `openspec/specs/` describe what Rotisseur does today. A change in
`openspec/changes/<name>/` describes what it will do, as a proposal, spec deltas (requirements
with scenarios), an optional design and a task list.

1. **Propose**: write the change. Each roadmap stage is one change or a few.
2. **Review**: the maintainer reads the proposal and the scenarios before any code is written.
3. **Apply**: implement the tasks; each scenario becomes a test on fixtures or a deterministic
   clock.
4. **Archive**: only once every task of the change is done, as the last commit of the pull
   request that does its last task: `openspec archive <name>` moves the deltas into
   `openspec/specs/`. A change with a task still open, such as a check by adb on a physical
   phone, is not archived: it stays in `openspec/changes/` after its pull request merges, each
   open task saying why, and its deltas wait there for that last pull request. A field check,
   such as a real cook or a gesture on the probe months later, is never a task: it goes straight
   to the [Pending checks](ROADMAP.md#pending-checks), with a link to its change, and does not
   hold back the archive.
5. **Roadmap and README**: the pull request that ships a feature ticks its item in
   `docs/ROADMAP.md` and, when it ships or changes a feature of the README's status table,
   updates that row.

Changes archived with tasks still open before these rules stay archived; those tasks are listed
in the [Pending checks](ROADMAP.md#pending-checks) too.

`openspec validate --all --strict` runs in `just check`. The device protocol stays in
`docs/PROTOCOL.md`: specs refer to it, they never restate it.

## Branches and commits

- One branch and one pull request per change into `main`; squash merge, linear history, head
  branch deleted on merge. No `develop` branch.
- Conventional Commits: `feat:`, `fix:`, `docs:`, `chore:`, `ci:`, `build:`, `test:`.
- The pull request template carries the checklist.

## Splitting work between agents

Split only work whose pieces never read each other's results, on disjoint sets of files.
Sequential work stays with one agent. Verify each piece in a fresh context, not in the one that
wrote it. One owner merges, after `just check`.

## Human gates

Stop and ask the maintainer before:

- merging into `main`;
- a force-push or any history rewrite;
- creating a tag or a release, or publishing an APK by hand: merging a pull request that changes
  the app publishes its APK through the release workflow ([`RELEASE.md`](RELEASE.md));
- changing the repository visibility or its settings;
- anything that touches a secret;
- adding a fixture or any data derived from a real capture.
