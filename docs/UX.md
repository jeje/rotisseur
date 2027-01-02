# User experience

How the Android app shows what its specs require: voice, flows, empty and error states,
notifications and the theme. This document requires nothing new. The requirements live in the
specs under [`openspec/specs/`](../openspec/specs/) and in the stage 3 changes under
[`openspec/changes/`](../openspec/changes/), one per pull request; where this document and a spec
disagree, the spec wins and this document is fixed. Words follow [`CONTEXT.md`](../CONTEXT.md).

Each screen has an identifier (A1, C5, E3…) that the rest of this document refers to.

## Principles

- **One glance.** The cook screen and the notification answer two questions first: how hot is
  the core, and how long until the target.
- **Honest numbers.** Never a number while the remaining time is estimated; "about" while the
  estimates settle; a countdown only once they have. The ambient value is "ambient (probe)",
  never "oven".
- **Calm.** Colour and sound only when a state needs them. An alert asks for something to do:
  take the dish out, check a lost probe.
- **No brand in the app's own voice.** Common screens name the probe type, never a brand. A
  sentence that only makes sense for one probe type is a string keyed by its driver key.
- **Read-only, said early.** The first screen says that Rotisseur only reads the probe.

## Voice

- Short sentences, plain words, addressed to the person. Say what happened, then what to do.
- No exclamation marks, no "Oops", no "Error:" prefix, no blame: "Rotisseur can't reach your
  probe", not "You denied the permission".
- Buttons are verbs: "Pair a probe", "Try again", "Stop following". Sentence case everywhere;
  tile labels are set in capitals by their style, not in the strings.
