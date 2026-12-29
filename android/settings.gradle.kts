// The Android side of Rotisseur: `core`, a JVM module holding the shared core's Kotlin bindings,
// built from `../core` and tested on a JDK (docs/decisions/0004-core-bindings.md); `pairing`, the
// pairing logic without Android, over `core` and tested on a JDK too; `monitoring`, the monitoring of
// a probe without Android, over `core` and tested on a JDK as well
// (openspec/changes/archive/2026-12-22-add-android-background-following/design.md); `ui`, the
// app's theme and components, without the core; `app`, the Android app over them
// (openspec/changes/archive/2026-12-21-add-android-direct-mode/design.md); and `watch-message`, the
// messages between the phone and the watch, without Android and without the core, tested on a JDK
// (openspec/changes/add-wear-os-companion/design.md).

pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "rotisseur"

include(":app", ":core", ":monitoring", ":pairing", ":ui", ":watch-message")
