# Security policy

## Supported versions

Only the latest release gets fixes: the latest `android-v…` for the app on the phone and the
watch, the latest `esphome-…` tag for the gateway. A fix ships in a new release, never in an older
one. [`docs/RELEASE.md`](docs/RELEASE.md) says how to install or import each.

## Reporting a vulnerability

Please do not open a public issue. Write to the maintainer through GitHub's private form:

1. Open [Report a vulnerability](https://github.com/jeje/rotisseur/security/advisories/new), also
   found under the repository's **Security and quality** tab. It takes a GitHub account.
2. Say what someone could do with the flaw, how to reproduce it, and which release you used.
3. Leave out serial numbers, device addresses, network addresses and names: the report may be
   published once the flaw is fixed.

Only you, the maintainer and the people they add can read the report and its discussion. Rotisseur
is one person's spare-time project: reports come first, but no response time is promised. Once the
fix is released, the advisory is published, and credits you if you wish.

## What counts

- The app, on the phone and the watch.
- The gateway: the ESPHome component and its package.
- The core, which decodes what it receives over Bluetooth or from the gateway's event stream.
- The workflows that build, sign and publish the releases.

A flaw in the probe, its charger or the Thermomix goes to Vorwerk, and one in ESPHome or Home
Assistant to those projects. Reports follow the clean room too: no vendor SDK, proprietary document
or decompiled code.

Known and documented: without `auth`, anyone on the local network can read the gateway's
[event stream](esphome/README.md#event-stream).