- Two actions that phones show the same way everywhere are an icon alone, on a row or a banner:
  Forget, a broken link (`link-off`), and Try again, a circular arrow (`rotate-cw`). The icon is
  read aloud with its verb, and the object when a screen holds several ("Forget Thermomix
  Sensor"), and a long press shows the same words. A screen's main action keeps its words.
- Temperatures in whole degrees Celsius: "65 °C", with a no-break space (U+00A0) before "°C".
  The same space joins a number and its unit: "28 min", "18 s".
- Remaining time: "mm:ss" counting down, "h:mm:ss" from one hour. Durations: "N min" under one
  hour, "1 h 05 min" from one hour. Times of day follow the phone's 12 or 24-hour setting.
- A probe is named by its type's display name, which comes from its driver ("Thermomix Sensor").
  A second probe of the same type is "Thermomix Sensor (2)". Saved probes are numbered in the
  order of pairing, and a nearby probe not saved yet after them, so that a nearby probe never goes
  by a saved probe's name. Once paired, a probe takes its number among the saved probes, which can
  differ from the one the scan showed. The core gives these names, the same in every client.

### Languages

The app ships in English and French from its first release: English in `values/strings.xml`,
French in `values-fr/strings.xml`. Every string exists in both before it is merged; counts use
`<plurals>`. French addresses the person as "vous" and follows French typography: a narrow
no-break space (U+202F) before ":", ";", "?" and "!" and inside « », and a no-break space
before "°C". The French strings are the one exception to English in the repository
([`AGENTS.md`](../AGENTS.md), rule 4).

## Flow map

```mermaid
flowchart TD
    start([App start]) -->|no saved probe| A1[A1 Welcome]
    start -->|saved probes| B
    A1 --> A2[A2 Permissions]
    A2 --> A3[A3 Nearby probes]
    A3 -->|probe picked, Continue| A4[A4 System dialog]
    A3 -->|nothing in 30 s| D9[D9 Nothing found]
    D9 -->|Try again| A3
    A4 -->|cancelled| A3
    A4 -->|approved| A5[A5 Paired]
    A5 -->|battery-optimised| A6[A6 Battery hint]
    A5 --> B[B Your probes]
    A6 --> B
    B -->|Pair a probe| A1
    A1 -->|Follow through a gateway| G1[G1 Gateways on this network]
    B -->|Follow through a gateway| G1
    G1 -->|gateway picked| ask
    G1 -->|nothing in 15 s| D13[D13 No gateway found]
    G1 -->|local network refused| D14[D14 Permission refused]
    G1 -->|Type an address| G2[G2 Gateway address]
    D13 -->|Type an address| G2
    G2 -->|Connect| ask{Password?}
    ask -->|no address to use| D15[D15 Gateway not reached]
    D15 -->|address corrected| ask
    ask -->|basic authentication| D17[D17 Password not protected]
    ask -->|digest| G3[G3 Password]
    ask -->|none| G4[G4 Its probes]
    G3 -->|refused| D16[D16 Password refused]
    D16 -->|typed again| G3
    G3 -->|accepted| G4
    G4 -->|probe picked| B
    B -->|tap a probe| C[C Cook screen]
    C -->|gateway refuses the password| G3
    out([Probe out of its charger]) -->|Follow automatically| N[Ongoing notification]
    N -->|tap, or an alert's| C
    C -->|back, Stop following, Done, docked| B
    C -->|docked, or 2 h after the cook ended| E8[E8 left as a summary]
    E8 -->|tap| B
```

A permission the phone already grants is skipped (A2), and A6 shows only when Android reports
the app as battery-optimised. Once the last probe is forgotten, B shows its empty state, B1, until
the app closes; the next start, with no probe saved, opens the wizard. The cook screen's own
states are in [Cook states](#cook-states). Before the first screen, a cold or warm start shows
the splash screen, the logo lighting up ([Logo](#logo)). The gateway's screens G1 to G4 are in
[Following through a gateway](#following-through-a-gateway).

## First launch and pairing

Requirements: `probe-pairing` (First-run wizard, Supported probes only, Scan list, System
pairing dialog, Saved probes, Permissions without location) and `probe-listing`.

The wizard runs on first launch, and again from "Pair a probe". It is full-screen, one decision
per screen, with the main button at the bottom.

| Screen | English | French |
| --- | --- | --- |
| A1 title, first launch | Welcome to Rotisseur | Bienvenue dans Rotisseur |
| A1 title, from "Pair a probe" | Pair your probe | Associez votre sonde |
| A1 body | Rotisseur follows your cook through a wireless probe, connected to this phone over Bluetooth. It only reads the probe: it never changes its settings. | Rotisseur suit votre cuisson grâce à une sonde sans fil, reliée à ce téléphone en Bluetooth. Il lit la sonde sans jamais modifier ses réglages. |
| A1 supported probes | "Supported probes", over the name of each probe type | « Sondes prises en charge », sur le nom de chaque type de sonde |
| A1 steps heading | Pairing takes about a minute | L'association prend environ une minute |
| A1 steps | Take the probe out of its charger / Keep the charger close to the phone / Approve the pairing when Android asks | Sortez la sonde de son chargeur / Gardez le chargeur près du téléphone / Acceptez l'association quand Android la demande |
| A1 button | Start | Commencer |
| A1 second button, first launch | Follow through a gateway | Suivre par une passerelle |
| A2 title, two cards | Two permissions | Deux autorisations |
| A2 title, one card | One permission | Une autorisation |
| A2 body | Rotisseur asks only for what a cook needs. | Rotisseur ne demande que ce qu'une cuisson exige. |
| A2 nearby devices | To find the probe, connect to the charger and follow the cook. | Pour trouver la sonde, se connecter au chargeur et suivre la cuisson. |
| A2 notifications | To show the cook on the lock screen and tell you when the target is reached. | Pour afficher la cuisson sur l'écran verrouillé et vous prévenir quand la cible est atteinte. |
| A2 button | Continue | Continuer |
| A3 title | Nearby probes | Sondes à proximité |
| A3 body | Choose yours, then continue. | Choisissez la vôtre, puis continuez. |
| A3 while the scan waits its turn | Preparing the search… | Préparation de la recherche… |
| A3 row | The probe's name, over "Signal: Good", "Signal: Fair" or "Signal: Weak" | Le nom de la sonde, sur « Signal : bon », « Signal : moyen » ou « Signal : faible » |
| A3 row, signal not measured | The probe's name alone | Le nom de la sonde seul |
| A3 row, already saved | The probe's saved name, dimmed, over "Already in your probes" | Le nom enregistré de la sonde, grisé, sur « Déjà dans vos sondes » |
| A3 caption, while empty | If nothing shows within 30 seconds, Rotisseur tells you what to check. | Si rien n'apparaît en 30 secondes, Rotisseur vous dit quoi vérifier. |
| A3 button | Continue | Continuer |
| A5 title | Probe paired | Sonde associée |
| A5 body | You'll find it in your probes. Open it to follow a cook. | Vous la retrouverez dans vos sondes. Ouvrez-la pour suivre une cuisson. |
| A5 button | Done | Terminé |
| A6 title | Keep following with the screen off | Suivre aussi écran éteint |
| A6 body | Android may pause Rotisseur to save battery, and the cook would stop updating. In the settings that open, find Rotisseur and turn its battery optimisation off. | Android peut mettre Rotisseur en pause pour économiser la batterie : la cuisson ne serait plus suivie. Dans les réglages qui s'ouvrent, trouvez Rotisseur et désactivez l'optimisation de sa batterie. |
| A6 buttons | Allow / Not now | Autoriser / Plus tard |

- **A1 Welcome.** On first launch the title welcomes the person; from "Pair a probe" it names
  the task, and the rest of the screen is the same. The supported probes are the registered
  drivers, each under its type's name, asked to the core and never listed in the app: a new
  driver shows here without a change to the app. The body names Bluetooth before A2 asks for
  Nearby devices, so the permission comes as no surprise. On first launch a second button leads to
  G1, past the Bluetooth steps, for a person whose probe is followed by a gateway; afterwards the
  list offers it.
- **A2 Permissions.** Nearby devices (`BLUETOOTH_SCAN`, declared as never used for location, and
  `BLUETOOTH_CONNECT`) and notifications (`POST_NOTIFICATIONS`, Android 13 and later), asked one
  after the other from this screen. Rotisseur never asks for location. A permission the phone
  grants without asking is not shown, and the title counts the cards shown. Refusals lead to D2
  and D3, and to D2b once Android no longer asks. Checked on a phone running Android 17: Nearby
  devices comes as one prompt for both permissions, then notifications as a second; the scan
  declared as never used for location still finds the charger. Android's prompt still speaks of
  the devices' relative position, which the app does not word. From Android 17 the local network
  permission (`ACCESS_LOCAL_NETWORK`), in the same Nearby devices group, is asked along with them.
- **A3 Nearby probes.** Rotisseur scans with the drivers' discovery filters and lists each probe
  under its name, numbered as in [Voice](#voice), over the strength at which the scan hears it:
  Good from -70 dBm, Fair from -85 dBm, Weak below. The core holds these thresholds, measured on
  a phone running Android 17: a charger at 0.5 m or 3 m reads Good, behind a wall Fair
  ([measurements](research/2026-12-21-scan-signal.md)). A signal Android could not measure (it
  reports 127) shows no signal line. A probe already saved shows dimmed under
  its saved name, "Already in your probes", and cannot be picked, so that D9 no longer misleads
  when it is the only probe in reach. When Android makes the scan wait its turn (five scan starts within
  30 seconds), the screen says "Preparing the search…"; the 30 seconds and the linear progress
  bar start only with the scan. Continue shows from the start, disabled until the person picks a
  probe, which shows a check mark. The search is bounded: after 30 seconds of scanning without a
  result, D9. No spinner that never ends.
- **A4 System dialog.** Android's own dialog, which the app does not draw, for the probe picked
  in A3 alone. Android looks for that device again, then asks for confirmation under the name
  the charger advertises ("TM Sensor"). After approval the probe is saved, without a bond;
  cancelling returns to A3. Without a device profile, and none fits a probe, the dialog's text
  is Android's default, which speaks of syncing information such as a caller's name.
- **A5 Paired.** The type's name comes from the driver that claims the device, asked to the
  core, never from Android.
- **A6 Battery hint.** Shown only when Android reports the app as battery-optimised (design,
  risks). Checked on a phone running Android 17, the association exempts the app (battery
  "Unrestricted"), and the exemption stays after the probe is forgotten; A6 remains a safety
  net for phones that behave otherwise. "Allow" opens the system's battery-optimisation
  settings, never Android's direct request, which the Play policy keeps for few apps. Back from
  them, the wizard ends once the app is no longer battery-optimised, and stays on A6 otherwise;
  "Not now" ends the wizard.

## Following through a gateway

Requirements: `gateway-pairing`, `gateway-relay`; built by `add-android-gateway-mode`.

A probe that an ESPHome gateway already follows ([`esphome/README.md`](../esphome/README.md)) is
chosen on that gateway, over the local network, without pairing it nor using the phone's Bluetooth.

| Screen | English | French |
| --- | --- | --- |
| G1 title, and the button that leads to G1 | Follow through a gateway | Suivre par une passerelle |
| G1 heading, while it searches | On this network · searching… | Sur ce réseau · recherche… |
| G1 heading, afterwards | On this network | Sur ce réseau |
| G1 row, ESPHome device without a web server | Web server off, and under the list: Add web_server: to its configuration to follow its probes. | Serveur web désactivé, et sous la liste : Ajoutez web_server: à sa configuration pour suivre ses sondes. |
| G1 button | Type an address | Saisir une adresse |
| G2 title | Gateway address | Adresse de la passerelle |
| G2 field | Address / A name or an IP address, with :port when it is not 80. | Adresse / Un nom ou une adresse IP, avec :port s'il diffère de 80. |
| G2, G3 button | Connect, then Connecting… | Se connecter, puis Connexion… |
| G3, D17, G4 title | The gateway's name | Le nom de la passerelle |
| G3 body | This gateway asks for a password. | Cette passerelle demande un mot de passe. |
| G3 fields | User name / Password | Nom d'utilisateur / Mot de passe |
| G3 caption | Kept encrypted on this phone, never in a backup. | Gardé chiffré sur ce téléphone, jamais dans une sauvegarde. |
| G4 heading | Reading its probes…, then Choose a probe | Lecture de ses sondes…, puis Choisissez une sonde |
| G4 row | The probe's name over its type's name | Le nom de la sonde, sur celui de son type |
| G4 row, already saved | Already in your probes | Déjà dans vos sondes |
| G4 row, driver the app lacks | Not followed by this version, and under the list: Update Rotisseur to follow this probe. | Non suivie par cette version, et sous la liste : Mettez Rotisseur à jour pour suivre cette sonde. |
| G4 banner, gateway without a password | No password / Anyone on the local network can read this gateway. | Sans mot de passe / Toute personne sur le réseau local peut lire cette passerelle. |
| G4, gateway that names no driver | Gateway to update / It does not say which probes it follows. Update it to the latest Rotisseur release. | Passerelle à mettre à jour / Elle ne dit pas quelles sondes elle suit. Mettez-la à jour avec la dernière version de Rotisseur. |
| G4, device with no probe | No probe here / This device follows no probe. If it should, update it to the latest Rotisseur release. | Aucune sonde ici / Cet appareil ne suit aucune sonde. S'il le devrait, mettez-le à jour avec la dernière version de Rotisseur. |

- **G1 Gateways on this network.** Rotisseur browses the local network for ESPHome devices while
  the screen shows, and lists each under the name it gives once its web server has answered. A
  device that announces no web server is listed dimmed, "Web server off", and cannot be picked.
  After 15 seconds without any device, D13; the search goes on behind it. Without the local
  network permission, D14: nothing is browsed nor reached.
- **G2 Gateway address** is for a network that hides its devices from one another. A gateway
  picked in G1 that then fails to answer leads here too, its address filled in and the reason
  under it. Only an address on the local network is accepted, whatever a name resolves to (D15).
- **G3 Password** shows only when the gateway asks for one, its user name filled in with
  "rotisseur", the one the gateway's documentation sets. A refused password is asked again (D16).
  A gateway whose web server would receive the password in clear is never sent any (D17).
- **G4 Probes of the gateway** lists the probes as the gateway names them, the probe on the
  gateway's own device under the gateway's name. Tapping a row saves the probe and goes back to
  the list. The probe of a gateway without a password can be picked all the same. Android's prompt
  for notifications follows the first probe saved, for a person who never answered it in A2; refused,
  the list opens all the same and D3 says it on the cook screen.

## Your probes

Requirements: `probe-pairing` › Saved probes, List of saved probes, Presence of saved probes, List
that cannot scan, and `probe-listing`; built by `add-android-probe-list`. For a probe followed
through a gateway: `gateway-pairing` › Gateway probes in the list.

| Screen | English | French |
| --- | --- | --- |
| Title | Your probes | Vos sondes |
| Button | Pair a probe | Associer une sonde |
| Second button | Follow through a gateway | Suivre par une passerelle |
| B1 empty | No probe yet / Pair a probe to follow your cooks. | Aucune sonde / Associez une sonde pour suivre vos cuissons. |
| B2 row, nearby | Nearby | À proximité |
| B2 row | Last seen 2 min ago | Vue il y a 2 min |
| B3 row, cooking | Cooking · 52 °C, with "12:34 left" | Cuisson · 52 °C, avec « 12:34 restant » |
| B3 row, older | Last seen yesterday 20:14 | Vue hier à 20:14 |
| B3 row, earlier today | Last seen at 09:00 | Vue à 09:00 |
| B3 row, before yesterday | Last seen 20 Dec | Vue le 20 déc. |
| B row, through a gateway | Through Rotisseur gateway / Followed 2 min ago, at 18:05, yesterday 20:14, 20 Dec | Par Rotisseur gateway / Suivie il y a 2 min, à 18:05, hier à 20:14, le 20 déc. |
| B row, Forget icon | Forget Thermomix Sensor, read aloud and on a long press | Oublier Thermomix Sensor, lu à voix haute et à l'appui long |
| B4 title | Forget Thermomix Sensor? | Oublier Thermomix Sensor ? |
| B4 body | Rotisseur stops following it and releases the Android pairing. You can pair it again later. | Rotisseur cesse de la suivre et libère l'association Android. Vous pourrez l'associer à nouveau. |
| B4 body, through a gateway | Rotisseur stops following it, and erases the gateway's password with its last probe. You can choose it again later. | Rotisseur cesse de la suivre, et efface le mot de passe de la passerelle avec sa dernière sonde. Vous pourrez la choisir à nouveau. |
| B4 buttons | Forget / Cancel | Oublier / Annuler |
| Settings title | Settings | Réglages |
| Banner | D1, D2, D2b or D10 when the list cannot scan | D1, D2, D2b ou D10 quand la liste ne peut pas chercher |
| Settings rows | Follow automatically / Version / Open-source licences | Suivre automatiquement / Version / Licences open source |
| Follow automatically, its line | Starts following when you take a probe out of its charger. | Le suivi démarre quand vous sortez une sonde de son chargeur. |
| Settings, the core's licences | Rust crates, under "Apache-2.0, MIT and others" | Crates Rust, sous « Apache-2.0, MIT et autres » |
| Settings, Google Play services' licences | Google Play services, under "Apache-2.0, MIT and others" | Services Google Play, sous « Apache-2.0, MIT et autres » |

- **B1** shows once the last probe is forgotten, rather than the wizard; "Pair a probe" leads
  from it to A1. On first launch the wizard shows instead.
- **Rows** show the probe's name, numbered as in [Voice](#voice), and its presence, asked to the
  core without connecting: "Nearby" when heard within the last 30 seconds, the last-seen time
  otherwise, and no such line for a probe never heard. While the list shows, Rotisseur scans and
  updates the last-seen time of each saved probe it hears; it starts that scan again every 4
  minutes, before Android slows it down, so that a probe in reach never blinks to its last-seen
  time. A row with a cook under way shows the cook and its remaining time instead. A tap opens the
  cook screen.
- **Rows of a gateway's probes** come after the Bluetooth ones. They name the gateway and say when
  the probe was last followed, never "Nearby": the phone does not hear the probe itself. The same
  probe paired over Bluetooth and chosen on a gateway has two rows, each followed from its own
  source. A list that holds only such probes neither scans nor shows the Bluetooth banners.
- **Banners**: when the list cannot scan, a banner under the title says why, with its way out:
  Nearby devices refused (D2, or D2b once Android no longer asks), Bluetooth off (D1), or the scan
  refused by Android twice in a row (D10), tried again on its own after 10 s, 30 s, then every
  minute. Meanwhile no row says "Nearby". The scan starts again as soon as the cause goes, without
  waiting for its next turn.
- **B4 Forget** opens from the Forget icon at the end of the row, easier to find than a long
  press or an overflow menu, as a bottom sheet. Forgetting releases the system association.
- **Last-seen time**: minutes under an hour, the time for earlier today and yesterday, the date
  before, with its year when not this year; times and dates in the phone's own format.
- **Settings** (gear) holds "Follow automatically", a switch on by default, then the app version
  and the open-source licences, each opening its text: the theme's typeface and icons, the HTTP
  libraries that reach a gateway, then the Rust crates the core links, whose text lists, before
  each licence, the crates it covers, then the open-source components inside Google Play services,
  listed the same way. The language follows the phone.
- **Follow automatically** starts following a saved probe when it is taken out of its charger,
  even with the app closed and the phone locked: Android tells Rotisseur when the charger starts
  advertising. Turned off, a probe is followed only from the list. A probe whose following the
  person ended away from its charger, with "Stop following", "Done" or the cool-down's 2 hours,
  is not followed again on its own until it went back in its charger: Android sees the charger,
  silent while it holds its probe with its lid closed, gone 5 minutes or more, then back.
  Opening the probe from the list follows it at once. A gateway's probe is followed only from the
  list: the phone does not hear its charger.

## Following a cook

Requirements: `cook-monitoring`, `cook-notification` › Readable figures, `cook-alerts`, and
`cook-progress` for every remaining-time state; `cook-screen` and `cook-monitoring` for a probe
followed through a gateway.

The cook screen, top to bottom, as C5 shows it:

| Zone | Content in C5 | Type and colour |
| --- | --- | --- |
| Top bar | Back, the probe's name, and on the right the signal of both links: the charger's icon with its bars, then the probe's with its bars | Top bar, `text`; the charger and the probe in `text2`, the bars in `text`, 20 dp |
| State chip | A dot and "Cooking" | Caption, `text2` on `surface`; the dot in `accent` |
| Incomplete data chip | Only with a frame problem (D12): a warning sign and "Incomplete data · F1", under the state chip | Caption, `warn` on `warn`'s state background; the sign in `warn`, 16 dp |
| Readout | The core, "52 °C", and on the right the TARGET label over "65 °C" | Readout; Label and Title |
| Progress | A bar from the starting core to the target, "6 °C" and "Target 65 °C" under it | `accent` on a `tile` track; Caption, `muted` |
| Remaining card | REMAINING, "12:34", "Ready around 19:42" | Label; Countdown; Body, `text2` |
| Wide tile | AMBIENT (PROBE) and "162 °C" on one line, the probe type's hint under them | Label; Display; Caption, `text2` |
| Wide tile | ELAPSED and "18 min" on one line | Label; Display |
| Text button | Stop following, pinned at the bottom | Body, `text2` |

Cards and tiles sit on `surface`. In C6 the chip, the readout and the bar turn `ok`; in D1, D5
and D6 the values turn `muted`.

- **Tiles follow capabilities.** A tile shows only a value the probe's driver declares
  (`probe-model`): the Thermomix Sensor declares core, ambient, target, remaining time, elapsed
  time and signal, so it has no battery tile.
- **Ambient hint.** A probe type whose ambient never reads below its core says so under the
  value, on a line of its own across the tile (`cook-screen` › Ambient tile hint): the Thermomix
  Sensor computes its ambient and never reports it below the core (`docs/PROTOCOL.md` § 4.1),
  so out of the charger, away from any heat, both read the same. The line keeps `text2` when
  the value turns `muted`: it says how to read the value, not how fresh it is. Another probe
  has no line.
- **Signal** sits in the top bar, as two links on the thresholds of A3, Good from -70 dBm, Fair
  from -85 dBm, Weak below, which the core holds. The charger's icon, the upright charger of the
  Thermomix Sensor's illustration, comes with the strength at which the phone hears the charger,
  read every 5 seconds; the probe's icon, the slanted probe that every probe illustration draws,
  with the strength at which the charger hears the probe, which the charger reports in its frames.
  A link without a connection, or with a strength that could not be read, shows no bars, only
  their base.
  TalkBack reads both links in one sentence, with their level's word.
- **Signal through a gateway** has three links: the gateway's icon, whole while the phone has the
  gateway's stream open and crossed out while it does not, with no bars since the gateway reports
  no level for it; then the charger's icon with the strength at which the gateway hears the
  charger, and the probe's as above. While the stream is closed, the last two show no signal
  rather than their last level. Folded, the probe's name may take two lines, and stays whole.
- **Progress** runs from the core at the start of cooking to the target, the same segment as the
  notification's.
- **Stop following** ends following and removes the notification, without forgetting the probe.
  It is pinned at the bottom of the screen, above the navigation bar, and the values scroll
  above it, so it is in view on any screen and at any font size.

### Cook states

```mermaid
stateDiagram-v2
    C1: C1 No cook
    C2: C2 Target set
    C3: C3 Estimating
    C4: C4 About N min
    C5: C5 Countdown
    C6: C6 Target reached
    C7: C7 Cook ended
    [*] --> C1: connected
    C1 --> C2: target set
    C2 --> C3: probe heats up
    C3 --> C4: first estimate
    C4 --> C5: estimate within 2 min
    C5 --> C4: larger correction
    C4 --> C6: target reached
    C5 --> C6: target reached
    C6 --> C7: cook idle
```

The link has its own states, over any of these:

```mermaid
stateDiagram-v2
    direction LR
    F: Following
    D5: D5 Probe unheard
    D6: D6 Probe lost, alert E7
    D7: D7 Docked
    D1: D1 Bluetooth off
    [*] --> F
    F --> D1: Bluetooth off
    D1 --> F: Bluetooth on, probe heard
    F --> D5: probe unheard
    D5 --> F: probe heard
    D5 --> D6: over 60 s, cook under way
    D6 --> F: probe heard, alert withdrawn
    D6 --> D5: cook over, alert withdrawn
    F --> D7: probe docked
    D5 --> D7: probe docked
    D6 --> D7: probe docked, alert withdrawn
    D7 --> [*]: following ends
```

D1 can come from D5, D6 or D8 as well: while Bluetooth is off, the cook screen shows it whatever
the link's state.

| Screen | Core state | Chip | Remaining card |
| --- | --- | --- | --- |
| C1 | Connected, no cook (`cook-progress`: inactive) | No cook | A card instead: "No cook under way" and the probe type's hint |
| C2 | Target set, not cooking yet | Target set | "Not started" / "Starts when the probe heats up" |
| C3 | Cooking, no estimate (estimating) | Cooking | "Estimating…" / "Cooking for 3 min", never a number |
| C4 | Cooking, estimates settling (approximate) | Cooking | "about 15 min" / "Settling as the probe learns the cook", rounded to 5 and never below 5, no end time |
| C5 | Cooking, estimates settled (precise) | Cooking | "12:34" / "Ready around 19:42", smoothed countdown |
| C6 | Target reached (done) | Target reached, green | "Take the dish out" / "Reached in 27 min.", and "Got it" |
| C7 | Cook ended, its cool-down followed | Cooling | The core read live; summary tiles: time to target, peak core; "Put the probe back in its charger." |

| Text | English | French |
| --- | --- | --- |
| Labels | Core / Target / Ambient (probe) / Elapsed / Remaining | Cœur / Cible / Ambiante (sonde) / Écoulé / Restant |
| Chips | No cook / Target set / Cooking / Target reached / Cooling | Pas de cuisson / Cible réglée / Cuisson / Cible atteinte / Refroidit |
| C1 | No cook under way | Aucune cuisson en cours |
| C1, Thermomix Sensor hint | Set a target on your Thermomix. Rotisseur follows the cook from there. | Réglez une cible sur votre Thermomix : Rotisseur suit la cuisson à partir de là. |
| Ambient, Thermomix Sensor hint | The probe never reports it below the core. | La sonde ne la donne jamais sous le cœur. |
| C2 | Not started / Starts when the probe heats up | Pas commencée / Démarre quand la sonde chauffe |
| C3 | Estimating… / Cooking for N min | Estimation… / En cuisson depuis N min |
| C4 | about N min / Settling as the probe learns the cook | environ N min / S'affine au fil de la cuisson |
| C5 | Ready around 19:42 | Prêt vers 19:42 |
| C6 | Take the dish out / Reached in 27 min. / Got it | Sortez le plat / Atteinte en 27 min. / C'est noté |
| C7 | Time to target / Peak core / Put the probe back in its charger. / Done | Jusqu'à la cible / Cœur max / Remettez la sonde dans son chargeur. / Terminé |
| Signal | Good / Fair / Weak / None | Bon / Moyen / Faible / Aucun |
| Signal, read by TalkBack | Signal from the phone to the charger: Good. From the charger to the probe: Fair. | Signal du téléphone au chargeur : Bon. Du chargeur à la sonde : Moyen. |
| Signal through a gateway, read by TalkBack | The phone reaches the gateway; signal from the gateway to the charger: Good, from the charger to the probe: Fair. Or: The phone does not reach the gateway; … | Le téléphone joint la passerelle ; signal de la passerelle au chargeur : Bon, du chargeur à la sonde : Moyen. Ou : Le téléphone ne joint pas la passerelle ; … |
| Button | Stop following | Arrêter le suivi |
| D12 chip | Incomplete data · F1 | Données incomplètes · F1 |
| D12 copy, on Android 12L and earlier | Code copied | Code copié |

- **C6** stays "done" through resting and the states that follow, until the cook is idle
  (`cook-progress` › Target reached). "Got it" acknowledges the alert; it does not end
  following. "Reached in N min." gives the time to target the core holds for the cook under way
  (`CookEvents::time_to_target_seconds`), to the nearest minute: 1594 s reads 27 min. Without
  one, as for a cook followed from the target on, the line is left out.
- **C7** follows the cool-down: the readout goes on showing the core while the dish cools, and the
  chip reads "Cooling", in the normal tone while the probe is heard, dimmed while it is not. The
  tiles show the same summary as E8, posted when the cook ended. The peak core is the highest core
  reading from the start of cooking (`cook-events` › Cook summary). A summary without a time to
  target leaves that tile out. Following ends on "Done", once the probe is docked, or 2 hours
  after the cook ended, with no rule on the core, so that a probe left out of its charger does not
  hold the link for good. The TM7 switches itself off a while after its cook; whether the probe
  goes on reporting to the app after that is not known yet (`PROTOCOL.md` § 6, question 12).
  It also ends after 30 minutes with nothing to follow: no cook under way and no target set, or
  the probe unheard; a target set keeps it going, and so does a cook whose gateway refuses the
  password, until it is typed again. That ending is told on the list (D11): the
  probe's row says so until the probe is followed again or forgotten, and a message says it once,
  the next time the list shows, even after Android ended Rotisseur.
- **The progress bar** counts from the core the cook started from, kept on the phone with the
  probe followed, so that it comes back unchanged when Android restarts Rotisseur.

## Empty and error states

Each state says what happened and offers one way out. Banners sit at the top of the screen they
concern; full screens are kept for states that block everything.

| Screen | When | English | French | Way out |
| --- | --- | --- | --- | --- |
| D1 | Bluetooth off: on the list, in the wizard, and on the cook screen during following | Bluetooth is off / Turn it on to follow your probes. | Le Bluetooth est désactivé / Activez-le pour suivre vos sondes. | Turn on: the system request |
| D2 | Nearby devices refused | Rotisseur can't reach your probe / Allow Nearby devices so Rotisseur can connect to the charger. | Rotisseur ne peut pas joindre votre sonde / Autorisez « Appareils à proximité » pour que Rotisseur se connecte au chargeur. | Allow: asks again |
| D2b | Refused for good | Android won't ask again. Allow it in the app settings: Permissions › Nearby devices › Allow | Android ne le demandera plus. Autorisez-le dans les réglages de l'app : Autorisations › Appareils à proximité › Autoriser | Open settings |
| D3 | Notifications off, on the cook screen | Notifications are off / You won't be told when the target is reached. | Notifications désactivées / Vous ne serez pas prévenu quand la cible sera atteinte. | Turn on |
| D5 | Probe unheard, no probe-lost alert out (`cook-events` › Probe lost) | Waiting for the probe… / Last reading 18 s ago. | En attente de la sonde… / Dernière mesure il y a 18 s. | None: values dimmed, no alert |
| D6 | Probe unheard, while alert E7 is out | Probe lost / No signal from the probe. Bring the phone closer to the charger; Rotisseur keeps trying. Last reading at 19:24 | Sonde perdue / Aucun signal de la sonde. Rapprochez le téléphone du chargeur ; Rotisseur réessaie. Dernière mesure à 19:24 | Keeps reconnecting; alert E7 |
| D7 | Probe docked | Row: In its charger, until the charger is seen again later. Snackbar: Probe back in its charger: following ended. | Ligne : Dans son chargeur, jusqu'à ce que le chargeur soit revu. Message : Sonde rangée dans son chargeur : suivi terminé. | None: following ends quietly |
| D8 | Charger refuses the phone | The charger is busy / It serves two devices at once. A Thermomix and another phone may already use both places. Disconnect one of them and try again. | Le chargeur est occupé / Il sert deux appareils à la fois. Un Thermomix et un autre téléphone occupent peut-être les deux places. Déconnectez l'un d'eux et réessayez. | Try again, as an icon; About the gateway once stage 4 ships, with its sentence back in the text |
| D9 | Nothing found in 30 s | No probe found / Check these, then try again: • The probe is out of its charger. • The charger is within a few metres. • Bluetooth is on. | Aucune sonde trouvée / Vérifiez ces points, puis réessayez : • La sonde est hors de son chargeur. • Le chargeur est à quelques mètres. • Le Bluetooth est activé. | Try again, as an icon / Cancel |
| D10 | The list's scan refused by Android twice in a row | Search interrupted / Android stopped the search for your probes. Rotisseur tries again on its own. | Recherche interrompue / Android a arrêté la recherche de vos sondes. Rotisseur réessaie de lui-même. | Try again, as an icon |
| D11 | Following ended after 30 min with nothing to follow | Row: Following stopped: no cook for 30 min, or no signal for 30 min when the probe was unheard, until the probe is followed again or forgotten. Snackbar, once, with the same words. | Ligne : Suivi arrêté : aucune cuisson depuis 30 min, ou aucun signal depuis 30 min quand la sonde n'était plus entendue, jusqu'à ce que la sonde soit de nouveau suivie ou oubliée. Message, une fois, avec les mêmes mots. | Open the probe to follow it again |
| D12 | The core reports a frame problem: three frames of one content in a row rejected | Chip: Incomplete data · F1. Sheet: Incomplete data / Frames from the probe arrive cut short. (F2: damaged.) / Following goes on; the remaining time, the elapsed time and the probe's signal are missing. / Report this code to the developer: / F1 · status · 122 / Copy the code | Chip : Données incomplètes · F1. Feuille : Données incomplètes / Des trames de la sonde arrivent coupées. (F2 : abîmées.) / Le suivi continue ; il manque le temps restant, le temps écoulé et le signal de la sonde. / Signalez ce code au développeur : / F1 · status · 122 / Copier le code | Copy the code, then report it |
| D5, through a gateway | The gateway not reached, no probe-lost alert out | Waiting for the gateway… / Last reading 18 s ago. | En attente de la passerelle… / Dernière mesure il y a 18 s. | None: values dimmed, no alert |
| D6, gateway not reached | The same, while alert E7 is out | Gateway unreachable / Rotisseur keeps trying to reach it. Last reading at 19:24 | Passerelle injoignable / Rotisseur essaie toujours de la joindre. Dernière mesure à 19:24 | Keeps reconnecting; alert E7 |
| D6, gateway reached | The gateway no longer hears the probe, while alert E7 is out | Probe lost / The gateway hears nothing from the probe. Bring the gateway closer to the charger. Last reading at 19:24 | Sonde perdue / La passerelle n'entend plus la sonde. Rapprochez la passerelle du chargeur. Dernière mesure à 19:24 | Keeps listening; alert E7 |
| D13 | No ESPHome device found on the local network in 15 s | No gateway found / Is it on the same network as this phone? | Aucune passerelle trouvée / Est-elle sur le même réseau que ce téléphone ? | Type an address |
| D14 | Local network permission refused, from Android 17 | Local network access / Rotisseur needs it to reach a gateway. Nothing is browsed or reached without it. | Accès au réseau local / Rotisseur en a besoin pour joindre une passerelle. Sans cet accès, rien n'est cherché ni contacté. | Open settings |
| D15 | Address that cannot be used, under the field of G2 | This is neither a name nor an IP address. Or: A gateway must be on the local network. Or: This phone cannot find that name. Type the gateway's IP address. Or: Nothing answers at this address. Is the gateway on, and on this network? Or: What answers at this address is not a gateway. | Ce n'est ni un nom ni une adresse IP. Ou : Une passerelle doit être sur le réseau local. Ou : Ce téléphone ne trouve pas ce nom. Saisissez l'adresse IP de la passerelle. Ou : Rien ne répond à cette adresse. La passerelle est-elle allumée, et sur ce réseau ? Ou : Ce qui répond à cette adresse n'est pas une passerelle. | Correct the address, then Connect |
| D16 | Password refused, under the field of G3 | The gateway refused this password. | La passerelle a refusé ce mot de passe. | Type it again, then Connect |
| D16, on the cook screen | The gateway refuses the kept password, or the phone can no longer read it | Password refused / The gateway no longer accepts the password kept on this phone. | Mot de passe refusé / La passerelle n'accepte plus le mot de passe gardé sur ce téléphone. | Type the password: opens G3 |
| D17 | The gateway's web server asks for basic authentication | Password in clear / This gateway would receive the password in clear. Nothing was sent. / Add type: digest to its web server's auth block, then update the gateway: / the block to copy | Mot de passe en clair / Cette passerelle recevrait le mot de passe en clair. Rien n'a été envoyé. / Ajoutez type: digest au bloc auth de son serveur web, puis mettez la passerelle à jour : / le bloc à recopier | Try again |

- **D1** on the cook screen takes the place of D5, D6 and D8 and dims the values as they do;
  both links show no bars.
  Once Bluetooth is back on, following reconnects on its own (`cook-monitoring` › Automatic
  reconnection), and the screen shows the link's state again.
- **D5 and D6** keep the last values on screen, dimmed to the muted colour, with the age of the
  last reading. The remaining time keeps counting (`cook-progress` › Countdown between
  estimates).
- **D5 and D6 through a gateway** tell the two causes apart: the phone does not reach the gateway,
  or the gateway does not hear the probe. D1 and D8 never show for such a probe, which needs
  neither the phone's Bluetooth nor a place on the charger. The phone tries the gateway again
  after 1, 2, 5 and 10 seconds, then every 30, and at once when the network comes back.
- **D16 on the cook screen** stops those attempts until the person types the password; the cook
  stays followed, its values dimmed. Typing it, or going back, returns to the cook.
- **D7** never raises the probe-lost alert and withdraws one that is out (`cook-events` › Probe
  docked, Probe docked after the loss), and removes the notification (`cook-monitoring` › Docking
  ends following). A gateway reads a probe docked before the person takes it out, which Bluetooth
  never does: opened then, the probe is waited for, and D7 comes only once it was out.
- **D12** shows over any cook stage and link state, under the state chip, while the core reports
  a frame problem (`frame-problems`): frames of one content rejected three times in a row, across
  connections, until one arrives whole. The chip is a button; it opens a sheet that says how the
  frames arrive (cut short for F1, damaged for F2), what the screen misses, and the problem's
  text, "F1 · status · 122", with "Copy the code". The copy holds that text alone, never an
  address, serial or name; it closes the sheet. On Android 12L and earlier, whose system confirms
  no copy, a snackbar "Code copied" then shows a few seconds over "Stop following"; Android 13
  and later confirm it themselves, and the app adds nothing. What the screen misses follows the
  content: the remaining time, the elapsed time and the probe's signal for status frames; the
  temperatures, the target, or the battery and the probe's return to its charger for the other
  contents, which "may be missing or late". The codes are listed in
  [`PROBLEM-CODES.md`](PROBLEM-CODES.md); the gateway publishes the same text.
- **D8** is the slot explanation of `cook-monitoring` › Charger slots explained. "Slot" stays an
  internal word; the person reads "places". Besides "Try again", following tries again on its own
  when the charger appears again or the person opens the probe from the list (`cook-monitoring` ›
  Automatic reconnection).

## Notifications and alerts

Requirements: `cook-notification`, `cook-alerts`, `cook-events`.

### Channels

| Channel | English name | French name | Behaviour |
| --- | --- | --- | --- |
| Ongoing | Cook in progress | Cuisson en cours | Silent, low importance, one ongoing notification per followed cook |
| Alerts | Cook alerts | Alertes de cuisson | High importance, sound and vibration: target reached, probe lost |
| Cook ended | Cook ended | Fin de cuisson | Default importance, a vibration without a sound nor a heads-up: the cook-ended summary, E8 |

### Ongoing notification

| Part | Content in E3 | Shown |
| --- | --- | --- |
| Header | The logo's flame as the small icon, "Rotisseur", and the probe's name only while several cooks are followed (E9); no time | Always, drawn by Android |
| Title | Core on its way to the target: "52 °C → 65 °C" | Always |
| Text | One line: "13 min left · ready around 19:42" | Always |
| Progress | Segment from the starting core to the target; on a Live Update, in the accent, the app's logo rides it at the core and a green bull's-eye ends it at the target | Always |
| Details | "Ambient (probe) 162 °C", "Elapsed 18 min" | Expanded classic notification only; a Live Update leaves them to the cook screen |
| Action | Stop following | Expanded only |

| State | Text, English | Text, French | Live Update chip |
| --- | --- | --- | --- |
| Estimating (E4) | Estimating · cooking for 3 min | Estimation · en cuisson depuis 3 min | Icon only |
| Approximate (E5) | About 15 min left | Encore environ 15 min | ~15 min |
| Precise (E1, E3) | 13 min left · ready around 19:42 | Encore 13 min · prêt vers 19:42 | 13 min |
| Precise, an hour or more | 1 h 05 min left · ready around 20:34 | Encore 1 h 05 min · prêt vers 20:34 | 1 h 05 |

- **Same content everywhere.** A Live Update when Android may promote the app's notifications,
  from Android 16 on (`Notification.ProgressStyle`, promotion requested); a classic ongoing
  notification, its details shown expanded, before Android 16 or when the person has turned live
  notifications off for the app (E1, E2). The app asks Android before each post. The title is the
  core on its way to the target, "52 °C → 65 °C": an arrow, which a slash would turn into a
  fraction.
- **Live Update chip.** Android shows a short text next to the icon in the status bar: at most
  7 characters, and Android cuts it at 96 dp. The chip shows the minutes left when precise,
  "13 min", then "1 h 05" from an hour on; "~N min" when approximate, "~N h" from 100 minutes;
  and the icon alone while estimating, once the target is reached, or while the probe is unheard
  or its charger busy.
- **Minutes left and an end time, no clock.** When precise, the text gives the minutes left,
  rounded up and never 0, and the time they give from now: the clock plus the minutes left, so
  the two never disagree. The notification shows no chronometer and no time in its header: a
  "13:54" there reads as the time now. It is posted again when the minutes left or the end time
  change, at most twice a minute while the estimate holds; a paired watch shows the same text.
- **One line on a Live Update.** Its text is the time left and nothing else: the ambient and the
  elapsed time stay on the cook screen, and the classic notification keeps them when expanded.
- **On a paired watch**, Android bridges E6 to E8; "Got it" on the watch silences E6 on the
  phone, and an alert dismissed on one side is dismissed on the other. The ongoing notification,
  which cannot be swiped away, is not bridged, nor its cool-down's live core. On the first real
  cook, E8 took its place and did not reach the watch
  ([log](research/2026-12-27-brioche-cook.md#watch)); E8 is now a notification of its own, which
  can be swiped away and vibrates once, so that the watch can show it, to be seen on the next
  real cook ([Pending checks](ROADMAP.md#pending-checks)).
- **Not allowed in a Live Update:** colorized notifications, custom views, a group summary. The
  notification takes the accent, aubergine, as its colour, in both forms, and is never colorized;
  how much of it a skin gives the chip is Android's choice. Both read the light theme's `accent`
  token: Android draws the notification on its own background and adapts the colour to a dark
  one.
- **The Live Update's bar** is one segment in the light theme's `accent`. The app's logo, its
  flame white on a disc in that accent, rides it at the core; the target's bull's-eye, white rings on
  an `ok` green disc, ends it. Android draws both icons as they are, without a tint, so they read
  the light theme's tokens. While the cook is estimating and its starting core is not known yet,
  the bar runs with no end, its segment in the accent; some phones draw that bar in their own grey.
- **Several cooks**: one notification per cook (E9), its probe's name in the header, which tells
  them apart; with one cook left, the name goes, and every notification still shown is posted
  again as the count crosses one. The cook-ended summary (E8) always names its probe. From
  Android 16 each is its own Live Update with its own chip; Android picks which chip the status
  bar shows.
- **Ambient** reads "Ambient (probe)" / "Ambiante (sonde)" on the expanded notification
  (`cook-notification` › Ambient labelled as measured by the probe).

### Alerts

| Alert | Title | Text | Action |
| --- | --- | --- | --- |
| E6 Target reached | Target reached: 65 °C / Cible atteinte : 65 °C | Take the dish out. / Sortez le plat. | Got it / C'est noté |
| E7 Probe lost | Probe lost / Sonde perdue | No signal from the probe. Bring the phone closer to the charger. / Aucun signal de la sonde. Rapprochez le téléphone du chargeur. | Open / Ouvrir |
| E7, gateway not reached | Gateway unreachable / Passerelle injoignable | Rotisseur keeps trying to reach it. / Rotisseur essaie toujours de la joindre. | Open / Ouvrir |
| E7, gateway reached | Probe lost / Sonde perdue | The gateway hears nothing from the probe. Bring the gateway closer to the charger. / La passerelle n'entend plus la sonde. Rapprochez la passerelle du chargeur. | Open / Ouvrir |
| E7, password refused | Gateway unreachable / Passerelle injoignable | The gateway no longer accepts the password kept on this phone. / La passerelle n'accepte plus le mot de passe gardé sur ce téléphone. | Open / Ouvrir |
| E8 Cook ended | Cook ended / Cuisson terminée | 65 °C reached in 27 min · peak core 70 °C / 65 °C atteints en 27 min · cœur max 70 °C | Tap opens the cook screen, or the list once following ended |
| Ongoing, during the cool-down | Cooling / Refroidit | 76 °C, peak 96 °C / 76 °C, max 96 °C; expanded, the outcome: 65 °C reached in 27 min | Tap opens the cook screen |
| E8, reached with no time to target | Cook ended / Cuisson terminée | 65 °C reached · peak core 70 °C / 65 °C atteints · cœur max 70 °C | Tap opens the cook screen, or the list once following ended |
| E8, stopped before the target | Cook ended / Cuisson terminée | Stopped before 65 °C · peak core 52 °C / Arrêtée avant 65 °C · cœur max 52 °C | Tap opens the cook screen, or the list once following ended |

- **E6** rings and vibrates until "Got it" or the end of the cook, which withdraws it: the dish is
  out. It rings once each time the cook reaches its target. A target raised from 65 °C to 70 °C
  once reached would ring again at 70 °C if the cook goes back to cooking first: a hypothesis, no
  recording shows it yet (`docs/PROTOCOL.md` § 6, question 10).
  It is a heads-up notification on the alert channel, separate from the ongoing one.
- **E7** fires once the probe has gone unheard for more than 60 seconds during a cook under way,
  whether the link is lost or silent on an open connection, never when the probe is docked.
  Rotisseur keeps reconnecting; the alert is withdrawn once the probe is heard again, docked, or
  its cook is over (`cook-events` › Probe found). Through a gateway it waits the same 60 seconds,
  and says whether the gateway or the probe is out of reach.
- **A touch** on the ongoing notification, E6 or E7, or E7's "Open", opens the probe's cook
  screen; a probe no longer monitored leaves it for the list.
- **E8** is posted when the cook ends, as a notification of its own on the "Cook ended" channel:
  it vibrates once, without a sound nor a heads-up, and can be swiped away; swiped away, it does
  not come back. Updated when following ends, it stays quiet. A touch opens the cook screen during
  the cool-down (C7), then the app on its list, since the probe has no cook screen any more.
- **The cool-down.** From the cook's end until following ends, docked, on "Done" or 2 hours
  after the cook ended, the ongoing notification is titled "Cooling", the word of the C7 chip,
  while E8 keeps "Cook ended"; it shows the core next to the peak, silently, on its
  low-importance channel, and is no Live Update; while the probe is unheard it shows the summary
  rather than a stale core. It names its probe, as E8 does. When following ends, it goes
  and E8 stays. No E7 rings during the cool-down: the core raises its probe-lost event only
  during a cook.
- **E8's example** is the recorded cook: 65 °C reached in
  26 min 34 s, shown to the nearest minute as 27 min, a core peaking at 69.8 °C. A cook taken back
  to cooking after its target gives the time to the last target it reached; a cook followed from
  the target on gives none.

## On a paired watch

Requirements: `watch-companion`; built by
[`add-wear-os-companion`](../openspec/changes/archive/2026-12-31-add-wear-os-companion/).

The watch companion shows the cooks the phone follows, in the words of the phone's ongoing
notification, and computes nothing of its own: the phone sends its values, the watch lays them
out. It never reaches the probe. Its cook screen is a dial under the watch's time, one cook a
page: a ring along the round screen's edge fills with the cook's progress, and the core sits in
its middle. A watch has no light theme: the screen takes the watch face's colours when the watch
offers them, Wear's default otherwise.

| Screen | Shows |
| --- | --- |
| W1 A cook | The ring, filled with the cook's progress; inside it, the core in large figures, "52 °C", or "– °C" while the phone has none; "Target 65 °C"; the text of the ongoing notification, "13 min left · ready around 19:42"; then its details, smaller, "Ambient (probe) 162 °C" and "Elapsed 18 min" |
| W2 Several cooks | One page a cook, in the order of the phone's notifications, swiped sideways or turned with the crown; dots at the bottom tell how many pages and which one shows. Each page is W1, its probe's short label curved before the time at the top, "Thermomix (2) · 10:09", the ring opened wider at the top to leave them room. A page never turns by itself: it stays on its probe when a cook before it ends |
| W3 The cool-down | As W1, the ring full once the target was reached: "Cooling", then "76 °C, peak 96 °C", then the outcome, "65 °C reached in 27 min" |
| W4 Nothing followed | The logo, "No cook under way", then "Start one from your phone.", inside an empty ring |
| W5 Phone out of reach | The last values, the ring and the probe's name dimmed; "Phone out of reach" in the error colour takes the place of the stage under the target, on every page |

- **The phone's words.** The stage's text, the cool-down and the details are those of the ongoing
  notification, from the same strings (Ongoing notification, Alerts), in the watch's language. The
  end time follows the watch's 12 or 24-hour setting, written as the clock at the top writes it,
  without AM or PM: "7:42" on a 12-hour watch.
- **No countdown of its own.** The watch shows the minutes left and the end time the phone last
  sent; between two messages it does not count down (`watch-companion` › Minutes left between two
  messages). The phone sends when its text changes, and every 30 seconds while it follows a cook.
- **A name only with several cooks**, as the phone's notification names a probe only then: its
  short label, the driver's short name, "Thermomix" for "Thermomix Sensor", with the number the
  phone gives a second probe of the same type, "Thermomix (2)". The core makes it
  (`probe-listing` › Short labels), so that it holds beside the time on a small round watch.
- **Out of reach after 2 minutes** without a message, on the watch's clock, or at once when that
  clock goes back (W5). The next message from the phone lifts it. "No cook under way" never goes
  out of reach: the phone says it once, with nothing to keep fresh after.
- **Alerts** reach the watch through Android's bridge, not through the companion (Notifications
  and alerts › On a paired watch).

Beside its screen, the watch shows one cook on three surfaces of its own: the first, in the
phone's order, whose cook is under way, so that a probe at rest ahead of it does not hide it. A
cook that has ended, cooling down, is no longer under way. With nothing under way, the tile and the
complication show the first cook relayed, and the ongoing activity goes away. A touch on any of
them opens the cook screen, which pages through the others.

| Surface | Shows |
| --- | --- |
| W6 The tile | The ring along the screen's edge as on W1, opened at the top for the time and filled with the cook's progress; at the top the probe's short label with several cooks, "Rotisseur" otherwise; the core in large figures, "Target 65 °C", then the stage's text, "13 min left · ready around 19:42". Out of reach as W5: dimmed, "Phone out of reach" in the error colour in place of the stage. With nothing under way, the first cook relayed; with nothing followed, "Rotisseur", "No cook under way" and "Start one from your phone." |
| W7 The complication | As short text, the chip of the phone's Live Update, "13 min", or the core while the chip is empty, "41 °C"; as a ranged value, the same text and the progress to the target. The logo beside it. With nothing under way, the first cook relayed. A dash with nothing followed, or with the phone out of reach |
| W8 The ongoing activity | The logo on the watch face, W7's short text as its status, then with several cooks the probe's short label, "13 min · Thermomix (2)", the time first so that a card too narrow for both cuts the label, and in the watch's notifications the ongoing notification's title and text. Silent; gone with no cook under way, or with the phone out of reach |

- **Out of reach on time, asleep.** The tile and the complication hold the stale time in their
  timeline: at 2 minutes the tile dims and the complication turns to a dash with nothing awake on
  the watch, and the ongoing activity times out at the same moment. The next message from the phone
  brings all three back.
- **The permission.** The ongoing activity needs the notification permission, which the watch
  asks for the first time the cook screen opens. Refused, the screen, the tile and the complication
  work without it.
- **The tile's preview**, in the watch's list of tiles, is W6's countdown, in English or French.

| Key | English | French |
| --- | --- | --- |
| `watch_start_from_phone` | Start one from your phone. | Démarrez-en une depuis le téléphone. |
| `watch_phone_out_of_reach` | Phone out of reach | Téléphone hors de portée |
| `no_cook_title`, shared with the cook screen (C1) | No cook under way | Aucune cuisson en cours |
| `label_target`, shared with the notification | Target | Cible |

The Roborazzi references in `android/wear/src/test/screenshots/` draw W1 to W5, with each page
of two cooks and the last of three for W2, and two cooks out of reach for W5, on a large and on a
small round watch, in English and in French; W6 fresh, out of reach, with two cooks and with
nothing followed the same way; W7 in its two types, and W8, in English on a large watch.
Robolectric emulates a square screen: W1 to W6 and W8 are cut to the round one, transparent
outside it, and without a watch face they take Wear's default colours.

## Theme

Two themes following the system setting: **light**, the default mood of a bright kitchen, and
**dark**. One accent colour, aubergine, for progress, the primary button, the cooking chip and
the ongoing notification.
Green, amber and red are kept for states: target reached, attention, alert.

The light theme takes the mood of a kitchen appliance's interface: white, light warm greys,
generous space, rounded shapes. It takes nothing from any vendor: no logo, typeface, icon,
colour value or screenshot. The dark theme's neutral colours come from the MonitorUI palette
of [OpenCine](https://github.com/erik-sutton95/OpenCine) (Apache 2.0, see
[`NOTICE`](../NOTICE)); the large readout above a row of value tiles and the capital labels
follow the same family of apps.

### Logo

The logo is the app's own, N2: an orange flame with a rooster in its hollow. It shows wherever
the app shows itself outside its screens (`app-identity`), each time drawn from the same outline:

| Where | What it shows |
| --- | --- |
| Launcher icon | The flame `#F26A2E`, the rooster in cream `#FFF1DC`, its eye in ink `#0E2F33`, on plain teal `#134B4F`; an adaptive icon, inside the safe zone so that every mask shows it whole |
| Themed icon | The flame alone, the rooster cut out of it, in the phone's colours (Android 13 on) |
| Small icon | The same flame, white for 24 dp, which Android tints in the status bar and the notification's header |
| Splash screen | The logo on teal, lighting up once in 0.8 s at a cold or warm start; still and whole when the phone removes animations; none when the app comes back while it still runs |
| Live Update's tracker | The flame in white on a disc in the light theme's `accent`, with a white ring that keeps it apart from the bar |

The teal is a colour of the app, not a token of the theme: the accent stays aubergine. The app
leaves the splash screen once the logo is lit and its first screen is ready, with a short fade,
and never holds it for anything else, such as the probe's connection.

### Colour tokens

Contrasts are WCAG ratios against `bg`, `surface` and `tile`, in that order.

| Token | Use | Light | Contrast | Dark | Contrast |
| --- | --- | --- | --- | --- | --- |
| `bg` | Screen background | `#FFFFFF` | | `#111213` | |
| `surface` | Cards, rows, tiles, sheets | `#F3F3F1` | | `#1A1B1C` | |
| `tile` | Tonal buttons, icon wells, progress track | `#E9E9E6` | | `#222425` | |
| `border` | Hairlines | `#141516` at 8 % | | `#FFFFFF` at 8 % | |
| `text` | Values, titles | `#141516` | 18.3 / 16.5 / 15.0 | `#FFFFFF` | 18.8 / 17.3 / 15.6 |
| `text2` | Body text | `#3C4043` | 10.5 / 9.4 / 8.6 | `#CFD4D4` | 12.5 / 11.5 / 10.4 |
| `muted` | Labels, captions, dimmed values | `#6B7072` | 5.02 / 4.52 / 4.12 | `#8D9293` | 5.95 / 5.47 / 4.95 |
| `faint` | Placeholders, decoration | `#A3A8AA` | 2.4 / 2.2 / 2.0 | `#5E6262` | 3.0 / 2.8 / 2.5 |
| `accent` | Progress, primary button, cooking chip | `#6B4FD8` | 5.62 / 5.06 / 4.62 | `#A58BFF` | 6.91 / 6.35 / 5.74 |
| `on-accent` | Text on the accent | `#FFFFFF` | 5.62 on accent | `#111213` | 6.91 on accent |
| `ok` | Target reached | `#0E7A57` | 5.33 / 4.80 / 4.38 | `#3FD3A3` | 9.9 / 9.1 / 8.2 |
| `warn` | Attention: reconnecting, permission | `#8A5A00` | 5.93 / 5.33 / 4.87 | `#E9AC35` | 9.3 / 8.6 / 7.7 |
| `alert` | Probe lost, forget | `#C0392B` | 5.44 / 4.89 / 4.47 | `#E4595C` | 5.25 / 4.83 / 4.37 |

- Every text token but `faint` reaches 4.5:1 on `bg` and `surface`. On `tile`, `muted`, `ok`
  and `alert` fall below it in the light theme, so text on `tile` uses only `text` or `text2`,
  in both themes; other colours sit on `tile` only as icons or progress fill.
- `faint` never carries information. A dimmed value uses `muted`, which stays readable, and
  always has the age of the last reading next to it.
- State banners and the target-reached card use their state colour at 14 % over `bg`, with the
  icon and title in the full state colour.

### Typography

[Sora](https://github.com/sora-xor/sora-font) (SIL Open Font License 1.1). Sora has no narrow
no-break space (U+202F); that one character falls back to the system typeface.

The figure styles, which show the values, use tabular figures (`tnum`), so every digit has the
same width and a value does not shift as it changes (`cook-notification` › Readable figures).
The text styles keep proportional figures, which read better in a sentence. A figure that
changes while it shows inside a text takes tabular figures too: the age of the last reading in
D5 and D6, and the time of "Ready around 19:42".

| Role | Size (sp) / weight | Figures | Use |
| --- | --- | --- | --- |
| Readout | 88 / 400 | Tabular | Core temperature |
| Countdown | 36 / 600 | Tabular | Remaining time; 28 when it is a word ("Estimating…", "about 15 min") |
| Display | 24 / 600 | Tabular | Screen titles ("Your probes"), the wide tile's value |
| Top bar | 16 / 600 | Proportional | The probe's name in the cook screen's top bar |
| Title | 22 / 600 | Tabular | Wizard and state titles; the target next to the readout |
| Sheet title | 20 / 600 | Proportional | Bottom sheets, target-reached card |
| Tile value | 20 / 600 | Tabular | Tile values |
| Body | 15 / 400 | Proportional | Sentences |
| Caption | 13 / 400 | Proportional | Secondary lines, chips |
| Label | 11 / 600, capitals, tracking +0.09 em | Proportional | Tile and card labels |

### Shape, space and icons

- Radius 22 dp for cards, 20 dp for rows and tiles, 30 dp for the top of bottom sheets; buttons
  and chips are pills. Primary buttons are 54 dp tall.
- Touch targets of at least 48 dp; screen margins of 20 dp.
- Large text never breaks a word: tiles, buttons and a wide tile's value go under their
  neighbour when they no longer fit beside it, and the top bar grows with its title. A screenshot
  at 360 dp, 200 % and in French checks it.
- A banner's text action sits under its text, at the end, so the text keeps the banner's width;
  an icon action sits in the top corner, level with the title, and the text runs under it.
- Things to check in a banner are a bulleted list, so a wrapped line does not read as a new
  item.
- Content is at most 600 dp wide, centred, so an unfolded phone or a tablet does not stretch
  cards and lines across the screen. Screens are checked at 360 dp, the narrowest common phone;
  at 369 × 905 dp, a folded phone's outer screen; at 411 dp; and at 707 × 823 dp, an unfolded
  phone, about as tall as wide. Folded, a probe's name holds on one line, two on the cook screen
  of a gateway's probe; unfolded, the cook
  screen's tiles show whole with a countdown; everywhere, "Stop following" shows without
  scrolling (`readable-screens`). Comfort on one phone never sets a size for all.
- Icons from [Lucide](https://github.com/lucide-icons/lucide) (ISC licence), 1.8 stroke.
- Sora and Lucide enter the repository with the Compose theme, each with its licence
  and an entry in `NOTICE`.
- Components are built on Compose Foundation from these tokens; Material components are used
  only where the system expects them (dialogs, permission requests, an icon's tooltip), restyled
  with the tokens.

## Open points

None.
