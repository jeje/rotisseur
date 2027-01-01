# Design

## Context

See proposal.md, "Why". On the phone, `MonitorService` publishes every followed cook each second in
`Monitors.probes`, a `StateFlow` of `MonitorReading`s whose `MonitorState.notification()` already
holds the notification's values: core, target, stage, progress, chip, ambient, elapsed time, and the
summary once the cook ended. `:ui`, which does not depend on the core, puts those values in words
(`ongoingText`, `endedText`, `coolingText`). Times on the phone are monotonic and turn into a time
of day only to be shown (`wallClock`).

Constraints that shape the design: the probe accepts one client (the phone keeps it); Wear OS's
Data Layer only links apps with the same package name and the same signing key; its synced data
items may travel through Google's cloud; another piece of work changes the phone's probe links
(gateway mode), so the relay must not touch `MonitorService`, `ProbeMonitor` or `ProbeLinkFactory`.

## Goals / Non-Goals

**Goals:**

- One source of values, the phone's core, and one source of words, `:ui`: the watch duplicates
  neither a computation nor a string.
- A relay that reads only what `MonitorService` already publishes, and that does nothing on a phone
  without Google Play services.
- Watch surfaces that stay right with no message for a while: stale at 2 minutes on the watch's own
  wall clock, without waking the watch to find out.
- Every surface rendered by a screenshot test on a JDK, without an emulator.

**Non-Goals:**

- A transport of Rotisseur's own (Bluetooth from the watch, a socket): the Data Layer carries it.
- Moving the relay into the Rust core: it is Android-only plumbing, and the values it carries
  already come from the core.

## Decisions

### Messages, not data items

The phone sends a `MessageClient` message on path `/rotisseur/cook` to every node that has the
watch's capability `rotisseur_watch` and is `isNearby`; the watch asks on `/rotisseur/cook/request`.

```mermaid
sequenceDiagram
    participant S as MonitorService
    participant R as WatchRelay (phone)
    participant L as CookListenerService (watch)
    participant W as Watch surfaces
    S->>R: Monitors.probes, each second
    R->>R: map to WatchCooks, keep only changes, or 30 s since the last send
    R->>L: /rotisseur/cook (nearby nodes with rotisseur_watch)
    L->>L: store with the watch's wall clock
    L->>W: screen, ongoing activity, tile and complication updated
    W-->>R: /rotisseur/cook/request, when the watch app starts
```

- Data items (`DataClient`) would keep the last state for a watch that missed it, but may be synced
  through the cloud and persist on Google's side: the spec forbids both. Messages reach only
  connected nodes and are forgotten once delivered.
- A message can be lost; the 30-second heartbeat bounds how long while a cook is followed. The
  request on start covers a watch app that has just opened, and the phone sends again each time
  the watches in reach that have the capability change (`CapabilityClient.addListener`): a watch
  back in reach after its last cook ended learns that none is followed, which no heartbeat says.
- The phone listens to requests in its process (`Wearable.getMessageClient(context).addListener`)
  rather than with a `WearableListenerService`: the relay needs the process alive anyway, as
  `MonitorService` keeps it while a cook is followed; with no cook, the answer "nothing followed"
  is what the watch already shows, unless it missed it while out of reach and the phone's process
  died before it came back.

### A shared module for the messages

`android/watch-message`, package `org.rotisseur.watchmessage`, is a JVM module, like `:pairing`,
with no Android and no core:

- `WatchCooks(sentAtMillis, cooks, run, sequence)`, `WatchCook(label?, state)`,
  `WatchState.Ongoing` and `WatchState.Ended`, mirroring `CookNotification` field for field, the
  countdown's end as a wall clock time (`readyAtMillis`), since the two devices share no monotonic
  clock;
- JSON with kotlinx.serialization, as `:pairing` already does; `ignoreUnknownKeys` so that an older
  watch app reads a newer phone's message;
- the order of the messages: each run of the phone's relay, one per process, draws a random `run`
  and numbers its messages from 1 (`RelayRun`). The watch keeps a message newer than the one it
  holds, by its sequence within a run, whatever the phone's clock did meanwhile, and by the phone's
  wall clock across runs (`isNewerThan`); it keeps any message once the one it holds is stale
  (`keeps`), so that a phone whose clock went back across a restart is heard again within 2
  minutes. Nothing promises that two messages arrive in the order sent: a send that timed out on
  the phone may still be delivered after a later one;
- `RelaySchedule`, the pure rule of when to send (a change, 30 seconds since the last send while a
  cook is followed, "nothing followed" once), tested on a deterministic clock;
- `Staleness`, the pure rule of when the watch's values go stale (2 minutes after their reception,
  on the watch's wall clock), tested the same way. The wall clock rather than `elapsedRealtime`:
  the tile's and the complication's timelines are in wall clock time, and a stored reception time
  outlives a restart, where a monotonic one would read as fresh again a few minutes after it. A
  clock set back reads as stale; one set forward, stale sooner: both err on the side of saying so.

Alternatives: protobuf would add a code generator for a message of a few hundred bytes; putting the
types in `:monitoring` would drag the core's bindings and native library into the watch.

