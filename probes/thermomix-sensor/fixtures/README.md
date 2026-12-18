# Thermomix Sensor fixtures

Recorded frames that every Thermomix Sensor decoder is tested against. Read-only sessions,
described in `docs/research/`.

| File | Contents |
| --- | --- |
| `2026-12-16-desk.jsonl` | Desk session: probe out of its charger at room temperature, then docked. 1,614 frames |
| `2026-12-16-tm7-cook.jsonl` | Oven cook driven by a TM7, target 65 °C, from the target set to the probe docked. 5,229 frames |
| `2026-12-18-out-of-reach.jsonl` | Probe taken out of its charger's reach for about 5 min with the connection open, brought back, then docked. 783 frames. Named in `rotisseur-testkit` (`OUT_OF_REACH`), so that the tests of a probe within reach leave it out |
| `advertisement-charger.json` | The charger's advertisement, each packet apart, its unit identifier masked with zeros |
| `advertisement-unrelated.json` | Synthetic, not recorded: a device no driver supports, advertising the standard Battery service. Listed in `UNRELATED` in `core/rotisseur/tests/probe_drivers.rs`, since every other advertisement here must be claimed by this probe's driver |
| `expected.json` | Values that key frames must decode to |

## Format

A session (`.jsonl`) holds one JSON object per line:

- a frame: `{"t": 547.215, "char": "EstimatorCookStatus", "hex": "…"}`, `t` in seconds from the
  session's T+0:00 as defined in its research log, `char` the characteristic name of
  `docs/PROTOCOL.md` § 3;
- a link event: `{"t": 2740.0, "event": "disconnected"}`, logged to the second.

An advertisement (`advertisement-*.json`) holds one JSON object, with each packet apart, as
`docs/PROTOCOL.md` § 2 records them:

```json
{
  "advertising": { "service_uuids": ["…"], "manufacturer_data": { "0x086E": "…" } },
  "scan_response": { "name": "TM Sensor" },
  "note": "…"
}
```

A packet holds any of `name`, `service_uuids` (lowercase) and `manufacturer_data` (company ID
written `0x` and four uppercase hexadecimal digits, like `0x086E`, bytes in hex). `scan_response`
is left out when the probe sends none: an advertisement is recorded from both a passive and an
active scan, so that a missing scan response is one the probe never sends. The name, and the
manufacturer data of one company, are in one packet at most: scanners differ in which copy they
keep.

Tests receive the advertising packet alone, as a passive scanner does, or both packets merged, as
an active one does.

## What was removed

Times of day (replaced by relative times), device identifiers and addresses, the serial number,
the `Signature` and `ProbeInfo` reads, the `ProbeRssi` and `ChargerTemp` notifications (the first
repeats byte 28 of `EstimatorCookStatus`, the second is not understood), and every other device
seen nearby. The probe's own advertising, heard while its charger had lost it, is left out too:
its manufacturer data may carry a serial number.
