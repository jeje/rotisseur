# ThermoPro TP904

A wireless thermometer with two wired probes, the second probe family of stage 5
([`docs/ROADMAP.md`](../../docs/ROADMAP.md)). Its driver, `rotisseur-thermopro-tp904`, writes
the login below and decodes the readings that follow.

[`fixtures/advertisement-tp904.json`](fixtures/advertisement-tp904.json) is its advertisement,
with each packet apart, in the format of the Thermomix Sensor fixtures
([`../thermomix-sensor/fixtures/README.md`](../thermomix-sensor/fixtures/README.md)). Evidence:
[`docs/research/2026-12-17-advertising.md`](../../docs/research/2026-12-17-advertising.md).

| Field | Packet | Value | Status |
| --- | --- | --- | --- |
| Address type | | **random static** (type 1), **fixed**: unchanged after a power cycle. The address itself is not reproduced | established |
| Local name | advertising | `TP904` | established |
| Transmit power | advertising | 0 | established |
| Advertised service UUID | scan response | `1086fff0-3343-4817-8bb2-b32206336ce8` | established |
| Manufacturer data, service data | | none | established |
| Measurements in the advertisement | | **none**: identical with no probe, one or two plugged in; reading a temperature requires a connection | established |

Its driver will recognise it by its exact name, which the advertising packet carries: the service
travels in the scan response, which passive scanners never receive.

Connected from the Mac bench, read-only
([`docs/research/2026-12-23-tp904-silent-subscription.md`](../../docs/research/2026-12-23-tp904-silent-subscription.md)):

| Fact | Status |
| --- | --- |
| Services: `1086fff0-…` with `fff1` (read, write) and `fff2` (read, notify), and `0917fe11-…` with `09170001` (write without response) and `09170002` (read, notify); no Device Information service | established |
| **No reading without a write**: `fff2` stays silent once subscribed and reads as 20 zero bytes | established |
| **The link ends about 29 s after connecting** when the client writes nothing | established; that the thermometer ends it is a strong hypothesis |
| One client at a time: the TP904 stops advertising while a client holds its link | established |

## Login

The TP904 sends no reading, and closes the link after about 29 s, until the client writes a
login. Evidence: [`docs/research/2026-12-23-tp904-silent-subscription.md`](../../docs/research/2026-12-23-tp904-silent-subscription.md)
and [`docs/research/2026-12-23-tp904-login-trial.md`](../../docs/research/2026-12-23-tp904-login-trial.md).

| Fact | Status |
| --- | --- |
| The login is written with response to `1086fff1-3343-4817-8bb2-b32206336ce8` (`fff1`), after subscribing to `1086fff2-3343-4817-8bb2-b32206336ce8` (`fff2`) | established |
| The driver's login: `01 09 B8 3C DA E8 51 9D E7 29 F8 B6`, command `01` with nine payload bytes, the one the vendor app wrote in a recorded session | established for one TP904 |
| The TP904 accepts it with `01 02 0A 26 33`, and refuses nine zero bytes with `01 02 0F 26 38` | established |
| `0F` as the first byte of the answer means the login was refused, whatever login was written; the driver reports the refusal, and no reading comes | hypothesis: one refused login recorded, of nine zero bytes |
| It still accepts it after being switched off and on | established, one power cycle |
| After the login alone, the TP904 pushes a `30` frame every 1.5 s, and the link holds | established for 240 s |
| The TP904 sends no challenge: nothing comes on `fff2` before the login, and a login recorded in one session is accepted in a later one and after a power cycle, so it does not depend on the time | established for one TP904 |
| The login does not depend on the probe (its address, name or serial number), so another TP904 accepts it | hypothesis: not yet tried on a second TP904 |

**Why a constant.** The driver writes this login as it is, computed from nothing: the TP904
answers no challenge, and the recordings show it accepting the same bytes in a later session and
after a power cycle. Whether another TP904 accepts them is the open point. The safety net is the
refusal: a TP904 that refuses the login is reported as such (D-123), never as a lost probe. The
decision is "One login for every TP904" in the change's
[design](../../openspec/changes/add-thermopro-tp904-driver/design.md#decisions).

## Frames

From the TP904's answers on `fff2` after the login, in
[`docs/research/2026-12-23-tp904-login-trial.md`](../../docs/research/2026-12-23-tp904-login-trial.md).
Fixtures: [`fixtures/`](fixtures/README.md).

| Fact | Status |
| --- | --- |
| Every frame is `command, length, payload, checksum`, the checksum being the sum of the previous bytes modulo 256 | established: every frame of the recording |
| Notifications are always 20 bytes; the bytes after the checksum are left over from earlier frames | established |
| Once logged in, the TP904 pushes a `30` frame by itself, mostly every 0.8 to 2.0 s | established, two recordings: after the login alone, every 1.5 s with no gap over 240 s; after the app's sequence, two gaps of 7.6 s and 18.0 s not explained |
| `30`, 15 payload bytes: three bytes (`55 0C 00` or `53 0C 00`), then six probe slots of two bytes, probe 1 first | established for slots 1 and 2; the three bytes are not understood, and the first changed between two sessions |
| A probe slot holds four binary-coded decimal digits, in tenths of a degree Celsius: `01 89` is 18.9 °C | established with the °C display: the app showed 19 °C on both probes; the °F display is not recorded |
| `FF FF` is an empty slot | established for slots 3 to 6, which a TP904 never fills; a probe unplugged during a recording is not recorded yet |
| Negative temperatures, values out of range | not recorded |
| Battery | not found |
