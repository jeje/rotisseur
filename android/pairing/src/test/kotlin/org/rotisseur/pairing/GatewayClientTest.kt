// The scenarios of openspec/changes/add-android-gateway-mode/specs/gateway-pairing/spec.md that
// need only the HTTP client: what it reads, what it refuses to reach, and how it authenticates.
package org.rotisseur.pairing

import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class GatewayClientTest {
    private val gateway = MockGateway()
    private val heard = HeardStream()

    @AfterTest
    fun close() = gateway.close()

    private fun open(
        host: String = "169.254.7.20",
        credentials: GatewayCredentials? = null,
        names: Map<String, String> = emptyMap(),
    ) = gateway.client(names).open(GatewayAddress(host), credentials, heard)

    @Test
    fun `a recorded stream comes through whole, in order`() {
        gateway.greeting = MockGateway.TWO_PROBES
        open()
        val events = MockGateway.TWO_PROBES.split("\r\n\r\n").count { "data:" in it }

        val told = heard.next(events + 1)

        assertEquals(HeardStream.OPENED, told.first())
        val (name, greeting) = told[1] as Pair<*, *>
        assertEquals("ping", name)
        assertTrue("\"title\":\"Rotisseur gateway\"" in greeting.toString())
        gateway.endStreams()
        assertEquals(StreamEnd.CLOSED, heard.next())
    }

    @Test
    fun `a digest challenge is answered, and the stream read`() {
        gateway.access = Access.Digest(CREDENTIALS)
        gateway.greeting = PING
        open(credentials = CREDENTIALS)

        assertEquals(listOf(HeardStream.OPENED, "ping" to "{}"), heard.next(2))
        assertEquals(2, gateway.authorizations.size)
        assertNull(gateway.authorizations.first())
        assertTrue(gateway.authorizations.last()!!.startsWith("Digest "))
        assertFalse(CREDENTIALS.password in gateway.authorizations.last()!!)
    }

    @Test
    fun `a digest challenge without a password asks for one`() {
        gateway.access = Access.Digest(CREDENTIALS)
        open()

        assertEquals(StreamEnd.PASSWORD_NEEDED, heard.next())
    }

    @Test
    fun `a refused password is told once`() {
        gateway.access = Access.Digest(CREDENTIALS)
        open(credentials = CREDENTIALS.copy(password = "another"))

        assertEquals(StreamEnd.PASSWORD_REFUSED, heard.next())
        assertEquals(2, gateway.authorizations.size)
    }

    @Test
    fun `basic authentication is sent nothing`() {
        gateway.access = Access.Basic
        open(credentials = CREDENTIALS)

        assertEquals(StreamEnd.BASIC_AUTHENTICATION, heard.next())
        assertEquals(listOf<String?>(null), gateway.authorizations)
    }

    @Test
    fun `a web server without an event stream`() {
        gateway.access = Access.NoStream
        open()

        assertEquals(StreamEnd.NO_EVENT_STREAM, heard.next())
    }

    @Test
    fun `a name that leads to no address`() {
        open(host = "gateway.local")

        assertEquals(StreamEnd.UNRESOLVED, heard.next())
    }

    @Test
    fun `a name that leads to a local address`() {
        gateway.greeting = PING
        open(host = "gateway.local", names = mapOf("gateway.local" to "100.64.0.7"))

        assertEquals(HeardStream.OPENED, heard.next())
        assertEquals("100.64.0.7", gateway.reached.single().address.hostAddress)
    }

    @Test
    fun `nothing is sent to an address outside the local network`() {
        open(host = "203.0.113.5")
        assertEquals(StreamEnd.OUTSIDE_LOCAL_NETWORK, heard.next())

        open(host = "gateway.example", names = mapOf("gateway.example" to "203.0.113.5"))
        assertEquals(StreamEnd.OUTSIDE_LOCAL_NETWORK, heard.next())

        assertTrue(gateway.reached.isEmpty())
    }

    @Test
    fun `a stream that was closed tells nothing more`() {
        gateway.greeting = PING
        val stream = open()
        heard.next(2)
        stream.close()
        gateway.send(PING)
        gateway.endStreams()

        // Another stream, heard to its end, leaves the first one all the time it needs.
        val other = HeardStream()
        gateway.client().open(GatewayAddress("169.254.7.20"), null, other)
        other.next(2)
        gateway.endStreams()
        assertEquals(StreamEnd.CLOSED, other.next())
        assertNull(heard.now())
    }

    private companion object {
        const val PING = "event: ping\r\ndata: {}\r\n\r\n"
        val CREDENTIALS = GatewayCredentials("rotisseur", "correct horse")
    }
}
