<h1 align="center"><img src="docs/logo.svg" width="112" alt="Rotisseur logo"><br>Rotisseur</h1>

<div align="center">

[![CI][ci-badge]][ci]
[![Android APK][apk-badge]][apk]
[![ESPHome gateway][esphome-badge]](esphome/README.md#importing-the-package)
[![Licence: Apache-2.0][licence-badge]](LICENSE)

</div>

[ci-badge]: https://img.shields.io/github/actions/workflow/status/jeje/rotisseur/ci.yml?branch=main&event=push&label=CI
[ci]: https://github.com/jeje/rotisseur/actions/workflows/ci.yml?query=branch%3Amain
[apk-badge]: https://img.shields.io/github/v/release/jeje/rotisseur?filter=android-v*&label=Android%20APK
[apk]: https://github.com/jeje/rotisseur/releases/latest
[esphome-badge]: https://img.shields.io/github/v/release/jeje/rotisseur?filter=esphome-*&label=ESPHome%20gateway
[licence-badge]: https://img.shields.io/github/license/jeje/rotisseur

**Your roast, at a glance: follow a Thermomix® Sensor from your phone.**

Core temperature, time left and when it will be ready, in a notification, while the oven does
the work.

<p align="center">
  <img src="android/ui/src/test/screenshots/following-c5-light-en.png" width="280"
    alt="Cook screen, light theme, in English: core at 52 °C of 65 °C, ready around 19:42">
  <img src="android/ui/src/test/screenshots/following-c5-dark-fr.png" width="280"
    alt="The same cook screen, dark theme, in French">
</p>
<p align="center"><sub>The cook screen, light and dark, in English and French, as the app's
screenshot tests render it.</sub></p>

## Why Rotisseur

In a classic kitchen brigade, the *rôtisseur* is the station chef who watches the roasts.
Vorwerk no longer offers a way to watch a Thermomix Sensor from a phone: the Cooking Center app
does not run on recent Android versions, and Cookidoo shows nothing while the probe is paired
with a TM7. Rotisseur reads the probe over Bluetooth Low Energy, through its charger, right next
to your Thermomix.

## What it does

✅ built and tested · 🚧 being built · 🔜 planned

Tested on frames recorded during real cooks, and on a phone where the table says so. The app has
followed one whole real cook on a phone; the Android stage closes once the checks it left open
pass.

| Feature | Status |
| --- | --- |
| 🌡️ **Core and ambient temperatures**, and the target you set on the Thermomix | ✅ on screen and in the notification |
| ⏱️ **Honest time left**: "Estimating…", then "about 15 min", then a countdown and the time it will be ready | ✅ decided in the core, shown on screen and in the notification · on a phone: seen during a real cook |
| 📲 **Pairing in a few taps**: a first-run wizard, then Android's dialog. No location permission. Saved probes in a list, nearby or not | ✅ checked on a phone |
| 📴 **Following in the background**, screen off: it reconnects on its own, and starts when you take the probe out of its charger | ✅ checked on a phone · a whole cook with the phone locked: not yet |
| 🤝 **Next to your Thermomix**: the charger serves the TM7 and your phone at once | ✅ measured on a real cook |
| 🏠 **Home Assistant**: an ESPHome board next to your Bluetooth proxy shows the cook as seven entities, imported as a package from a release tag, on an ESP32, ESP32-S3, C3 or C6 | ✅ built and tested, the package compiled for each chip · 🚧 on a board from a release tag, and a real cook |
| 🔔 **Live notification** on the lock screen, a Live Update on Android 16 and later: the core on its way to the target, and when the cook will be ready | ✅ ongoing notification checked on a phone · Live Update: promoted on a phone, its text, bar and target checked on a phone without a cook · during a real cook: the notification's text checked, its promotion and bar not yet |
| ⏰ **Alerts**: target reached, probe lost, cook ended | ✅ · on a phone, during a real cook: target reached, also on the watch, and cook ended · probe lost, and cook ended on the watch: not yet |
| 📉 **The cool-down followed**: once the cook ends, the core goes on falling on screen and in the notification, silently, for 2 hours or until the probe is back in its charger | ✅ tested off the phone, the app started on a phone · during a real cook: not yet |
| 🩺 **Problems shown, not hidden**: frames that keep arriving cut short or damaged show as "Incomplete data" with a short code to report, on screen and in Home Assistant | ✅ tested on recorded frames · on a phone and a gateway: not yet |
| 🔒 **Read-only**: Rotisseur never changes the probe's settings. No account, no cloud | ✅ by design ([safety rules](docs/PROTOCOL.md#5-safety-rules-for-any-experiment)) |
| ⌚ **On your watch**: the cooks your phone follows, on a Wear OS watch paired with it, as a dial whose ring fills on the way to the target, in the phone's words, and "Phone out of reach" when it goes. Its tile, complication and icon on the watch face come next | 🚧 cook screen tested off a watch, drawn in tests on a large and a small round watch · on a watch: not yet · 🔜 tile, complication, ongoing activity |
| 🌗 **Light and dark, English and French**, following the phone's settings | ✅ |
| 🔥 **Its own logo**, a flame with a rooster inside: on the home screen, themed with the phone's colours, at the head of each notification, lighting up at launch, and riding the Live Update's bar | ✅ icon, themed icon and launch checked on a phone · in the notifications during a cook: not yet |
| 📏 **Readable across the kitchen**, on a folded or unfolded phone, and with large text | ✅ folded, checked on a phone · unfolded: not yet |
| 📦 **A signed APK after each merge**, in the project's releases, installing over the previous one, with the watch's beside it | ✅ checked on a phone: the second release over the first, its paired probe kept · the watch's APK: not yet |
| 📜 **Version and licences in Settings**, the Rust crates' included | ✅ |

## How it works

```mermaid
flowchart LR
  probe["Probe<br/>in the roast"]
  charger["Charger<br/>relays the readings"]
  tm7["Thermomix TM7"]
  phone["Your phone<br/>Rotisseur"]

  probe --> charger
  charger -- "Bluetooth LE" --> tm7
  charger -- "Bluetooth LE" --> phone
```

The charger accepts two Bluetooth clients at once: the Thermomix keeps one, Rotisseur takes the
other. An ESPHome gateway can take that second place instead and share the cook with Home
Assistant; later, with every phone and Mac in the house too.

## Get the app

Each merge that changes the app attaches a signed APK to the project's releases, which installs
over the previous one; [`docs/RELEASE.md`](docs/RELEASE.md#installing) says how. The watch's APK
sits beside it, installed over the watch's wireless debugging
([`docs/RELEASE.md`](docs/RELEASE.md#on-a-watch)).

You will need a Thermomix Sensor with its charger, and an Android 12 or later phone; for the
watch, a Wear OS 4 or later watch paired with it.

## What's next

1. **Android app**, now: the checks a first real cook on a phone left open, the watch's among
   them.
2. **Gateway**: an ESPHome board monitors the probe: Home Assistant first, released as a package
   since `esphome-1`, awaiting a trial on a board and a real cook; then MQTT and the app.
3. **Second probe**: the ThermoPro TP90x family, with Rotisseur's own time estimate.
4. **macOS**: a menu bar app and widget, through the gateway.
5. **Publication**: the repository is public; Google Play testing comes next. An iOS app waits
   for a contributor with an iPhone.

Stages and their exit checks: [`docs/ROADMAP.md`](docs/ROADMAP.md).

## Under the hood

The core is written in Rust, without the standard library and without heap: it decodes each
probe and decides what to show, so every client shows the same thing. The Android app links it
through UniFFI; the ESPHome gateway links it through its C interface, prebuilt for each chip at
a release tag. Every decoder is tested
against frames recorded during real cooks, under [`probes/`](probes/), and every change of
behaviour goes through an OpenSpec change, under [`openspec/`](openspec/).

| To… | Read |
| --- | --- |
| Understand the probe's protocol, established and hypothesis | [`docs/PROTOCOL.md`](docs/PROTOCOL.md) |
| See how the core is built | [`docs/ARCHITECTURE.md`](docs/ARCHITECTURE.md) |
| See the screens, their states and their words | [`docs/UX.md`](docs/UX.md) |
| Know why a technical choice was made | [`docs/decisions/`](docs/decisions/) |
| Contribute, as a person or a coding agent | [`AGENTS.md`](AGENTS.md), [`docs/WORKFLOW.md`](docs/WORKFLOW.md) |
| Check what a word means | [`CONTEXT.md`](CONTEXT.md) |
| Read a problem code, such as F1 | [`docs/PROBLEM-CODES.md`](docs/PROBLEM-CODES.md) |
| Read the app's logs over adb, raw frames included | [`docs/DIAGNOSTICS.md`](docs/DIAGNOSTICS.md) |
| Log the raw frames a gateway receives | [`esphome/README.md`](esphome/README.md#frame-log) |

`just setup` installs the tools, then `just check` runs every check that CI runs.

## Licence and notices

Apache License 2.0, see [`LICENSE`](LICENSE) and [`NOTICE`](NOTICE).

Independent project, not affiliated with, endorsed by or supported by Vorwerk. No Vorwerk or
Apption Labs SDK or proprietary documentation is used, nor any decompiled code. Community MEATER
projects were consulted only to compare public identifiers and formats. "Thermomix" and
"Thermomix Sensor" are trademarks of Vorwerk, "MEATER" of Apption Labs, used here only to identify
the hardware. Project practices are inspired
by [Erik Sutton](https://github.com/erik-sutton95)'s apps (OpenPocketCine, OpenInstaCine).
