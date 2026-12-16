# 2026-12-16 — First analysis, read-only

Consolidated result: [`../PROTOCOL.md`](../PROTOCOL.md). This log keeps the method, the steps
and the evidence. Raw captures (with the serial number and the `Signature`) are kept outside
the repository. Times are relative to the first
scan (T+0:00).

## Context

- Goal: follow the probe during long oven cooks, without the TM7. Cooking Center
  (`com.vorwerk.thermomixfriend`) no longer works on recent Android, and Cookidoo sends no
  notification.
- Hardware: probe and charger on a desk next to an Apple Silicon Mac (macOS 27).
- Starting hypothesis: the Sensor is a rebadged MEATER product. Clues: the Vorwerk FAQ reuses
  sentences from MEATER's, same limits (275 °C ambient, ~100 °C core), AAA-powered charger acting
  as a repeater like the MEATER+, Apption Labs × Thermomix partnership since the TM5. FCC filings:
  probe 2AGELTSNP and charger 2AGELTSNC, both 2402-2480 MHz.
- Outcome, same day: a MEATER derivative supplied by Apption Labs, not a relabelled MEATER (see
  `PROTOCOL.md` § 1.1). The FCC filings were no clue: 2AGEL is Vorwerk's own grantee code.

## Setting up the Mac bench

1. First scan launched from a terminal app without the right key: the Python process is killed
   (SIGABRT, exit code 134). The TCC log says: "Refusing authorization request for service
   kTCCServiceBluetoothAlways […] without NSBluetoothAlwaysUsageDescription key". Warp and
   Terminal.app lack the key; Ghostty has it.
2. Chosen fix: a small local app, **"Sensor BLE"** (`tools/ble-lab/app/main.swift`), ad-hoc
   signed, which carries `NSBluetoothAlwaysUsageDescription` and launches the Python agent. Its
   child processes inherit the permission, which macOS asks for once.
3. The agent (`tools/ble-lab/ble_agent.py`) listens on `127.0.0.1:8765` and is driven over JSON
   with `tools/ble-lab/ble.py`. It has **no write command**: scan, connect, read, subscribe, log.

## Steps

| Time | Step | Result |
| --- | --- | --- |
| T+0:00 | Scan 1, 25 s, probe docked, charger lid closed | 15 nearby devices, none related to the probe |
| T+3:12 | Scan 2, 30 s, probe out, charger open next to it | one new relevant device: **"TM Sensor"**, service `89145240-…`, company 0x086E = Vorwerk, RSSI −54 dBm |
| T+3:56 | Connection (2 s), GATT discovery | Device Information + a Vorwerk service with 14 characteristics, named by their 0x2901 descriptors |
| T+4:08 | Read everything readable | see the table in `PROTOCOL.md`; two UUIDs identical to MEATER's (`7edda774…`, `2adb4877…`) |
| T+4:36 | Subscribe to all notifications | refused on Service Changed (ATT error 0x80); handles 66 and 70 added by hand at T+5:35 |
| T+9:39 → T+12:34 | Hand heat test | see below |
| T+19:12 | Probe docked again | `M+Battery` 50000f → 500080 → 500085, `StatusCmd` = 01 |
| T+19:18 | | the charger drops the link |

## Hand heat test

`EstimatorCookStatus` (bytes 2-3 and 4-5, in 1/32 °C), one point every 5 s:

| Time | Core (°C) | Ambient (°C) | Action |
| --- | --- | --- | --- |
| T+5:34 → T+9:34 | 20.06 | 20.06 | probe on the desk |
| T+9:44 | 24.12 | 24.12 | **tip** held in the hand |
| T+10:29 | 32.25 | 32.25 | peak |
| T+11:09 | 28.56 | 28.56 | probe put down |
| T+11:24 | 27.50 | 31.06 | **ceramic end** held in the hand |
| T+12:04 | 25.56 | 34.25 | |
| T+12:34 | 24.19 | 31.69 | probe put down |

What it shows:

- word 0 = core, word 5 = ambient, unit 1/32 °C;
- ambient follows core when core is warmer: it is computed and never goes below core;
- while the hand held the ceramic end, the probe → charger signal fell from about −45 to
  −65 dBm: the antenna is probably in the ceramic.

## Offline checks

- **`EstimatorCookStatus` CRC**: CRC-16 variants tried one by one. Only CRC-16/XMODEM, computed
  over bytes 0-28 and stored little-endian in bytes 29-30, matches 50 frames out of 50.
  Identical payloads give the same checksum, confirming a deterministic function (205 distinct
  frames out of 669).
- **Byte 28 = `ProbeRssi`**: identical to the nearest `ProbeRssi` notification in 1,200 frames
  out of 1,200.
- **Advertising**: manufacturer data (`0001` + 4 device-specific bytes) constant across the 15
  advertisements received; no measurement in it.

## Not tested in this session

- The TM7 (see [`2026-12-16-tm7-cook.md`](2026-12-16-tm7-cook.md)).
- Real oven heat.
- The probe without its charger.
