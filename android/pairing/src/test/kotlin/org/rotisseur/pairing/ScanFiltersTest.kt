// `probe-pairing` › Supported probes only › Scan filters from the discovery filters.
package org.rotisseur.pairing

import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import uniffi.rotisseur_uniffi.DiscoveryCondition
import uniffi.rotisseur_uniffi.DiscoveryFilter
import uniffi.rotisseur_uniffi.DiscoveryRule
import uniffi.rotisseur_uniffi.DriverInfo
import uniffi.rotisseur_uniffi.drivers

/** The service the charger advertises (docs/PROTOCOL.md § 2). */
private val CHARGER_SERVICE: UUID = UUID.fromString("89145240-0c04-4713-96a4-0c88f15d6120")

private val SERVICE_A: UUID = UUID.fromString("00000000-0000-4000-8000-00000000000a")
private val SERVICE_B: UUID = UUID.fromString("00000000-0000-4000-8000-00000000000b")

class ScanFiltersTest {
    @Test
    fun `one scan filter per rule of the registered drivers`() {
        val drivers = drivers()
        assertEquals(drivers.sumOf { it.discoveryFilter.rules.size }, scanFilters(drivers).size)
        val thermomix = drivers.filter { it.key == "thermomix-sensor" }
        assertEquals(
            listOf(ScanFilterSpec(name = null, serviceUuid = CHARGER_SERVICE)),
            scanFilters(thermomix),
        )
    }

    @Test
    fun `the app offers only the drivers that write nothing`() {
        val offered = appDrivers(drivers()).map { it.key }
        assertTrue("thermomix-sensor" in offered, "the Sensor is offered: $offered")
        assertFalse("thermopro-tp904" in offered, "the TP904 writes its login: $offered")
    }

    @Test
    fun `each filter requires exactly its rule's name and service`() {
        val drivers = listOf(
            driver(
                "named-and-served",
                rule(DiscoveryCondition.LocalName("Probe A"), DiscoveryCondition.Service(SERVICE_A)),
                rule(DiscoveryCondition.LocalName("Probe A2")),
            ),
            driver("served", rule(DiscoveryCondition.Service(SERVICE_B))),
        )
        assertEquals(
            listOf(
                ScanFilterSpec(name = "Probe A", serviceUuid = SERVICE_A),
                ScanFilterSpec(name = "Probe A2", serviceUuid = null),
                ScanFilterSpec(name = null, serviceUuid = SERVICE_B),
            ),
            scanFilters(drivers),
        )
    }

    @Test
    fun `a rule that one scan filter cannot hold is refused`() {
        val twoNames = driver(
            "two-names",
            rule(DiscoveryCondition.LocalName("A"), DiscoveryCondition.LocalName("B")),
        )
        val twoServices = driver(
            "two-services",
            rule(DiscoveryCondition.Service(SERVICE_A), DiscoveryCondition.Service(SERVICE_B)),
        )
        val empty = driver("empty", rule())
        for (driver in listOf(twoNames, twoServices, empty)) {
            assertFailsWith<IllegalArgumentException>(driver.key) { scanFilters(listOf(driver)) }
        }
    }
}

private fun rule(vararg conditions: DiscoveryCondition) = DiscoveryRule(conditions.toList())

private fun driver(key: String, vararg rules: DiscoveryRule) = DriverInfo(
    key = key,
    name = key,
    capabilities = emptyList(),
    discoveryFilter = DiscoveryFilter(rules.toList()),
    connectionScript = emptyList(),
)
