// The addresses the app may talk to: those of the local network
// (gateway-pairing › Local network only).
package org.rotisseur.pairing

import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress

/**
 * Whether the address belongs to a local network: private (`10/8`, `172.16/12`, `192.168/16`), shared
 * (`100.64/10`, which home VPNs use), link-local in IPv4 and IPv6, or unique local (`fc00::/7`).
 *
 * The phone's own loopback is not one: a gateway is another device.
 */
fun InetAddress.isOnLocalNetwork(): Boolean =
    when (this) {
        // In IPv4, Java's site-local addresses are the three private ranges. In IPv6 they are
        // `fec0::/10`, which no network uses any more.
        is Inet4Address -> isSiteLocalAddress || isLinkLocalAddress || isShared()
        is Inet6Address -> isLinkLocalAddress || isUniqueLocal()
        else -> false
    }

private fun Inet4Address.isShared(): Boolean =
    address[0] == 100.toByte() && (address[1].toInt() and 0xC0) == 0x40

private fun Inet6Address.isUniqueLocal(): Boolean = (address[0].toInt() and 0xFE) == 0xFC
