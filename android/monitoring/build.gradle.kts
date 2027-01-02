// Monitoring without Android: frames, connections and time into the core's probe monitor, the
// reconnection, the charger's slots and the end of monitoring, and the cook screen's state
// (openspec/changes/archive/2026-12-22-add-android-background-following/design.md); and the event
// stream of a gateway that several probes are followed through, whose client `pairing` holds. Tested
// on a JDK against the host build of the core and the probe fixtures, like `core` and `pairing`.

import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlin.jvm)
}

// The host library that `core` builds, and the fixtures its tests read.
val hostLibraryDir: Directory = rootProject.layout.projectDirectory.dir("../core/target/debug")
val hostLibrary: RegularFile = hostLibraryDir.file(System.mapLibraryName("rotisseur_uniffi"))
val probesDir: Directory = rootProject.layout.projectDirectory.dir("../probes")

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
        allWarningsAsErrors.set(true)
    }
}

dependencies {
    api(project(":core"))
    api(project(":pairing"))
    testImplementation(testFixtures(project(":pairing")))
    testImplementation(libs.jna)
    testImplementation(libs.kotlin.test.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.kotlinx.serialization.json)
}

tasks.test {
    useJUnit()
    dependsOn(":core:buildHostLibrary")
    inputs.file(hostLibrary).withPropertyName("hostLibrary")
    inputs.dir(probesDir).withPropertyName("probes").withPathSensitivity(PathSensitivity.RELATIVE)
    systemProperty("jna.library.path", hostLibraryDir.asFile.path)
    systemProperty("rotisseur.probes", probesDir.asFile.path)
}
