# Thermomix® Sensor BLE protocol

> **Version 0.6, 2026-12-31.** The original observations were **read-only**. They came
> from a Mac with `bleak`, the advertising also from ESPHome Bluetooth proxies, and two real cooks
> through what the Android app decoded and showed. Hardware: TSNP probe, firmware "1.3.17_5";
> TSNC charger, firmware "03|00.01.05.02", hardware "01|00"; Thermomix TM7 as the other central.
> Evidence: [`research/2026-12-16-first-analysis.md`](research/2026-12-16-first-analysis.md)
> (desk session), [`research/2026-12-16-tm7-cook.md`](research/2026-12-16-tm7-cook.md)
> (real oven cook driven by the TM7),
> [`research/2026-12-17-advertising.md`](research/2026-12-17-advertising.md) (advertising from
> passive and active scans),
> [`research/2026-12-18-out-of-reach.md`](research/2026-12-18-out-of-reach.md) (probe out of its
> charger's reach) and
> [`research/2026-12-27-brioche-cook.md`](research/2026-12-27-brioche-cook.md) and
> [`research/2026-12-31-duck-cook.md`](research/2026-12-31-duck-cook.md) (real oven cooks driven
> by the TM7, followed by the Android app; no frame recorded).
>
> **TM6 addendum, 2027-01-01 and 2027-01-02.** An ESP32 read the charger while a TM6 set
> targets before heating (§ 4.7). Both the [initial comparison](research/2027-01-01-tm6-profiles.md)
> and [follow-up](research/2027-01-02-tm6-profiles.md) were read-only.
>
> Each line says whether it is **established** (measured and cross-checked) or a **hypothesis**.

## 1. Radio architecture

| Fact | Status | Source |
| --- | --- | --- |
| The probe talks to the **charger**, which relays to the TM or the phone | established | Vorwerk FAQ ("the charger acts as a repeater") and what the charger exposes (`M+Battery`, `ChargerTemp`, `ProbeRssi`) |
| Only the charger is visible over BLE (name "TM Sensor") when the probe is out and the charger is next to it | established | scan 2 |
| Probe docked and charger lid closed: nothing advertises | established | scan 1 |
| When the probe goes back into the charger, the charger reports it, then drops the link **≈ 5.5 s** later | established | first analysis and TM7 cook, both times |
| **The charger accepts 2 centrals at once**: a TM7 driving a Sensor cook and a second client, both receiving notifications | **established** | TM7 cook: Mac connected while the TM7 was connected, 28 min without a drop |
| The charger still advertises while one central (the TM7) is connected | established | the Mac found and connected to it during the TM7 cook |
| After a cook, once the phone closed its link, the charger only advertised, and the advertisement carries no measurement (§ 2): following a cooling dish needs the link kept open. The Android app keeps it open for the cool-down, and closes it 2 hours after the cook ended (`cook-monitoring` › The cool-down ends monitoring) | established | brioche cook: the same advertisement heard for 6 min after the app let go |
| Link through a closed oven door, charger < 1 m from the oven | established: −88 to −51 dBm on the probe → charger link, no drop in 28 min | TM7 cook |
| **Out of its reach, the charger keeps the client connected** and goes on sending status frames: the last temperatures repeated for about 6 s, then marked by byte 0 = `01` (§ 4.2) until the probe returns | established | two out-of-reach tests |
| **The probe advertises on its own while its charger has lost it**: company ID 0x037B (Apption Labs), service 0x180A, no name. When it stops after its return is not settled | established | two out-of-reach tests: heard best by another proxy than the charger, only around the losses |
| **The Sensor is supplied to Vorwerk by Apption Labs, the maker of MEATER**, and derives from MEATER hardware and firmware | **established** | Vorwerk support page "Thermomix® Sensor Patents and Patent Applications" ("patents of our supplier ApptionLabs Ltd."); § 1.1 |

### 1.1 MEATER lineage — established

**Not a relabelled MEATER.** The Sensor has its own Bluetooth identity: name "TM Sensor", service
`89145240-…`, Vorwerk company ID 0x086E (MEATER uses Apption Labs' 0x037B and the services
`a75cc7fc-…` and `c9e2746c-…`). Its FCC filings are under Vorwerk's grantee code (2AGEL; Apption
Labs files under 2AI5I). It has one internal sensor, and Thermomix-specific characteristics. A
MEATER app or integration does not find it. Away from its charger, though, the probe itself
advertises under Apption Labs' company ID (§ 1).

