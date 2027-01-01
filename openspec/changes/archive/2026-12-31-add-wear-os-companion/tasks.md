# Tasks

One pull request in three commits, in this order, each passing `just check` on its own. The first
sends to no watch yet: the watch's capability arrives with the second.

## 1. Commit 1: the messages and the phone's relay

- [x] 1.1 Add the JVM module `android/watch-message` (`org.rotisseur.watchmessage`), with its header
  comment in `settings.gradle.kts`: `WatchCooks`, `WatchCook`, `WatchState` and their JSON, the
  paths `/rotisseur/cook` and `/rotisseur/cook/request` — verify: a JDK test round-trips every
  stage and an ended cook, and reads a message carrying an unknown field
- [x] 1.2 Add `RelaySchedule` (send on a change, 30 seconds after the last send while a cook is
  followed, "nothing followed" once) and `Staleness` (stale 2 minutes after reception, or when the
  watch's clock went back) — verify: JDK tests on a deterministic clock cover each scenario of
  "When the phone sends" and "Stale values say so"
- [x] 1.3 Map a `MonitorReading`'s `notification()` to a `WatchCook` in `:app`: the countdown's end
  through `wallClock`, a label only with several cooks, no address — verify: unit tests in `:app`
  cover a countdown, the cool-down, one cook and two cooks
- [x] 1.4 Add `WatchRelay`, started from `RotisseurApplication.onCreate`: collects
  `Monitors.probes`, sends through `MessageClient` to nearby nodes with `rotisseur_watch`, answers
  `/rotisseur/cook/request`, sends again when the watches in reach with `rotisseur_watch` change,
  and catches Google Play services' errors — verify: `:app` builds, its unit tests and lint pass;
  the phone check goes to the Pending checks of `docs/ROADMAP.md`
- [x] 1.5 Add Google Play services (Wearable) to `NOTICE`, and the `play-services-wearable` and
  `kotlinx-coroutines-play-services` entries to `libs.versions.toml` — verify: `just
  repository-check` passes
- [x] 1.6 Run `:watch-message`'s tests in `just android-check`, name the watch relay in
  `CONTEXT.md`, and record in `docs/ROADMAP.md` that the bridged Live Update falls short and the
  companion is under way — verify: `just android-check` and `just repository-check` pass
- [x] 1.7 Gather the licence texts inside the Google Play services archives into the APK's assets
  with a Gradle task, list them in Settings after the Rust crates, check them in
  `scripts/check-apk-licences.sh`, and update `NOTICE`, `docs/RELEASE.md` and `docs/UX.md` —
  verify: a unit test in `:app` opens each licence Settings lists, and `just android-check` passes
- [x] 1.8 `just check` passes — verify: `just check` locally; CI gate green on the pull request

## 2. Commit 2: the watch app and its cook screen

- [x] 2.1 Add the Android application `android/wear` with its header comment in
  `settings.gradle.kts`: the phone's `applicationId`, `standalone` false, `minSdk` 33, no
  Bluetooth permission, the capability `rotisseur_watch`, the version code offset from
  `gradle.properties` — verify: `:wear:assembleDebug` builds, and its merged manifest holds no
  Bluetooth permission
- [x] 2.2 Add the cook screen's strings to `:ui`, English and French, and the Wear section of
  `docs/UX.md` that specifies them — verify: `:ui`'s lint passes, and every string of the section
  has its French
- [x] 2.3 Add `CookListenerService` and the store of the last `WatchCooks` with its reception time,
  and ask the phone on start — verify: a Robolectric test stores a message and reads it back after
  a restart of the store
- [x] 2.4 Give each driver a short name (`Driver::short_name`, "Thermomix" for the Thermomix
  Sensor), add the core's short label to the probe listing and the bindings, and relay it in place
  of the probe label — verify: the core's `probe_listing` tests cover "Short labels", the bindings
  return the core's short labels, and a unit test in `:app` relays each probe's short label
- [x] 2.5 Add the cook screen (`CookActivity`, Wear Compose Material 3): a dial whose ring fills
  with the cook's progress; several cooks one a page, in the phone's order, under their short label
  and the time, turned by a swipe or the crown and never by itself (Wear's cards are all clickable,
  and these would open nothing); the stage's words from `:ui`, "nothing followed", dimmed past
  `Staleness` — verify: a Robolectric test keeps the page on its probe when a cook before it ends;
  Roborazzi references for a countdown, two cooks on each page, the third page of three, the
  cool-down, nothing followed, and one and two cooks stale, on a large and a small round watch, in
  English and French
- [x] 2.6 Check and build the watch app in `just android-check` and `just android-release`, and
  upload its screenshots with the theme's on a failed CI run; gather the Google Play services
  licences into its APK too, with 1.7's task moved into a plugin of `android/build-logic` that both
  APKs apply, and check them in `scripts/check-play-services-licences.sh` — verify: `just
  android-check` passes
- [x] 2.7 Build, sign and attach the watch's APK in `release.yml`, both APKs' checksums in one
  `SHA256SUMS`, and document it and its installation in `docs/RELEASE.md` — verify: `just
  repository-check` passes on the workflow, and `just android-release` writes both APKs
- [x] 2.8 Name the watch companion in `CONTEXT.md`, record the stage in `docs/ROADMAP.md` with its
  pending checks, and add its row to the README's status table — verify: `just repository-check`
  passes
- [x] 2.9 `just check` passes — verify: `just check` locally; CI gate green on the pull request

## 3. Commit 3: the ongoing activity, the tile and the complication

- [x] 3.1 Add the ongoing activity, and ask for the notification permission on the watch: silent,
  low importance, the status of the first cook under way, then its label with several cooks,
  timed out after 2 minutes, gone with no cook under way — verify: a Robolectric test reads the
  posted notification's status, timeout and channel, and a Roborazzi reference shows its icon and
  status
- [x] 3.2 Add `CookTileService` (ProtoLayout Material 3): core, target, stage, progress arc, a fresh
  and a stale timeline entry, "nothing followed" — verify: Roborazzi references of the rendered
  tile, fresh, stale and empty
- [x] 3.3 Add `CookComplicationService`: `SHORT_TEXT` (chip, else core) and `RANGED_VALUE`
  (progress), a timeline whose default is a dash — verify: a test reads the data of a countdown,
  of an estimate and past the stale time, and a Roborazzi reference draws them
- [x] 3.4 Specify the three surfaces in `docs/UX.md`'s Wear section, and update the README's row
  and `docs/ROADMAP.md` — verify: `just repository-check` passes
- [x] 3.5 `just check` passes — verify: `just check` locally; CI gate green on the pull request

## Workflow follow-up

- A real cook followed on a watch, and E8 on a watch, are field checks: they go to
  `docs/ROADMAP.md`'s pending checks, linked to this change, and do not hold back its archive.
- Archive the change in the third commit, which does its last task.
