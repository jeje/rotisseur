# 2026-12-17 — Advertising from passive and active scans

Consolidated result: [`../PROTOCOL.md`](../PROTOCOL.md) § 2 for the Thermomix Sensor, and
[`../../probes/thermopro-tp904/`](../../probes/thermopro-tp904/) for the ThermoPro TP904, the
second probe of stage 5. This log answers the measurement that opens stage 3: which packet each
advertised field travels in, and whether each probe's address is fixed, before the driver contract
gains a discovery filter that every client can apply.

## Method

Read-only, without connecting to either probe. Two kinds of scanner listened at the same time:

| Scanner | Scan | Packets received |
| --- | --- | --- |
| The Mac bench (CoreBluetooth) | active | the advertising packet and the scan response, merged |
| ESPHome Bluetooth proxies, as Home Assistant runs them | passive | the advertising packet alone |

A field that the Mac sees and the proxies do not travels in the scan response. The proxies also
report each device's address type. The raw captures stay outside the repository; no address,
identifier or unit-specific byte is reproduced here.

## Findings

| Question | Thermomix Sensor charger | ThermoPro TP904 |
| --- | --- | --- |
| What does the advertising packet carry? | Service `89145240-0c04-4713-96a4-0c88f15d6120`, manufacturer data with company ID 0x086E | Flags, the name `TP904`, a transmit power of 0 |
| What does the scan response add? | The name `TM Sensor` | Service `1086fff0-3343-4817-8bb2-b32206336ce8` (128 bits) |
| Manufacturer or service data? | Manufacturer data, as above | None of either |
| Measurements in the advertisement? | None | None: identical with no probe, one or two probes plugged in, while the display read 22 °C |
| Address type | Public (type 0) | Random static (type 1, two most significant bits `11`) |
| Does the address change? | No: the same from every scanner, and the Mac sees the same device identifier as on 2026-12-16 | No: unchanged after a power cycle |
| Can the two be confused? | No: the TP904 advertises neither the Sensor's service nor company ID 0x086E | Same |

## Consequences

- A passive scanner never receives a scan response, so a discovery filter that needs one cannot
  find its probe from the gateway. Each driver's filter recognises its probe from the advertising
  packet alone: the service UUID for the Sensor, the exact name `TP904` for the TP904.
- Both probes keep a fixed address, so a client finds a saved probe again by its address and
  address type; the contract needs no identifier read from the advertisement. A random static
  address may change after a factory reset, and the person then pairs the probe again.
- Advertisement fixtures record each packet apart, so that the tests replay what a passive and an
  active scanner receive.
