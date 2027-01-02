# Tasks

## 1. The relay

- [x] 1.1 Lost before any connection: the relay leaves the link waiting when the gateway or the
  stream reads lost before any connected, docked or silent reading, and `follow_gateway` guards its
  lost arm as it guards waiting; the cook events raise no probe lost before the link's first
  connection — verify: the `gateway-relay` scenario "Lost before any connection" passes with the
  four it already had, the `cook-events` scenario "Cook reported before any connection" passes, and
  `just core-test` passes
- [x] 1.2 The devices a client cannot follow, from the names `relay.rs` holds: a device whose
  events carry a probe's standard entities and no driver entity, and one whose driver entity
  carries a key that no driver of the core has — verify: the scenarios "Standard entities without a
  driver entity" and "Driver the core does not have" pass, and "Two probes listed" passes unchanged

## 2. The bindings

- [x] 2.1 One source per monitor: `Monitored` holds none, frames or a stream; the first
  `on_connected`, `on_frame` or `on_event_stream_opened` fixes it, and the other kind of input
  returns at once — verify: the `core-bindings` scenarios "Frames after a stream" and "Stream after
  frames" pass, and the existing monitor tests pass unchanged
- [x] 2.2 Another device starts afresh: `on_event_stream_opened` on a device other than the last one
  resets `progress` and `events` along with the relay, which holds a stream's frame problem, and its
  documentation says so — verify: the `core-bindings` scenario "Stream of another device" passes,
  and "Another probe's events" passes unchanged
- [ ] 2.3 A listing stream fixture, generated from the recorded cook and written as the web server
  of the version the package pins writes a connection: the `ping` with its title, one state with
  its `name` per entity, a keep-alive inside the listing, then bare states; two probes, one on the
  gateway's device and one on a sub-device; no name, address or identifier of a real device —
  verify: the fixture's generator reproduces it byte for byte, and the maintainer has reviewed it
- [x] 2.4 `GatewayListing` in `core/uniffi/src/event_stream.rs`: `on_opened`, `on_event` and
  `tick` with the time, the gateway's name, its probes with their device and driver key, the
  devices it cannot follow with their reason, and whether it is complete — verify: every scenario
  of "Probes of a gateway's stream listed" passes on the fixture and on events written by hand,
  against a test clock, with no sleep
- [x] 2.5 The Kotlin bindings generated again — verify: `just android-check` builds them and runs
  their JDK tests, a listing and a monitor fed the fixture among them

## 3. Network libraries and the manifest

- [x] 3.1 OkHttp, its server-sent events module and `okhttp-digest` in the catalog, and OkHttp's
  mock web server for tests; checked first against the OkHttp version the catalog pins: if the
  digest authenticator fails there, OkHttp 4.12 is pinned and the design says so — verify: a JDK
  test answers the mock server's digest challenge (MD5, `qop=auth`) and reads its event stream
- [x] 3.2 Their licence texts in `android/ui/src/main/assets/licenses/`, listed in Settings next to
  the theme's — verify: the Settings screenshot test shows the new entry, and its text opens
- [x] 3.3 The manifest: `INTERNET`, `ACCESS_NETWORK_STATE`, `CHANGE_NETWORK_STATE` and
  `ACCESS_LOCAL_NETWORK`; a network security config that permits cleartext; `dataExtractionRules`
  and `fullBackupContent` that leave the password file out — verify: lint passes, and the debug
  build's merged manifest lists the four permissions and points to both rules, which exclude that
  file

## 4. Reaching a gateway

- [x] 4.1 The local-address check, run on every address before a connection, typed or resolved:
  `10/8`, `172.16/12`, `192.168/16`, `100.64/10`, link-local IPv4 and IPv6, `fc00::/7`; any other
  address refused — verify: JDK tests on an address of each range, on each range's first address
  outside it, and on a public address, and the `gateway-pairing` scenarios "Address outside the
  local network" and "Saved gateway whose name now resolves outside" pass
- [x] 4.2 The local network permission asked with the Nearby devices permissions, on Android 17
  and later; refused, the gateway screens say why and open the app's settings — verify: the
  `PermissionRoute` tests cover a phone that grants Bluetooth and refuses the local network, and
  the scenarios of "Local network permission" pass
- [x] 4.3 Discovery: `_esphomelib._tcp` and `_http._tcp` browsed and paired by instance name; a
  device with both opened and handed to a `GatewayListing`; a device with the native API only
  listed as "Web server off"; after 15 s with nothing found, the address form offered — verify: the
  discovery's tests, fed service events by a fake browser and a test clock, pass every scenario of
  "Gateways found on the local network"
- [x] 4.4 The address form: a host name, `.local` included, or an IP address, a port when it is not
  80; a `.local` name that does not resolve in 5 s asks for the IP address — verify: the scenarios
  of "Gateway by its address" pass against the mock web server
- [x] 4.5 The screens G1, the gateways found, and G2, the address form, in English and French —
  verify: their screenshot tests, light and dark, at the phone's size and at 369 × 905 dp in French

## 5. The password

