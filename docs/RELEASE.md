# Release

How Rotisseur reaches a device: the Android app and its watch companion as two signed APKs,
installed by hand, outside Google Play, and the ESPHome gateway as a tag that a device's
configuration imports ([The ESPHome gateway](#the-esphome-gateway)). The decisions behind them are in
`openspec/changes/archive/2026-12-23-add-android-release/design.md`,
`openspec/changes/archive/2026-12-24-add-esphome-package/design.md` and, for the watch,
`openspec/changes/archive/2026-12-31-add-wear-os-companion/design.md`.

## What happens on each merge

```mermaid
flowchart LR
  merge["Squash merge into main<br/>that changes the app"] --> number["Run number:<br/>grows with each run"]
  subgraph build["Job build: no secret"]
    apk["just android-release N<br/>phone and watch APKs, unsigned"] --> licences["Licence checks:<br/>the core's crates, Google Play services"]
  end
  subgraph publish["Job publish: the release key, no project code"]
    sign["apksigner sign<br/>both APKs, one key"] --> cert["Certificate check:<br/>the release key's, no other"]
    cert --> release["GitHub release android-v0.1.0-N<br/>both APKs and SHA256SUMS"]
  end
  number --> apk
  licences --> sign
```

1. A pull request is squash-merged into `main`, and it changes a path CI's `android` job watches:
   `core/`, `probes/`, `android/`, `mise.toml`, the `justfile` or the licence check script. The
   **Release** workflow starts. It can also be started by hand from the Actions tab, on `main`
   only.
2. A first job, `build`, which receives no secret, runs `just android-release`: it builds the
   phone's and the watch's release APKs unsigned, then checks that the phone's carries the licence
   text of every crate the core links, and that both carry those of Google Play services
   ([Licences in the APK](#licences-in-the-apk)). Their versions follow
   [Versions](#versions): version name `0.1.0`, version code `N` for the phone.
3. A second job, `publish`, the only one that receives the release key, signs both APKs with
   `apksigner` and the same key, checks that both are signed with the release certificate, then
   creates the GitHub release "Rotisseur 0.1.0 (N)", tagged `android-v0.1.0-N`, on that merge's
   commit, with notes generated from the merged pull requests. It attaches
   `rotisseur-0.1.0-N.apk`, for the phone, `rotisseur-watch-0.1.0-N.apk`, for the watch, and
   `SHA256SUMS`, their checksums. It is marked as the latest release.

Merging into `main` is a human gate ([`WORKFLOW.md`](WORKFLOW.md#human-gates)): merging a pull
request that changes the app is the decision to publish its APK. Nothing else creates an
`android-v` tag or an APK release; the gateway's releases follow the same gate
([The ESPHome gateway](#the-esphome-gateway)).

GitHub's immutable releases are turned on for the repository: once a release is published, for the
app or the gateway, its files and its tag can no longer change, and the tag's name can never be
used again, even after the release is deleted. A mistake is fixed by a later release.

Releases run one at a time, and a release once started is never cancelled. GitHub keeps one
waiting run only: when a third merge lands while a release runs and another waits, the waiting one
is cancelled, and the third merge's release carries both, so that merge gets no release of its
own. When the release key is not set up, the `publish` job fails, and nothing is published: no
unsigned APK, none signed with another key.

## Versions

Settings shows the version as `0.1.0 (N)`: the version name, then the version code.

- **Version name**: a semver, `rotisseur.version` in `android/gradle.properties`. Only a pull
  request changes it, the one that makes a version worth naming. The maintainer tags that merge
  `v0.x.y` by hand.
- **Version code** `N`: `rotisseur.versionCodeBase` in `android/gradle.properties`, plus the
  release workflow's run number. GitHub raises the run number with each run of the workflow, so
  each release's code is above the previous one's, and Android installs it over that one. Runs
  that fail or that GitHub cancels leave gaps, which do no harm.
- The run number restarts at 1 if the workflow file is renamed. Raise the base above the last
  published code then, in a pull request.
- **The watch's version code** is the phone's plus `rotisseur.wearVersionCodeOffset`, 1000000, in
  the same file, so that the two APKs of a release never share a code, as an app store that takes
  both requires. Its version name is the phone's.

## Installing

Download `rotisseur-0.1.0-N.apk` from the latest release on the phone, open it, and allow the
browser to install apps when Android asks. A newer release installs over the previous one and
keeps the paired probes and settings: it carries the same signature and a higher version code.

Android refuses the update when the signature differs, for example over an APK built locally with
another key. Uninstalling first works, but forgets the paired probes.

On some phones, a security setting of the phone's vendor refuses apps from outside the stores:
turn it off for the install, and back on after.

A release, `org.rotisseur`, installs beside a debug build, `org.rotisseur.debug`, not over it:
they are two apps, and each keeps its own pairings. Probes paired in the debug build are paired once
more in the release.

To check a download against the release's checksums, put `SHA256SUMS` beside it:

```bash
shasum -a 256 --check --ignore-missing SHA256SUMS
```

### On a watch

The watch companion shows the phone's cooks on a Wear OS watch paired with the phone
([`UX.md`](UX.md#on-a-paired-watch)). It needs the phone's app, of the same release or one close to
it, and the same kind of build: a release talks only to a release, a debug build to a debug build.

A watch installs nothing from a browser: `rotisseur-watch-0.1.0-N.apk` goes over its wireless
debugging, from a computer with `adb` 30.0.0 or later, from the Android SDK's platform-tools. The
steps follow Android's
[Debug a Wear OS app over Wi-Fi](https://developer.android.com/training/wearables/get-started/debug-wifi);
menu names vary between watches.

1. On the watch, turn Developer options on: in Settings, tap the build number until a message
   confirms it. Depending on the watch, it is System › About › Build number, or About watch ›
   Software information › Software version. Developer options then appear in System, or at the
   very bottom of Settings.
2. In Developer options, turn on ADB debugging, then Wireless debugging (Debug over Wi-Fi, on some
   watches), and accept Always allow on this network.
3. Put the watch on the computer's Wi-Fi network, neither a guest network nor one that isolates its
   clients. Many watches turn their Wi-Fi off while connected to the phone over Bluetooth: turn the
   watch's Bluetooth off until step 5 is done, or turn on Turn off automatic Wi-Fi in Developer
   options, where it exists.
4. Pair the computer: in Wireless debugging, choose Pair new device. The watch shows a pairing
   code, its address and a port for pairing only, all new each time. Run on the computer, then
   accept Always allow from this computer on the watch:

   ```bash
   adb pair ADDRESS:PAIRING_PORT   # asks for the pairing code
   ```

5. Connect and install, with the port the Wireless debugging screen itself shows, not the pairing
   one:

   ```bash
   adb connect ADDRESS:PORT
   adb -s ADDRESS:PORT install -r rotisseur-watch-0.1.0-N.apk
   adb disconnect ADDRESS:PORT
   ```

6. Turn Wireless debugging and ADB debugging off: they drain the battery. Turn the watch's
   Bluetooth back on, and Turn off automatic Wi-Fi off if step 3 turned it on: the phone relays its
   cooks to the watch over Bluetooth. Developer options can be hidden again.

Nothing updates an APK installed this way: each release that changes the watch is installed again,
from step 2, and installs over the previous one, as on the phone. The port changes each time
Wireless debugging is turned on; pair again (step 4) when the watch no longer knows the computer.
The watch app opens from the watch's app list; Google Play, later, offers it from the phone app's
listing.

## The release key (maintainer only)

The key signs every APK from the first release on. **A lost key stops every update**: a new key
means each person uninstalls the app, and loses their paired probes. Creating the key and setting
its secrets is a human gate; an agent never does it.

### Creating it, once

On the maintainer's machine, outside the repository (`*.jks` and `*.keystore` are forbidden paths,
[`commit-hygiene.md`](commit-hygiene.md)):

```bash
keytool -genkeypair -v -storetype PKCS12 -keystore rotisseur-release.keystore \
  -alias rotisseur -keyalg RSA -keysize 4096 -validity 10000
```

The name given to `keytool` goes into the certificate, which anyone can read from the APK: a
project name such as `Rotisseur` keeps a person's name out of it.

Back the keystore, its passwords and its fingerprint (below) up outside GitHub, in your password
manager. This document never says more about where.

### Setting it in GitHub

1. In the repository's settings, create the environment `android-release`. Under deployment
   branches, allow `main` only. Required reviewers are optional: with one, each release waits for
   the maintainer's approval in the Actions tab.
2. In that environment, add four secrets:

   | Secret | Value |
   | --- | --- |
   | `ANDROID_RELEASE_KEYSTORE_BASE64` | the keystore, in base64: `base64 -i rotisseur-release.keystore` |
   | `ANDROID_RELEASE_KEYSTORE_PASSWORD` | the keystore's password |
   | `ANDROID_RELEASE_KEY_ALIAS` | the key's alias, `rotisseur` above |
   | `ANDROID_RELEASE_KEY_PASSWORD` | the key's password (with PKCS12, the keystore's) |

3. Add the variable `ANDROID_RELEASE_CERT_SHA256`, in the same environment: the certificate's
   SHA-256 fingerprint, which the workflow compares with the APK's signature. Read it with the
   command below; `-J-Duser.language=en` keeps keytool's labels in English, which the `grep`
   needs (a French JDK writes `SHA 256`):

   ```bash
   keytool -J-Duser.language=en -list -v -keystore rotisseur-release.keystore -alias rotisseur \
     | grep SHA256
   ```

   It is not secret: anyone can read it from a published APK, and checking a downloaded APK
   against it proves which key signed it (`apksigner verify --print-certs`).

From a clone of the repository, in the keystore's folder, the GitHub CLI sets them all once the
environment exists. For each password, `gh` asks for the value without showing it, and it stays
out of the shell's history; with PKCS12, both passwords are the same:

```bash
base64 -i rotisseur-release.keystore \
  | gh secret set ANDROID_RELEASE_KEYSTORE_BASE64 --env android-release
gh secret set ANDROID_RELEASE_KEYSTORE_PASSWORD --env android-release
gh secret set ANDROID_RELEASE_KEY_PASSWORD --env android-release
gh secret set ANDROID_RELEASE_KEY_ALIAS --env android-release --body rotisseur
keytool -J-Duser.language=en -list -v -keystore rotisseur-release.keystore -alias rotisseur \
  | sed -n 's/.*SHA256: //p' \
  | gh variable set ANDROID_RELEASE_CERT_SHA256 --env android-release
```

The fingerprint may keep its colons: the workflow drops them. To check, `gh secret list --env
android-release` lists the four secrets, and `gh variable list --env android-release` the variable.

The key never meets the build: Gradle, Cargo and every plugin or crate they run work in the `build`
job, which has no secret. The `publish` job runs no code of the project, only the runner's Android
tools. It decodes the keystore into the runner's temporary directory, signs the APK with
`apksigner`, which reads the passwords from its environment, and deletes the keystore after,
whether signing passed or not. The secrets reach that job only on `main`, through the environment:
never on a pull request or a fork.

### Before the first merge

Each merge that changes the app starts a release, the first one included. Set the key up first,
then merge: without it, the `publish` job fails and nothing is published. If it failed anyway, set
the key up, then start the release again on `main`, from the Actions tab or with:

```bash
gh workflow run release.yml --ref main
```

### If a key or a secret is compromised

- **Passwords only**, the keystore still safe: change its password with
  `keytool -storepasswd -keystore rotisseur-release.keystore` (with PKCS12, it is the key's password
  too), then the two password secrets and the backup. Phones see nothing: the key is the same.
- **Keystore stolen**: create a new key as above, then the proof of rotation, in which the old key
  signs the new one without the right to come back (rollback is off by default; the flag says so):

  ```bash
  apksigner rotate --out rotisseur.lineage \
    --old-signer --ks rotisseur-release.keystore --set-rollback false \
    --new-signer --ks rotisseur-release-2.keystore
  ```

  The next release is signed with both keys and that proof: `apksigner sign --ks <old> --next-signer
  --ks <new> --lineage rotisseur.lineage --rotation-min-sdk-version 31`. Android honours rotation
  from Android 9 (API 28); without that option, apksigner applies it from Android 13 (API 33) only,
  and phones on Android 12, the app's `minSdk` (31), would keep the old key. The `publish` job signs
  with one key today: it needs the second keystore and the proof, and the secrets and
  `ANDROID_RELEASE_CERT_SHA256` must name the new key, or its check fails. Keep the proof with the
  backups: a later rotation extends it (`--in`). Until a phone installs that release, an APK the
  thief signs with the old key still installs over it.
- **Key lost**: no rotation is possible, since only the old key can sign the proof. Each person
  uninstalls, as above.

### Google Play, later

Play App Signing accepts a copy of this same key for a new app: in Play Console, under app signing,
choose "Change key", then "Provide a copy of your app signing key", before the first release on the
open testing or production track. Play and GitHub APKs then carry the same signature, and each
installs over the other. Were Google to generate its own key, a Play install and a GitHub APK could
not update each other.

## Building locally

```bash
just android-release 1
```

builds `android/app/build/outputs/apk/release/app-release-unsigned.apk`, with the version code
1 plus the base, and checks its licences, then the watch's
`android/wear/build/outputs/apk/release/wear-release-unsigned.apk`, its code raised by the offset.
The version code must be 1 or more: Android refuses 0. The build never signs: it has no signing
config, and `apksigner`, from the SDK's build-tools, is the only way to sign, here as in the
workflow:

```bash
apksigner sign --ks rotisseur-release.keystore --ks-key-alias rotisseur \
  --out rotisseur.apk android/app/build/outputs/apk/release/app-release-unsigned.apk
```

`apksigner` asks for the passwords. The watch's APK is signed the same way, with the same key: the
Data Layer joins the two apps only when they carry the same signature. An APK signed with another
key than the release key does not install over a release ([Installing](#installing)).

A debug build (`just android-check`) has the version code 1 plus the base, and is signed with the
SDK's debug key; the watch's debug build too, its code raised by the offset. Its application id
ends in `.debug`, so it installs beside a release, never over it.

## Licences in the APK

The core's Rust crates are under MIT, Apache-2.0 and a few other permissive licences, which ask
that their texts ship with the binary ([decision 0003](decisions/0003-rust-dependencies.md)). The
app's `gatherCoreLicences` task runs [cargo-about](https://github.com/EmbarkStudios/cargo-about)
over the dependency graph of the core's Android library, configured in `android/app/core-licences/`,
and writes `assets/licenses/Rust-crates.txt` into the APK, next to the licences kept in
`android/ui/src/main/assets/licenses/`: the theme's (Sora, Lucide) and the HTTP libraries' (OkHttp
with Okio, `okhttp-digest`), whose jars hold no licence text. In the crates' file, each licence text
follows the list of the crates it covers. The task reads only the crates Cargo already fetched
(`--frozen`), and fails when a crate's licence is missing or not accepted.

Settings lists it as "Rust crates", after the others, and opens its text like theirs.

The Google Play services libraries the watch relay needs are not open source, but contain
open-source components whose licences ask the same. Each library's archive lists those components
in its `third_party_licenses.json`, which points into its `third_party_licenses.txt`. The phone's
app and the watch's link these libraries alike, so the Android build's own plugin,
`rotisseur.play-services-licences` in `android/build-logic`, gives both a
`gather<Variant>PlayServicesLicences` task. It reads them from every `com.google.android.gms`
archive in the variant's runtime classpath, and writes `assets/licenses/Google-Play-services.txt`:
the libraries, then each licence text after the list of the components it covers. It fails when an
archive lacks either file. The phone's Settings lists it as "Google Play services", after the Rust
crates; the watch has no Settings, and its APK carries the text, like the theme's licences.

`scripts/check-apk-licences.sh` checks an APK against `cargo tree`, independently of cargo-about:
every crate the core links must appear under a licence text. It checks too that the APK carries
the Google Play services licences, through `scripts/check-play-services-licences.sh`, which checks
the watch's APK alone: it links Google Play services too, but no core, so no crate.
`just android-check` runs them on the debug APKs, and `just android-release` on the release APKs.

## The ESPHome gateway

A device gets the gateway by importing `esphome/rotisseur.yaml` from a release tag `esphome-N`
([`esphome/README.md`](../esphome/README.md#importing-the-package)). The tag carries the
component, the package and the core built for each supported chip, so that the device builds its
firmware with ESPHome alone, without Rust.

```mermaid
flowchart LR
  merge["Squash merge into main<br/>that changes the gateway"] --> build
  subgraph build["Job build: no secret"]
    objects["just esphome-build<br/>one object per target, audited"] --> licences["just esphome-licences<br/>Rust-crates.txt"]
    licences --> sums["SHA256SUMS"]
  end
  subgraph publish["Job publish: contents write"]
    check["Checksums checked"] --> tree["Release commit:<br/>the merge, lib/ and the tag's source"]
    tree --> tag["Tag esphome-N pushed alone"]
    tag --> release["GitHub release esphome-N<br/>never the latest"]
  end
  sums --> check
```

1. A pull request is squash-merged into `main`, and it changes what the package brings: `core/`,
   `esphome/components/`, `esphome/core-licences/`, `esphome/rotisseur.yaml`, `mise.toml`, the
   `justfile`, the scripts that build, audit and release the core, or the workflow. The
   **Release ESPHome** workflow starts. It can also be started by hand from the Actions tab, on
   `main` only. A change to the gateway's docs or tests alone starts nothing.
2. A first job, `build`, which receives no secret, runs `just esphome-build`, then
   `just esphome-licences`: the core for the Xtensa ESP32 and ESP32-S3 and for the RISC-V
   ESP32-C3 and ESP32-C6, three targets, each object audited so that it exports only the core's
   C functions and defines none of the helpers ESP-IDF provides, then the licence texts of the
   crates they link, checked against `cargo tree`. It lists their checksums in `SHA256SUMS`.
3. A second job, `publish`, with the right to write the repository's contents, checks the builds
   against those checksums, then makes the release commit with `scripts/esphome-release-tree.sh`:
   the merge, with the builds under `esphome/components/rotisseur/lib/` and the package's
   `rotisseur_component_source` set to `github://jeje/rotisseur@esphome-N`. The script refuses
   any other difference from the merge. The job tags that commit `esphome-N`, pushes the tag alone,
   and creates the GitHub release "Rotisseur gateway N", with the builds, `SHA256SUMS` and
   `Rust-crates.txt` attached. It is never marked as the latest release: the phone looks for the
   APK there ([Installing](#installing)).

Merging into `main` is the decision to publish, as for the APK. Releases run one at a time, the
same way: a release once started is never cancelled, and of two merges waiting, the later one's
release carries both.

### Tags and the release commit

- **Tags**: `esphome-N`, where `N` is the workflow's run number, which only grows. A device pins
  one tag, in its package import and in `rotisseur_component_source` when it sets that, and moves
  to a later tag by changing both. A tag is never moved. Runs that fail leave gaps, which do no
  harm.
- **The release commit** sits on top of the merge it was made from, outside any branch: only its
  tag reaches it. It is the one commit of the repository that is not signed, made by
  `github-actions[bot]`, since the workflow holds no signing key. What it adds can be checked
  against the merge, which its message names:

  ```bash
  git fetch origin tag esphome-N
  git diff --stat esphome-N~1 esphome-N   # the package's source line and lib/, nothing else
  dir=$(mktemp -d)
  git archive esphome-N esphome/components/rotisseur/lib | tar -x -C "$dir"
  gh release download esphome-N --pattern SHA256SUMS --output - |
    (cd "$dir/esphome/components/rotisseur/lib" && shasum -a 256 --check)
  ```

  The release's `SHA256SUMS` lists each build and `Rust-crates.txt` under its path in `lib/`, so
  the last two commands check that the tag holds the files the build job made.
- **Licences**: `Rust-crates.txt`, at the tag in `lib/` and attached to the release, carries the
  licence text of each crate the core links into the firmware, under the crates it covers
  ([decision 0003](decisions/0003-rust-dependencies.md)). The firmware itself carries no text: a
  device built from the tag has them in the tree it was built from.

### Withdrawing a release (maintainer only)

A release that must not be used, a broken build for one chip for instance, is withdrawn by the
maintainer, after the pull request that fixes it has made a later tag:

```bash
gh release delete esphome-N --cleanup-tag
```

deletes the release and its tag. A device still importing that tag keeps its last firmware, and
its next build fails until its configuration names the later tag. Deleting a tag is a human gate
([`WORKFLOW.md`](WORKFLOW.md#human-gates)); no workflow deletes one.

If the `publish` job failed, nothing was tagged or the tag has no release yet: start the release
again on `main`, from the Actions tab or with `gh workflow run release-esphome.yml --ref main`,
which makes a new tag. A tag left without its release is deleted the same way, with
`git push origin --delete esphome-N`.

### Building locally

```bash
just esphome-build      # the three targets, or the ones named
just esphome-licences   # lib/Rust-crates.txt
just esphome-check      # each chip, or the ones named: esp32 esp32s3 esp32c3 esp32c6
```

`just esphome-build` writes `esphome/components/rotisseur/lib/<target>/rotisseur_c.o`, ignored by
git: the Xtensa targets through Espressif's Rust, which `just esp-toolchain` installs with espup
at the version the `justfile` names, the RISC-V one through the toolchain `core/` pins.
`just esphome-check` makes a release tree on a scratch copy of the checkout, then compiles the
package from it for each chip, on a stand-in device with a Bluetooth proxy; on the ESP32, it also
compiles the example and runs the configuration cases of `esphome/tests/`. CI runs it once per
chip.
