# 2026-12-23: TP904, GATT table and silent subscription

Captures 1 and 2 of
[`2026-12-23-thermopro-tp90x-sources.md`](2026-12-23-thermopro-tp90x-sources.md#captures-to-make-on-the-tp904),
from the Mac bench ([`tools/ble-lab/README.md`](../../tools/ble-lab/README.md)), read-only: the
bench scanned, connected, read and subscribed (the standard CCCD write), and wrote nothing else.
Raw captures stay outside the repository; no address or identifier is reproduced here.

## Conditions

- One TP904, switched on just before, both probes plugged in, its display showing 19 °C and
  18 °C at room temperature.
- The Mac a few tens of centimetres away (signal about −45 dBm).
- No other client: the vendor app was not running.
- Four connections in a row, seconds to minutes apart.

## GATT table

macOS hides the Generic Access and Generic Attribute services; the TP904 shows two others and no
Device Information service.

| Service | Characteristic | Properties | Read value |
| --- | --- | --- | --- |
| `0917fe11-5d37-816d-8000-00805f9b34fb` | `09170001-…` | write without response | (not readable) |
| | `09170002-…` | read, notify | 25 bytes: `03 80`, then ASCII `app-2.8.0-20240326.1000` |
| `1086fff0-3343-4817-8bb2-b32206336ce8` | `1086fff1-…` | read, write | 20 zero bytes |
| | `1086fff2-…` | read, notify | 20 zero bytes, three reads in a row |

The ATT MTU negotiated with the Mac is 515. The ASCII text in `09170002` reads as a firmware
version and build date; the same text would be on every TP904 with that firmware, so it is not a
unit identifier. The purpose of the `0917fe11` service is unknown.

## Silent subscription

Subscribed to both notifying characteristics and wrote nothing. The plan was to wait 2 minutes;
the link never lasted that long.

| Finding | Evidence | Status |
| --- | --- | --- |
| **No reading arrives on `fff2` without a write** | 0 notifications on `fff2` on 2 subscribed connections; three reads of `fff2` return 20 zero bytes | established |
| `09170002` notifies `0080` once, right after the subscription | same 2 bytes on each subscribed connection | established; meaning unknown |
| **The link ends 28 to 29 s after connecting**, subscribed or not | 28.4 s, 28.9 s and about 29 s on three timed connections; a fourth had ended when checked about 40 s after connecting | established |
| The thermometer ends it, not the Mac | the bench never asked to disconnect, and holds the Thermomix Sensor charger's link for 19 minutes ([first analysis](2026-12-16-first-analysis.md)) | hypothesis, strong |
| The TP904 stops advertising while a client holds its link, and advertises again once it drops | an 8 s scan during a connection did not see it; one after the drop did | established |
| A new connection succeeds a few seconds after a drop | four connections, about 2 s each to connect | established |

## Consequences

- **The gate of task 1.2 is reached: the TP904 needs a write before it sends any reading.** The
  timeout fits the community hypothesis of a login written on `fff1`, which no clean source
  documents ([sources log](2026-12-23-thermopro-tp90x-sources.md)).
- A driver that never writes cannot read the TP904, and its link would last 29 seconds. The
  driver therefore waits for the maintainer's decision on learning the handshake (capture 3: the
  vendor app's session from the phone's Bluetooth log), then for a change that brings a
  documented write into the driver contract (`probe-drivers` › Read-only connection).
- **Only one client at a time**: while the bench, the phone or a gateway holds the link, nobody
  else discovers the TP904. Capture 8 is answered for discovery; whether a second client can
  still connect to a known address is untested.
- Captures 4 to 7 need readings, so they wait for the handshake.

## Capture 3: the vendor app's session, from the phone

Same day. The phone is an Android phone on a user build. The vendor
app, already installed and set up, connected to the TP904 by itself and showed both probes
(19 °C and 18 °C); it was started three times, and its unit was switched to °F and back.

| Finding | Evidence | Status |
| --- | --- | --- |
| The shell cannot set `persist.bluetooth.btsnooplogmode` | `setprop` refused, SELinux denial in the kernel log | established |
| The developer option turns the full HCI log on | option set to "Enabled", Bluetooth restarted | established |
| `adb bugreport` carries no `btsnoop_hci.log` on this build | two bugreports, no file under `FS/data/misc/bluetooth/logs` | established |
| Its `BTSNOOP_LOG_SUMMARY` holds HCI commands and events only | btsnooz v2 decoded: 6,990 packets, none of them ACL, so no ATT | established |
| The "HCI snoop log socket" option opens no socket | option on, no listener on port 8872 | established |
| The phone maker's dump tool copies no snoop log | only Bluetooth firmware dumps under `log/bluetooth` | established |

**Capture 3 is not done**: the exchange that opens the readings stays unobserved. Ways that do not
need the vendor's code: a phone that puts the full log in its bugreport (a Pixel, or any
userdebug build), the vendor's iOS app with Apple's Bluetooth logging profile, or an
over-the-air sniffer (an nRF52840 dongle with Wireshark) beside the phone and the TP904.
