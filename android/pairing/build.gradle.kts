// Pairing without Android: the drivers' discovery filters as scan filter specifications, scan
// results sorted by the core, the saved probes and their clean-up, and the permission route
// (openspec/changes/archive/2026-12-21-add-android-direct-mode/design.md); and the same through a
// gateway: its address, its event stream and its password
// (openspec/changes/add-android-gateway-mode/design.md). Tested on a JDK against the host build of
// the core and the probe fixtures, like `core`; the test fixtures hold a mock gateway, which other
// modules' tests follow too.

import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    `java-test-fixtures`
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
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
    api(libs.datastore.core)
    api(libs.okhttp)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.okhttp.digest)
    implementation(libs.okhttp.sse)
    testFixturesApi(libs.okhttp.mockwebserver)
    testImplementation(libs.jna)
    testImplementation(libs.kotlin.test.junit)
    testImplementation(libs.kotlinx.coroutines.test)
}

tasks.test {
    useJUnit()
    dependsOn(":core:buildHostLibrary")
    inputs.file(hostLibrary).withPropertyName("hostLibrary")
    inputs.dir(probesDir).withPropertyName("probes").withPathSensitivity(PathSensitivity.RELATIVE)
    systemProperty("jna.library.path", hostLibraryDir.asFile.path)
    systemProperty("rotisseur.probes", probesDir.asFile.path)
}
