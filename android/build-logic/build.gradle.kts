plugins {
    `kotlin-dsl`
}

dependencies {
    // The Android Gradle plugin's API: the modules that apply these plugins bring the plugin itself.
    compileOnly(libs.android.gradle.api)
}

gradlePlugin {
    plugins {
        register("playServicesLicences") {
            id = "rotisseur.play-services-licences"
            implementationClass = "org.rotisseur.gradle.PlayServicesLicencesPlugin"
        }
    }
}
