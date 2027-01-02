// Where a gateway's web server answers, as the phone found it or as the person typed it
// (gateway-pairing › Gateway by its address).
package org.rotisseur.pairing

import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/**
 * A gateway's web server on the local network.
 *
 * @property host A host name, `.local` included, or an IPv4 or IPv6 address without brackets.
 * @property port The web server's port, 80 in ESPHome unless the device's configuration changes it.
 */
data class GatewayAddress(
    val host: String,
    val port: Int = WEB_PORT,
) {
    init {
        require(!isMisnumbered(host)) { "neither a host name nor an IP address" }
    }

    /** Whether the host is an IP address, which needs no resolving. */
    internal val isIpAddress: Boolean
        get() = ':' in host || IPV4.matches(host)

    /** Whether the host is a name that the phone resolves by mDNS, which some networks do not carry. */
    val isLocalName: Boolean
        get() = host.removeSuffix(".").endsWith(".local", ignoreCase = true)

    /** The address of the web server's event stream. */
    internal fun events(): HttpUrl =
        HttpUrl
            .Builder()
            .scheme("http")
            .host(host)
            .port(port)
            .addPathSegment("events")
            .build()

    /** The address as a person types it: the port only when it is not the usual one. */
    override fun toString(): String {
        val written = if (':' in host) "[$host]" else host
        return if (port == WEB_PORT) written else "$written:$port"
    }

    /** The usual port, and the reading of a typed address. */
    companion object {
        /** The port of a web server when the address names none. */
        const val WEB_PORT: Int = 80

        /**
         * The address the person [typed]: a host name or an IP address, with a port when it is not
         * 80. The address of the gateway's web page, pasted from a browser, reads the same.
         *
         * @return Null when it is no address, or asks for `https`, which ESPHome does not serve.
         */
        fun parse(typed: String): GatewayAddress? {
            val address = typed.trim().removePrefix("http://")
            // An IPv6 address alone, without the brackets that an address with a port needs.
            val bare = address.count { it == ':' } > 1 && '[' !in address
            val url = "http://${if (bare) "[$address]" else address}".toHttpUrlOrNull()
            return url
                ?.takeUnless {
                    "://" in address || it.username.isNotEmpty() || isMisnumbered(it.host)
                }?.let { GatewayAddress(it.host, it.port) }
        }

        // Four numbers up to 255, without the leading zeros that some systems read as octal.
        private const val OCTET = """(25[0-5]|2[0-4]\d|1\d\d|[1-9]?\d)"""

        private val IPV4 = Regex("""($OCTET\.){3}$OCTET""")

        private val NUMBERS = Regex("""[\d.]+""")

        /**
         * Numbers that are no usual IPv4 address, such as `8.8.2056`. The HTTP client would turn
         * them into an address by itself, without the check that a host name goes through.
         */
        private fun isMisnumbered(host: String): Boolean =
            NUMBERS.matches(host) && !IPV4.matches(host)
    }
}
