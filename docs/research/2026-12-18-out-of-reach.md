# 2026-12-18 — Probe out of its charger's reach

Consolidated result: [`../PROTOCOL.md`](../PROTOCOL.md) § 1 and § 4.2 (byte 0). This log answers
§ 6 question 4: what the charger and the probe do when the probe leaves the charger's reach while
a client stays connected to the charger. The link state of stage 3 needs it, to tell a probe out
of reach from a quiet one.

## Method

Read-only, twice the same day, with no cook running and no Thermomix connected:

| Listener | How |
| --- | --- |
| The Mac bench (CoreBluetooth) | connected to the charger, subscribed to every notifying characteristic, connection kept open throughout |
| ESPHome Bluetooth proxies, as Home Assistant runs them | passive scan, from several places |

Each test took the probe out of its charger, carried it away until the charger lost it, brought
it back, then docked it. In test 1, two first positions (behind a wall, then inside a closed
metal box) kept the link; the charger lost the probe farther away. In test 2, the probe was
carried straight that far.

Times are in seconds since the probe was taken out of its charger. Test 2's bench log became the
fixture `probes/thermomix-sensor/fixtures/2026-12-18-out-of-reach.jsonl`, whose times start at
the same moment. The raw captures stay outside the repository; no address, identifier or
unit-specific byte is reproduced here.

## Findings

| Event | Test 1 | Test 2 |
| --- | --- | --- |
| Last `ProbeTemp` before the loss | 701.8 | 40.1 |
| Last status frame with byte 0 = `00`; from the last `ProbeTemp` on, these repeat the same core and ambient | 707.9 (+6.0 s) | 45.8 (+5.8 s) |
| `StatusCmd` notifies `01` | 708.6 | 46.4 |
| Status frames with byte 0 = `01`, about one per second, temperatures repeated, cook state `00` | 708.9 → 964.9, 257 frames | 46.9 → 348.9, 303 frames |
| `ProbeBattery` notifies, ahead of the readings | 962.1 | 345.1 |
| First `ProbeTemp` after the return | 965.2 | 349.3 |
| Status frames after the return: byte 0 = `03`, then `05`, then `00`, with fresh temperatures from the first one | `03` 965.2, `05` 965.9, `00` 966.9 | `03` 349.3, `05` 350.9, `00` 351.3 |
| `StatusCmd` notifies `00` | 965.9, with the `05` frame | 350.9, with the `05` frame |
| Docking: `M+Battery` `…80`, then `StatusCmd` `01`, then the charger disconnects (logged to the second) | 1320.9, 1322.4, 1326 | 549.8, 551.1, 555 |
| Longest gap between two status frames, the loss included | 1.05 s | 1.08 s |

- **The connection stays open** throughout the loss: the charger goes on notifying, and only
  docking ends the link.
- **Byte 0 is the only mark that tells a loss apart.** `StatusCmd` turns `01` on a loss and on
  docking alike. The temperatures in the `01` frames are the last ones, unchanged. Byte 28 keeps
  changing while no probe is heard: its meaning then is unknown.
- **The probe advertises on its own while the charger has lost it.** The proxies heard an
  advertiser with company ID 0x037B (Apption Labs, the maker of MEATER), the Device Information
  service 0x180A, no name, and 18 bytes of manufacturer data, through both losses (and for 2 s as
  the probe left its charger in test 1). In 49 and 47 sightings during the losses, the proxy that
  heard it best was never the one that heard the charger best: it is the probe, away from its
  charger. When it stops is not settled: about when the charger got the probe back in test 1,
  about 50 s later in test 2.
- A `ProbeBattery` notification came 3 to 4 s before the readings resumed, both times.

## Consequences

- A driver that takes the status frames as they come reports a lost probe forever: the charger
  repeats its last temperatures at its usual pace. The Thermomix Sensor driver takes no reading
  from a status frame with byte 0 = `01`, so the link state sees the probe go quiet.
- The repeated temperatures of the first 6 s or so, before byte 0 turns `01`, cannot be told from
  a probe at a steady temperature. With a silence threshold of 10 s, the link turns silent 16.0 s
  (test 1) and 15.8 s (test 2) after the probe's last `ProbeTemp`, under the gateway's 30 s
  watchdog.
- Outside the loss, the gaps between status frames stay under the 1.2 s already measured, so the
  threshold needs no change.
- The 18 bytes of manufacturer data may carry a serial number: no fixture keeps the probe's own
  advertising.
- Neither test had a cook running. What the charger sends about a cook during a loss remains open.
