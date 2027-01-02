# Design

## Context

Step 4d (pull request #52) gave the gateway an event stream and the core a reader for it:
`core/rotisseur/src/relay.rs` maps a probe's standard entities back to a snapshot, a link state and
a frame problem; `core/uniffi/src/event_stream.rs` reads ESPHome's JSON and gives the probe that a
Driver event names; `ProbeMonitor` takes `on_event_stream_opened`, `on_event_stream_event` and
`on_event_stream_closed`, and gives the gateway's `link_signal()`. Nothing on Android opens a
stream yet: the app has no network permission, no HTTP client and no network security config.

What ESPHome's web server does, read in its source at the version the package pins (2026.12.2):

- On a client's connection it sends a `ping` whose data is the device's configuration: `title`,
  the friendly name or else the name, then `comment`, `ota`, `log` and `lang`.
- It then lists every entity, one per pass of its main loop, each as a `state` event that carries
  the entity's full description: `name`, `domain`, `device` when the entity is on a sub-device, its
  sorting and its unit, next to `id`, `value` and `state`.
- A state that changes during that listing waits until the listing has finished; the states sent
  after it carry `id`, `value` and `state` only. Nothing marks the end of the listing.
- A keep-alive `ping`, `{"uptime":…}`, goes to every client every 10 s, from a timer of its own: it
  can arrive in the middle of the listing.
- Authentication is basic by default, digest when the configuration says `type: digest` (MD5,
  `qop=auth`).
- With `api:`, the device publishes `_esphomelib._tcp` on mDNS, with its friendly name in the TXT
  record; the web server publishes `_http._tcp` under the same instance name.

Android 17, the app's target, makes local network access a runtime permission,
`ACCESS_LOCAL_NETWORK`, in the Nearby devices group: an app that already holds the Bluetooth
permissions gets it granted with them, and a connection without it times out rather than failing.
A foreground service of type `connectedDevice` needs `BLUETOOTH_CONNECT` or `CHANGE_NETWORK_STATE`.

The app follows each probe through a `ProbeLink` (`android/app/.../cook/Monitors.kt`), which
`MonitorService` holds; `GattProbeLink` is the only one. The proposal says why the app needs a
second one; the specs say what it must do.

## Goals / Non-Goals

**Goals:**

- The rules in the core: the listing of a gateway's probes, when it is complete, why a device
  cannot be followed, and the one-source rule are Rust, so that the Mac app reuses them.
- One `ProbeLink` more, not a second monitoring path: the service, the notification, the alerts
  and the cook screen read the same accessors whatever feeds the monitor.
- The password never in clear: not on the wire, not on the disk, not in a backup.
- Recorded fixtures for every Android test of the stream: a stream written from the recorded cook,
  replayed by a mock web server.

**Non-Goals:**

- A transport-agnostic "source" layer ready for MQTT: `add-android-mqtt-source` adds its own
  `ProbeLink` when step 4c has fixed the topics, and reuses the relay.
- Holding a stream outside a cook, or reading a gateway's presence for the list.
- Any change to the gateway's firmware or to the package's YAML.

## Decisions

### MQTT waits for its own change, after 4c

Step 4e covers two clients, the event stream and MQTT. The stream's half needs nothing more from
the gateway; MQTT's needs the topics that `add-esphome-mqtt` (4c) will fix, and a broker's address
and credentials that the app does not hold. This change ships the stream's half; the roadmap
splits step 4e, and `add-android-mqtt-source` follows 4c.

Alternatives considered: one change for both; rejected, since it would wait on 4c for no gain to
the stream's half. MQTT first; rejected, since 4c is not done and the stream already carries every
value.

### The app notifies, Home Assistant stays free

The app raises its alerts from its monitor, as in direct mode: the person who opened the cook on
the phone gets the cook-ended, target-reached and lost alerts there, Home Assistant or not. Home
Assistant keeps the gateway's entities and any automation built on them; `esphome/README.md` says
that both would then notify, and how to avoid it: an automation that skips its alert while the
phone follows the cook, or no automation at all.

Alternatives considered: Home Assistant notifies and the app stays silent; rejected, since it
needs Home Assistant and its companion app on the phone, which gateway mode does not require, and
a silent app would differ from direct mode for the same cook. The app asks Home Assistant whether
it notifies; rejected, since the app has no access to Home Assistant and this change writes
nothing to it.

### Discovery: two mDNS services paired by name, and a typed address

The app browses `_esphomelib._tcp` and `_http._tcp` with `NsdManager` and pairs them by instance
name, which ESPHome gives both: a device with both is a candidate, its title read from the
stream's first `ping`; one with the native API only is listed apart as "Web server off", with the
block to add. A gateway the browse does not find, on another subnet or behind a router that drops
mDNS, is reached by its address: a host name, `.local` included, or an IPv4 or IPv6 address, and a
port when it is not 80.

Alternatives considered: the typed address only; rejected, since an ESPHome device's address is
seldom known to the person who cooks. The system's local network picker (`NsdManager` with the
picker, exempt from the permission); rejected, since it shows every service of a type with no way
to tell a gateway from another device, and would still need the permission to open the stream.
Browsing `_http._tcp` alone; rejected, since it lists every printer and router of the home. A
service of the gateway's own, `_rotisseur._tcp`; deferred to a gateway release, since older
gateways would not publish it.

