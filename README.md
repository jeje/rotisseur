# Rotisseur

**Follow your Thermomix® Sensor from your phone: core temperature, ambient temperature and
cooking time, in a notification, while the oven does the work.**

In a classic kitchen brigade, the *rôtisseur* is the station chef who watches the roasts.
Vorwerk no longer offers a way to do this from a phone: the Cooking Center app does not run on
recent Android versions, and Cookidoo shows nothing while the probe is paired with a TM7.
Rotisseur reads the probe over Bluetooth Low Energy, through its charger, which acts as a relay.

## Status

| Step | Status |
| --- | --- |
| Read protocol: core, ambient, signal strength, CRC | ✅ established on 2026-12-16, read-only ([`docs/PROTOCOL.md`](docs/PROTOCOL.md)) |
| Coexistence with the TM7, target, cook state, remaining time | ✅ established on 2026-12-16 during a real TM7 cook |
| Repository foundation: checks, CI, golden fixtures | ✅ 2026-12-16 |
| Shared core in Rust: model, Thermomix Sensor driver, cook progress | ✅ 2026-12-16 ([`docs/ARCHITECTURE.md`](docs/ARCHITECTURE.md)) |
| Android app | 🔲 next |
| iOS app | 🔲 later, needs a contributor with an iPhone |

## Layout

| Path | Contents |
| --- | --- |
| `docs/PROTOCOL.md` | Protocol reference: what is established, what is still a hypothesis |
| `docs/research/` | Dated log of each analysis session: method and evidence |
| `docs/ROADMAP.md` | Stages, each with its exit check |
| `docs/decisions/` | Why each lasting technical choice was made |
| `CONTEXT.md` | Glossary: one meaning per word |
| `openspec/` | What Rotisseur must do: specs, and changes under review |
| `probes/` | Golden fixtures: recorded frames every decoder is tested against |
| `core/` | Shared core in Rust, used by the app and the gateway |
| `tools/ble-lab/` | Mac test bench: read-only BLE agent driven over JSON |

Contributing, for people and coding agents: [`AGENTS.md`](AGENTS.md),
[`docs/WORKFLOW.md`](docs/WORKFLOW.md), [`docs/commit-hygiene.md`](docs/commit-hygiene.md).
`just setup`, then `just check`.

Raw captures stay outside the repository: they hold device serial numbers and signatures.

## Golden rule

Read and subscribe only, until a write is understood from a capture. See
[`docs/PROTOCOL.md` § 5](docs/PROTOCOL.md#5-safety-rules-for-any-experiment).

## Licence and notices

Apache License 2.0, see [`LICENSE`](LICENSE) and [`NOTICE`](NOTICE).

Independent project, not affiliated with, endorsed by or supported by Vorwerk. No Vorwerk or
Apption Labs SDK or proprietary documentation is used, nor any decompiled code. Community MEATER
projects were consulted only to compare public identifiers and formats. "Thermomix" and
"Thermomix Sensor" are trademarks of Vorwerk, "MEATER" of Apption Labs, used here only to identify
the hardware. Project practices are inspired
by [Erik Sutton](https://github.com/erik-sutton95)'s apps (OpenPocketCine, OpenInstaCine).
