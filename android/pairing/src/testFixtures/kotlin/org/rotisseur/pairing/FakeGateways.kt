// The local network's announcements and streams that a test makes, without a socket: what a fake browser
// hears, and the streams that the code under test opens.
package org.rotisseur.pairing

/** Announces what the test says. */
class FakeBrowser : GatewayBrowser {
    private val listeners = mutableListOf<ServiceListener>()
    private val watches = mutableListOf<Pair<String, (GatewayAddress) -> Unit>>()
    private val addresses = mutableMapOf<String, GatewayAddress>()

    /** How many times the app has browsed. */
    var browsed: Int = 0
        private set

    /** Whether the app browses, or waits for the address of a name. */
    val busy: Boolean get() = listeners.isNotEmpty() || watches.isNotEmpty()

    /** An ESPHome device announced under [name], with a web server at [address] unless it is null. */
    fun announce(name: String, address: GatewayAddress?) {
        if (address != null) addresses[name] = address
        listeners.toList().forEach {
            it.found(ServiceKind.NATIVE_API, name)
            if (address != null) it.found(ServiceKind.WEB_SERVER, name)
        }
        watches.filter { it.first == name }.forEach { (_, located) -> address?.let(located) }
    }

    /** A web server of the home that is no ESPHome device. */
    fun announceWebServer(name: String) = listeners.toList().forEach { it.found(ServiceKind.WEB_SERVER, name) }

    /** The device announced under [name] leaves the network. */
    fun withdraw(name: String) {
        addresses -= name
        listeners.toList().forEach { listener -> ServiceKind.entries.forEach { listener.lost(it, name) } }
    }

    override fun browse(listener: ServiceListener): AutoCloseable {
        browsed++
        listeners += listener
        return AutoCloseable { listeners -= listener }
    }

    override fun locate(name: String, located: (GatewayAddress) -> Unit): AutoCloseable {
        val watch = name to located
        watches += watch
        addresses[name]?.let(located)
        return AutoCloseable { watches -= watch }
    }
}

/** Opens streams that say what the test makes them say. */
class FakeStreams : StreamOpener {
    /** Every stream opened, closed ones included. */
    val opened: MutableList<FakeStream> = mutableListOf()

    /** The streams neither closed by the code under test nor ended by the gateway. */
    val open: List<FakeStream> get() = opened.filterNot { it.closed || it.over }

    override fun open(
        address: GatewayAddress,
        credentials: GatewayCredentials?,
        listener: StreamListener,
    ): AutoCloseable = FakeStream(address, credentials, listener).also(opened::add)
}

/** One stream opened at [address] with [credentials]. */
class FakeStream(
    val address: GatewayAddress,
    val credentials: GatewayCredentials?,
    private val listener: StreamListener,
) : AutoCloseable {
    /** Whether the code under test has closed it. */
    var closed: Boolean = false
        private set

    /** Whether the gateway or the network has ended it. */
    var over: Boolean = false
        private set

    /** The web server accepts the stream and sends the [events] of a recording. */
    fun answer(events: String) {
        if (!closed) listener.opened()
        send(events)
    }

    /** The web server sends the [events] of a recording. */
    fun send(events: String) = recordedEvents(events).forEach { (name, data) -> if (!closed) listener.event(name, data) }

    /** The stream ends. */
    fun end(end: StreamEnd) {
        over = true
        if (!closed) listener.ended(end)
    }

    override fun close() {
        closed = true
    }
}

/** The name and data of each event of a [recording], in the server-sent events format. */
fun recordedEvents(recording: String): List<Pair<String, String>> =
    recording.split("\r\n\r\n").mapNotNull { event ->
        val fields = event.trim().lines().filter { ": " in it }.associate { it.substringBefore(": ") to it.substringAfter(": ") }
        fields["data"]?.let { (fields["event"] ?: "message") to it }
    }

/** One event as ESPHome's web server writes it. */
fun event(name: String, data: String): String = "event: $name\r\ndata: $data\r\n\r\n"
