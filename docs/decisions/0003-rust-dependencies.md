# 0003: Rust dependencies

**Status:** accepted, 2026-12-17.

**Context:** the first core wrote three things by hand that crates provide: a Bluetooth UUID type,
the `Display` and `Error` implementations of its errors, and the CRC-16/XMODEM of status frames.
The review of the shared core asked whether a crate already defines the UUID type, whether a
Bluetooth crate would simplify the core, and whether errors should use anyhow. The core runs
without the standard library or a heap, on an ESP32 too, and reaches Kotlin through UniFFI and
the gateway through a C ABI ([`0002-core-technology.md`](0002-core-technology.md)).

## Decision

| Need | Crate | Used as | Why this one |
| --- | --- | --- | --- |
| Bluetooth UUID | `uuid` 1 | default features off; constants with `uuid!` | the type btleplug, bluest and bluer use; `no_std`; constant values checked at compile time; prints lowercase 8-4-4-4-12, as before |
| Errors | `thiserror` 2 | default features off | derives `Display` and `core::error::Error` from one attribute per variant; `no_std`; the error stays an enum clients match on |
| Frame checksum | `crc` 3 | default features off; `NoTable` | the catalogue of CRC algorithms, each with its check value; computed bit by bit, since a table would add 512 bytes of flash for one 29-byte frame a second |
| Reading fixtures | `serde`, `serde_json` | test kit and dev-dependencies only | fixtures read into typed structs |

Rejected:

- **anyhow in a library.** It erases the error type, so clients could no longer match on it, and
  it needs a heap. It remains the choice for future binaries.
- **btuuid**, a Bluetooth UUID crate: young, no compile-time parsing, upper-case text, and the
  Bluetooth libraries would still need a conversion to `uuid::Uuid`.
- **A Bluetooth stack in the core** (btleplug, bluest, bluer, trouble-host). The core does no
  input or output by design; Android and ESPHome bring their own stack; these crates need the
  standard library, an async runtime or an embedded host. A future Rust client, such as the Mac
  app or a bench tool, takes btleplug or bluest, which already use `uuid::Uuid`.

## Consequences

- `rotisseur-driver` re-exports `Uuid` and `uuid!`, so a driver names the type of the contract
  without depending on `uuid` itself.
- The bindings carry a `Uuid` as its 16 bytes or its text: a UniFFI custom type at stage 3, a
  byte array in the C header at stage 4.
- Linking a crate is not reusing its code in the sense of `AGENTS.md` (hard rule 3), which covers
  code copied into the repository: `NOTICE` stays as it is. What ships the core carries the
  licence texts of the crates it links, as MIT and Apache-2.0 ask: the first release of the app
  (stage 3) and of the gateway firmware (stage 4) gather them.
- Adding a dependency follows [`../RUST.md`](../RUST.md); `cargo deny` checks its licence and its
  source in `just core-test`, and Dependabot proposes its updates every week.

## Revisit if

- A dependency drops `no_std` support without a heap, or is no longer maintained.
- UniFFI or cbindgen gains native support for `uuid::Uuid`, which would remove the conversion.
