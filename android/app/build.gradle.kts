// The Android app: Jetpack Compose over the shared core, which it loads as a native library built
// for Android by cargo-ndk
// (openspec/changes/archive/2026-12-21-add-android-direct-mode/design.md).

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

// One ABI for now: 64-bit ARM.
val abi = "arm64-v8a"
val minimumSdk = 31
val coreDir: Directory = rootProject.layout.projectDirectory.dir("../core")
val coreJniLibsDir: Provider<Directory> = layout.buildDirectory.dir("generated/core/jniLibs")

android {
    namespace = "org.rotisseur"
    compileSdk {
        // 37.1: Compose 1.13, which the Compose BOM brings, needs it.
        version = release(37) { minorApiLevel = 1 }
    }
    // The NDK that cargo-ndk builds the core with.
    ndkVersion = libs.versions.android.ndk.get()

    defaultConfig {
        applicationId = "org.rotisseur"
        minSdk = minimumSdk
        targetSdk = 37
        versionCode = 1
        versionName = "0.1.0"
        ndk {
            abiFilters += abi
        }
    }

    buildTypes {
        debug {
            // A debug build installs beside a release one.
            applicationIdSuffix = ".debug"
        }
    }

    buildFeatures {
        compose = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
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
        // ChromeOS is not a target: the app ships one ABI, 64-bit ARM, for now.
        disable += "ChromeOsAbiSupport"
    }

    testOptions {
        unitTests {
            // Robolectric reads the merged manifest and the app's resources.
            isIncludeAndroidResources = true
        }
    }

    sourceSets {
        getByName("main").jniLibs.directories.apply {
            clear()
            add(coreJniLibsDir.get().asFile.absolutePath)
        }
    }
}

kotlin {
    compilerOptions {
        allWarningsAsErrors.set(true)
    }
}

val buildCoreForAndroid = tasks.register<Exec>("buildCoreForAndroid") {
    description = "Builds rotisseur-uniffi for Android with cargo-ndk, into the app's native libraries."
    val outputDir = coreJniLibsDir
    workingDir = coreDir.asFile
    commandLine(
        "cargo", "ndk",
        "--target", abi, "--platform", minimumSdk.toString(),
        "--output-dir", outputDir.get().asFile.path,
        "build", "--locked", "--package", "rotisseur-uniffi", "--lib",
    )
    // The NDK of `ndkVersion`, not whichever one ANDROID_NDK_HOME names on this machine.
    environment("ANDROID_NDK_HOME", androidComponents.sdkComponents.ndkDirectory.get().asFile.path)
    inputs.files(coreDir.asFileTree.matching { exclude("target/**") }).withPropertyName("coreSources")
    outputs.dir(outputDir).withPropertyName("jniLibs")
}

tasks.named("preBuild") {
    dependsOn(buildCoreForAndroid)
}

dependencies {
    implementation(project(":core"))
    implementation(project(":monitoring"))
    implementation(project(":pairing"))
    implementation(project(":ui"))
    // The Android archive of JNA, which holds its native part: the core's bindings load through it.
    implementation(variantOf(libs.jna) { artifactType("aar") })
    implementation(platform(libs.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.compose.material3)
    implementation(libs.datastore)
    implementation(libs.navigation3.runtime)
    implementation(libs.navigation3.ui)

    // The system's adapters, on Robolectric's Android: they never load the core's native library.
    testImplementation(libs.junit)
    testImplementation(libs.kotlin.test.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.robolectric)
    // The screens that hold logic of their own, composed on Robolectric's Android.
    testImplementation(platform(libs.compose.bom))
    testImplementation(libs.compose.ui.test.junit4)
    debugImplementation(platform(libs.compose.bom))
    debugImplementation(libs.compose.ui.test.manifest)
}
