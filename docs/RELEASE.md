# Release

How Rotisseur's Android app reaches a phone: a signed APK, installed by hand, outside Google Play.
The decisions behind it are in `openspec/changes/archive/2026-12-23-add-android-release/design.md`.

## What happens on each merge

```mermaid
flowchart LR
  merge["Squash merge into main<br/>that changes the app"] --> number["Run number:<br/>grows with each run"]
  subgraph build["Job build: no secret"]
    apk["just android-release N<br/>unsigned APK"] --> licences["Licence check:<br/>every crate the core links"]
  end
  subgraph publish["Job publish: the release key, no project code"]
    sign["apksigner sign"] --> cert["Certificate check:<br/>the release key's, no other"]
    cert --> release["GitHub release android-v0.1.0-N<br/>with rotisseur-0.1.0-N.apk"]
  end
  number --> apk
  licences --> sign
```

1. A pull request is squash-merged into `main`, and it changes a path CI's `android` job watches:
   `core/`, `probes/`, `android/`, `mise.toml`, the `justfile` or the licence check script. The
   **Release** workflow starts. It can also be started by hand from the Actions tab, on `main`
   only.
2. A first job, `build`, which receives no secret, runs `just android-release`: it builds the
   release APK unsigned, then checks that it carries the licence text of every crate the core
   links. Its version follows [Versions](#versions): version name `0.1.0`, version code `N`.
3. A second job, `publish`, the only one that receives the release key, signs that APK with
   `apksigner`, checks that it is signed with the release certificate, then creates the
   GitHub release "Rotisseur 0.1.0 (N)", tagged `android-v0.1.0-N`, on that merge's commit, with
   `rotisseur-0.1.0-N.apk` attached and notes generated from the merged pull requests. It is
   marked as the latest release.

Merging into `main` is a human gate ([`WORKFLOW.md`](WORKFLOW.md#human-gates)): merging a pull
request that changes the app is the decision to publish its APK. Nothing else creates a tag or a
release.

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

## Installing

Download `rotisseur-0.1.0-N.apk` from the latest release on the phone, open it, and allow the
browser to install apps when Android asks. A newer release installs over the previous one and
keeps the paired probes and settings: it carries the same signature and a higher version code.

Android refuses the update when the signature differs, for example over an APK built locally with
another key. Uninstalling first works, but forgets the paired probes.

On Samsung phones, Auto Blocker refuses apps from outside the stores: turn it off for the install,
and back on after.

A release, `org.rotisseur`, installs beside a debug build, `org.rotisseur.debug`, not over it:
they are two apps, and each keeps its own pairings. Probes paired in the debug build are paired once
more in the release.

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
1 plus the base, and checks its licences. The version code must be 1 or more: Android refuses 0.
The build never signs: it has no signing config, and `apksigner`, from the SDK's build-tools, is
the only way to sign, here as in the workflow:

```bash
apksigner sign --ks rotisseur-release.keystore --ks-key-alias rotisseur \
  --out rotisseur.apk android/app/build/outputs/apk/release/app-release-unsigned.apk
```

`apksigner` asks for the passwords. An APK signed with another key than the release key does not
install over a release ([Installing](#installing)).

A debug build (`just android-check`) has the version code 1 plus the base, and is signed with the
SDK's debug key. Its application id ends in `.debug`, so it installs beside a release, never over
it.

## Licences in the APK

The core's Rust crates are under MIT, Apache-2.0 and a few other permissive licences, which ask
that their texts ship with the binary ([decision 0003](decisions/0003-rust-dependencies.md)). The
app's `gatherCoreLicences` task runs [cargo-about](https://github.com/EmbarkStudios/cargo-about)
over the dependency graph of the core's Android library, configured in `android/app/core-licences/`,
and writes `assets/licenses/Rust-crates.txt` into the APK, next to the theme's licences (Sora,
Lucide). Each licence text follows the list of the crates it covers. It reads only the crates
Cargo already fetched (`--frozen`), and fails when a crate's licence is missing or not accepted.

Settings lists it as "Rust crates", after the theme's licences, and opens its text like theirs.

`scripts/check-apk-licences.sh` checks an APK against `cargo tree`, independently of cargo-about:
every crate the core links must appear under a licence text. `just android-check` runs it on the
debug APK, and `just android-release` on the release APK.
