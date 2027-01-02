// `probe-pairing` › Permissions without location › Permission refused for good, and
// `gateway-pairing` › Local network permission.
package org.rotisseur.pairing

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

private const val SCAN = "android.permission.BLUETOOTH_SCAN"
private const val CONNECT = "android.permission.BLUETOOTH_CONNECT"
private const val LOCAL_NETWORK = "android.permission.ACCESS_LOCAL_NETWORK"

class PermissionRouteTest {
    @Test
    fun `permission refused for good`() {
        val missing = listOf(SCAN, CONNECT)
        // Never asked: Android shows its request.
        assertEquals(PermissionRoute.REQUEST, route(missing, denied = emptySet(), rationale = emptySet()))
        // Refused once: Android asks for a rationale, and shows its request again.
        assertEquals(PermissionRoute.REQUEST, route(missing, denied = setOf(SCAN), rationale = setOf(SCAN)))
        // Refused twice: Android no longer shows it.
        assertEquals(PermissionRoute.SETTINGS, route(missing, denied = setOf(SCAN), rationale = emptySet()))
        // Allowed in the settings since: only the other one is missing, never refused.
        assertEquals(PermissionRoute.REQUEST, route(listOf(CONNECT), denied = setOf(SCAN), rationale = emptySet()))
    }

    @Test
    fun `Bluetooth granted and the local network refused`() {
        val missing = listOf(LOCAL_NETWORK)
        // Refused once: Android shows its request again.
        assertEquals(
            PermissionRoute.REQUEST,
            route(missing, denied = setOf(LOCAL_NETWORK), rationale = setOf(LOCAL_NETWORK)),
        )
        // Refused for good: the app's settings, whatever Bluetooth was granted.
        assertEquals(
            PermissionRoute.SETTINGS,
            route(missing, denied = setOf(LOCAL_NETWORK), rationale = setOf(SCAN, CONNECT)),
        )
    }

    @Test
    fun `a route needs a missing permission`() {
        assertFailsWith<IllegalArgumentException> { route(emptyList(), emptySet(), emptySet()) }
    }

    private fun route(missing: List<String>, denied: Set<String>, rationale: Set<String>) =
        permissionRoute(missing, deniedBefore = { it in denied }, showsRationale = { it in rationale })
}