### A candidate is a gateway once its listing says so

The app opens a candidate's stream and hands every event to the core's listing. The listing is
complete at the first `state` event that carries no `name`, since ESPHome sends those only once
its listing has finished, or 15 s after the stream opened, whichever comes first. The keep-alive is
no end marker: its timer is the web server's own, and it can fall inside the listing. A device
whose listing names a probe is a gateway; one whose stream asks for a password is listed with a
lock, and its probes are read once the password is given.

Alternatives considered: complete at the first keep-alive; rejected, since the keep-alive's timer
runs apart from the listing and lands inside it about once in sixteen connections on a two-probe
gateway, which would hide the second probe. Reading `/` or a REST endpoint per entity; rejected,
since it doubles the requests and the stream already carries the full description.

### Digest only, through OkHttp

The stream is read with OkHttp, its server-sent events module, and `okhttp-digest`
(rburgst, Apache-2.0) as the authenticator. A `401` whose challenge is `Basic` is refused before
any credential is sent, and the person is told to add `type: digest` to the web server's `auth`
block, which `esphome/README.md` already shows. A device that asks for nothing is accepted, with
the line that anyone on the local network can read it.

Alternatives considered: `HttpURLConnection` and a hand-written SSE and digest reader; rejected,
since both formats have maintained libraries and the reconnection and parsing details are easy to
get wrong. Basic authentication over plain HTTP; rejected, since the password would cross the home
network in clear at each reconnection. Storing the digest's `HA1` hash instead of the password;
rejected, since `HA1` replays as well as the password for this realm and gains nothing.

### Password: an Android Keystore key, a file out of backups

A non-exportable AES-GCM key of the Android Keystore encrypts each gateway's password; the
ciphertext lives in a DataStore file of its own, one entry per gateway, apart from the saved
probes. `dataExtractionRules` and `fullBackupContent` leave that file out of cloud
backups and device transfers. A file that the key can no longer open, after a restore or a key
loss, reads as no password: the app asks again. The password is erased with the last probe saved
on its gateway.

Alternatives considered: `androidx.security:security-crypto`; rejected, since it is deprecated.
Tink; rejected, since one key and one cipher do not need it. The password in the saved probe's
JSON; rejected, since that file is backed up.

### Cleartext to local addresses only

ESPHome's web server serves plain HTTP. A network security config cannot match an address range,
so it permits cleartext in its base config, and the app checks every address it is about to
reach, after name resolution: private and shared IPv4 (`10/8`, `172.16/12`, `192.168/16`,
`100.64/10`), link-local IPv4 and IPv6, and IPv6 unique local addresses (`fc00::/7`). Anything else
is refused before the connection, typed or resolved. The app makes no other HTTP request.

Alternatives considered: a `domain-config` per gateway; rejected, since a network security config
is fixed at build time. Cleartext refused and TLS required; rejected, since ESPHome's web server
has no TLS.

### Permissions