**Inside, a MEATER derivative.** Comparison with community MEATER projects free of decompiled
material ([Emkraan/homeassistant-meater](https://github.com/Emkraan/homeassistant-meater),
[nathanfaber/meaterble](https://github.com/nathanfaber/meaterble),
[matze/meater](https://github.com/matze/meater)), identifiers and formats only:

| Sensor | MEATER counterpart |
| --- | --- |
| `ProbeTemp` `7edda774…`: 12 bytes, 6 × int16 LE, 1/32 °C, word 0 tip, word 5 ambient | **identical to the MEATER Pro / MEATER 2 Plus**. The Sensor fills words 1-4 with `0xFC00` where the Pro carries its four other internal sensors |
| `ProbeBattery` `2adb4877…`, 2 bytes | same UUID; 2 bytes like the first-generation MEATER, where the Pro sends 5 |
| `ProbeLogState`, `ProbeCookSetup`, `ProbeTempHistory` | same UUIDs as in a first-generation MEATER's GATT table (nathanfaber) |
| `ProbeInfo`, `M+Battery`, `StatusCmd`, `ProbeRssi`, `ChargerTemp`, `EstimatorCookSetup`, `EstimatorCookStatus`, `Signature` | not found in these projects: Vorwerk-specific, or MEATER parts they do not document |

⚠️ The first-generation MEATER format (1/16 °C, ambient computed from raw values) does not apply;
the second-generation one does. A MEATER Pro driver would share the `ProbeTemp` decoder.

⚠️ With the TM7 connected, **only one more client fits**. Two phones plus the TM7 need a gateway
(one BLE client that republishes the data).

## 2. Advertising

| Field | Packet | Value | Status |
| --- | --- | --- | --- |
| Address type | | **public** (type 0), **fixed**: the same from every scanner, and unchanged since 2026-12-16. The address itself is not reproduced | established |
| Local name | scan response | `TM Sensor` | established |
| Advertised service UUID | advertising | `89145240-0c04-4713-96a4-0c88f15d6120` | established |
| Manufacturer data | advertising | company ID **0x086E** (Vorwerk Elektrowerke GmbH & Co. KG, Bluetooth SIG registry) + 6 bytes `00 01 xx xx xx xx`, **constant** for a given charger | established |
| Meaning of the 6 bytes | | `0001` = version? + 4-byte device identifier? | hypothesis |
| Measurements in the advertisement | | **none**: reading a temperature requires a connection | established |

A passive scanner, such as the ESPHome Bluetooth proxies measured, receives the advertising
packet alone and never sees the name. An active one (Android, macOS) merges both packets. ESPHome
scans actively by default, but Home Assistant sets the scan mode of a board that runs a Bluetooth
proxy, so the gateway may scan passively.

The driver's discovery filter is the service UUID `89145240-…`, which the advertising packet
carries. The name is not a criterion, since passive scanners never receive it. A client finds a
saved charger again by its address, which does not change.

## 3. GATT table

Negotiated MTU: 185. Handles are the ones seen on macOS. **An app must look up UUIDs, never
handles.** Names come from the charger's own 0x2901 descriptors (user descriptions).

**A client must ask for a larger MTU before it subscribes** — established. A notification carries
at most the MTU less 3 bytes: at the default MTU of 23, the 31-byte `EstimatorCookStatus` frame
(§ 4.2) arrives cut to 20 bytes, and a decoder must drop it. An Android phone that never asked
received every status frame at 20 bytes, while the 12-byte `ProbeTemp` frames came whole. macOS
and ESPHome's BLE client ask on their own; Android does only when the app calls `requestMtu`.
Asking for 517, the app decoded every status frame of a 1 h 42 min cook, none rejected (brioche
cook).

### Device Information (0x180A)

| UUID | Name | Value read |
| --- | --- | --- |
| 0x2A25 | Serial Number | 17 digits (not reproduced here) |
| 0x2A26 | Firmware Revision | `03\|00.01.05.02` |
| 0x2A27 | Hardware Revision | `01\|00` |
| 0x2A28 | Software Revision | empty |
| 0x2A29 | Manufacturer Name | `Vorwerk Elektrowerke` |

### Vorwerk service `89145240-0c04-4713-96a4-0c88f15d6120`

| h | UUID | Properties | Name | At rest | Meaning |
| --- | --- | --- | --- | --- | --- |
| 25 | `575d3bf1-2757-45ad-94d9-875c2f6120d3` | read, write | ProbeLogState | `00` | ? — stayed `00` during the TM7 cook — ⛔ do not write |
| 29 | `7edda774-045e-4bbf-909b-45d1991a2876` | read, notify | **ProbeTemp** | 12 bytes | **temperatures, see § 4.1** |
| 33 | `2adb4877-68d8-4884-bd3c-d83853bf27b8` | read, notify | ProbeBattery | `0800` | probe battery, see § 4.4 |
| 37 | `caf28e64-3b17-4cb4-bb0a-2eaa33c47af7` | read, write, write w/o resp | ProbeCookSetup | empty | stayed empty during the TM7 cook: **not used by the TM7** — ⛔ |
| 40 | `b3e02c20-85be-4d1e-8da8-30cd88aaf0d4` | read | ProbeTempHistory | empty | stayed empty during the TM7 cook |
| 43 | `1cbff55e-9a06-4721-a178-1e2d84246dd1` | read | ProbeInfo | 24 bytes | see § 4.6 |
| 46 | `22db81c4-d125-4e8f-99a4-3609e4c9a017` | read, notify | M+Battery | `50000f` | charger battery and state, see § 4.4 |
| 50 | `e03c6ccc-2aa7-40a4-8a66-c98b599b737a` | read, write, notify | StatusCmd | `00` | command channel; stayed `00` during the TM7 cook — ⛔ do not write |
| 54 | `370aabe7-4837-4bee-aadc-cd1836dbce53` | read, notify | ProbeRssi | `cd` | int8, dBm of the probe → charger link |
| 58 | `bb9b2404-fcfb-4b73-8acd-b1b08da3749d` | read, notify | ChargerTemp | `6002` | int16 LE, 1/32 °C? See § 4.9 |
| 62 | `00002a05-…` | read, indicate | Service Changed | `0100ffff` | standard; subscription refused (ATT error 0x80), harmless |
| 66 | `42b01798-5e6e-49dd-9a30-2bd98eaa95d5` | read, write, notify | **EstimatorCookSetup** | `00000000000000` (7 B) | **cook target and state, written by the TM7, see § 4.7** |
| 70 | `eebdfbf7-3125-495f-9a70-7e36799c9a65` | read, notify | **EstimatorCookStatus** | 31 bytes | **cook status with remaining time, see § 4.2** |
| 74 | `56ea92d4-095d-4779-9a45-b433c4242833` | read | Signature | 128 bytes | proof of authenticity? Not needed to read |

## 4. Formats

### 4.1 `ProbeTemp`: notification every ≈ 2 s — established

12 bytes = **6 × little-endian int16, unit 1/32 °C**.

| Word | Bytes | Meaning |
| --- | --- | --- |
| 0 | 0-1 | **core** (sensor 2 cm from the tip) |
| 1-4 | 2-9 | always `0xFC00` = −1024: absent sensor slots |
| 5 | 10-11 | **ambient** (ceramic end); **never below core** (computed ambient, as in MEATER). ⚠️ Not the oven temperature, see § 4.8 |

Example: `80 02 00 fc 00 fc 00 fc 00 fc 8c 02` → core 0x0280 = 640 / 32 = **20.00 °C**,
ambient 0x028C = 652 / 32 = **20.375 °C**.

Evidence: hand test (core 20 → 32 °C with the tip in a hand, ambient up to 34 °C with the
ceramic end in a hand), then the TM7 cook: core 5.2 → 65.0 °C, and the TM7 screen showed the
same core values at five checkpoints (11, 13, 14, 30 and 40 °C). Not yet
calibrated against a reference thermometer.

### 4.2 `EstimatorCookStatus`: notification every ≈ 1 s — mostly established

31 bytes. All multi-byte fields are little-endian.

| Bytes | Type | Meaning | Status |
| --- | --- | --- | --- |
| 0 | u8 | **probe reach**: `00` probe heard; `01` the charger has lost the probe and repeats the last temperatures; `03`, then `05`, for one or two frames each as the probe returns, with fresh temperatures | `00` and `01` established (two out-of-reach tests). `03` and `05`: hypothesis, steps of the return |
| 1 | u8 | **cook state**, see § 4.7 (`00` idle, `01` target set, `02` cooking, `06` target reached) | established for these four values |
| 2-3 | i16, 1/32 °C | **core**, identical to `ProbeTemp` word 0 | established |
| 4-5 | i16, 1/32 °C | **ambient**, identical to `ProbeTemp` word 5 | established |
| 6-7 | i16, 1/32 °C? | 0 at rest and in state 01; in state 02 a core-like value a few 1/32 °C below bytes 8-9; froze at 64.6 °C when the target was reached | hypothesis: smoothed or predicted core |
| 8-9 | i16, 1/32 °C? | 0 at rest; 372 (11.6 °C) in state 01; in state 02 tracks the current core | hypothesis: estimator's core input |
| 10-13 | u32, seconds | **estimated remaining time**; `0xFFFFFFFF` = no estimate yet; 0 once the target is reached, and 0 in state `00` (at rest or after a cook), which means none | **established**: matched the TM7 screen three times (45, 40, 16 min) |
| 14-17 | u32 | `0xFFFFFFFF` before the first estimate, then 0 for the whole fish cook | hypothesis: resting time (none for fish) |
| 18-21 | i32, seconds | **time since state 02 began**; negative means none: `0xFFFFFFFF` (−1) before state 02, `0xFFFFFF7F` (−129) after the cook was reset | established. Hypothesis: computed as time since setup minus the setup-to-cooking delay (129 s in this cook), so it goes negative when the setup counter resets |
| 22-25 | u32, seconds | **time since the cook was set up** (state 01); `00000000` at rest | established |
| 26 | u8 | `0x50` = 80 throughout | hypothesis: probe battery % |
| 27 | u8 | `0x50` = 80 throughout | hypothesis: charger battery % |
| 28 | i8, dBm | **probe → charger signal strength**, equal to `ProbeRssi` | established (1,200 of 1,200 frames) |
| 29-30 | u16 | **CRC-16/XMODEM** (poly 0x1021, init 0x0000, no reflection, xorout 0) over bytes 0-28 | established (50 of 50 frames) |

Real frame at rest: `0000 9402 e002 000000000000000000000000 ffffffff 00000000 50 50 d5 1aa6`
→ core 20.625 °C, ambient 23.0 °C, signal −43 dBm.

**Out of reach** (two tests, established): for about 6 s after the probe's last `ProbeTemp`, the
frames keep byte 0 = `00` and repeat the last temperatures. Then byte 0 turns `01` and `StatusCmd`
notifies `01`, as it does on docking (§ 4.5), so only byte 0 tells a loss apart. The frames keep
their pace of about one per second, and byte 28 keeps changing while no probe is heard. On the
return, `03` brings fresh temperatures, `05` comes with `StatusCmd` back to `00`, and `00` follows
within about 2 s.

**The remaining-time estimate is computed by the charger, and the TM7 displays it, though not
only it.** In the fish cook, the TM7's "no time estimate" matched the `0xFFFFFFFF` value, and its
45, 40 and 16 min matched the field (2,671, 2,382 and 960 s) rounded to the nearest or upper
minute; three readings cannot tell which. In the brioche cook, the TM7 showed 50 min left, an end
within a minute of the real one, 10 minutes before the field held an estimate. A guided recipe
ran on the TM7, as the maintainer reported. The TM7 then had an estimate the field did not give:
its own estimator's, the guided recipe's or one from a source not identified, which one cook does
not tell apart (hypothesis: the field was not recorded, but the app showed "Estimating" in state
`02`, which it does only while the field holds none, and rejected no frame; § 6, question 11).
Behaviour of the field:

- **First estimate** 7 min after state 02 began with the core at 13 °C (fish), 17 min after it
  with the core at 31 °C (brioche). Hypothesis from these two cooks: it comes once the core has
  risen by about 8 °C since state 02.
- **Recomputed every 32 s** (median; between 32 and 58 s), not counted down in between (fish).
- **Fish: pessimistic at first, then converging**: the predicted end time was 25 min late at the
  first estimate, 4 min late with 17 min to go, under 1 min off in the last 9 min, and 7 s early
  in the last 2.5 min.
- **Brioche, as the app showed it: pessimistic at first, then early**: about 46 min late at the
  first estimate, right 31 min before the end, up to 10 min early for 20 minutes, within a minute
  in the last 4. Most of that earliness was the field's own: the app meets a higher estimate at
  half the clock's speed, but turns approximate when one lands more than 2 min from what it shows,
  so 23 min before the target the field's end time was at least 8 min early (deduction from the
  app's rule; the field was not recorded).

⭐ This single characteristic is enough for the app: state, core, ambient, remaining time,
elapsed time, signal and batteries, once per second, with a checksum to reject a damaged frame.

### 4.3 `ProbeRssi`: notification every ≈ 1 s — established

1 byte, int8, dBm. Between −70 and −37 dBm with the probe next to the charger on a desk; between
−88 and −51 dBm with the probe in a closed oven and the charger less than 1 m away. The signal
drops when a hand covers the ceramic end (the antenna is probably there).

### 4.4 Batteries — hypotheses

- `ProbeBattery` = `08 00`: 8 tenths, i.e. 80 % (MEATER formula `(b0 + b1) × 10`)? Consistent
  with byte 26 of § 4.2. Unchanged after a 30 min cook. It also notifies 3 to 4 s before the
  readings resume after a loss (two out-of-reach tests).
- `M+Battery` = 3 bytes: byte 0 = `0x50` = 80 % (charger)? Byte 2 = state:
  `0x0f` with the probe out, then `0x80` → `0x85` when the probe is docked again (probe present, charging?).

### 4.5 Docking the probe — established

`M+Battery` `50000f` → `500080` → `500085`, `StatusCmd` notifies `01`, then the charger
disconnects: about 5.5 s after `500080` and 4 s after `StatusCmd`, in both sessions, and about
5 s and 4 s in both out-of-reach tests (the bench logs disconnections to the second).

### 4.6 `ProbeInfo`

24 bytes: 10 bytes that vary per probe + ASCII `1.3.17_5` (probe firmware) + zeros.
The first 10 bytes may be the probe identifier (hypothesis).

### 4.7 `EstimatorCookSetup` and cook states — partly established

7 bytes, written by the TM7 when a Sensor cook starts (seen by polling, then mirrored as the
state changed):

| Bytes | Type | Meaning | Status |
| --- | --- | --- | --- |
| 0 | u8 | **cook state**, same value as byte 1 of `EstimatorCookStatus` | established |
| 1-2 | i16, 1/32 °C | **target core temperature**: `0x0820` = 2080 / 32 = **65.0 °C** | established (target set to 65 °C on the TM7) |
| 3-6 | 4 bytes | all zero for the manual TM6 and TM7 targets, varying with the tested TM6 meat and baking profiles | differences established, meanings open |

In the [first TM6 comparison](research/2027-01-01-tm6-profiles.md), two medium beef cuts at
60 °C differed only at byte 4. A [second comparison](research/2027-01-02-tm6-profiles.md)
covered all six levels for beef rump roast. Byte 5 ran from `01` to `05` for the first five,
then jumped to `13` (decimal 19) for fall-apart. Medium gave `03` for lamb, pork and beef.

At 96 °C, the TM6 gave different values in bytes 3–4 for bread and cake. Both had zeros in
bytes 5–6. Only manual mode gave four zeros in this comparison. The TM7 fish target was
[also set manually](research/2026-12-16-tm7-cook.md#setup).

**Hypotheses for state `01`.** Bytes 3, 4 and 5 may identify the food category, profile
and doneness respectively. Four zero bytes may mean no food profile is selected. The
meaning of byte 6 is open.

The following timeline is from the TM7 cook.

| State | When | Seen at |
| --- | --- | --- |
| `00` | idle, no cook set | at rest |
| `01` | target set on the TM7, probe not yet in the heat | T+0:00 |
| `02` | cooking: started when the ambient passed ≈ 40 °C, 1 min 30 s after the probe went into the oven | T+2:09 |
| `06` | **target reached** (core 65.00 °C, remaining time 0) | T+28:43 |
| `00` again | cook ended: total-time counter reset, target kept in `EstimatorCookSetup` bytes 1-2 | T+31:23, 2.5 min after the target. Brioche cook: about 18 s after the target, the dish still in the oven (hypothesis: the app ended the cook then, which it does only on `00`; frames not recorded). Cause to confirm |
| `03`-`05` | not seen; probably resting phases of meat profiles | hypothesis |
| not read | the TM7 switched off in the middle of a cook: a state other than `00`, `01`, `02` and `06`, the only kind that makes the app show no cook under way while it keeps the cook; then `00` once the TM7 is switched on again, the cook ended unreached | duck cook, for 6 to 11 min; hypothesis from what the app showed, frames not recorded |

Whether the charger or the TM7 moves the state forward is not known: both characteristics
changed within one second.

### 4.8 The ambient value is not the oven temperature — established

The oven had been preheating for about 22 min, at a setting that delivers about 200 °C (measured
independently with a reference air probe), when the probe went in. The Sensor's ambient started at
19 °C, rose by about 14 °C/min, and only reached 162 °C after 16 min and 179 °C after 28 min. The
ceramic end has to heat up, and the stem conducts heat into the cold food. MEATER probes are known
for the same under-reading.

App consequence: label the value "ambient (probe)", never "oven".

### 4.9 `ChargerTemp`

`6002` = 19.0 °C on the desk. During the oven cook it alternated between `0002` (16.0 °C) and
`6002` (19.0 °C) a few times per minute. The 1/32 °C scale is a guess; the toggling is not
explained. Rotisseur does not use it until it is: open question 7 (§ 6) says what to look for.

## 5. Safety rules for any experiment

1. **Read and subscribe only.** Subscribing writes the standard 0x2902 descriptor, which is safe.
2. ⛔ **No write** to `ProbeLogState`, `ProbeCookSetup`, `StatusCmd` or `EstimatorCookSetup`
   until their format is fully known. The target format of `EstimatorCookSetup` is now known,
   but writing it from a client would compete with the TM7: not needed for a read-only app.
3. ⛔ **No encrypted pairing ("bond")** from a phone or the Mac: reading does not need it, and it
   could take one of the 2 slots or break the pairing with the TM7.

## 6. Open questions

1. What do states `03`-`05` and bytes 14-17 (resting time?) mean for meat profiles? What do bytes
   3-6 of `EstimatorCookSetup` mean? Do the TM6 differences (§ 4.7) also occur on the TM7?
2. Meaning of bytes 6-9 of `EstimatorCookStatus`, and of values `03` and `05` of byte 0 (§ 4.2).
3. What happens without a TM7: does a cook set up from a phone (Cooking Center) use the same characteristics?
4. What the charger sends about a running cook while it has lost the probe: neither out-of-reach
   test had one (§ 4.2). And when the probe stops advertising on its own after its return (§ 1).
5. Battery scales, over a long cook or a low battery.
6. Calibration of core and ambient against a reference thermometer with an air probe (water,
   oven), and the ambient lag.
7. What `ChargerTemp` measures (§ 4.9), and why it toggles between two values. Every bench capture
   subscribes to it, but the fixtures leave it out: compare its toggles in the raw captures with
   what changes around the charger (room temperature, distance from the oven, probe docked or out,
   charger battery charging) and with the cook's own timeline.
8. What the Thermomix screen shows once a cook ends (state `00` after `06`, § 4.7): whether it
   still shows the target that `EstimatorCookSetup` keeps, and what ended the cook. The driver
   reports no target in the idle state, a choice to revisit: note the screen at that moment
   during the next recorded cook. The brioche cook ended about 18 s after its target, the dish
   still in the oven, against 2.5 min in the fish cook; whether the TM7 was touched then is not
   known. Next recorded cook: note also whether anything is done on the TM7 at the target.
9. Whether the probe or its charger signals a core far past the target. The maintainer has seen
   the Thermomix show a red warning then; no recording shows it. The recorded cook went 4.8 °C
   over its 65 °C target with no field that looks like a flag: in its `06` statuses only the
   temperatures, bytes 8-9, the counters, the signal and the CRC change, bytes 6-7 stay at
   `0x0814` (64.6 °C), and `EstimatorCookSetup` stays `06200800000000`. Bench test: leave the
   probe in the food past the target until the warning shows, note the time and the core the
   screen shows, and record every characteristic.
10. Whether a target changed once `06` shows sends the cook back to `02`, then to `06` at the new
    target. Rotisseur's alerts assume it does (`docs/UX.md`, E6), a hypothesis: no recording has
    a target changed during a cook. Bench test, read-only: raise the target on the Thermomix once
    `06` shows, for example from 65 °C to 70 °C, and record every characteristic until the new
    target is reached.
11. Where the TM7's early estimate comes from (§ 4.2): in the brioche cook it showed a right
    remaining time 10 minutes before the field held one, while a guided recipe ran on it. Its own
    estimator, the guided recipe's time, or a characteristic Rotisseur does not read: one cook
    does not tell. Next recorded cook: keep the field from the start of state `02`, note the
    TM7's screen every few minutes, and whether a guided recipe runs; a cook without one would
    give a comparison.
12. What the charger sends once the TM7 switches off after a cook, and whether a client that
    stays connected keeps receiving the probe's temperatures while the dish cools. When the TM7
    switched off after the brioche cook is not known: note it on the next cook. Half answered in
    the duck cook, where the maintainer switched the TM7 off on purpose in the middle of the cook,
    before the target, following on the phone seeming enough: the charger kept the link, with no
    disconnection, until the probe was docked about 7 minutes after the TM7 was switched on again
    (established). Meanwhile the app showed no cook under way, and the TM7 switched on again ended
    the cook unreached: by elimination in the app's code, an unknown state, then `00` (§ 4.7,
    hypothesis). Hypothesis from the maintainer: switching off, the TM7 tells the probe to stop
    following the cook. The duck cook rules it out as a `00` at the switch-off, which would have
    ended the cook then and not at the restart; whether the unknown state is that stop, it cannot
    tell. Not read: the state byte, and whether the temperatures kept coming. Next recorded cook:
    the frame log on before the cook, the moments the TM7 switches off and on noted as times from
    the cook's start, and the state sent just after the switch-off.
