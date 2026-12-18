# Rust

The rules for the code in `core/`, each with its reason and the check that enforces it. `just
core-test` runs every check; the lints and their levels are in `core/Cargo.toml`. Why the core is
in Rust: [`decisions/0002-core-technology.md`](decisions/0002-core-technology.md). How its crates
fit together: [`ARCHITECTURE.md`](ARCHITECTURE.md).

## Reuse before writing

- Before writing a type, a format or an algorithm by hand, look for an established crate: the
  Bluetooth UUID is `uuid::Uuid`, the type btleplug, bluest and bluer use; checksums come from
  `crc`; error messages from `thiserror`. Reused code comes with its tests and its users, and a
  type shared with the Bluetooth libraries needs no conversion in the clients.
- A crate qualifies when it is maintained and widely used, its licence is allowed by
  `core/deny.toml`, and, for a crate the `no_std` crates use, it runs without the standard library
  or a heap with `default-features = false`.
- Declare it once in `[workspace.dependencies]` of `core/Cargo.toml`, and use it with
  `workspace = true`. Its reason goes in a decision record:
  [`decisions/0003-rust-dependencies.md`](decisions/0003-rust-dependencies.md) holds the current
  ones.
- When no crate qualifies, a comment says why the code is written by hand.

Checked by review, and by `cargo deny` for licences and sources.

## Errors

- A library returns typed errors: one enum per kind of failure, `#[derive(thiserror::Error)]`, a
  message per variant. Clients match on them, across UniFFI and the C ABI too.
- No `anyhow` or `eyre` in a library: they erase the error type and need a heap. They suit
  binaries, such as a future Mac client or a bench tool.
- A public function that returns a `Result` documents its errors in an `# Errors` section
  (clippy `missing_errors_doc`).

## Names

- Use the vocabulary of [`CONTEXT.md`](../CONTEXT.md).
- A public type does not take the name of a standard trait or a common type (`Display`, `Error`,
  `Result`, `Iterator`): it clashes once imported, and again in the generated bindings, such as
  `android.view.Display` in Kotlin: what clients show of a cook is `RemainingTime`, not `Display`.
- A number carries its unit in its name: `celsius`, `remaining_seconds`, `millis`. A value with a
  unit or a clock of its own gets a newtype: `Timestamp`, not `u64`.

## No panic in library code

- Library code has no `unwrap`, `expect`, `panic!`, `todo!`, `unimplemented!`, and no indexing
  that can fail. A panic on the gateway restarts the microcontroller during a cook.
- Invariants live in the types. A frame becomes a fixed-size array once its length is checked,
  and is indexed with constant offsets and split with array patterns, such as
  `let [body @ .., crc_low, crc_high] = frame`: an index past its end fails to compile, while a
  range such as `&frame[..32]` compiles, and panics. The model
  keeps one field per channel kind rather than an array indexed at run time.
- Test code may stop on a failure: that is how a test fails. Each test crate (every
  `tests/*.rs` file under `core/`, and `rotisseur-testkit`) says so at its root, with
  `#![expect(clippy::unwrap_used, …, reason = "…")]` listing only the lints it needs. Library
  crates never do.

Checked by clippy `unwrap_used`, `expect_used`, `panic`, `indexing_slicing`, `todo` and
`unimplemented`.

## Silencing a lint

- `#[expect(lint, reason = "…")]`, never `#[allow]`. An expectation that no longer fires is
  reported, so it does not outlive its cause, and its reason tells the next reader why.
- On the narrowest item: a statement or a function, not the crate, test crates excepted.

Checked by clippy `allow_attributes` and `allow_attributes_without_reason`.

## No standard library

- Every library crate is `#![no_std]` and uses no heap, so the gateway runs it unchanged. Only
  the test kit, the tests and the bindings crate (`rotisseur-uniffi`, which only phones and
  computers load) use the standard library.
- Paths name `core::`, not `std::` (clippy `std_instead_of_core`, `alloc_instead_of_core`).

Checked by the build of `rotisseur-core` for a RISC-V microcontroller in `just core-test`.

## Public API

- `#[must_use]` on a function whose result is the point, and `const fn` where it can be: drivers
  declare their UUIDs and capabilities as constants. A UUID constant is written with `uuid!`,
  which checks its value at compile time, in lowercase 8-4-4-4-12 form as the protocol documents
  write it: `uuid!` accepts other forms, so review checks this one.
- Every public item is documented (`missing_docs`) and every public type implements `Debug`
  (`missing_debug_implementations`). An item no other crate can reach is not `pub`
  (`unreachable_pub`).
- No `#[non_exhaustive]` on an enum that only this workspace matches: an exhaustive `match`
  brings a new variant to every place that handles it.
- Documentation links resolve: `cargo doc` runs with `-D warnings`.

## Unsafe code

`unsafe_code` is forbidden in the workspace. The C ABI crate of stage 4 will be the only
exception, each `unsafe` block with a `// SAFETY:` comment that says why it holds.

The bindings crate is no exception. The scaffolding UniFFI's macros generate there holds `unsafe`
code, which rustc does not lint in code expanded from another crate's macros; an `unsafe` written
in the crate itself is refused as anywhere else.

## Dependencies and toolchain

- Rust is pinned in `core/rust-toolchain.toml`, and every cargo command of `just core-test` that
  reads the dependencies runs with `--locked`.
- `core/deny.toml` allows the Apache-2.0, MIT and Unicode-3.0 licences, crates.io only, and no
  wildcard version. Adding a licence takes its reason in the commit. Any other licence is an
  exception for a named crate, with its reason in `core/deny.toml`: MPL-2.0 for the UniFFI crates,
  which reach the bindings crate only.
- Dependabot proposes updates every week (`.github/dependabot.yml`) and raises security alerts;
  `cargo deny` checks licences, bans and sources only, so `just check` needs no advisory database.
- `cargo fmt` formats the code (`core/rustfmt.toml`); the pre-commit hook checks it when a commit
  touches `core/`.

## Tests

Tests sit at the contract boundaries, against recorded fixtures (`AGENTS.md`, Tests). The test kit
reads fixtures into typed structs with serde and `deny_unknown_fields`, so a renamed key fails a
test instead of reading as absent.
