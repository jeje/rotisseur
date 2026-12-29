// The Android app: Jetpack Compose over the shared core, which it loads as a native library built
// for Android by cargo-ndk
// (openspec/changes/archive/2026-12-21-add-android-direct-mode/design.md).

import java.util.zip.ZipFile
import org.gradle.api.artifacts.component.ModuleComponentIdentifier
import org.gradle.api.artifacts.result.ResolvedArtifactResult
import org.gradle.api.artifacts.type.ArtifactTypeDefinition

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

// One ABI for now: 64-bit ARM.
val abi = "arm64-v8a"
val minimumSdk = 31
val coreDir: Directory = rootProject.layout.projectDirectory.dir("../core")
// The core is built once per build type: the debug APK carries its debug build, the release APK
// its optimised one.
val buildTypesWithCore = listOf("debug", "release")
fun coreJniLibsDir(buildType: String): Provider<Directory> =
    layout.buildDirectory.dir("generated/core/jniLibs/$buildType")
// The licence texts of the crates the core links, gathered by cargo-about (docs/RELEASE.md).
val coreLicencesConfigDir: Directory = layout.projectDirectory.dir("core-licences")
val coreLicencesDir: Provider<Directory> = layout.buildDirectory.dir("generated/core/licences")

// The version name, a semver from gradle.properties, and the version code: its base plus the
// release workflow's run number, which grows with each run, so that each APK installs over the
// previous one (docs/RELEASE.md). Builds elsewhere are numbered 1.
val appVersion: Provider<String> = providers.gradleProperty("rotisseur.version")
val versionCodeBase: Provider<Int> = providers.gradleProperty("rotisseur.versionCodeBase").map(String::toInt)
val releaseNumber: Provider<Int> = providers.gradleProperty("rotisseur.releaseNumber").map(String::toInt)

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
        versionCode = versionCodeBase.get() + releaseNumber.getOrElse(1)
        versionName = appVersion.get()
        ndk {
            abiFilters += abi
        }
    }

    buildTypes {
        debug {
            // A debug build installs beside a release one.
            applicationIdSuffix = ".debug"
        }
        // No signing config: the release APK is built unsigned, and only apksigner signs it, in
        // the release workflow's publish job, which alone receives the key (docs/RELEASE.md).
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
        getByName("main").jniLibs.directories.clear()
        for (buildType in buildTypesWithCore) {
            getByName(buildType).jniLibs.directories.add(coreJniLibsDir(buildType).get().asFile.absolutePath)
        }
        getByName("main").assets.directories.add(coreLicencesDir.get().asFile.absolutePath)
    }
}

kotlin {
    compilerOptions {
        allWarningsAsErrors.set(true)
    }
}

for (buildType in buildTypesWithCore) {
    val variantName = buildType.replaceFirstChar(Char::uppercaseChar)
    val buildCoreForAndroid = tasks.register<Exec>("buildCoreForAndroid$variantName") {
        description = "Builds rotisseur-uniffi for Android with cargo-ndk, into the $buildType APK's native libraries."
        val outputDir = coreJniLibsDir(buildType)
        workingDir = coreDir.asFile
        commandLine(
            listOf(
                "cargo", "ndk",
                "--target", abi, "--platform", minimumSdk.toString(),
                "--output-dir", outputDir.get().asFile.path,
                "build", "--locked", "--package", "rotisseur-uniffi", "--lib",
            ) + if (buildType == "release") listOf("--release") else emptyList(),
        )
        // The NDK of `ndkVersion`, not whichever one ANDROID_NDK_HOME names on this machine.
        environment("ANDROID_NDK_HOME", androidComponents.sdkComponents.ndkDirectory.get().asFile.path)
        inputs.files(coreDir.asFileTree.matching { exclude("target/**") }).withPropertyName("coreSources")
        outputs.dir(outputDir).withPropertyName("jniLibs")
    }
    tasks.named { it == "pre${variantName}Build" }.configureEach {
        dependsOn(buildCoreForAndroid)
    }
}

// cargo-about reads the licence files from the crates' sources, offline: they are fetched first.
val fetchCoreCrates = tasks.register<Exec>("fetchCoreCrates") {
    description = "Fetches the sources of the core's dependencies, which cargo-about reads."
    workingDir = coreDir.asFile
    commandLine("cargo", "fetch", "--locked")
}

val gatherCoreLicences = tasks.register<Exec>("gatherCoreLicences") {
    description = "Gathers the licence texts of the crates the core links into the app's assets, with cargo-about."
    dependsOn(fetchCoreCrates)
    val notice = coreLicencesDir.map { it.file("licenses/Rust-crates.txt") }
    workingDir = coreDir.asFile
    commandLine(
        "cargo", "about", "generate", "--frozen", "--fail",
        "--config", coreLicencesConfigDir.file("about.toml").asFile.path,
        "--manifest-path", coreDir.file("uniffi/Cargo.toml").asFile.path,
        "--output-file", notice.get().asFile.path,
        coreLicencesConfigDir.file("about.hbs").asFile.path,
    )
    inputs.dir(coreLicencesConfigDir).withPropertyName("config")
    inputs.files(coreDir.asFileTree.matching { include("Cargo.lock", "**/Cargo.toml").exclude("target/**") }).withPropertyName("dependencyGraph")
    outputs.file(notice).withPropertyName("notice")
}

