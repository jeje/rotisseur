// The Android build's own Gradle plugins, shared by its modules: `rotisseur.play-services-licences`,
// which the phone's APK and the watch's both apply.

dependencyResolutionManagement {
    repositories {
        google()
        mavenCentral()
    }
    versionCatalogs {
        create("libs") {
            from(files("../gradle/libs.versions.toml"))
        }
    }
}

rootProject.name = "build-logic"
