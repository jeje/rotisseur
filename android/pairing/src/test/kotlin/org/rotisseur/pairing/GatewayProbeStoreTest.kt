// The probes saved through a gateway and their passwords (gateway-pairing › Password kept
// encrypted, Gateway probe saved, Gateway probes in the list).
package org.rotisseur.pairing

import androidx.datastore.core.CorruptionException
import androidx.datastore.core.DataStoreFactory
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.time.LocalTime
import java.time.ZoneOffset
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.hours
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import uniffi.rotisseur_uniffi.GatewayProbe

class GatewayProbeStoreTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val cipher = FakeCipher()

    @Test
    fun `stored password`() = runTest {
        val store = store()

        store.save(PROTECTED, SECOND)

        val saved = store.probes.first().single()
        assertEquals(CREDENTIALS, store.credentials(saved))
        assertFalse(store.needsPassword(saved))
        val files = folder.root.walk().filter(File::isFile).toList()
        assertEquals(setOf(PROBES_FILE, PASSWORDS_FILE), files.map(File::getName).toSet())
        files.forEach { assertFalse(CREDENTIALS.password in it.readText(Charsets.ISO_8859_1), "in clear in ${it.name}") }
    }

    @Test
    fun `password the app can no longer read`() = runTest {
        val store = store()
        store.save(PROTECTED, SECOND)

        cipher.loseKey()

        val saved = store.probes.first().single()
        assertNull(store.credentials(saved))
        assertTrue(store.needsPassword(saved))

        store.keepCredentials(saved, CREDENTIALS)
        assertFalse(store.needsPassword(saved))
    }

    @Test
    fun `gateway that asks for no password`() = runTest {
        val store = store()

        store.save(OPEN, SECOND)

        assertFalse(store.needsPassword(store.probes.first().single()))
    }

    @Test
    fun `last probe of a gateway forgotten`() = runTest {
        val store = store()
        store.save(PROTECTED, FIRST)
        store.save(PROTECTED, SECOND)
        val (first, second) = store.probes.first()

        store.forget(first)
        assertEquals(CREDENTIALS, store.credentials(second))

        store.forget(second)
        assertEquals(emptyList(), store.probes.first())
        assertNull(store.credentials(second))
        assertEquals("{}", File(folder.root, PASSWORDS_FILE).readText())
    }

    @Test
    fun `probe already saved`() = runTest {
        val store = store()
        store.save(PROTECTED, SECOND)
        store.followed(store.probes.first().single().key, nowMillis = 1_000)

        store.save(PROTECTED, SECOND)

        assertEquals(1_000, store.probes.first().single().lastFollowedMillis)
    }

    @Test
    fun `gateway back at another address`() = runTest {
        val store = store()
        store.save(PROTECTED, SECOND)
        val before = store.probes.first().single()

        store.moved("rotisseur-gateway", ELSEWHERE)

        val after = store.probes.first().single()
        assertEquals(ELSEWHERE, after.address)
        assertEquals(before.key, after.key)
        assertEquals(CREDENTIALS, store.credentials(after))
    }

    @Test
    fun `second probe of a gateway chosen after it moved`() = runTest {
        val store = store()
        store.save(PROTECTED, FIRST)

        store.save(PROTECTED.copy(address = ELSEWHERE), SECOND)

        assertEquals(listOf(ELSEWHERE, ELSEWHERE), store.probes.first().map { it.address })
    }

    @Test
    fun `address typed once, then picked from the list - one gateway, one password`() = runTest {
        val store = store()
        store.save(PROTECTED.copy(announcedName = null), FIRST)
        val changed = CREDENTIALS.copy(password = "changed password")

        store.save(PROTECTED.copy(credentials = changed), SECOND)

        val saved = store.probes.first()
        assertEquals(1, saved.map { it.gateway }.distinct().size)
        assertEquals(listOf<GatewayCredentials?>(changed, changed), saved.map { store.credentials(it) })
    }

    @Test
    fun `password of a gateway found again`() = runTest {
        val store = store()
        store.save(PROTECTED, FIRST)

        assertEquals(CREDENTIALS, store.credentials("rotisseur-gateway", ELSEWHERE))
        assertEquals(CREDENTIALS, store.credentials(announcedName = null, GATEWAY))
        assertNull(store.credentials("another-gateway", GATEWAY))
    }

    @Test
    fun `same probe over Bluetooth and through a gateway`() = runTest {
        val bluetooth = SavedProbeStore(
            DataStoreFactory.create(SavedProbesSerializer, scope = backgroundScope) { File(folder.root, "saved-probes.json") },
            FakeAssociations(),
        ) { it }
        bluetooth.save(SavedProbe(THERMOMIX, madeUpAddress(1)))
        val before = File(folder.root, "saved-probes.json").readText()

        val store = store()
        store.save(OPEN, SECOND)

        assertEquals(1, store.probes.first().size)
        assertEquals(before, File(folder.root, "saved-probes.json").readText())
    }

    @Test
    fun `list with only gateway probes`() = runTest {
        val store = store()
        assertEquals(FirstScreen.WIZARD, firstScreen(emptyList(), store.probes.first()))

        store.save(OPEN, SECOND)

        assertEquals(FirstScreen.PROBES, firstScreen(emptyList(), store.probes.first()))
    }

    @Test
    fun `gateway probe row`() = runTest {
        val store = store()
        store.save(OPEN, SECOND)
        store.followed(store.probes.first().single().key, nowMillis = NOON)

        val row = gatewayProbeRows(store.probes.first(), NOON + 2.hours.inWholeMilliseconds, ZoneOffset.UTC).single()

        assertEquals("Second probe", row.probe.label)
        assertEquals("Rotisseur gateway", row.probe.gatewayName)
        assertEquals(LastSeen.Today(LocalTime.NOON), row.lastFollowed)
    }

    @Test
    fun `row of a probe never followed`() = runTest {
        val store = store()
        store.save(OPEN, FIRST)

        val row = gatewayProbeRows(store.probes.first(), NOON, ZoneOffset.UTC).single()

        assertEquals("Rotisseur gateway", row.probe.label)
        assertNull(row.lastFollowed)
    }

    @Test
    fun `saved gateway probes survive a write and a read`() = runTest {
        val probes = SavedGatewayProbes(
            listOf("gateway.local", "169.254.7.40:8080", "fd00::7", "[fd00::7]:8080").mapIndexed { index, typed ->
                SavedGatewayProbe(
                    driverKey = THERMOMIX,
                    device = "Second probe".takeIf { index % 2 == 0 },
                    address = checkNotNull(GatewayAddress.parse(typed)),
                    announcedName = "rotisseur-gateway".takeIf { index < 2 },
                    gatewayName = "Rotisseur gateway",
                    passwordProtected = index == 0,
                    lastFollowedMillis = NOON.takeIf { index == 1 },
                )
            },
        )

        val written = ByteArrayOutputStream().also { SavedGatewayProbesSerializer.writeTo(probes, it) }

        assertEquals(probes, SavedGatewayProbesSerializer.readFrom(ByteArrayInputStream(written.toByteArray())))
    }

    @Test
    fun `an unreadable file is reported as corrupt`() = runTest {
        val noAddress = """{"probes":[{"driver_key":"$THERMOMIX","address":"8.8.2056","gateway_name":"Rotisseur gateway"}]}"""
        for (unreadable in listOf("", "{", noAddress)) {
            val input = ByteArrayInputStream(unreadable.encodeToByteArray())
            assertFailsWith<CorruptionException>(unreadable) { SavedGatewayProbesSerializer.readFrom(input) }
        }
        assertFailsWith<CorruptionException> { SealedPasswordsSerializer.readFrom(ByteArrayInputStream(byteArrayOf(1))) }
    }

    private fun TestScope.store(scope: CoroutineScope = backgroundScope): GatewayProbeStore {
        val passwords = DataStoreFactory.create(SealedPasswordsSerializer, scope = scope) { File(folder.root, PASSWORDS_FILE) }
        val probes = DataStoreFactory.create(SavedGatewayProbesSerializer, scope = scope) { File(folder.root, PROBES_FILE) }
        return GatewayProbeStore(probes, GatewayPasswords(passwords, cipher))
    }

    private companion object {
        const val PROBES_FILE = "gateway-probes.json"
        const val PASSWORDS_FILE = "gateway-passwords.json"
        const val NOON = 1_800_014_400_000
        val CREDENTIALS = GatewayCredentials("rotisseur", "test password")
        val GATEWAY = GatewayAddress("169.254.7.40")
        val ELSEWHERE = GatewayAddress("169.254.7.41")
        val FIRST = GatewayProbe(device = null, driverKey = THERMOMIX)
        val SECOND = GatewayProbe(device = "Second probe", driverKey = THERMOMIX)
        val OPEN = FoundGateway(GATEWAY, announcedName = "rotisseur-gateway", name = "Rotisseur gateway")
        val PROTECTED = OPEN.copy(credentials = CREDENTIALS)
    }
}
