// The Android side of Rotisseur: `core`, a JVM module holding the shared core's Kotlin bindings,
// built from `../core` and tested on a JDK (docs/decisions/0004-core-bindings.md); `pairing`, the
// pairing logic without Android, over `core` and tested on a JDK too; `ui`, the app's theme and
// components, without the core; and `app`, the Android app over them
// (openspec/changes/archive/2026-12-21-add-android-direct-mode/design.md).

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

include(":app", ":core", ":pairing", ":ui")
