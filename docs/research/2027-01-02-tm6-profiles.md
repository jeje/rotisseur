# 2027-01-02 — TM6 doneness levels and baking profiles, read-only

This follows up on the [first TM6 comparison](2027-01-01-tm6-profiles.md) and
[open question 1](../PROTOCOL.md#6-open-questions).

## Method

The operator confirmed each selection on a TM6 and kept the probe cold. An ESP32 polled
the charger's `EstimatorCookSetup` over BLE. For beef, the path was Beef → Roast → Rump
roast. The operator tested the six available levels in menu order. After navigating back,
the last option was missing. Reopening the selection from the main menu made it available
again on this TM6.

For both baking profiles, the TM6 suggested 96 °C and required a temperature selection.
The operator accepted both suggestions, then set 96 °C directly in manual mode.
The labels below are approximate English translations. Menu positions start at one, byte
positions at zero. Byte values are hexadecimal.

## Observations

Each selection was read back in state `01`. The table gives the target decoded from bytes 1–2
in units of 1/32 °C, followed by the four profile bytes.

| Selection | Doneness | Target | Byte 3 | Byte 4 | Byte 5 | Byte 6 |
| --- | --- | ---: | --- | --- | --- | --- |
| Beef rump roast | 1 · Rare | 52 °C | `05` | `42` | `01` | `01` |
| Beef rump roast | 2 · Medium rare | 57 °C | `05` | `42` | `02` | `01` |
| Beef rump roast | 3 · Medium | 60 °C | `05` | `42` | `03` | `01` |
| Beef rump roast | 4 · Medium well | 68 °C | `05` | `42` | `04` | `01` |
| Beef rump roast | 5 · Well done | 74 °C | `05` | `42` | `05` | `01` |
| Beef rump roast | 6 · Fall-apart | 95 °C | `05` | `42` | `13` | `01` |
| Pork fillet | Medium | 63 °C | `03` | `0E` | `03` | `01` |
| Lamb fillet | Medium | 60 °C | `01` | `56` | `03` | `01` |
| Bread, basic bread dough | — | 96 °C | `07` | `21` | `00` | `00` |
| Cake, simple batter | — | 96 °C | `06` | `33` | `00` | `00` |
| Manual | — | 96 °C | `00` | `00` | `00` | `00` |

## What changed

- **Byte 5 tracked the selected level on this roast.** The first five levels gave
  `01` through `05` in order. The sixth, fall-apart, gave **`13` (decimal 19)**.
  A decoder cannot infer all codes from menu positions. Bytes 3, 4 and 6 stayed fixed.
- **Byte 4 distinguished the roast selection.** At both medium (60 °C) and well done
  (74 °C), the earlier rump selection had `05` and this roast had `42`. The earlier
  menu path was not recorded. A profile identifier remains a hypothesis.
- **Byte 3 varied across meats.** At medium it was `01` for lamb fillet, `03` for pork
  fillet and `05` for beef rump roast. Byte 5 was `03` in all three cases, including pork
  at 63 °C. These observations support a food category at byte 3 and a doneness code at
  byte 5. More profiles would be needed to generalise either mapping.
- **Pork fillet reproduced the earlier result.** The operator confirmed medium this time.
  All seven bytes matched the first pork selection, whose doneness was unrecorded.

## Three ways to set 96 °C

The three 96 °C selections shared the state and target bytes. The two baking profiles
had distinct values in bytes 3–4, even though both required the operator to confirm the
temperature. Only manual mode gave four zeros. This supports the hypothesis that an
all-zero tail in state `01` means no food profile is selected. A non-meat profile can
still carry a profile code.

Byte 6 was `01` for every meat profile tested and `00` for both baking profiles and manual
mode. Its function remains unknown. There was no heating, so this test says nothing about
resting states or bytes 14–17 of `EstimatorCookStatus`.
