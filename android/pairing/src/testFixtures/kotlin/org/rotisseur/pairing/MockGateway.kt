// A gateway for the tests: a web server on this computer that answers as ESPHome's does, serves a
// recorded event stream, and is reached at whatever local address a test gives it.
package org.rotisseur.pairing

import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockResponseBody
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import mockwebserver3.SocketEffect
import okhttp3.Dns
import okio.BufferedSink
import java.io.File
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketAddress
import java.net.UnknownHostException
import java.security.MessageDigest
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import javax.net.SocketFactory

/** How the mock gateway's web server lets a client in. */
sealed interface Access {
    /** Without a password. */
    data object Open : Access

    /** With a password, never sent in clear. */
    data class Digest(
        val credentials: GatewayCredentials,
    ) : Access

    /** With a password that would travel in clear, as ESPHome's web server asks by default. */
    data object Basic : Access

    /** The web server has no event stream at all: it is no ESPHome device. */
    data object NoStream : Access
}

/**
 * A gateway's web server.
 *
 * @property greeting What every stream brings when it opens, a recorded listing for instance. The
 *   stream then stays open until [endStreams].
 */
class MockGateway(
    @Volatile var greeting: String = "",
    @Volatile var access: Access = Access.Open,
) : AutoCloseable {
    private val server = MockWebServer()
    private val streams = CopyOnWriteArrayList<LinkedBlockingQueue<String>>()

    /** The `Authorization` header of every request, null for a request without one. */
    val authorizations: MutableList<String?> = CopyOnWriteArrayList()

    /** The addresses that clients connected to, in order. */
    val reached: MutableList<InetSocketAddress> = CopyOnWriteArrayList()

    /** How many streams were accepted so far. */
    val streamsOpened: Int get() = streams.size

    init {
        server.dispatcher =
            object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse = answer(request)
            }
        server.start()
    }

    /** Sends the events to every open stream. */
    fun send(events: String) = streams.forEach { it.put(events) }

    /** Ends every open stream, as a gateway that restarts. */
    fun endStreams() = streams.forEach { it.put(END) }

    override fun close() {
        endStreams()
        server.close()
    }

    /** Connections that all lead to this gateway, whatever the address they ask for. */
    val sockets: SocketFactory =
        object : SocketFactory() {
            override fun createSocket(): Socket =
                object : Socket() {
                    override fun connect(
                        endpoint: SocketAddress,
                        timeout: Int,
                    ) {
                        reached += endpoint as InetSocketAddress
                        super.connect(InetSocketAddress(server.hostName, server.port), timeout)
                    }
                }

            override fun createSocket(
                host: String,
                port: Int,
            ) = error("the HTTP client connects its sockets itself")

            override fun createSocket(
                host: String,
                port: Int,
                localHost: InetAddress,
                localPort: Int,
            ) = createSocket(host, port)

            override fun createSocket(
                host: InetAddress,
                port: Int,
            ) = createSocket(host.hostAddress, port)

            override fun createSocket(
                address: InetAddress,
                port: Int,
                localAddress: InetAddress,
                localPort: Int,
            ) = createSocket(address, port)
        }

    /** A client that reaches this gateway, at any address or through one of the [names]. */
    fun client(names: Map<String, String> = emptyMap()): GatewayClient = GatewayClient(dns(names), sockets)

    private fun answer(request: RecordedRequest): MockResponse {
        val authorization = request.headers["Authorization"]
        authorizations += authorization
        return when (val access = access) {
            Access.Open -> {
                stream()
            }

            Access.Basic -> {
                unauthorized("""Basic realm="Login Required"""")
            }

            Access.NoStream -> {
                MockResponse(code = 404)
            }

            is Access.Digest -> {
                if (access.credentials.answer(authorization)) stream() else unauthorized(CHALLENGE)
            }
        }
    }

    private fun stream(): MockResponse {
        val events = LinkedBlockingQueue(listOf(greeting))
        streams += events
        return MockResponse
            .Builder()
            .addHeader("Content-Type", "text/event-stream")
            .addHeader("Cache-Control", "no-cache")
            .body(EventBody(events))
            .onResponseEnd(SocketEffect.ShutdownConnection)
            .build()
    }

    private fun unauthorized(challenge: String) =
        MockResponse
            .Builder()
            .code(401)
            .addHeader("WWW-Authenticate", challenge)
            .build()

    private class EventBody(
        private val events: LinkedBlockingQueue<String>,
    ) : MockResponseBody {
        override val contentLength: Long = -1

        override fun writeTo(sink: BufferedSink) {
            generateSequence { events.take().takeIf { it != END } }.forEach {
                sink.writeUtf8(it)
                sink.flush()
            }
        }
    }

    /** What tests share: the recorded stream, and made-up names. */
    companion object {
        private const val END = "end of stream"
        private const val NONCE = "0123456789abcdef"
        private const val CHALLENGE =
            """Digest realm="Login Required", qop="auth", nonce="$NONCE", opaque="fedcba9876543210""""

        /** A gateway that follows two probes, from `probes/thermomix-sensor/fixtures`. */
        val TWO_PROBES: String by lazy {
            File(
                System.getProperty("rotisseur.probes"),
                "thermomix-sensor/fixtures/gateway-two-probes.sse",
            ).readText()
        }

        /** Resolves the [names] given, and no other. */
        fun dns(names: Map<String, String>): Dns =
            Dns { host ->
                listOf(InetAddress.getByName(names[host] ?: throw UnknownHostException(host)))
            }

        /** Whether the header answers the challenge, as RFC 7616 computes it with MD5. */
        private fun GatewayCredentials.answer(authorization: String?): Boolean {
            if (authorization?.startsWith("Digest ") != true) return false
            val fields =
                Regex("""(\w+)="?([^",]*)"?""").findAll(authorization).associate {
                    it.groupValues[1] to it.groupValues[2]
                }
            val who = md5("$user:Login Required:$password")
            val what = md5("GET:/events")
            val proof =
                listOf(who, NONCE, fields["nc"], fields["cnonce"], "auth", what).joinToString(":")
            return fields["username"] == user && fields["response"] == md5(proof)
        }

        private fun md5(text: String): String =
            MessageDigest
                .getInstance("MD5")
                .digest(text.toByteArray())
                .joinToString("") { "%02x".format(it) }
    }
}

/** Keeps what a stream told, for a test to wait for. */
class HeardStream : StreamListener {
    private val heard = LinkedBlockingQueue<Any>()

    override fun opened() = heard.put(OPENED)

    override fun event(
        name: String,
        data: String,
    ) = heard.put(name to data)

    override fun ended(end: StreamEnd) = heard.put(end)

    /** The next thing the stream tells: [OPENED], an event's name and data, or its end. */
    fun next(): Any? = heard.poll(WAIT_SECONDS, TimeUnit.SECONDS)

    /** What the stream told already, or null when it told nothing. */
    fun now(): Any? = heard.poll()

    /** Everything the stream tells until it has told [count] things. */
    fun next(count: Int): List<Any?> = List(count) { next() }

    /** What [next] returns when the stream opens. */
    companion object {
        /** The stream opened. */
        const val OPENED: String = "opened"

        private const val WAIT_SECONDS = 10L
    }
}
