// The drivers' discovery filters as the app's scan filters: one filter per rule, holding that
// rule's name and service, the filters combined by OR (`probe-pairing` › Supported probes only).
package org.rotisseur.pairing

import java.util.UUID
import uniffi.rotisseur_uniffi.DiscoveryCondition
import uniffi.rotisseur_uniffi.DiscoveryRule
import uniffi.rotisseur_uniffi.DriverInfo

/**
 * One scan filter, without Android: a device passes when it advertises exactly [name] and
 * [serviceUuid], each one only when it is set. The app builds a `ScanFilter` from it.
 */
data class ScanFilterSpec(val name: String?, val serviceUuid: UUID?)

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
