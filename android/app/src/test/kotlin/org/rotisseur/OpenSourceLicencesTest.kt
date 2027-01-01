// The open-source licences Settings lists: each opens a text the APK carries, and those of the
// components inside Google Play services name the libraries they come from (docs/RELEASE.md).
package org.rotisseur

import androidx.compose.ui.test.junit4.v2.createComposeRule
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertTrue
import org.junit.Rule
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.rotisseur.system.MIN_SDK
import org.rotisseur.system.RECENT_SDK
import org.rotisseur.ui.probes.OpenSourceLicence
import org.rotisseur.ui.probes.PLAY_SERVICES_LICENCE_ASSET

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [MIN_SDK, RECENT_SDK])
class OpenSourceLicencesTest {
    @get:Rule
    val compose = createComposeRule()

    private val assets = RuntimeEnvironment.getApplication().assets

    /** The licences Settings lists, as the app composes them. */
    private fun listed(): List<OpenSourceLicence> {
        var listed = emptyList<OpenSourceLicence>()
        compose.setContent { listed = licences() }
        compose.waitForIdle()
        return listed
    }

    private fun text(assetPath: String): String = assets.open(assetPath).bufferedReader().use { it.readText() }

    @Test
    fun `Settings listed - each licence opens a text the APK carries`() {
        val listed = listed()

        assertContains(listed.map { it.assetPath }, PLAY_SERVICES_LICENCE_ASSET)
        for (licence in listed) assertTrue(text(licence.assetPath).isNotBlank(), "${licence.name} has no text")
    }

    @Test
    fun `Google Play services licences opened - they name each library, then the components each text covers`() {
        val text = text(PLAY_SERVICES_LICENCE_ASSET)

        for (library in listOf("play-services-base", "play-services-basement", "play-services-tasks", "play-services-wearable")) {
            assertContains(text, "  - $library ")
        }
        assertContains(text, "Used by:")
        assertContains(text, "Apache License")
    }
}
