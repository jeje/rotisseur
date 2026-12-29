// Gathers into an APK's assets the licence texts of the open-source components inside the Google
// Play services libraries it links (docs/RELEASE.md): the phone's APK, whose Settings lists them,
// and the watch's, which carries them.
package org.rotisseur.gradle

import com.android.build.api.variant.ApplicationAndroidComponentsExtension
import groovy.json.JsonSlurper
import java.io.File
import java.util.zip.ZipFile
import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.artifacts.component.ModuleComponentIdentifier
import org.gradle.api.artifacts.result.ResolvedArtifactResult
import org.gradle.api.artifacts.type.ArtifactTypeDefinition
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.provider.ListProperty
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import org.gradle.kotlin.dsl.register

/**
 * Adds to each variant of an Android application a `gather<Variant>PlayServicesLicences` task,
 * whose output joins the variant's assets.
 */
class PlayServicesLicencesPlugin : Plugin<Project> {
    override fun apply(project: Project) {
        project.plugins.withId("com.android.application") {
            project.extensions.getByType(ApplicationAndroidComponentsExtension::class.java).onVariants { variant ->
                // The archives of the Google Play services libraries in the variant's runtime classpath.
                val playServices = variant.runtimeConfiguration.incoming.artifactView {
                    attributes { attribute(ArtifactTypeDefinition.ARTIFACT_TYPE_ATTRIBUTE, "aar") }
                    componentFilter { it is ModuleComponentIdentifier && it.group == "com.google.android.gms" }
                }.artifacts.resolvedArtifacts
                val gather = project.tasks.register<GatherPlayServicesLicences>(
                    "gather${variant.name.replaceFirstChar(Char::uppercaseChar)}PlayServicesLicences",
                ) {
                    description = "Gathers the licence texts of the open-source components inside Google Play " +
                        "services into the ${variant.name} APK's assets."
                    libraries.set(
                        playServices.map { artifacts ->
                            artifacts.map {
                                (it.id.componentIdentifier as ModuleComponentIdentifier).run { "$module $version" }
                            }
                        },
                    )
                    archives.set(playServices.map { artifacts -> artifacts.map(ResolvedArtifactResult::getFile) })
                }
                variant.sources.assets?.addGeneratedSourceDirectory(gather, GatherPlayServicesLicences::outputDirectory)
            }
        }
    }
}

/**
 * Gathers the licence texts of the open-source components inside the Google Play services
 * libraries an APK links: each library's archive lists them in its third_party_licenses.json,
 * whose spans, in bytes, point into its third_party_licenses.txt (docs/RELEASE.md).
 */
abstract class GatherPlayServicesLicences : DefaultTask() {
    /** Each Google Play services library the APK links, as its name and version. */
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
                val spans = JsonSlurper().parse(entry("third_party_licenses.json")) as Map<*, *>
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
