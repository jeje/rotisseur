// The Android side of Rotisseur: `core`, a JVM module holding the shared core's Kotlin bindings,
// built from `../core` and tested on a JDK (docs/decisions/0004-core-bindings.md), and `app`, the
// Android app over it (openspec/changes/add-android-direct-mode/design.md).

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

include(":app", ":core")