The manifest adds `INTERNET`, `ACCESS_NETWORK_STATE`, `CHANGE_NETWORK_STATE` and
`ACCESS_LOCAL_NETWORK`. The app asks for the last with the Nearby devices permissions it already
asks for; on Android 16 and older it is a normal permission. `CHANGE_NETWORK_STATE` also satisfies
the `connectedDevice` service type's prerequisite for a person who follows only gateway probes and
never granted Bluetooth.

### Several probes: one stream per gateway, one monitor per probe

A gateway's probes are listed from the Driver entity, each with its device, the gateway's own or a
sub-device. A `GatewayStream` per gateway holds one OkHttp event source and hands each event to the
`StreamProbeLink` of every probe followed on it, each with its own `ProbeMonitor` opened on its
device. The gateway keeps one client per phone, whatever the number of probes followed.

Alternatives considered: one stream per probe; rejected, since each stream costs the gateway a
client and its memory. One monitor fed every probe; rejected, since the relay follows one probe and
the service holds one monitor per probe already.

A monitor is never handed from one probe to another: a probe no longer followed closes its monitor,
and a probe followed next opens a new one, even on the same gateway.

### One source per monitor, enforced in the core

`Monitored` holds its source: none yet, frames, or a stream. The first `on_connected`, `on_frame`
or `on_event_stream_opened` fixes it; the other kind of input then returns at once, with no cook
event and no error. This closes point 8 of the step 4d follow-ups, where frames given after a
stream fed the cook progress and events while the snapshot stayed frozen on the relay.

A stream that opens on another device than the last one starts the monitor afresh: the relay, and
with it `progress`, `events` and `health`, the cook progress, the cook events and the frame problem.
The service never does it, since each probe has its own monitor; the core still makes the case
safe. At the step 4d commit, `on_event_stream_opened` starts only the relay afresh and keeps the
progress, events and health of the previous cook, though its documentation promises a fresh start;
the fix and its test go in this change.

Alternatives considered: leaving stream mode at `on_connected`; rejected, since half the state,
the cook progress, would carry over and half, the snapshot, would restart. A new
`on_event_stream_stopped`; rejected, since no client needs to switch inside one monitor: a later
fallback from a gateway to Bluetooth opens a new monitor, and hands it the cook's starting core
through the restart path that already exists. A `FrameError` for a frame after a stream; rejected,
since the service would log an error for a state it chose. Ignoring a stream of another device, as
a frame after a stream is ignored; rejected, since a client that reused a monitor by mistake would
show the previous probe's cook without a word.

### Lost before any connection stays waiting

A gateway that lost its probe hours ago reads `lost` from the stream's first state. The relay now
guards the lost arm as it guards waiting: before any connected, docked or silent reading, lost
leaves the link waiting, so a stream that opens on a lost probe raises no probe-lost alert. This is
the review finding of step 4d on `follow_gateway`.

The guard alone is not enough: such a gateway still publishes the last cook it read, often
`cooking`, and the cook events would take it for a cook under way and raise the probe lost 60 s
later. They therefore raise none before the link's first connection, asked from the link tracker
(`is_before_first_connection`). Dropping the cook from the relay's snapshot until then was rejected:
the snapshot is what the gateway says, and a resting or ended cook is worth showing.

### Docked at the opening is waited for

In Bluetooth a closed charger is silent, so the app reads `docked` only from a probe it followed. A
gateway says `docked` from the stream's first state, and ending the monitoring there would close the
cook screen of a person who opens the probe, then takes it out. The cook monitor therefore ends on
`docked` only once it read the probe out of its charger, or was handed a cook under way; until then
the 30 minutes of a probe with nothing to follow apply.

### The listing in the bindings, the names in the relay

The listing reads JSON fields that `State` drops today, `name` and the `ping`'s `title`, so it
lives next to it in `core/uniffi/src/event_stream.rs`, as a `GatewayListing` object with
`on_opened`, `on_event`, `tick` and accessors. Which entity ids are a probe's standard entities,
and which device they are on, comes from `relay.rs`, which already owns the names; the board never
lists. A device is one the client cannot follow when its standard entities arrive with no Driver
entity, or with a Driver whose key the core does not have.

### Reconnection: 1, 2, 5, 10 s, then every 30 s

