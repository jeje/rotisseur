# Glossary

The words Rotisseur uses, in code, specs and docs. One meaning each.

| Term | Meaning |
| --- | --- |
| Active scan | A scan that asks each device for its scan response, and so receives both packets. Android and macOS scan this way, the Mac bench among them |
| Address key | The form in which clients compare Bluetooth addresses: upper case, so that two spellings of one address are one probe. `address_key` in the core |
| Advertising packet | What a probe broadcasts without being asked. Every scanner receives it, passive or active |
| Ambient (probe) | Temperature around the food, measured by the probe: at the Thermomix Sensor's ceramic end, or by the TP904's probe 2 hung on the rack. Never call it the oven temperature: the Sensor's lags far behind the oven |
| Approximate display | "About 45 min", rounded to 5 minutes, shown while the charger's estimates still move by more than 2 minutes |
| Base unit | The TP904's body: it holds the radio, the display and the sockets of its wired probes, and charges nothing. Rotisseur connects to the base unit, as to a Sensor's charger. Never "unit" alone, which names °C or °F |
| Capability | A value a driver declares its probe provides (ambient, target, remaining time…). Declared only once its scale is established |
| Change | An OpenSpec proposal under `openspec/changes/`: why, spec deltas, design, tasks |
| Channel | One temperature of a probe, by kind: core or ambient, in °C, with the time it was received |
| Charger | The probe's base. It charges the probe and relays its readings over Bluetooth. Rotisseur connects to the charger, never to the probe |
| Client | A device connected to the charger: a Thermomix, a phone, a gateway |
| Cook | From the target being set to the cook being reset: under way until it is idle or ended, and once ended, over until it is idle, set or cooking again. It has started cooking once it is seen cooking, at its target or resting |
| Cook event | A moment of a cook that calls for attention: target reached, probe lost, probe found, or cook ended. Decided once in the core, from the snapshots, the link and the time; each client only decides how to alert. `CookEvent` in the core |
| Cook monitor | The cook screen's state of one probe, without Android: it feeds the probe monitor with frames, connections and time, and says what to do next with the connection. `CookMonitor` in the app's `:monitoring` module |
| Cook state | Idle, target set, cooking, target reached, resting, ended, or unknown |
| Cook summary | What a cook came to, carried by the cook-ended event: its target, whether it was reached, the time to target and the peak core. `CookSummary` in the core |
| Cool-down | The time after a cook ended during which the app goes on following the core, 2 hours from the cook's end, until the probe is docked or the person ends following. `COOL_DOWN_MILLIS` in `CookMonitor` |
| Core | Temperature inside the food: the Thermomix Sensor's internal sensor, or the TP904's probe 1 |
| Direct mode | The app connects to the charger over Bluetooth and decodes frames itself |
| Docked | The probe is back in its charger. The charger then closes the link, about 5.5 s later |
| Driver | The probe-specific part of the core: driver key, discovery filter, connection script, decoding |
| Driver key | A driver's permanent name, in kebab-case, equal to its folder under `probes/`. A saved probe is stored under it, so it never changes. Not the display name |
| Elapsed cooking time | Time since the cook entered the cooking state |
| Estimate | Remaining time computed by the charger, about every 32 s |
| Estimating | What clients show while cooking before the first estimate: never a number |
| Fixture | Recorded frames, cleaned of identifiers, with expected values for key frames, in `probes/<probe>/fixtures/` |
| Frame | One value of one characteristic, notified or read |
| Frame content | What a decoded characteristic's frames carry: temperatures, status, setup or battery. Each driver names the content of the characteristics it decodes. `FrameContent` in the core |
| Frame problem | Three frames in a row of one content that a driver rejected, until it accepts one of that content again; a new connection does not clear it. Read as a code, the content and the count, "F1 · status · 3" (`docs/PROBLEM-CODES.md`). `FrameProblem` in the core |
| Gateway | An ESP32 running ESPHome with the Rotisseur component. It holds the probe link, as the charger's client for the Thermomix Sensor, and shares values with everyone: Home Assistant over the native API, any client on the local network over its event stream |
| Gateway mode | The app receives values from a gateway and decodes nothing |
| Heard | The probe is heard when a frame brings new readings from it: a channel measured by the probe, received again, even at the same value. A damaged frame, or one from the charger alone, does not count. The time it was last heard spans connections |
| Incomplete data | What the person reads of a frame problem: the cook screen's chip and sheet, and the gateway's `incomplete_data` entity |
| Last seen | The time a client last heard a saved probe, from its scan or its readings. Kept with the saved probe on the wall clock, since it outlives the app's process |
| Launcher icon | The app's icon on the phone's home screen and in its app list: the logo on plain teal, in layers Android shapes and, from Android 13, tints for a themed icon. `ic_launcher` in the app |
| Link signal | The signal strength of a probe link, in dBm, as the client that holds it reads it. A gateway publishes its own as the `link_signal` entity. Not the probe's signal, which the charger hears from the probe |
| Link state | Whether a probe is heard, and why not when it is not: waiting, connected, silent, lost, docked or login refused. Computed in the core from the times the client gives. `LinkState` in the core |
| Login refused | The link state once a device has refused its driver's login, on the open connection or the last one, until a new connection brings readings, reports the probe docked or turns silent. A failure that reconnecting does not mend, never told as a lost probe. `login_refused` in the snapshot, `LoginRefused` in the core |
| Logo | Rotisseur's sign: a flame with a rooster inside, orange on teal. Drawn by the launcher icon, the small icon, the splash screen and the tracker. Never a vendor's logo |
| Lost | The link state once a connection has ended without the probe reported docked or the login refused, until the probe is heard again, is reported docked, or a new connection turns silent |
| Monitoring | What a client does with a probe from the moment it asks for its readings until the cook ends or the probe is docked. Code, specs and docs say monitor; the app's text says follow ("Stop following", "Follow automatically") |
| Nearby | The presence of a saved probe that a client's scan heard within the last 30 seconds. `Presence::Nearby` in the core |
| Passive scan | A scan that only listens, and so receives advertising packets alone. The ESPHome Bluetooth proxies measured scan this way: Home Assistant sets a proxy's scan mode, and so the gateway's on a board shared with a proxy |
| Peak core | The highest core reading of a cook, from the start of cooking to its end. Shown instead of the last one, which tells little once the probe is out of the food |
| Precise display | Minutes and seconds, counting down and smoothing small corrections, once estimates have settled |
| Presence | Whether a saved probe is nearby, away since its last-seen time, or never seen, inferred without connecting. `Presence` in the core |
| Probe | The thermometer in the food |
| Probe found | After a probe-lost event, the cook event once the probe is heard again, docked, or its cook is over, so that clients withdraw their alert |
| Probe label | How a client names a probe: its type's display name, followed by "(2)", "(3)"… from the second probe of a type on, saved probes first in the order of pairing, then nearby ones |
| Probe link | The Bluetooth connection a client holds to the device that relays one monitored probe's readings: its charger for the Thermomix Sensor. `ProbeLink` in the Android app. Not the link state, which the core computes from it |
| Probe listing | The rules every client follows to list probes: address key, probe labels and their short labels, scan signal level and presence. `probe-listing` in the specs, the `listing` module of `rotisseur-core` |
| Probe lost | The cook event once the probe has gone unheard for more than 60 s during a cook under way, counted at the earliest from the first snapshot that reported the cook and from the last time the link was found docked, not docked. Not the lost link state: out of reach, the connection stays open and the link turns silent |
| Probe monitor | The bindings' one object per monitored probe: its session, link state, cook events and remaining time, from the frames, connections and times a client gives. `ProbeMonitor` in `rotisseur-uniffi` |
| Relay | What rebuilds a probe's values from a gateway's event stream, one entity's state at a time: the same snapshot, link state and cook events as frames give. `Relay` in `rotisseur-core` |
| Remaining time | What clients show of a cook: estimating, approximate display, precise display, done, or nothing. `RemainingTime` in the core |
| Saved probe | A probe a client has paired with and keeps: its driver key, its address, its address type when the system gives it, its association and its last-seen time |
| Scan response | A second packet a probe sends only to an active scanner that asks for it. Android and macOS merge it with the advertising packet |
| Scan signal level | Good, Fair or Weak, from the signal strength of a probe's advertisement as a scan received it, by thresholds held in the core. A client without a reading shows None |
| Session | One connection to a charger or a base unit, in a driver: frames in, snapshot out |
| Short label | A probe label with its driver's short name in place of its display name, the number kept: "Thermomix (2)" for "Thermomix Sensor (2)". Made by the core for where little room is left, as at the top of a watch's screen; a driver with no shorter name keeps its display name |
| Silence threshold | How long a connection may go without new readings before it is silent. Each driver declares its own: 10 s for the Thermomix Sensor |
| Silent | The link state of an open connection that has brought no new readings for its driver's silence threshold, the probe not reported docked. A client may drop it |
| Slot | One of the charger's two simultaneous client connections |
| Small icon | The logo's flame alone, in white, at the head of every notification of a cook and in the status bar. Android reads only its shape. `ic_notification` in the app |
| Snapshot | The latest values known for one probe: channels, cook status, battery, signal, docked, login refused |
| Source | Where the app gets values: Bluetooth (direct mode), event stream or MQTT (gateway mode) |
| Spec | What Rotisseur does today, under `openspec/specs/`, as requirements with scenarios |
| Spike | A short, time-boxed experiment that answers a technical question. Its output is a decision; its code is thrown away |
| Splash screen | What Android shows while the app starts from cold or from a closed task: the logo lighting up once, 0.8 s, still when animations are removed. The app leaves it once the logo is lit and its first screen is ready |
| Target | The core temperature at which the cook is done, set on the Thermomix |
| Thermomix | The kitchen appliance that sets up and drives a Sensor cook |
| Time to target | The probe's elapsed cooking time when the cook reached its target, the last time it did. Known only when the change from cooking to target reached was seen, since the count goes on after the target |
| Tracker | The icon that rides the Live Update's bar at the core: the logo, its flame white on an aubergine disc, the theme's accent. `ic_live_update_tracker` in the app |
| Watch companion | The app on a Wear OS watch paired with the phone, of the phone's package: it shows the cooks the watch relay sends, one a page under its short label, in the phone's words, and "Phone out of reach" once the last message is 2 minutes old. It computes nothing and never opens Bluetooth. The `:wear` module |
| Watch relay | What the phone sends a nearby watch of the followed cooks, through the Wear OS Data Layer: the values its core already computed, never a Bluetooth link from the watch. `WatchRelay` in the app, its messages in the `:watch-message` module |
