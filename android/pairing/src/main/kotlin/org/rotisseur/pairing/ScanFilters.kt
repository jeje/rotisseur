// The drivers' discovery filters as the app's scan filters: one filter per rule, holding that
// rule's name and service, the filters combined by OR (`probe-pairing` › Supported probes only).
package org.rotisseur.pairing

import java.util.UUID
import uniffi.rotisseur_uniffi.DiscoveryCondition
import uniffi.rotisseur_uniffi.DiscoveryRule
import uniffi.rotisseur_uniffi.DriverInfo
import uniffi.rotisseur_uniffi.GattOperation

/**
 * One scan filter, without Android: a device passes when it advertises exactly [name] and
 * [serviceUuid], each one only when it is set. The app builds a `ScanFilter` from it.
 */
data class ScanFilterSpec(val name: String?, val serviceUuid: UUID?)

/**
 * The drivers the app offers: those whose connection script writes nothing. The app carries out
 * no write yet (`add-driver-writes` › 2.2), so a probe whose driver writes a login, the TP904,
 * stays out of its scan until the app can follow it (`add-thermopro-tp904-driver` › 5.5).
 */
fun appDrivers(drivers: List<DriverInfo>): List<DriverInfo> =
    drivers.filter { driver -> driver.connectionScript.none { it is GattOperation.Write } }

/**
 * The scan filters of [drivers]: one per rule of their discovery filters, in the core's order.
 * A scanner passes a device that any of them passes.
 */
fun scanFilters(drivers: List<DriverInfo>): List<ScanFilterSpec> =
    drivers.flatMap { driver ->
        driver.discoveryFilter.rules.map { rule -> scanFilter(driver.key, rule) }
    }

private fun scanFilter(key: String, rule: DiscoveryRule): ScanFilterSpec {
    var name: String? = null
    var service: UUID? = null
    // Exhaustive: a new kind of condition stops the build until a scan filter can hold it.
    for (condition in rule.conditions) {
        when (condition) {
            is DiscoveryCondition.LocalName -> {
                require(name == null) { "$key: a rule with two names" }
                name = condition.name
            }
            is DiscoveryCondition.Service -> {
                require(service == null) { "$key: a rule with two services" }
                service = condition.uuid
            }
        }
    }
    // A filter without a condition would let every device through.
    require(name != null || service != null) { "$key: a rule without a condition" }
    return ScanFilterSpec(name, service)
}
