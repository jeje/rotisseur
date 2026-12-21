// The app's theme: the tokens of docs/UX.md, the typeface, the icons and the components. It does
// not depend on the core, so its screenshot tests run on a JDK without building the core for
// Android (openspec/changes/archive/2026-12-21-add-android-direct-mode/design.md).

plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.roborazzi)
    alias(libs.plugins.valkyrie)
}

android {
    namespace = "org.rotisseur.ui"
    compileSdk {
        // 37.1: Compose 1.13, which the Compose BOM brings, needs it.
        version = release(37) { minorApiLevel = 1 }
    }

    defaultConfig {
        minSdk = 31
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
            // Robolectric renders with the module's fonts, strings and icons.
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

// Reference images live beside the tests; `recordRoborazziDebug` writes them, and
// `verifyRoborazziDebug` compares against them.
roborazzi {
    outputDir.set(layout.projectDirectory.dir("src/test/screenshots"))
}

// Lucide's SVGs in src/main/valkyrieResources, turned into Compose image vectors at build time.
valkyrie {
    packageName = "org.rotisseur.ui.icons"
    iconPack {
        name = "RotisseurIcons"
        targetSourceSet = "main"
    }
}

dependencies {
    implementation(platform(libs.compose.bom))
    api(libs.compose.foundation)
    api(libs.compose.material3)

    testImplementation(platform(libs.compose.bom))
    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.roborazzi)
    testImplementation(libs.roborazzi.compose)
}
