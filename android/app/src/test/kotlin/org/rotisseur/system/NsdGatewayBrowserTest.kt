// `gateway-pairing › Gateways found on the local network`: what Android's service discovery tells,
// turned into the names and the addresses that the search of a gateway reads.
package org.rotisseur.system

import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import java.net.InetAddress
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.rotisseur.pairing.GatewayAddress
import org.rotisseur.pairing.ServiceKind
import org.rotisseur.pairing.ServiceListener

private const val GATEWAY = "kitchen-gateway"
private const val OTHER = "other-gateway"

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [MIN_SDK, RECENT_SDK])
class NsdGatewayBrowserTest {
    private val nsd = RuntimeEnvironment.getApplication().getSystemService(NsdManager::class.java)
    private val browser = NsdGatewayBrowser(nsd)
    private val heard = mutableListOf<String>()
    private val located = mutableListOf<GatewayAddress>()

    private val listener = object : ServiceListener {
        override fun found(kind: ServiceKind, name: String) {
            heard += "found $kind $name"
        }

        override fun lost(kind: ServiceKind, name: String) {
            heard += "lost $kind $name"
        }
    }

    @Test
    fun `both services browsed until the search stops`() {
        val browse = browser.browse(listener)
        discovery(ServiceKind.NATIVE_API).onServiceFound(service(GATEWAY))
        discovery(ServiceKind.WEB_SERVER).onServiceFound(service(GATEWAY))
        discovery(ServiceKind.WEB_SERVER).onServiceLost(service(GATEWAY))
        browse.close()

        assertEquals(
            listOf("found NATIVE_API $GATEWAY", "found WEB_SERVER $GATEWAY", "lost WEB_SERVER $GATEWAY"),
            heard,
        )
        assertTrue(ServiceKind.entries.all { shadowOf(nsd).getDiscoveryListeners(it.type).isNullOrEmpty() })
    }

    @Test
    fun `a search stopped twice`() {
        val browse = browser.browse(listener)
        browse.close()
        browse.close()
    }

    @Test
    fun `the web server located by its name`() {
        browser.locate(GATEWAY, located::add)
        answer(GATEWAY, "169.254.7.1", port = 8080)

        assertEquals(listOf(GatewayAddress("169.254.7.1", 8080)), located)
    }

    @Test
    fun `nothing told once closed`() {
        val locating = browser.locate(GATEWAY, located::add)
        val answer = answering(GATEWAY)
        locating.close()
        // Before Android 14, a resolution under way cannot be stopped.
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) answer(listOf("169.254.7.1"), 80)

        assertEquals(emptyList(), located)
    }

    @Test
    @Config(sdk = [RECENT_SDK])
    fun `IPv4 before IPv6, and no link-local IPv6`() {
        browser.locate(GATEWAY, located::add)
        answer(GATEWAY, "fe80::1", "fd00::7", "169.254.7.1")
        answer(GATEWAY, "fe80::1", "fd00::7")
        answer(GATEWAY, "fe80::1")

        assertEquals(listOf(GatewayAddress("169.254.7.1"), GatewayAddress("fd00:0:0:0:0:0:0:7")), located)
    }

    @Test
    @Config(sdk = [RECENT_SDK])
    fun `a new address told again`() {
        browser.locate(GATEWAY, located::add)
        answer(GATEWAY, "169.254.7.1")
        answer(GATEWAY, "169.254.7.2")

        assertEquals(listOf(GatewayAddress("169.254.7.1"), GatewayAddress("169.254.7.2")), located)
    }

    @Test
    @Config(sdk = [MIN_SDK])
    fun `one resolution at a time before Android 14`() {
        browser.locate(GATEWAY, located::add)
        browser.locate(OTHER, located::add)
        assertEquals(0, resolutionsOf(OTHER).size)

        resolutionsOf(GATEWAY).single().onResolveFailed(service(GATEWAY), NsdManager.FAILURE_INTERNAL_ERROR)
        answer(OTHER, "169.254.7.2")
        answer(GATEWAY, "169.254.7.1")

        assertEquals(listOf(GatewayAddress("169.254.7.2"), GatewayAddress("169.254.7.1")), located)
    }

    @Test
    @Config(sdk = [MIN_SDK])
    fun `a name that never resolves lets the next one through`() {
        browser.locate(GATEWAY, located::add)
        repeat(3) {
            resolutionsOf(GATEWAY).last().onResolveFailed(service(GATEWAY), NsdManager.FAILURE_INTERNAL_ERROR)
        }
        browser.locate(OTHER, located::add)
        answer(OTHER, "169.254.7.2")

        assertEquals(3, resolutionsOf(GATEWAY).size)
        assertEquals(listOf(GatewayAddress("169.254.7.2")), located)
    }

    private fun discovery(kind: ServiceKind) = shadowOf(nsd).getDiscoveryListeners(kind.type)!!.single()

    private fun resolutionsOf(name: String) = shadowOf(nsd).getResolveListeners(service(name)).orEmpty()

    private fun service(name: String) = NsdServiceInfo().apply {
        serviceName = name
        serviceType = ServiceKind.WEB_SERVER.type
    }

    private fun answer(name: String, vararg addresses: String, port: Int = 80) =
        answering(name)(addresses.toList(), port)

    /** Answers for the web server announced under [name], as Android does for this version. */
    private fun answering(name: String): (List<String>, Int) -> Unit {
        fun answerOf(addresses: List<String>, port: Int) = service(name).apply {
            val parsed = addresses.map(InetAddress::getByName)
            this.port = port
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                hostAddresses = parsed
            } else {
                @Suppress("DEPRECATION")
                host = parsed.single()
            }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val callback = shadowOf(nsd).getServiceInfoCallbacks(service(name))!!.single()
            return { addresses, port -> callback.onServiceUpdated(answerOf(addresses, port)) }
        }
        val listener = resolutionsOf(name).last()
        return { addresses, port -> listener.onServiceResolved(answerOf(addresses, port)) }
    }
}
