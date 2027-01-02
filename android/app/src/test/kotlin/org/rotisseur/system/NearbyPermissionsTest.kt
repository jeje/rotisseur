// `probe-pairing` › Permissions without location: what the merged manifest declares, and the
// refusals the app records to lead the person to its settings once Android no longer asks. And
// `gateway-pairing` › Local network permission, which a phone may refuse and still pair.
package org.rotisseur.system

import android.Manifest
import android.content.pm.PackageManager
import java.io.File
import java.util.Properties
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.rotisseur.pairing.PermissionRoute
import org.w3c.dom.Document
import org.w3c.dom.Element

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [MIN_SDK, RECENT_SDK])
class NearbyPermissionsTest {
    private val context = RuntimeEnvironment.getApplication()

    @Test
    fun `no location permission`() {
        val info = context.packageManager.getPackageInfo(context.packageName, PackageManager.GET_PERMISSIONS)
        val requested = info.requestedPermissions.orEmpty().toList()

        assertTrue(requested.none { "LOCATION" in it }, "location requested: $requested")
        assertTrue(Manifest.permission.BLUETOOTH_SCAN in requested, "BLUETOOTH_SCAN not requested: $requested")
        // Robolectric leaves out the permission's flags: the merged manifest tells them.
        val scan = mergedManifest().usesPermission(Manifest.permission.BLUETOOTH_SCAN)
        assertEquals("neverForLocation", scan.getAttributeNS(ANDROID_NAMESPACE, "usesPermissionFlags"))
    }

    @Test
    fun `the Nearby devices permissions the app does not hold`() {
        assertEquals(NEARBY_DEVICES, context.missingNearbyDevices())

        shadowOf(context).grantPermissions(Manifest.permission.BLUETOOTH_SCAN)

        assertEquals(listOf(Manifest.permission.BLUETOOTH_CONNECT), context.missingNearbyDevices())
    }

    @Test
    @Config(sdk = [MIN_SDK, RECENT_SDK, LOCAL_NETWORK_SDK])
    fun `the local network refused leaves Bluetooth pairing alone`() {
        shadowOf(context).grantPermissions(*NEARBY_DEVICES.toTypedArray())

        assertEquals(emptyList(), context.missingNearbyDevices())
        assertEquals(listOfNotNull(LOCAL_NETWORK), context.missingLocalNetwork())
        assertEquals(NEARBY_DEVICES + context.missingLocalNetwork(), NEARBY_DEVICES_REQUEST)
    }

    @Test
    fun `permission refused for good`() {
        val refused = NEARBY_DEVICES.associateWith { false }

        // Before the first request, Android shows no rationale either: ask.
        assertEquals(PermissionRoute.REQUEST, PermissionRefusals(context).route(NEARBY_DEVICES) { false })

        // The first refusal: Android shows a rationale, and asks again.
        PermissionRefusals(context).record(refused) { true }
        assertEquals(PermissionRoute.REQUEST, PermissionRefusals(context).route(NEARBY_DEVICES) { true })

        // The second: Android no longer asks, nor shows a rationale. A restarted app still knows.
        PermissionRefusals(context).record(refused) { false }
        assertEquals(PermissionRoute.SETTINGS, PermissionRefusals(context).route(NEARBY_DEVICES) { false })
    }

    @Test
    fun `a permission allowed in the settings is no longer refused`() {
        val refusals = PermissionRefusals(context)
        refusals.record(NEARBY_DEVICES.associateWith { false }) { true }

        refusals.forgetGranted { it == Manifest.permission.BLUETOOTH_SCAN }

        assertFalse(refusals.deniedBefore(Manifest.permission.BLUETOOTH_SCAN))
        assertTrue(refusals.deniedBefore(Manifest.permission.BLUETOOTH_CONNECT))
    }

    /** The manifest the build merged for these tests, which the Android Gradle plugin names. */
    private fun mergedManifest(): Document {
        val config = Properties()
        checkNotNull(javaClass.classLoader?.getResourceAsStream("com/android/tools/test_config.properties")).use(config::load)
        val file = File(checkNotNull(config.getProperty("android_merged_manifest")))
        return DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }.newDocumentBuilder().parse(file)
    }

    private fun Document.usesPermission(name: String): Element {
        val all = getElementsByTagName("uses-permission")
        return (0 until all.length).map { all.item(it) as Element }.single { it.getAttributeNS(ANDROID_NAMESPACE, "name") == name }
    }
}

private const val ANDROID_NAMESPACE = "http://schemas.android.com/apk/res/android"
