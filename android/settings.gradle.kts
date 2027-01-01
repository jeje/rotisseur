// The Android side of Rotisseur: `core`, a JVM module holding the shared core's Kotlin bindings,
// built from `../core` and tested on a JDK (docs/decisions/0004-core-bindings.md); `pairing`, the
// pairing logic without Android, over `core` and tested on a JDK too; `monitoring`, the monitoring of
// a probe without Android, over `core` and tested on a JDK as well
// (openspec/changes/archive/2026-12-22-add-android-background-following/design.md); `ui`, the
// app's theme and components, without the core; `app`, the Android app over them
// (openspec/changes/archive/2026-12-21-add-android-direct-mode/design.md); `watch-message`, the
// messages between the phone and the watch, without Android and without the core, tested on a JDK;
// and `wear`, the watch companion over `watch-message` and `ui`, without the core
// (openspec/changes/archive/2026-12-31-add-wear-os-companion/design.md).

pluginManagement {
    // The build's own plugins (build-logic/settings.gradle.kts).
    includeBuild("build-logic")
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

include(":app", ":core", ":monitoring", ":pairing", ":ui", ":watch-message", ":wear")
