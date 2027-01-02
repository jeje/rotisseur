// The password of a gateway, against a mock one (gateway-pairing › Password of a gateway, Basic
// authentication refused, Gateway without a password).
package org.rotisseur.pairing

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout

class GatewayPasswordTest {
    @Test
    fun `password accepted`() = with(MockGateway(MockGateway.TWO_PROBES, Access.Digest(CREDENTIALS))) {
        setup { setup ->
            setup.connect(GATEWAY)
            val asked = setup.chosenOnce { it.end != null }
            assertEquals(StreamEnd.PASSWORD_NEEDED, asked.end)
            assertTrue(asked.locked)

            setup.connect(GATEWAY, credentials = CREDENTIALS)
            val listed = setup.chosenOnce { it.complete }
            assertEquals(2, listed.probes.size)
            assertEquals(CREDENTIALS, listed.credentials)
            assertFalse(listed.openToAll)
            assertNoBasic()
        }
    }

    @Test
    fun `password refused`() = with(MockGateway(MockGateway.TWO_PROBES, Access.Digest(CREDENTIALS))) {
        setup { setup ->
            setup.connect(GATEWAY, credentials = GatewayCredentials("rotisseur", "another password"))

            val refused = setup.chosenOnce { it.end != null }
            assertEquals(StreamEnd.PASSWORD_REFUSED, refused.end)
            assertTrue(refused.locked)
            assertEquals(emptyList(), refused.probes)
            assertNoBasic()
        }
    }

    @Test
    fun `web server set to basic authentication`() = with(MockGateway(MockGateway.TWO_PROBES, Access.Basic)) {
        setup { setup ->
            for (credentials in listOf(null, CREDENTIALS)) {
                setup.connect(GATEWAY, credentials = credentials)

                assertEquals(StreamEnd.BASIC_AUTHENTICATION, setup.chosenOnce { it.end != null }.end)
                setup.leave()
            }
            assertTrue(authorizations.isNotEmpty() && authorizations.all { it == null }, "$authorizations")
        }
    }

    @Test
    fun `open web server`() = with(MockGateway(MockGateway.TWO_PROBES, Access.Open)) {
        setup { setup ->
            setup.connect(GATEWAY)

            val listed = setup.chosenOnce { it.complete }
            assertTrue(listed.openToAll)
            assertTrue(listed.choices(saved = emptyList()).none { it.alreadySaved })
        }
    }

    private fun MockGateway.setup(checks: MockGateway.(GatewaySetup) -> Unit) = use {
        GatewaySetup(FakeBrowser(), client()) { 0 }.use { setup ->
            setup.show(permitted = true)
            checks(setup)
        }
    }

    private fun MockGateway.assertNoBasic() {
        val sent = authorizations.filterNotNull()
        assertTrue(sent.isNotEmpty() && sent.all { it.startsWith("Digest ") }, "$sent")
    }

    private fun GatewaySetup.chosenOnce(ready: (FoundGateway) -> Boolean): FoundGateway = runBlocking {
        withTimeout(10.seconds) { assertNotNull(state.first { it.chosen?.let(ready) == true }.chosen) }
    }

    private companion object {
        val GATEWAY = GatewayAddress("169.254.7.40")
        val CREDENTIALS = GatewayCredentials("rotisseur", "test password")
    }
}
