// The messages between the phone and the watch companion (`watch-companion`): what the phone relays
// of its cooks, their paths, their JSON, when the phone sends and when the watch's values go stale
// (openspec/changes/archive/2026-12-31-add-wear-os-companion/design.md). Without Android and
// without the core, so that the watch carries neither; tested on a JDK.

import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
}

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
    implementation(libs.kotlinx.serialization.json)
    testImplementation(libs.kotlin.test.junit)
}

tasks.test {
    useJUnit()
}