### The relay in `:app`

`WatchRelay`, started from `RotisseurApplication.onCreate` beside `MonitorService.resume`, collects
`Monitors.probes`, maps each reading's `notification()` to a `WatchCook` (wall clock through the
app's `wallClock`, a short label only with several cooks), applies `RelaySchedule`, and sends.
Google Play services errors (no services, no watch API) are caught and logged once at debug level:
the app follows cooks as without a watch. The mapping is tested in `:app`'s unit tests against
`CookNotification` values.

The Google Play services libraries are not open source, but each carries the licences of the
open-source components inside it, in its `third_party_licenses.json` and `.txt`. A Gradle plugin of
the Android build, `rotisseur.play-services-licences` in `android/build-logic`, gathers them into
one asset of each APK that links them, the phone's and the watch's; the phone's Settings lists it
after the Rust crates, like every other licence, and the watch's APK carries it with no screen to
show it, like the theme's licences. Alternative: Google's OSS licenses plugin, which
brings its own screens and a library of Google Play services of its own, beside the Settings screen
that already lists the others.

A process restarted in the middle of a cook publishes no probe until `MonitorService` restores them
from `MonitoredProbesFile`, on its first tick. So that the watch does not read "nothing followed"
meanwhile, the relay holds back a first message with no cook for 10 seconds when that file lists
probes as it starts (`RelaySchedule(restoringUntilMillis)`), a watch's request included; a cook
restored within that time is sent at once. The relay only reads the file: `MonitorService` stays
untouched.

### A short label from the core

The top of a round watch's screen leaves room for a dozen characters beside the time: the phone's
probe label, "Thermomix Sensor (2)", would end in an ellipsis that hides the number, the one part
that tells two probes apart. Each driver gives a short name, the word a person knows the probe by
(`Driver::short_name`: "Thermomix", its display name by default), and the core's probe listing
turns a probe label into its short label, the short name in place of the display name, the number
kept (`listing::short_label`, in the bindings as `shortLabel`). The relay sends the short label,
which the watch, carrying no core, shows as it comes; a label saved before its driver was renamed
stays whole.

Alternatives: the watch shortening the label itself, a rule of the core written again in a client;
no label at the top of the pages, which the maintainer ruled out on 2026-12-30, since a person
following two probes could not tell which page is which; the label alone in place of the time,
his fallback had the short label not fitted. A name a person gives a probe in the app would be a
feature of its own, outside this change.

### The watch app

`android/wear`, an Android application:

- the same `applicationId` as the phone (`org.rotisseur`, `.debug` in debug), so that the Data Layer
  pairs them; `com.google.android.wearable.standalone` set to `false`; no Bluetooth permission; no
  native code;
- `minSdk` 33, Wear OS 4: a choice, not a library's demand (Wear Compose Material 3 needs 25,
  ProtoLayout Material 3 26); it leaves out watches still on Wear OS 3 (API 30), and narrows what
  the screenshots and the notification permission must cover;
- depends on `:watch-message` and on `:ui` for the strings and the text functions, not on
  `RotisseurTheme`: the watch takes Wear's Material 3 theme with the watch's dynamic colours;
- `CookListenerService` (`WearableListenerService`, path prefix `/rotisseur`) stores the last
  `WatchCooks` with its reception time in a `StateFlow` backed by a small file, then refreshes the
  ongoing activity, asks for a tile update and a complication update;
- `CookActivity`, the cook screen, a dial in Wear Compose Material 3 (`AppScaffold`,
  `ScreenScaffold`): one cook inside a `CircularProgressIndicator` along the screen's edge, filled
  with the cook's progress. Several cooks, one a page of a `HorizontalPager` in the order of the
  phone's notifications, its page indicator at the bottom, turned by a swipe or the crown and never
  by itself; each page keyed by its probe's label, so that it stays on its probe when a cook before
  it comes or goes. On those pages, the probe's short label curves before the time at the top, and
  the ring opens wide enough for both. Its sizes step down on a small round watch, below 210 dp of
  height. Dimmed past `Staleness`, "Phone out of reach" taking the place of the stage, reckoned
  again each time the screen comes to the front, as its timer stands still while the watch sleeps;
  "nothing followed", sent once, never dims. No cards: Wear's Material 3 cards are all clickable,
  and these would open nothing. The maintainer chose the dial among three drafts (a dial, a list, a
  card per cook) on 2026-12-29, then a page a cook over two cooks between two half-rings and a list
  of three or more, both too cramped on a small round watch, on 2026-12-30;
- the cook the three surfaces show: the first, in the phone's order, whose cook is under way, an
  ongoing cook that the phone does not call "No cook under way", as it calls a probe at rest; a
  cook that has ended, cooling down, is no longer under way. The tile and the complication fall
  back on the first cook relayed when none is under way;
