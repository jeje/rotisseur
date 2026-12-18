# 0004: Core bindings

**Status:** accepted, 2026-12-18. Amends [`0002-core-technology.md`](0002-core-technology.md),
which put the UniFFI layer behind a `uniffi` feature of the core.

**Context:** stage 3 gives the Android app the core through UniFFI
(`openspec/changes/archive/2026-12-18-add-core-bindings/`). The core's API is shaped for
firmware: a static registry of drivers whose discovery filters and connection scripts are
`'static` slices, advertisements that borrow their fields from the caller, sessions that take
`&mut self` and lend their snapshot. UniFFI carries none of these as they are: it needs owned
values.

## Decision

**A separate crate, `rotisseur-uniffi`, in `core/uniffi/`.** It depends on `rotisseur-core` and
UniFFI, uses the standard library, and builds as a `cdylib` for clients and as a `lib` for its
own tests. It exports owned mirrors of the core's types and three entry points:

- `drivers()`: every registered driver as data, with its key, name, capabilities, discovery
  filter and connection script;
- `claimant(advertisement)`: the key of the driver that claims an advertisement, by the core's
  rule;
- `ProbeSession`: opened by driver key, frames and disconnections in, snapshots out.

```mermaid
flowchart LR
  core["rotisseur-core<br/>no_std, no heap"]
  uniffi["rotisseur-uniffi<br/>std, owned types"]
  kotlin["Kotlin bindings<br/>generated, never committed"]
  app["Android app"]
  cabi["C ABI crate<br/>stage 4"]
  gw["ESPHome component"]

  core --> uniffi --> kotlin --> app
  core --> cabi --> gw
```

## Why

- Owned mirror types are needed in any case. In the core, they and the standard library would
  sit behind `cfg` in a `no_std` crate; in a crate of their own they are plain code, and the core
  holds no foreign function interface.
- The firmware's dependency graph stays free of UniFFI, its MPL-2.0 licence and the standard
  library: `just core-test` still builds `rotisseur-core` for a RISC-V microcontroller.
- Swift bindings (stage 6) reuse the same crate.

Rejected: the `uniffi` feature that 0002 planned, for the reasons above; a hand-written JNI layer,
which would be `unsafe` code written by hand, and a second layer again for Swift.

## Consequences

- The mirrors copy the core's types through exhaustive `From` conversions: a field or a variant
  added to the core fails to compile in the bindings until it is mirrored. Tests compare the
  bindings with the core on every recorded advertisement, frame and disconnection.
- The client gives every time, in milliseconds on a monotonic clock that keeps counting while the
  device sleeps, such as Android's `SystemClock.elapsedRealtime()`. The crate reads no clock.
- A `Uuid` crosses as its text, which Kotlin receives as a `java.util.UUID`. Frame lengths cross
  as `u64`, since UniFFI has no `usize`.
- A session sits behind a mutex, since UniFFI shares objects between threads.
- `unsafe_code` stays forbidden in this crate too: rustc does not lint the `unsafe` code that
  UniFFI's macros expand into it, and refuses any written in the crate itself
  ([`../RUST.md`](../RUST.md)). The C ABI crate of stage 4 remains the only planned exception.
- The generator, `uniffi-bindgen`, is a binary of the crate behind a `bindgen` feature, so it
  always matches the library's UniFFI version, which is pinned exactly.
- `core/deny.toml` allows MPL-2.0 for the `uniffi*` crates only, and Apache-2.0 with the LLVM
  exception for `target-lexicon`, which the generator brings. MPL-2.0 applies file by file and
  leaves Rotisseur's own code under its licence. The app's first release ships the licence texts,
  as [`0003-rust-dependencies.md`](0003-rust-dependencies.md) says.
- The architecture test lets the bindings reach drivers through `rotisseur-core` only, so adding
  a probe never changes the bindings.

## Revisit if

- rustc starts linting `unsafe_code` in code that another crate's macros expand: the bindings
  crate would then need an exception, with its reason, in `docs/RUST.md`.
- A client needs the core to call it back or to run asynchronously, which this surface does not
  offer.