- [x] 5.1 The password store: a non-exportable AES-GCM key of the Android Keystore, the ciphertext
  in a DataStore file of its own, one entry per gateway; a file the key no longer opens reads as no
  password; the entry erased with the last probe saved on its gateway — verify: the store's tests,
  with a fake cipher in place of the Keystore, pass the scenarios of "Password kept encrypted"
- [x] 5.2 Digest only: a `401` whose challenge is `Basic` refused before any credential is sent,
  with how to add `type: digest`; a gateway that asks for nothing accepted, with its warning —
  verify: the scenarios of "Password of a gateway", "Basic authentication refused" and "Gateway
  without a password" pass against the mock web server, and the server's log holds no `Basic`
  header
- [x] 5.3 The screen G3, the password, its user name `rotisseur` prefilled, with the Basic and
  no-password variants, in English and French — verify: its screenshot tests, light and dark

## 6. The probes of a gateway

- [x] 6.1 The probe choice: the probes of a complete listing, one already saved marked so, and the
  devices the app cannot follow with their reason, too old a gateway, an unknown driver or no
  probe — verify: the scenarios of "Probes of a gateway chosen" and "Probes the app cannot follow"
  pass on listings built from the fixture
- [x] 6.2 The gateway probe store: a file of its own, each entry with the driver key, the device,
  the address and the announced name; a gateway found again at another address under its mDNS name
  updated in place — verify: the scenarios of "Gateway probe saved" pass, and the saved probes'
  file is unchanged by a gateway probe
- [x] 6.3 The list: a gateway probe as its own row, "Through" the gateway's name, next to a
  Bluetooth row of the same probe; only gateway probes saved, the app opens on the list, not the
  wizard — verify: the scenarios of "Gateway probes in the list" pass
- [x] 6.4 The screen G4, the probe choice, and the list's gateway row, in English and French —
  verify: their screenshot tests, light and dark, the list's existing references unchanged

## 7. Monitoring through a gateway

- [x] 7.1 `GatewayStream`, one per gateway: one event source, every event handed to the
  `StreamProbeLink` of each probe followed on it, each with its own `ProbeMonitor` opened on its
  device, and never handed to another probe — verify: two probes of the fixture followed on one
  mock server open one connection, each link's snapshot follows its own probe, and a probe followed
  after another on the same gateway shows none of the first one's cook
- [x] 7.2 `StreamProbeLink` as a second `ProbeLink`, in the same foreground service, which keeps
  its `connectedDevice` type with `CHANGE_NETWORK_STATE` for a person who never granted Bluetooth;
  a gateway probe never followed on its own — verify: the scenarios of "Monitoring through a
  gateway" and the modified "Monitoring starts on its own" pass, and the Bluetooth link's tests pass
  unchanged
- [x] 7.3 Reconnection after 1, 2, 5 and 10 s, then every 30 s, at once when the system reports a
  network again; a `401` during a cook stops the retries — verify: the scenarios of "Reconnection
  to a gateway" pass with a test clock and a fake network callback

## 8. The cook screen and the alerts

- [x] 8.1 The three links in gateway mode: the stream's state, the gateway's link signal through
  `CookMonitor.signalLevel`, the probe's signal; a closed stream shows the last two as no signal —
  verify: the scenarios of "Links through a gateway" pass, with the spoken description, and the
  cook screen's screenshot tests gain the open and closed stream, light and dark, at 369 × 905 dp in
  French
- [x] 8.2 The probe-lost alert in gateway mode: the gateway unreachable, or the gateway no longer
  hearing the probe, each with its way out, withdrawn when the probe is found — verify: the
  scenarios of "Probe lost through a gateway" pass, and the notification's screenshot tests gain
  both texts
- [x] 8.3 Every new string in `values/strings.xml` and `values-fr/strings.xml`, with the French
  spacing rules of `docs/UX.md` — verify: lint passes, its missing-translation check included

## 9. Documentation

- [x] 9.1 `docs/UX.md`: the screens G1 to G4, the errors D13 to D17, alert E7 in gateway mode and
  the flow map — verify: each screenshot test of groups 4 to 8 names its UX id, and `just
  repository-check` passes
- [x] 9.2 `CONTEXT.md`: a gateway probe, and the stream's state as the phone's link in gateway
  mode; `esphome/README.md`: the app as a client of the stream, the digest block, and how to avoid a
  double alert with Home Assistant — verify: `just repository-check` passes
- [x] 9.3 `docs/ROADMAP.md`: step 4e split, its event-stream half done with this change and its MQTT
  half in `add-android-mqtt-source` after 4c; this change's field check in the Pending checks,
  linked to it; the README's status row for gateway mode — verify: `just repository-check` passes

## 10. Checks

- [x] 10.1 `just check` passes — verify: the command exits 0 locally

## Outside this change

- One board serving Home Assistant and the app at the same time during a real cook, the phone
  locked part of the time, with the board's free memory measured and the stream's gaps noted: a
  field check, not a task, tracked in the Pending checks of `docs/ROADMAP.md`. It stands for the
  event-stream half of step 4e's exit check; the MQTT client joins it with
  `add-android-mqtt-source`.

## Workflow follow-up

- Archive the change once every task above is done: in the branch before the merge if they all are
  by then.
