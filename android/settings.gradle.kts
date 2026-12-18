// The Android side of Rotisseur. For now one JVM module, `core`: the shared core's Kotlin
// bindings, built from `../core` and tested on a JDK (docs/decisions/0004-core-bindings.md).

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

include(":core")