tasks.named("preBuild") {
    dependsOn(gatherCoreLicences)
}

/**
 * Gathers the licence texts of the open-source components inside the Google Play services
 * libraries the app links: each library's archive lists them in its third_party_licenses.json,
 * whose spans, in bytes, point into its third_party_licenses.txt (docs/RELEASE.md).
 */
abstract class GatherPlayServicesLicences : DefaultTask() {
    /** Each Google Play services library the app links, as its name and version. */
    @get:Input
    abstract val libraries: ListProperty<String>

    /** Their archives, in the same order. */
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val archives: ListProperty<File>

    @get:OutputDirectory
    abstract val outputDirectory: DirectoryProperty

    @TaskAction
    fun gather() {
        val libraries = libraries.get()
        if (libraries.isEmpty()) throw GradleException("The app links no Google Play services library.")
        // Each distinct licence text, with the components it covers.
        val covered = mutableMapOf<String, MutableSet<String>>()
        for ((library, archive) in libraries.zip(archives.get())) {
            ZipFile(archive).use { zip ->
                fun entry(name: String): ByteArray = zip.getEntry(name)?.let { found ->
                    zip.getInputStream(found).use { it.readBytes() }
                } ?: throw GradleException("$library carries no $name.")
                val texts = entry("third_party_licenses.txt")
                val spans = groovy.json.JsonSlurper().parse(entry("third_party_licenses.json")) as Map<*, *>
                for ((component, span) in spans) {
                    val start = ((span as Map<*, *>)["start"] as Number).toInt()
                    val length = (span["length"] as Number).toInt()
                    val text = String(texts, start, length, Charsets.UTF_8).trim()
                    covered.getOrPut(text) { sortedSetOf() } += component.toString()
                }
            }
        }
        val notice = buildString {
            appendLine("Licences of the open-source components in Google Play services")
            appendLine()
            appendLine("This app links the Google Play services libraries below, which are not open source:")
            appendLine("Google distributes them under the Android Software Development Kit License")
            appendLine("(https://developer.android.com/studio/terms). They contain the open-source components")
            appendLine("that follow. Each licence text follows the list of the components it covers.")
            appendLine()
            for (library in libraries.sorted()) appendLine("  - $library")
            for ((text, components) in covered.entries.sortedBy { it.value.first().lowercase() }) {
                appendLine()
                appendLine("Used by:")
                for (component in components) appendLine("  - $component")
                appendLine()
                appendLine(text)
            }
        }
        outputDirectory.file("licenses/Google-Play-services.txt").get().asFile.apply {
            parentFile.mkdirs()
            writeText(notice)
        }
    }
}

androidComponents {
    onVariants { variant ->
        // The archives of the Google Play services libraries in the variant's runtime classpath.
        val playServices = variant.runtimeConfiguration.incoming.artifactView {
            attributes { attribute(ArtifactTypeDefinition.ARTIFACT_TYPE_ATTRIBUTE, "aar") }
            componentFilter { it is ModuleComponentIdentifier && it.group == "com.google.android.gms" }
        }.artifacts.resolvedArtifacts
        val gather = tasks.register<GatherPlayServicesLicences>(
            "gather${variant.name.replaceFirstChar(Char::uppercaseChar)}PlayServicesLicences",
        ) {
            description = "Gathers the licence texts of the open-source components inside Google Play services into the ${variant.name} APK's assets."
            libraries.set(
                playServices.map { artifacts ->
                    artifacts.map { (it.id.componentIdentifier as ModuleComponentIdentifier).run { "$module $version" } }
                },
            )
            archives.set(playServices.map { artifacts -> artifacts.map(ResolvedArtifactResult::getFile) })
        }
        variant.sources.assets?.addGeneratedSourceDirectory(gather, GatherPlayServicesLicences::outputDirectory)
    }
}

dependencies {
    implementation(project(":core"))
    implementation(project(":monitoring"))
    implementation(project(":pairing"))
    implementation(project(":ui"))
    implementation(project(":watch-message"))
    // The Android archive of JNA, which holds its native part: the core's bindings load through it.
    implementation(variantOf(libs.jna) { artifactType("aar") })
    implementation(platform(libs.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.compose.material3)
    implementation(libs.datastore)
    implementation(libs.kotlinx.coroutines.play.services)
    implementation(libs.navigation3.runtime)
    implementation(libs.navigation3.ui)
    implementation(libs.play.services.wearable)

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
