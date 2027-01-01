# Proposal

## Why

Roadmap, "Later — Wear OS companion". The roadmap kept a watch app for the case where what Wear OS
bridges from the phone falls short, and it does: the watch's companion app leaves out every
notification that cannot be swiped away, with "Live Updates bridging: disabled"
(`docs/research/2026-12-27-brioche-cook.md`, "Since this cook"). The ongoing cook
notification and its Live Update never reach the watch, so a watch shows the alerts but neither the
core, nor the time left, nor the cool-down. Reading the cook means unlocking the phone, hands
greasy, across the kitchen.

## What Changes

- **A watch app**, a module of its own under `android/`, built with Compose for Wear OS. It is the
  phone app's companion: it needs the phone app and installs beside it on the watch.
- **The phone relays its cooks to the watch.** What the phone already computed for its notification,
  the core, the target, the stage and the time left, the progress and the cook's summary, goes to
  the watch as values, in direct mode and, later, in gateway mode alike. The watch recomputes
  nothing: it puts those values in words, with the phone's strings, and lays them out.
- **The phone stays the only client of the probe.** The watch never opens a Bluetooth link of its
  own, never scans, and asks for no Bluetooth permission.
- **Watches in reach only.** The phone sends to watches it reaches directly, over Bluetooth or the
  local network, never through a cloud relay, and only to watches with the companion installed.
- **Four surfaces on the watch**: a cook screen, an ongoing activity (the app's icon on the watch
  face while a cook is followed), a tile and a complication.
- **Stale values say so.** When the phone has not been heard for 2 minutes, the cook screen and the
  tile dim the last values and say the phone is out of reach, the complication shows a dash, and
  the ongoing activity goes away.
- **The alerts stay the phone's.** Target reached, probe lost and cook ended keep reaching the watch
  as bridged notifications: the companion posts no alert of its own, so that none rings twice.
- **One release, two APKs.** The release workflow builds and signs the watch's APK with the phone's
  key, and attaches it to the same release.

## Capabilities

### New Capabilities

- `watch-companion`: the cook followed on the phone, shown on a paired watch: what the phone sends,
  to which watches, and what the watch's cook screen, ongoing activity, tile and complication show,
  stale or not.

### Modified Capabilities

None. The alerts keep the requirements of `cook-alerts`; the phone's notification keeps those of
`cook-notification`.

## Out of scope

- "Got it" from the watch's own screens, and any other action sent back to the phone: the watch
  reads, and E6's "Got it" goes on working through the bridged alert.
- Starting, stopping or pairing a probe from the watch.
- A watch that follows a probe on its own, without the phone, and any Bluetooth link from the watch.
- The Wear OS Data Layer's synced data items, which a cloud relay may carry: messages only.
- Watches that are not Wear OS, and watches paired with an iPhone.
- A watch face of Rotisseur's own.
- A distribution without Google Play services: nothing targets one today. The relay needs them on
  the phone and degrades to nothing without them. F-Droid's main repository refuses a non-free
  dependency: going there would take a build of the phone app without the relay.
- A real cook followed on a watch, and E8 on a watch: field checks, listed in the roadmap's Pending
  checks, not tasks of this change.

## Impact

Delivered in one pull request of three commits, each passing `just check` (tasks.md): the
phone's relay, then the watch app with its cook screen, then the ongoing activity, the tile and
the complication.

- New module `android/watch-message`: the messages between phone and watch, their paths and their
  format, on a JDK, without the core.
- New module `android/wear`: the watch app, its four surfaces, its screenshot tests.
- `android/app`: the relay, started with the app's process, reading `Monitors.probes`, which
  `MonitorService` already publishes; a dependency on Google Play services' Wearable library,
  whose open-source components' licences Settings lists.
- `android/ui`: the watch's words, in English and French, beside the phone's.
- `justfile`, `.github/workflows/ci.yml`, `.github/workflows/release.yml`: the watch app checked,
  built and released.
- `NOTICE` (Google Play services), `docs/UX.md` (a Wear section), `docs/RELEASE.md` (the watch's
  APK and its installation), `docs/ROADMAP.md`, `README.md`, `CONTEXT.md`.
