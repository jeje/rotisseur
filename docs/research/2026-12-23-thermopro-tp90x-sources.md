# 2026-12-23 — ThermoPro TP90x: community sources

Desk research for stage 5 ([`../ROADMAP.md`](../ROADMAP.md)), before the TP904 driver
(`openspec/changes/add-thermopro-tp904-driver`). No probe was connected for this log. What the
repository has measured on a real TP904 is in
[`../../probes/thermopro-tp904/README.md`](../../probes/thermopro-tp904/README.md): its
advertisement only.

## Method

Searched in English and in Chinese (GitHub, Home Assistant and ESPHome forums, Gitee, CSDN,
Zhihu) for the TP90x family: TP902, TP904, TP920 and their siblings TP25 and TP938, which share
the same GATT service. Each project's licence and stated provenance were checked before reading
past its README: rule 3 of [`../../AGENTS.md`](../../AGENTS.md) admits community projects for
identifiers and formats, and excludes anything taken from a vendor app, SDK or firmware.

The Chinese searches found no TP90x protocol work of their own: the pages that came up point back
to the English projects and forum threads below, or are product pages.

## Sources

| Project | Licence | Provenance it states | Usable |
| --- | --- | --- | --- |
| [petrkr/thermopro-tp902](https://github.com/petrkr/thermopro-tp902) | MIT | "device behavior (Observed) and APK decompilation (Implementation)" | **no**: decompiled material |
| [melounusaty/thermopro-tp90X-home-assistant](https://github.com/melounusaty/thermopro-tp90X-home-assistant) | MIT | a fork of petrkr/thermopro-tp902; TP904 "not yet verified on a real TP904" | **no**: inherits the decompiled material |
| [Ebbe-Method/open-bbq-protocols](https://github.com/Ebbe-Method/open-bbq-protocols) | MIT | an interoperability policy that forbids decompiled code; its TP938 fixtures are a "reference-spec" taken from an ESPHome configuration, not captures | formats, as a hypothesis |
| [kwood1992/thermopro-tp25-ble](https://github.com/kwood1992/thermopro-tp25-ble) | Apache-2.0 | its own Android Bluetooth logs of a TP25, compared with petrkr's table, and one note that quotes a decompilation of the vendor app | **no**: mixes in decompiled material |
| [dermdaly/thermopro-tp90x](https://github.com/dermdaly/thermopro-tp90x) | MIT | a fork of petrkr/thermopro-tp902, "APK decompilation (Implementation)" | **no** |
| [vitalybibikov/ha-thermopro-meat](https://github.com/vitalybibikov/ha-thermopro-meat) | MIT | "reverse-engineered from the ThermoPro BBQ Android app" | **no** |
| [daniel-corbett/thermopro-cli](https://github.com/daniel-corbett/thermopro-cli) | MIT | "Decompiling the Android APK using JADX" | **no** |
| Marty's blog, ["ThermoPro reverse engineering 3: A look at the raw data"](https://martys-blog.pages.dev/posts/thermopro-3-raw-data) | none stated | observed traffic of a TP25 | formats, as a hypothesis; no code |
| [SupraSummus/thermopro-bbq](https://github.com/SupraSummus/thermopro-bbq), [patelnav/bbqlaw](https://github.com/patelnav/bbqlaw) | none | — | **no**: no licence |
| Home Assistant community thread 979618, ["ThermoPro meat thermometer TP904 gateway"](https://community.home-assistant.io/t/thermopro-meat-thermometer-tp904-gateway/979618) | forum post | an ESPHome configuration for a TP904; provenance not stated | unread: the forum refused the fetch. A search engine's excerpt shows a 12-byte write starting `01` on `1086fff1-…` after connecting, and frames starting `30` accepted at 19 or 20 bytes |

The TP90x protocol that circulates in the community starts from petrkr/thermopro-tp902, whose
`PROTOCOL.md` says it was completed from the decompiled vendor app. Every code project found
either forks it, cites it, or decompiled the app itself. Its handshake in particular, a login
packet that the client writes before the thermometer sends anything, is described there as an
algorithm with lookup tables, which only a decompiled app can show. Nothing of petrkr's or
melounusaty's is reproduced in the repository, and neither project is cited as evidence for a
claim.

## What a clean source suggests

All of this is a **hypothesis** for the TP904: it comes from a sibling (TP938) and from a source
that did not capture it, and no TP904 frame has been recorded.

| Claim | Source | Status for the TP904 |
| --- | --- | --- |
| Service `1086fff0-3343-4817-8bb2-b32206336ce8` | Rotisseur's own scan (2026-12-17) | **established**: in the scan response |
| Characteristic `1086fff1-…` takes writes, `1086fff2-…` notifies | open-bbq-protocols, TP938 | hypothesis |
| The thermometer sends readings only after a login write, an init, a clock sync, and an acknowledgement of each frame, all on `1086fff1-…` | open-bbq-protocols, TP938 notes | hypothesis, and a **blocker**: the driver contract has no write |
| Frames are `command, length, data, checksum`, the checksum being the low byte of the sum of the bytes before it | open-bbq-protocols, TP938 samples: the 5 sample frames check; Marty's blog, for the TP25's commands | hypothesis |
| Command `0x30` carries battery (percent), display unit, an alarm byte, then one 2-byte temperature per probe | open-bbq-protocols, TP938 samples | hypothesis; the TP904 would carry two |
| A temperature is 2 bytes of BCD in tenths of °C, whatever unit the display shows | open-bbq-protocols, TP938 samples: their expected values are the BCD readings converted to °F; Marty's blog, for the TP25 | hypothesis |
| The thermometer accepts one connection at a time: the vendor app cannot connect while another client holds it | open-bbq-protocols, TP938 notes | hypothesis |

The TP938 samples are consistent among themselves: every checksum matches, and every expected
value is the BCD reading converted to °F. They remain a sibling's synthetic reference, not a
TP904 recording.

## Consequences

- **Not enough to write the driver.** Without a TP904 recording the driver would decode frames
  nobody has seen, and its handshake would come from decompiled material or from an unverified
  sibling.
- **A read-only first look settles the first question.** Connected from the Mac bench, subscribed
  to every notifying characteristic and writing nothing, does the TP904 send readings? If it
  does, the driver needs no write. If it does not, the handshake must be learned from the
  thermometer itself, and the driver contract must take a write through its own change
  (`probe-drivers` › Read-only connection).
- **Learning the handshake without decompiled material** means observing what the vendor app
  sends to the maintainer's own thermometer, from the phone's Bluetooth log. Whether a driver may
  then send it is a decision for the maintainer: open-bbq-protocols' policy, for one, refuses a
  message that "presents a secret that the maker issued to control access".

## Captures to make on the TP904

In this order; each later step only if the earlier one calls for it. Raw captures stay outside
the repository; fixtures keep no address and no unit-specific byte.

1. **GATT table**, from the bench: services, characteristics and their properties, Device
   Information values (reviewed for serials before any of it enters the repository).
2. **Silent subscription**, from the bench: subscribe to every notifying characteristic, write
   nothing, wait 2 minutes with both probes plugged in. Record any frame.
3. If step 2 stays silent, **the vendor app's session**, from the phone's Bluetooth log: what it
   writes on connection and while readings flow, and whether it acknowledges each frame.
4. **Readings**, once frames flow: no probe, one, then two plugged in; each probe in iced water,
   then in boiling water, with a reference thermometer; display in °C, then in °F.
5. **Cadence**: the longest gap between two readings over 15 minutes at a steady temperature, for
   the silence threshold.
6. **Battery**: the value with fresh cells and with worn ones, before it is shown.
7. **End of the link**: thermometer switched off, then carried out of reach; what the bench sees
   and whether the thermometer reconnects.
8. **Second client**: whether the vendor app can still connect while the bench holds the link.
