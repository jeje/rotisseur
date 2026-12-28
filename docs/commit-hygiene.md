# Commit hygiene

**Golden rule: unsure, do not commit.** A commit pushed to a public repository can be copied
within minutes. Deleting it later does not unpublish it.

## Never in the repository

- **Personal data**: home, people, network addresses, device serial numbers, device identifiers
  (Bluetooth addresses, operating-system device UUIDs, advertising payloads that identify one
  unit), schedules, the inventory of someone's devices.
- **Raw captures**: Bluetooth logs, packet captures, recorded sessions. They hold serial numbers
  and signatures. Keep them outside the repository.
- **Secrets**: keys, tokens, passwords, keystores, `local.properties`, `.env` files.
- **Vendor material**: SDKs, proprietary documents, decompiled code.

## What goes in instead

- **Fixtures** in `probes/<probe>/fixtures/`: only the frames a test needs, with identifiers
  removed and times relative to the start of the session. The maintainer reviews every fixture
  before it is committed.
- **Research logs** in `docs/research/`: neutral wording and relative times (T+m:ss).

## Before every commit

1. `git status` and `git diff --cached`: only the files you meant.
2. `just check` passes.
3. Your commit e-mail is your GitHub noreply address in this repository
   (`git config user.email '<id>+<login>@users.noreply.github.com'`). The pre-commit hook refuses
   any other.

## The automatic guards

`just setup` enables the pre-commit hook. It runs:

- `scripts/check-repository-hygiene.sh --staged`: forbidden paths (captures, `.local/`, logs,
  keys, keystores) and generic personal-data patterns (private network addresses, hardware
  addresses, e-mail addresses other than noreply);
- `gitleaks` on the staged changes.

A pre-push hook refuses direct pushes to `main`: changes reach it through a pull request. A
GitHub ruleset has protected `main` since the repository went public; the hook refuses the push
before it leaves the clone.

CI runs the same checks on the whole tree, and `gitleaks` on the whole history.

### Your private denylist

Generic patterns cannot know your name, your network or your devices. List those in a private
file, **outside the repository**: one extended regular expression per line, `#` for comments,
matched without regard to case. Then point git to it, for this clone only:

```bash
git config rotisseur.denylistFile ~/path/outside/the/repository/denylist.txt
```

The hygiene check then refuses any match and reports its location only, never the value. Check
the whole history before anything is published:

```bash
just hygiene-history
```

## If something slipped through

1. Not pushed yet: amend or reset the commit, and check again.
2. Pushed: stop. Rotate any secret first. Rewriting the history is a human decision (force-push
   is a human gate, see `docs/WORKFLOW.md`).
