# Rotisseur

**Your roast, at a glance: follow a Thermomix® Sensor from your phone.**

Core temperature, time left and when it will be ready, in a notification, while the oven does
the work.

<p align="center">
  <img src="android/ui/src/test/screenshots/cook-light-en.png" width="280"
    alt="Cook screen, light theme, in English: core at 52 °C of 65 °C, ready around 19:42">
  <img src="android/ui/src/test/screenshots/cook-dark-fr.png" width="280"
    alt="The same cook screen, dark theme, in French">
</p>
<p align="center"><sub>The cook screen, light and dark, in English and French, as the app's
screenshot tests render it. Following a live cook is being built.</sub></p>

## Why Rotisseur

In a classic kitchen brigade, the *rôtisseur* is the station chef who watches the roasts.
Vorwerk no longer offers a way to watch a Thermomix Sensor from a phone: the Cooking Center app
does not run on recent Android versions, and Cookidoo shows nothing while the probe is paired
with a TM7. Rotisseur reads the probe over Bluetooth Low Energy, through its charger, right next
to your Thermomix.

## What it does

✅ works today · 🚧 being built · 🔜 planned

| Feature | Status |
| --- | --- |
| 🌡️ **Core and ambient temperatures**, and the target you set on the Thermomix | ✅ decoded · 🚧 on screen |
| ⏱️ **Honest time left**: "Estimating…", then "about 15 min", then a countdown and the time it will be ready | ✅ decided in the core · 🚧 on screen |
| 📲 **Pairing in a few taps**: pick your probe in Android's dialog. No location permission | ✅ · 🚧 first-run wizard |
| 🤝 **Next to your Thermomix**: the charger serves the TM7 and your phone at once | ✅ measured on a real cook |
| 🔔 **Live notification** on the lock screen, a Live Update on Android 16 and later | 🔜 |
| ⏰ **Alerts**: target reached, probe lost, cook ended | 🚧 |
| 🔒 **Read-only**: Rotisseur never changes the probe's settings. No account, no cloud | ✅ by design ([safety rules](docs/PROTOCOL.md#5-safety-rules-for-any-experiment)) |
| 🌗 **Light and dark, English and French**, following the phone's settings | ✅ |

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
other. Later, a small gateway in that second place will share the cook with Home Assistant and
with every phone and Mac in the house.

## Get the app

Not yet. A signed APK will be attached to the project's releases once the Android app follows a
whole cook, notification and alerts included.

You will need a Thermomix Sensor with its charger, and an Android 12 or later phone.

## What's next

1. **Android app**, now: pairing wizard, cook screen, live notification, alerts, first APK.
2. **Gateway**: an ESP32 running ESPHome follows the probe for Home Assistant, MQTT and the app.
3. **Second probe**: the ThermoPro TP90x family, with Rotisseur's own time estimate.
4. **macOS**: a menu bar app and widget, through the gateway.
5. **Publication**: public repository, Google Play testing. An iOS app waits for a contributor
   with an iPhone.

Stages and their exit checks: [`docs/ROADMAP.md`](docs/ROADMAP.md).

## Under the hood

The core is written in Rust, without the standard library and without heap: it decodes each
probe and decides what to show, so every client shows the same thing. The Android app links it
through UniFFI; the gateway will link it as a C library. Every decoder is tested against frames
recorded during real cooks, under [`probes/`](probes/), and every change of behaviour goes
through an OpenSpec change, under [`openspec/`](openspec/).

| To… | Read |
| --- | --- |
| Understand the probe's protocol, established and hypothesis | [`docs/PROTOCOL.md`](docs/PROTOCOL.md) |
| See how the core is built | [`docs/ARCHITECTURE.md`](docs/ARCHITECTURE.md) |
| See the screens, their states and their words | [`docs/UX.md`](docs/UX.md) |
| Know why a technical choice was made | [`docs/decisions/`](docs/decisions/) |
| Contribute, as a person or a coding agent | [`AGENTS.md`](AGENTS.md), [`docs/WORKFLOW.md`](docs/WORKFLOW.md) |
| Check what a word means | [`CONTEXT.md`](CONTEXT.md) |

`just setup` installs the tools, then `just check` runs every check that CI runs.

## Licence and notices

Apache License 2.0, see [`LICENSE`](LICENSE) and [`NOTICE`](NOTICE).

Independent project, not affiliated with, endorsed by or supported by Vorwerk. No Vorwerk or
Apption Labs SDK or proprietary documentation is used, nor any decompiled code. Community MEATER
projects were consulted only to compare public identifiers and formats. "Thermomix" and
"Thermomix Sensor" are trademarks of Vorwerk, "MEATER" of Apption Labs, used here only to identify
the hardware. Project practices are inspired
by [Erik Sutton](https://github.com/erik-sutton95)'s apps (OpenPocketCine, OpenInstaCine).
