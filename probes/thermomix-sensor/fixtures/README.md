# Thermomix Sensor fixtures

Recorded frames that every Thermomix Sensor decoder is tested against. Read-only sessions,
described in `docs/research/`.

| File | Contents |
| --- | --- |
| `2026-12-16-desk.jsonl` | Desk session: probe out of its charger at room temperature, then docked. 1,614 frames |
| `2026-12-16-tm7-cook.jsonl` | Oven cook driven by a TM7, target 65 °C, from the target set to the probe docked. 5,229 frames |
| `advertisement-charger.json` | The charger's advertisement, its unit identifier masked with zeros |
| `advertisement-unrelated.json` | Synthetic advertisement of a device no driver supports |
| `expected.json` | Values that key frames must decode to |

## Format

One JSON object per line:

- a frame: `{"t": 547.215, "char": "EstimatorCookStatus", "hex": "…"}`, `t` in seconds from the
  session's T+0:00 as defined in its research log, `char` the characteristic name of
  `docs/PROTOCOL.md` § 3;
- a link event: `{"t": 2740.0, "event": "disconnected"}`, logged to the second.

## What was removed

Times of day (replaced by relative times), device identifiers and addresses, the serial number,
the `Signature` and `ProbeInfo` reads, the `ProbeRssi` and `ChargerTemp` notifications (the first
repeats byte 28 of `EstimatorCookStatus`, the second is not understood), and every other device
seen nearby.