A stream that closes, or that fails to open, is retried after 1, 2, 5 and 10 s, then every 30 s,
and at once when the system reports a network again. The monitor keeps the cook through the gap:
its link turns lost on the closing, and the probe-lost alert waits the usual 60 s, so a short
Wi-Fi drop raises nothing. A `401` during a cook stops the retries, since retrying a refused
password would only fill the gateway's log; the cook screen offers to type it again, and the cook
stays monitored, beyond the 30 minutes that end a monitoring with nothing to follow.

Alternatives considered: the `retry` field that the web server sends with its first event;
rejected, since it asks for 30 s every time, late after a blip, and the app needs the network
callback. A fixed 5 s; rejected, since it reconnects late after a blip and often during a long
outage.

### The cook screen: three links, the first one a state

In gateway mode the top bar shows phone → gateway, gateway → charger and charger → probe. Nothing
measures the phone's Wi-Fi radio to the gateway, so the first link shows the stream's state, open
or closed, as a full or a crossed icon; the second shows the gateway's link signal with the
direct mode's thresholds (`measured_rssi`, `scan_signal_level`), through the existing
`CookMonitor.signalLevel`; the third, the probe's signal, as in direct mode. A closed stream shows
the last two as no signal, not their last level.

Alternatives considered: two links, as in direct mode, the gateway's link signal in place of the
phone's; rejected, since a person whose Wi-Fi drops would read a strong signal next to a lost
probe. The Wi-Fi's RSSI for the first link; rejected, since it measures the phone to its access
point, not to the gateway.

### Older gateways and unknown drivers

A gateway released before step 4d publishes its entities under the names its configuration gave
them, and no Driver: when its listing completes with standard entities and no Driver, the app says
to update the gateway to the latest Rotisseur release; one whose names are not the standard ones
reads as a device that follows no probe, whose message also points to the update. A Driver whose
key the core does not have says to update the app. A device whose stream carries none of a probe's
standard names follows no probe.

Alternatives considered: assuming the Thermomix Sensor when the Driver is missing; rejected, since
stage 5 brings a second driver to the same gateway, as step 4d already decided.

## Risks / Trade-offs

- [Wi-Fi power saving delays or drops the stream while the phone is locked] → the reconnection
  covers a drop; the field check measures the gap on a locked phone, and a Wi-Fi lock is added in a
  follow-up only if it shows.
- [A locked phone in deep sleep holds back the app's timer: the next attempts, and the 60 s before
  the alert, and a gateway that loses its power sends nothing that would wake the phone] → as in
  direct mode, no wake lock is taken before the field check shows one is needed: it unplugs the
  gateway with the phone locked, and times the alert.
- [Each client costs the gateway memory; Home Assistant and the phone make two] → one stream per
  gateway per phone; the field check measures the board's free memory with both clients.
- [Double alerts, the app's and Home Assistant's] → `esphome/README.md` explains how to avoid it;
  the app does not try to detect Home Assistant.
- [`okhttp-digest` is built against OkHttp 4] → its first task checks it against the OkHttp the
  catalog pins, with the mock server's digest challenge; if it fails, the app pins OkHttp 4.12.
- [Android 17's local network permission behaves differently on a given phone] → the permission
  screen opens the app's settings when it is refused; a blocked connection reads as unreachable,
  not as a wrong password.
- [`.local` names resolve slowly or not at all through the system resolver] → the browse gives an
  address directly; a typed `.local` name that does not resolve in 5 s asks for the IP address.
- [ESPHome changes the listing's order or fields] → the listing reads `name`'s presence and the
  `ping`'s `title` only, and the 15 s ceiling completes it whatever the order; the fixture is
  written from the version the package pins.
- [A gateway's address changes with DHCP] → the saved probe keeps its mDNS instance name next to
  the address, and the app browses for it again when the address does not answer.

## Migration Plan

This change starts from `main`, where step 4d (pull request #52) is merged and its change archived.
It modifies three of #52's requirements, which that archive synced to the main specs.

Nothing to migrate in the app: saved probes keep their file, and gateway probes are a file of
their own. A person who never adds a gateway sees no difference but the local network permission,
granted with Nearby devices. Rollback is the previous release: the gateway probes' file and the
passwords' file are ignored by it, and the passwords stay encrypted.
