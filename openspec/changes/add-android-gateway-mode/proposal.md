# Proposal

## Why

Roadmap stage 4, the gateway: the app half of step 4e, the app's gateway mode. Step 4d gave the
gateway an event stream that carries every value the app shows, raw, and gave the core's probe
monitor a second input that reads it; the app still follows a cook only over Bluetooth, from one of
the charger's two slots and within the phone's range. A gateway already sits near the charger for
Home Assistant: a phone on the same local network could follow the cook from it, anywhere in the
home's Wi-Fi, without taking a slot.

What is missing is all on the app's side: finding a gateway on the local network, reaching it when
its web server asks for a password, choosing which of its probes to follow, holding its stream
through a cook, and telling the person, on the cook screen and in the alerts, which link broke when
one does. Two gaps found while reviewing step 4d also sit on this path: a monitor that turns from a
stream back to frames freezes, and a gateway that reads the probe lost before it ever found it
raises a lost alert as soon as the stream opens.

## What Changes

- **Gateways found and added**: from the list of probes, the person adds a probe on a gateway. The
  app browses the local network for ESPHome devices and lists those whose web server answers; the
  person can also type a gateway's address. A device that is no gateway, a gateway without its web
  server, or one too old to say which probes it follows, is explained, never listed as a probe.
- **Password**: when a gateway's web server asks for a password, the app asks for it, with the
  user name prefilled, and keeps it encrypted with a key of the Android Keystore, out of backups. It
  answers only ESPHome's digest authentication; a web server set to basic authentication, which
  would send the password in clear, is refused with how to switch it. A gateway without a password
  is accepted, with a line saying that anyone on the local network can read it.
- **Probes of a gateway chosen**: the core lists the probes that a gateway's stream carries, each
  with its device and its driver, and says why it cannot follow one: a gateway too old to publish
  its driver, or a driver that this version of the app does not have. The person picks one; it joins
  the list of probes as its own entry, "Through" the gateway's name, next to any Bluetooth entry of
  the same probe.
- **Monitoring through a gateway**: opening such a probe follows its cook from the gateway's event
  stream, in the same foreground service, with the same notification, alerts, summary and endings
  as in direct mode. One stream per gateway feeds one monitor per probe followed on it. The app
  reconnects to a gateway on its own after a loss, with a backoff, and never starts following a
  gateway's probe on its own.
- **Cook screen**: in gateway mode the links in the top bar read phone to gateway, gateway to
  charger, charger to probe: the stream's state, the gateway's link signal, and the probe's signal.
- **Alerts**: the probe-lost alert says which link broke: the gateway unreachable, or the gateway
  no longer hearing the probe, each with its own way out. The app notifies; Home Assistant stays
  free to notify too, and the gateway's README says how to avoid a double alert.
- **Core**: a probe monitor follows one source for its whole life: given an event stream, it
  ignores frames and connections, and the reverse; changing source takes a new monitor. A stream
  of another device starts the monitor afresh, its cook progress and events included. A gateway
  that reads the probe lost before it ever read it connected leaves the link waiting, as it already
  does for waiting. The core gains a listing of a gateway's probes, fed the stream's events, that
  says when the listing is complete.
- **Local network**: the app declares the network and local network permissions, asks for the
  local network one with Nearby devices, and lets cleartext HTTP reach local addresses only.

## Capabilities

### New Capabilities

- `gateway-pairing`: finding a gateway on the local network or by its address, reaching its web
  server with a password, keeping that password, choosing among its probes, and saving one as an
  entry of the list.

### Modified Capabilities

- `cook-monitoring`: new requirements, "Monitoring through a gateway" and "Reconnection to a
  gateway"; "Monitoring starts on its own" now covers only probes saved for direct mode.
- `cook-screen`: a new requirement, "Links through a gateway", for the top bar in gateway mode.
- `cook-alerts`: a new requirement, "Probe lost through a gateway", for the alert that names the
  broken link.
- `core-bindings`: "Probe monitor fed by a gateway's event stream" enforces one source, and a
  fresh start on another device; a new requirement, "Probes of a gateway's stream listed", for the
  listing and when it is complete.
- `cook-events`: a new requirement, "No probe lost before the first connection", whatever cook the
  gateway still gives.
- `gateway-relay`: "Lost with the gateway or the stream" leaves the link waiting when the gateway
  reads lost before any connection; "Probes of a gateway listed" also names the probes a client
  cannot follow, and why.

## Out of scope

- The MQTT source (`add-android-mqtt-source`, after step 4c, `add-esphome-mqtt`): the topics, the
  broker's address and credentials, and the half of the 4e exit check that needs an MQTT client.
- Switching source during a cook, Bluetooth to gateway or back, on its own or on demand: each
  source is its own entry, and a cook follows one.
- Starting to follow a gateway's probe on its own when it leaves its charger: it would hold a
  stream to every saved gateway at all times.
- Live presence on a gateway's row in the list: no stream is held outside a cook.
- A service of its own that the gateway's package publishes on the local network, such as
  `_rotisseur._tcp`, which would list gateways without asking each one: a later gateway release.
- TLS to the gateway: ESPHome's web server serves plain HTTP.
- The Mac app (stage 6), which will reuse the core's listing and monitor.
- Updating a board, measuring its free memory, and the real cook that checks gateway mode: a field
  check, in the Pending checks of `docs/ROADMAP.md`.

## Impact

- `core/rotisseur/src/relay.rs`: the guard before any connection; the devices of a gateway that
  a client cannot follow.
- `core/uniffi/src/monitor.rs`: one source per monitor, and a fresh start on another device.
  `core/uniffi/src/event_stream.rs`: the listing of a gateway's probes, and when it is complete.
  The existing methods keep their signatures.
- `android/gradle/libs.versions.toml`: OkHttp, its server-sent events module and a digest
  authenticator, their licence texts in the app's Settings next to the theme's; OkHttp's mock web
  server for tests.
- `android/app/src/main/AndroidManifest.xml`: `INTERNET`, `ACCESS_NETWORK_STATE`,
  `CHANGE_NETWORK_STATE`, `ACCESS_LOCAL_NETWORK`; a network security config; backup rules that
  leave the passwords out.
- `android/pairing/`: discovery, the address form, the password and its storage, the probe choice,
  saved gateway probes.
- `android/monitoring/`, `android/app/`: a stream-fed probe link next to the Bluetooth one, its
  reconnection, one stream per gateway.
- `android/ui/`: the gateway screens, the cook screen's links in gateway mode, the new alert texts,
  English and French.
- `docs/UX.md`: screens G1 to G4, errors D13 to D17, alert E7 in gateway mode, the flow map.
- `docs/ROADMAP.md`: step 4e split, the app's event-stream half here and its MQTT half after 4c;
  the Pending check of this change. `README.md`: the status row of gateway mode.
- `CONTEXT.md`: a gateway's probe entry, and the stream's state as the phone's link in gateway
  mode.
- `esphome/README.md`: the app as a client of the stream, the digest block, and how to avoid a
  double alert with Home Assistant.
- Pull request #52, step 4d, merged: this change builds on it and changes three of its requirements.
