// gateway-pairing › Local network only, range by range.
package org.rotisseur.pairing

import java.net.InetAddress
import kotlin.test.Test
import kotlin.test.assertEquals

class LocalAddressTest {
    private fun isLocal(address: String) = InetAddress.getByName(address).isOnLocalNetwork()

    /** The first and last IPv4 addresses that start with [prefix]: the repository takes no private address in full. */
    private fun ends(prefix: String): List<String> = listOf("0", "255").map { filler ->
        (prefix.split(".") + List(3) { filler }).take(4).joinToString(".")
    }

    @Test
    fun `each local range, from its first address to its last`() {
        val ipv4 = listOf("10", "172.16", "172.31", "192.168", "100.64", "100.127", "169.254").flatMap(::ends)
        val ipv6 =
            listOf(
                "fe80::",
                "febf:ffff:ffff:ffff:ffff:ffff:ffff:ffff",
                "fc00::",
                "fdff:ffff:ffff:ffff:ffff:ffff:ffff:ffff",
            )

        assertEquals(emptyList(), (ipv4 + ipv6).filterNot(::isLocal))
    }

    @Test
    fun `the addresses next to each range, public ones and the phone itself`() {
        val addresses =
            listOf(
                "9.255.255.255",
                "11.0.0.0",
                "172.15.255.255",
                "172.32.0.0",
                "192.167.255.255",
                "192.169.0.0",
                "100.63.255.255",
                "100.128.0.0",
                "169.253.255.255",
                "169.255.0.0",
                "fec0::",
                "fe7f:ffff:ffff:ffff:ffff:ffff:ffff:ffff",
                "fbff:ffff:ffff:ffff:ffff:ffff:ffff:ffff",
                "fe00::",
                "203.0.113.5",
                "2001:db8::5",
                "127.0.0.1",
                "::1",
            )

        assertEquals(emptyList(), addresses.filter(::isLocal))
    }

    @Test
    fun `an IPv4 address written in IPv6 counts as the IPv4 address`() {
        assertEquals(
            listOf(true, false),
            listOf("::ffff:169.254.7.20", "::ffff:203.0.113.5").map(::isLocal),
        )
    }
}
