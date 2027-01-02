// The gateways announced on the local network: `gateway-pairing › Gateways found on the local network`.
package org.rotisseur.pairing

/** A service that an ESPHome device announces by mDNS, under the same name for each. */
enum class ServiceKind(
    /** The service's type, as mDNS names it. */
    val type: String,
) {
    /** ESPHome's native API: it tells an ESPHome device from every other web server of the home. */
    NATIVE_API("_esphomelib._tcp"),

    /** The web server, whose event stream the app follows. */
    WEB_SERVER("_http._tcp"),
}

/** What a [GatewayBrowser] hears, on any thread. */
interface ServiceListener {
    /** A device announced under [name] has the service; it can be told more than once. */
    fun found(kind: ServiceKind, name: String)

    /** The device announced under [name] no longer has the service. */
    fun lost(kind: ServiceKind, name: String)
}

/** The local network's announcements. */
interface GatewayBrowser {
    /** Browses for both services until the result is closed. */
    fun browse(listener: ServiceListener): AutoCloseable

    /** Tells the address of the web server announced under [name], then each new one, until the result is closed. */
    fun locate(name: String, located: (GatewayAddress) -> Unit): AutoCloseable
}
