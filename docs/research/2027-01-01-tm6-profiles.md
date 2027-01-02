# 2027-01-01 — TM6 meat profiles and a manual target, read-only

At 60 °C, beef rump and beef fillet, both medium, differed only at byte 4 of
`EstimatorCookSetup`. This addresses part of the first open question in
[the protocol notes](../PROTOCOL.md#6-open-questions).

## Method

The operator selected each target on a TM6. An ESP32 polled the charger's
`EstimatorCookSetup` characteristic over BLE while the probe stayed cold. The ESP32 only read
the settings during these comparisons. The operator confirmed the order of the fillet tests.
The first beef cut and the pork doneness are unknown.

## Observations

All six selections put the charger in state `01` (target set). Bytes 1–2, read as a
little-endian integer in 1/32 °C, matched the selected target. For example, 60 °C gives
1920 units (`0x0780`). The table shows the remaining four bytes in hex, counting from byte 0.

| TM6 selection | Doneness | Target | Byte 3 | Byte 4 | Byte 5 | Byte 6 |
| --- | --- | ---: | --- | --- | --- | --- |
| Beef, cut unknown | Medium | 60 °C | `05` | `3F` | `03` | `01` |
| Manual | — | 60 °C | `00` | `00` | `00` | `00` |
| Beef rump | Well done | 74 °C | `05` | `05` | `05` | `01` |
| Beef rump | Medium | 60 °C | `05` | `05` | `03` | `01` |
| Pork fillet | Unknown | 63 °C | `03` | `0E` | `03` | `01` |
| Beef fillet | Medium | 60 °C | `05` | `41` | `03` | `01` |

## What the comparisons tell us

- **Byte 4** distinguishes the two known beef cuts at the same target and doneness.
  It also stayed at `05` across both rump settings. A cut or profile identifier is plausible.
- **Byte 5** was the only one of these four bytes to change between the two rump settings.
  Doneness and target changed together. A doneness code is a hypothesis.
- **Byte 3** was `05` for all beef selections and `03` for the one pork selection.
  More cuts and species are needed to test whether it identifies a food category.
- **Byte 6** was `01` for every meat selection and `00` for the manual target. Its meaning
  is open. The TM7 fish cook in § 4.7 also had zeros in bytes 3–6. Its target was
  [set manually on the TM7](2026-12-16-tm7-cook.md#setup) too. One hypothesis is that four
  zeros mean no meat profile is selected.

These comparisons cover one charger before heating. They leave the resting states and
the meaning of the profile values on other models open.
