// gateway-pairing › Gateway by its address: what the form reads, and what it refuses.
package org.rotisseur.pairing

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class GatewayAddressTest {
    @Test
    fun `typed addresses`() {
        val typed =
            mapOf(
                "gateway.local" to GatewayAddress("gateway.local"),
                " Gateway.local " to GatewayAddress("gateway.local"),
                "169.254.7.20" to GatewayAddress("169.254.7.20"),
                "169.254.7.20:8080" to GatewayAddress("169.254.7.20", 8080),
                "gateway.local:8080" to GatewayAddress("gateway.local", 8080),
                "fd00::20" to GatewayAddress("fd00::20"),
                "[fd00::20]" to GatewayAddress("fd00::20"),
                "[fd00::20]:8080" to GatewayAddress("fd00::20", 8080),
                "http://gateway.local/" to GatewayAddress("gateway.local"),
                "http://169.254.7.20:8080/events" to GatewayAddress("169.254.7.20", 8080),
            )

        assertEquals(typed, typed.mapValues { GatewayAddress.parse(it.key) })
    }

    @Test
    fun `what is no address`() {
        val typed =
            listOf(
                "",
                "my gateway",
                "gateway.local:http",
                "gateway.local:70000",
                "https://gateway.local",
                "rotisseur:secret@example.org",
                "192.168.1",
                "169.254.7.300",
                "169.254.007.020",
                "8.8.2056",
            )

        typed.forEach { assertNull(GatewayAddress.parse(it), it) }
    }

    @Test
    fun `an address is written as it is typed`() {
        val written = listOf("gateway.local", "169.254.7.20:8080", "[fd00::20]", "[fd00::20]:8080")

        assertEquals(written, written.map { GatewayAddress.parse(it).toString() })
    }
}
