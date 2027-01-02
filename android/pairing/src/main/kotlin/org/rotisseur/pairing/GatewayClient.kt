// The gateway's event stream over HTTP (openspec/changes/add-android-gateway-mode/design.md): the
// one place where the app opens a connection, and only towards the local network.
package org.rotisseur.pairing

import com.burgstaller.okhttp.digest.Credentials
import com.burgstaller.okhttp.digest.DigestAuthenticator
import okhttp3.Authenticator
import okhttp3.Dns
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.Route
import okhttp3.sse.EventSource
import okhttp3.sse.EventSourceListener
import okhttp3.sse.EventSources
import java.net.InetAddress
import java.net.Proxy
import java.net.UnknownHostException
import java.time.Duration
import java.util.concurrent.atomic.AtomicBoolean
import javax.net.SocketFactory

/**
 * The user name and password of a gateway's web server.
 *
 * @property user The user name.
 * @property password The password, which nothing prints: [toString] leaves it out.
 */
data class GatewayCredentials(
    val user: String,
    val password: String,
) {
    override fun toString(): String = "GatewayCredentials(user=$user)"
}

/** Why an event stream ended, or never opened. */
enum class StreamEnd {
    /** The gateway closed the stream, or nothing came through it for [STREAM_SILENCE]. */
    CLOSED,

    /** Nothing answers at the address. */
    UNREACHABLE,

    /** The host name leads to no address. */
    UNRESOLVED,

    /** The address is outside the local network: nothing was sent to it. */
    OUTSIDE_LOCAL_NETWORK,

    /** The web server asks for a password, and none was given. */
    PASSWORD_NEEDED,

    /** The web server refuses the password. */
    PASSWORD_REFUSED,

    /** The web server asks for basic authentication, which sends the password in clear. */
    BASIC_AUTHENTICATION,

    /** A web server answers, without an event stream. */
    NO_EVENT_STREAM,
}

/** What comes through an event stream, told on the HTTP client's own threads. */
interface StreamListener {
    /** The gateway accepted the stream. */
    fun opened()

    /**
     * An event, as the gateway sent it.
     *
     * @param name The event's name, such as `state` or `ping`.
     * @param data Its data, which the core reads.
     */
    fun event(
        name: String,
        data: String,
    )

    /** The stream ended, or never opened. Nothing follows. */
    fun ended(end: StreamEnd)
}

/** Opens event streams: [GatewayClient], or a test's own. */
fun interface StreamOpener {
    /**
     * Opens the event stream of the web server at [address].
     *
     * @param credentials What the gateway asks for, or null when it asked for nothing so far.
     * @return The stream: closing it ends it, and the [listener] hears nothing more.
     */
    fun open(
        address: GatewayAddress,
        credentials: GatewayCredentials?,
        listener: StreamListener,
    ): AutoCloseable
}

/** How long a stream may bring nothing before it counts as closed: three missed keep-alives. */
val STREAM_SILENCE: Duration = Duration.ofSeconds(30)

/**
 * The app's HTTP client, which opens event streams and asks for nothing else.
 *
 * It talks to the local network only: an address outside it, typed or behind a host name, is refused
 * before anything is sent. It follows no redirect and uses no proxy, which could lead elsewhere. It
 * answers digest authentication alone, so that a password never travels in clear.
 *
 * @param dns What resolves host names, the phone's own unless a test replaces it.
 * @param sockets What makes the connections, for the same reason.
 */
class GatewayClient(
    dns: Dns = Dns.SYSTEM,
    sockets: SocketFactory = SocketFactory.getDefault(),
) : StreamOpener {
    private val client =
        OkHttpClient
            .Builder()
            .dns(LocalDns(dns))
            .socketFactory(sockets)
            .proxy(Proxy.NO_PROXY)
            .followRedirects(false)
            .readTimeout(STREAM_SILENCE)
            .build()

    override fun open(
        address: GatewayAddress,
        credentials: GatewayCredentials?,
        listener: StreamListener,
    ): AutoCloseable {
        if (address.isOutsideLocalNetwork()) {
            listener.ended(StreamEnd.OUTSIDE_LOCAL_NETWORK)
            return AutoCloseable {}
        }
        val calls =
            client
                .newBuilder()
                .authenticator(credentials?.let(::DigestOnly) ?: Authenticator.NONE)
                .build()
        val events = Events(listener, credentials != null)
        val source = EventSources.createFactory(calls).newEventSource(Request(address.events()), events)
        return AutoCloseable {
            events.silence()
            source.cancel()
        }
    }
}

/** An IP address never reaches the [Dns]: it is checked here, before the call. */
private fun GatewayAddress.isOutsideLocalNetwork(): Boolean =
    isIpAddress && !InetAddress.getByName(host).isOnLocalNetwork()

/** Keeps the local addresses of a host name, and refuses a name that has none. */
private class LocalDns(
    private val dns: Dns,
) : Dns {
    override fun lookup(hostname: String): List<InetAddress> =
        dns
            .lookup(hostname)
            .filter { it.isOnLocalNetwork() }
            .ifEmpty { throw OutsideLocalNetwork(hostname) }
}

private class OutsideLocalNetwork(
    host: String,
) : UnknownHostException("$host is outside the local network")

/** Answers a digest challenge, and no other: with basic authentication, nothing is sent. */
private class DigestOnly(
    credentials: GatewayCredentials,
) : Authenticator {
    private val digest = DigestAuthenticator(Credentials(credentials.user, credentials.password))

    override fun authenticate(
        route: Route?,
        response: Response,
    ): Request? = if (response.asksForDigest()) digest.authenticate(route, response) else null
}

private fun Response.asksForDigest(): Boolean =
    challenges().any { it.scheme.equals("Digest", ignoreCase = true) }

private class Events(
    private val listener: StreamListener,
    private val withPassword: Boolean,
) : EventSourceListener() {
    private val over = AtomicBoolean(false)

    @Volatile private var open = false

    fun silence() = over.set(true)

    override fun onOpen(
        eventSource: EventSource,
        response: Response,
    ) {
        open = true
        if (!over.get()) listener.opened()
    }

    override fun onEvent(
        eventSource: EventSource,
        id: String?,
        type: String?,
        data: String,
    ) {
        if (!over.get()) listener.event(type ?: "message", data)
    }

    override fun onClosed(eventSource: EventSource) = end(StreamEnd.CLOSED)

    override fun onFailure(
        eventSource: EventSource,
        t: Throwable?,
        response: Response?,
    ) = end(
        when {
            open -> StreamEnd.CLOSED
            response != null -> refusal(response)
            else -> failure(t)
        },
    )

    private fun end(end: StreamEnd) {
        if (!over.getAndSet(true)) listener.ended(end)
    }

    private fun refusal(response: Response): StreamEnd =
        when {
            response.code != UNAUTHORIZED -> StreamEnd.NO_EVENT_STREAM
            !response.asksForDigest() -> StreamEnd.BASIC_AUTHENTICATION
            withPassword -> StreamEnd.PASSWORD_REFUSED
            else -> StreamEnd.PASSWORD_NEEDED
        }

    private fun failure(error: Throwable?): StreamEnd =
        when (error) {
            is OutsideLocalNetwork -> StreamEnd.OUTSIDE_LOCAL_NETWORK
            is UnknownHostException -> StreamEnd.UNRESOLVED
            else -> StreamEnd.UNREACHABLE
        }

    private companion object {
        const val UNAUTHORIZED = 401
    }
}
