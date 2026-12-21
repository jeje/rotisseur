# 0005: Module first

**Status:** accepted, 2026-12-21. Overturns the crate choices of three archived changes:
`add-core-library`, whose implementation gave the model, the driver contract and the cook progress
a crate each; `add-link-state` (design, section 5, "A crate of its own: `rotisseur-link`"); and
`add-cook-events` (design, section 9, "A crate of its own, no bindings yet").

**Context:** the core grew one crate per concern: the model, the driver contract, the link state,
the cook progress and the cook events, nine crates in all with the driver, the registry, the
bindings and the test kit. Each of the five held one file of 150 to 300 lines. None of them had a
boundary of its own: they depend on one another, on no driver, and run without the standard
library, which the drivers and the registry share. Each new concern brought a manifest, workspace
entries, re-exports in `rotisseur-core` and a node in the architecture graph, and its design
argued again why it deserved a crate.

## Decision

**A crate only for a boundary that Cargo or the architecture test checks; everything else is a
module.** The five crates below the drivers become modules of one crate, `rotisseur-domain`, in
`core/domain/`: `model`, `driver`, `link`, `cook_progress` and `cook_events`. The workspace keeps
five crates, each with its boundary:

| Crate | Boundary |
| --- | --- |
| `rotisseur-domain` | Below every driver: depends on no crate of the workspace |
| One per driver, under `core/drivers/` | Depends on `rotisseur-domain` only |
| `rotisseur-core` | The one shipped crate that knows every driver; no standard library |
| `rotisseur-uniffi` | The standard library and UniFFI, kept apart; drivers through the core only |
| `rotisseur-testkit` | The standard library and `serde_json`, for tests only |

`rotisseur-core` re-exports the domain's modules under their former names, so clients and the
bindings keep their paths. The architecture test gives every crate its role, checks what each role
may depend on, and fails on a crate it does not list. The rule, the table and how each boundary is
checked are in [`../ARCHITECTURE.md`](../ARCHITECTURE.md), "Crates: module first".

## Why

- A crate costs a manifest, workspace entries, re-exports and a review of its dependencies. It pays
  for that only when its boundary is checked; one that nothing checks is a folder.
- The boundary that mattered, no driver below the registry, holds for the five modules together:
  Cargo refuses the cycle a driver dependency would make, and the test checks it.
- `listing` showed the rule already at work: it needs the registry, so it is a module of
  `rotisseur-core`, not a crate.

## Alternatives rejected

- **Keep the small crates**: every boundary between them was unchecked, and each new concern would
  have added one more.
- **Merge everything into `rotisseur-core`**: the drivers would then depend on the registry, a
  cycle, or live in it, and adding a probe would change the crate that holds the model.
- **One crate, drivers included**: nothing would keep the model, the contract and the shared rules
  from naming a driver.

## Consequences

- The modules of `rotisseur-domain` see one another: their boundaries inside the crate are not
  checked. No spec asks for them.
- The fixture tests of `rotisseur-domain` drive the real driver through dev-dependencies that
  depend on `rotisseur-domain` in turn. They stay in `tests/`: in a `#[cfg(test)]` module, the
  domain's types would come in two copies that do not match.
- A new crate needs a boundary that Cargo or the test checks, a row in the test and a row in
  `ARCHITECTURE.md`.

## Revisit if

- A module of `rotisseur-domain` needs a dependency that the others must not have, such as the
  standard library: that is a boundary, and a crate of its own.