- the ongoing activity: a notification on a low-importance channel, `setOnlyAlertOnce`, silent,
  wrapped by `OngoingActivity` with the app's icon and the status of the first cook under way, and
  cancelled when none is; each post times out at the stale time, 2 minutes after the last message,
  so that the system removes it when the phone falls silent, without a timer on the watch. The
  permission it needs is asked the first time the cook screen opens. With several cooks, the
  status names the probe after the time, "13 min · Thermomix (2)", so that a card too narrow for
  both cuts the name, not the time: the maintainer chose this on 2027-01-01 over the time alone,
  which does not say which probe, and over the name first;
- `CookTileService`: ProtoLayout Material 3, a timeline of two entries, the fresh layout until the
  stale time and the dimmed one after, so the tile goes stale without a wake-up;
- `CookComplicationService`: `SHORT_TEXT` (the chip, else the core) and `RANGED_VALUE` (the
  progress), as a timeline whose entry is valid until the stale time and whose default is a dash.

### Version code and signing

The watch's version code is the phone's plus a fixed offset in `gradle.properties`
(`rotisseur.wearVersionCodeOffset`), so that both APKs of a release keep distinct codes, as an
app store with several APKs requires. The release workflow builds both, unsigned, and `apksigner`
signs both with the same key in the same job; both are attached to the same release, with their
checksums in one `SHA256SUMS`.

### Installing the watch app

Until Google Play, a person installs the watch's APK by hand, as the phone's: over the watch's
wireless debugging (developer options), with `adb pair`, `adb connect` and `adb install`, once per
release, since nothing updates an APK installed outside a store. `docs/RELEASE.md` gives the steps.
Google Play, later, offers the watch app from the phone app's listing, on the Wear OS form factor.

A phone and a watch one release apart must still understand each other: the JSON ignores unknown
fields, and a field added later gets a default, so that a newer phone's message reads on an older
watch and the reverse.

### Screenshots

Roborazzi on Robolectric, as `:ui` does, at the same SDK: the cook screen on a round watch
configuration; the tile, inflated by `TileRenderer` into a view; the complication, drawn by
`ComplicationDrawable` into a bitmap; the ongoing activity, whose look the system draws, as its
icon and status laid out by a test-only composable, labelled as such. Both renderers come in the
watch app's debug build, not as test dependencies: a local unit test gets the resources, and their
`R` class, only of the app's own dependencies, and both read their default theme from them. The
release build does not carry them.

## Risks / Trade-offs

- [A watch reached only over the cloud shows nothing] → expected by the spec; the screen says the
  phone is out of reach, and the bridged alerts still arrive.
- [A message lost while nothing changes] → heartbeat every 30 seconds; stale only after 2 minutes,
  so four messages would have to be lost in a row.
- [`:ui` brings the phone's Material 3 into the watch APK] → a few hundred kilobytes; worth one
  source of strings. Splitting the strings into their own module stays possible later.
- [Same file as another piece of work] → outside its new modules, the change touches
  `RotisseurApplication.kt`, `MainActivity.kt`, `app/build.gradle.kts`, `settings.gradle.kts`,
  `libs.versions.toml`, `gradle.properties`, `:ui`'s `SettingsScreen.kt` and two `strings.xml`,
  the `justfile`, `scripts/check-apk-licences.sh`, `NOTICE` and the CI and release workflows, each
  by a few lines, and neither `MonitorService`, `ProbeMonitor` nor `ProbeLinkFactory`; the Google
  Play services licences' task moves from `app/build.gradle.kts` into `android/build-logic`.
  `WatchRelay` reads `MonitoredProbesFile`, which `MonitorService` writes: a change of that file's
  format reaches the relay too.
- [A phone restarted with its clock set back] → its new run's messages read as older than the one
  the watch holds, until that one is stale: the watch shows the old values for 2 minutes, then
  "Phone out of reach" until the next message, within 30 seconds.
- [Wear OS's own bridging changes, and starts showing the Live Update] → the watch would show both;
  the companion's surfaces are its own, and the ongoing notification's bridging stays off as today.

## Open Questions

Decided during exploration without the maintainer, to be confirmed before more code:

- Messages only, or data items too (a cloud relay, but the last state kept for a watch that missed
  it).
- Stale at 2 minutes, or another delay; dimmed, or hidden.
- `minSdk` 33 (Wear OS 4), or 30 (Wear OS 3).
- The watch's dynamic colours, or Rotisseur's own.

Settled since:

- The module `android/watch-message`, package `org.rotisseur.watchmessage`, named after its module
  beside the watch app's `org.rotisseur.wear`; one change in one pull request of three commits.
- A distribution without Google Play services: nothing for now, in the maintainer's words. The
  relay stays silent where the library finds no Google Play services, and stays in `WatchRelay`
  alone, so that a build flavour without it, or an optional module, stays possible later
  (`docs/ROADMAP.md`, stage 7).
- The cook the surfaces show: the first cook under way, else, for the tile and the complication,
  the first relayed; the ongoing activity goes away when nothing cooks (the maintainer's choice,
  2026-12-31).
- The notification permission: asked the first time the watch app opens, on its cook screen (the
  maintainer's choice, 2026-12-31).

## Migration Plan

Nothing to migrate: a new module and a relay that sends nothing until a watch with the companion is
in reach. Rollback is removing the watch app; the phone app's behaviour without a watch is
unchanged.
