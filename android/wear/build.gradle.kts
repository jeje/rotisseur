// The watch companion (openspec/changes/archive/2026-12-31-add-wear-os-companion/design.md):
// the phone's cooks on a Wear OS watch. It shows only what the phone's relay sends over the Data
// Layer, in the words of `:ui`; it opens no Bluetooth and carries no core.

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.roborazzi)
    // The licence texts of the components inside Google Play services, which the watch links too,
    // into the APK's assets (docs/RELEASE.md).
    id("rotisseur.play-services-licences")
}

// The phone's version name and version code (app/build.gradle.kts), the code raised by a fixed
// offset, so that both APKs of a release keep distinct codes.
val appVersion: Provider<String> = providers.gradleProperty("rotisseur.version")
val versionCodeBase: Provider<Int> = providers.gradleProperty("rotisseur.versionCodeBase").map(String::toInt)
val releaseNumber: Provider<Int> = providers.gradleProperty("rotisseur.releaseNumber").map(String::toInt)
val wearVersionCodeOffset: Provider<Int> =
    providers.gradleProperty("rotisseur.wearVersionCodeOffset").map(String::toInt)

android {
    namespace = "org.rotisseur.wear"
    compileSdk {
        // 37.1: Compose 1.13, which the Compose BOM brings, needs it.
        version = release(37) { minorApiLevel = 1 }
    }

    defaultConfig {
        // The phone's: the Data Layer links only apps of the same package and the same signing key.
        applicationId = "org.rotisseur"
        // Wear OS 4: a choice, not a library's demand. It leaves out watches still on Wear OS 3.
        minSdk = 33
        targetSdk = 37
        versionCode = versionCodeBase.get() + releaseNumber.getOrElse(1) + wearVersionCodeOffset.get()
        versionName = appVersion.get()
    }

    buildTypes {
        debug {
            // As the phone's debug build, which it pairs with.
            applicationIdSuffix = ".debug"
        }
        // No signing config: the release workflow signs the watch's APK with the phone's key, in
        // the same job (docs/RELEASE.md).
    }

    buildFeatures {
        compose = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    testOptions {
        unitTests {
            // Robolectric renders with the module's strings, and those of `:ui`.
            isIncludeAndroidResources = true
        }
    }

    // Every warning is an error, and there is no baseline.
    lint {
        warningsAsErrors = true
        // These fire when somebody else publishes a release, not when this repository changes:
        // Dependabot owns them.
        informational += listOf(
            "AndroidGradlePluginVersion",
            "GradleDependency",
            "NewerVersionAvailable",
            "UseTomlInstead",
        )
    }
}

kotlin {
    compilerOptions {
        allWarningsAsErrors.set(true)
    }
}

// Reference images live beside the tests, as in `:ui`.
roborazzi {
    outputDir.set(layout.projectDirectory.dir("src/test/screenshots"))
}

dependencies {
    implementation(project(":watch-message"))
    implementation(project(":ui"))

    implementation(platform(libs.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.kotlinx.coroutines.play.services)
    implementation(libs.play.services.wearable)
    implementation(libs.wear.compose.foundation)
    implementation(libs.wear.compose.material3)
    // The ongoing activity, the tile and the complication.
    implementation(libs.wear.complications.data.source.ktx)
    implementation(libs.wear.ongoing)
    implementation(libs.wear.protolayout)
    implementation(libs.wear.protolayout.material3)
    implementation(libs.wear.tiles)

    // The store, the cook screen and the watch face's surfaces, on Robolectric's Android, and
    // their references by Roborazzi.
    testImplementation(platform(libs.compose.bom))
    testImplementation(libs.compose.ui.test.junit4)
    testImplementation(libs.junit)
    testImplementation(libs.kotlin.test.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.roborazzi)
    testImplementation(libs.roborazzi.compose)
    debugImplementation(platform(libs.compose.bom))
    debugImplementation(libs.compose.ui.test.manifest)
    // The tile's renderer and the complication's, which draw their references. In the debug build,
    // not the tests: a local unit test gets the resources, and their R class, only of the app's
    // own dependencies, and both renderers read their default theme from them.
    debugImplementation(libs.wear.complications.rendering)
    debugImplementation(libs.wear.tiles.renderer)
}
