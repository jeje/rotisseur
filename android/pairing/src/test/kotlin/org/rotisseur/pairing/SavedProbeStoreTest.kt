// `probe-pairing` › Saved probes: forgetting, the clean-up at start, and a probe saved by the
// previous version of the app, on a real DataStore file.
package org.rotisseur.pairing

import androidx.datastore.core.CorruptionException
import androidx.datastore.core.DataStore
import androidx.datastore.core.DataStoreFactory
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import uniffi.rotisseur_uniffi.drivers

/** A probe as the previous version of the app saved it. Never change it: add a new one. */
private val SAVED_BY_PREVIOUS_VERSION = """
{"probes":[{"driver_key":"thermomix-sensor","address":"${madeUpAddress(1)}","address_type":"public",
"association_id":7,"last_seen_ms":1765900000000}]}
"""

class SavedProbeStoreTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val probe = SavedProbe(THERMOMIX, madeUpAddress(1), AddressType.PUBLIC, associationId = 1)
    private val other = SavedProbe(THERMOMIX, madeUpAddress(2), associationId = 2)

    @Test
    fun `forget a probe`() = runTest {
        val associations = FakeAssociations(Association(1, probe.address), Association(2, other.address))
        val store = SavedProbeStore(dataStore(backgroundScope), associations)
        store.save(probe)
        store.save(other)

        store.forget(probe)

        assertEquals(listOf(other), store.probes.first())
        assertEquals(listOf(probe), associations.released)
        assertEquals(listOf(Association(2, other.address)), associations.current())
    }

    @Test
    fun `association removed outside the app`() = runTest {
        // Android may report an address in lower case.
        val associations = FakeAssociations(Association(2, other.address.lowercase()))
        val store = SavedProbeStore(dataStore(backgroundScope), associations)
        store.save(probe)
        store.save(other)

        assertEquals(listOf(other), store.cleanUp())
        assertEquals(FirstScreen.PROBES, firstScreen(store.probes.first()))

        associations.removeAll()
        assertEquals(emptyList(), store.cleanUp())
        assertEquals(FirstScreen.WIZARD, firstScreen(store.probes.first()))
    }

    @Test
    fun `saved probe after an app update`() = runTest {
        val file = folder.newFile("probes.json").apply { writeText(SAVED_BY_PREVIOUS_VERSION) }
        val associations = FakeAssociations(Association(7, madeUpAddress(1)))
        val store = SavedProbeStore(dataStore(backgroundScope, file), associations)

        val expected = SavedProbe(
            driverKey = THERMOMIX,
            address = madeUpAddress(1),
            addressType = AddressType.PUBLIC,
            associationId = 7,
            lastSeenMillis = 1_765_900_000_000,
        )
        assertEquals(listOf(expected), store.cleanUp())
        assertTrue(drivers().any { it.key == expected.driverKey }, "the driver key is still registered")
    }

    @Test
    fun `saving at a known address replaces that probe in place`() = runTest {
        val store = SavedProbeStore(dataStore(backgroundScope), FakeAssociations())
        store.save(probe)
        store.save(other)
        val repaired = probe.copy(address = probe.address.lowercase(), associationId = 3)

        store.save(repaired)

        assertEquals(listOf(repaired, other), store.probes.first())
    }

    @Test
    fun `a later version's fields and address types are skipped`() = runTest {
        val json = """
            {"probes":[{"driver_key":"thermomix-sensor","address":"${madeUpAddress(1)}",
            "address_type":"anonymous","colour":"aubergine"}],"version":2}
        """
        assertEquals(SavedProbes(listOf(SavedProbe(THERMOMIX, madeUpAddress(1)))), read(json))
    }

    @Test
    fun `saved probes survive a write and a read`() = runTest {
        val saved = SavedProbes(listOf(probe, other.copy(lastSeenMillis = 42)))
        val output = ByteArrayOutputStream()
        SavedProbesSerializer.writeTo(saved, output)
        assertEquals(saved, read(output.toString(Charsets.UTF_8)))
    }

    @Test
    fun `an unreadable file is reported as corrupt`() = runTest {
        assertFailsWith<CorruptionException> { read("{\"probes\":") }
    }

    private fun dataStore(scope: CoroutineScope, file: File = File(folder.root, "probes.json")): DataStore<SavedProbes> =
        DataStoreFactory.create(SavedProbesSerializer, scope = scope, produceFile = { file })

    private suspend fun read(json: String): SavedProbes =
        SavedProbesSerializer.readFrom(ByteArrayInputStream(json.encodeToByteArray()))
}

/** The system's associations, in memory. */
private class FakeAssociations(vararg associations: Association) : Associations {
    private val associations = associations.toMutableList()
    val released = mutableListOf<SavedProbe>()

    override suspend fun current(): List<Association> = associations.toList()

    override suspend fun release(probe: SavedProbe) {
        released += probe
        associations.removeAll { addressKey(it.address) == addressKey(probe.address) }
    }

    fun removeAll() = associations.clear()
}
