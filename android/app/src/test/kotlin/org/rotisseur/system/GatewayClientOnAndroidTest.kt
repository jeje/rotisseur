// The gateway's password with the OkHttp the app ships: the digest library calls its platform, which Android has
// another of than the JDK that `:pairing`'s own tests run on (`gateway-pairing` › Password of a gateway).
package org.rotisseur.system

import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.rotisseur.pairing.Access
import org.rotisseur.pairing.GatewayAddress
import org.rotisseur.pairing.GatewayCredentials
import org.rotisseur.pairing.HeardStream
import org.rotisseur.pairing.MockGateway
import org.rotisseur.pairing.StreamEnd

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [MIN_SDK, RECENT_SDK])
class GatewayClientOnAndroidTest {
    private val credentials = GatewayCredentials("rotisseur", "made-up password")
    private val gateway = MockGateway("event: ping\r\ndata: {}\r\n\r\n", Access.Digest(credentials))
    private val heard = HeardStream()

    @AfterTest
    fun close() = gateway.close()

    @Test
    fun `password accepted`() {
        gateway.client().open(GatewayAddress("169.254.7.20"), credentials, heard).use {
            assertEquals(listOf(HeardStream.OPENED, "ping" to "{}"), heard.next(2))
        }
    }

    @Test
    fun `password refused`() {
        gateway.client().open(GatewayAddress("169.254.7.20"), credentials.copy(password = "another"), heard).use {
            assertEquals(StreamEnd.PASSWORD_REFUSED, heard.next())
        }
    }
}
