// The probe fixtures as the app's scan sees them, made-up addresses, and the system's associations.
package org.rotisseur.pairing

import java.io.File
import java.util.UUID
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import uniffi.rotisseur_uniffi.Advertisement
import uniffi.rotisseur_uniffi.ManufacturerData

/** A passive scan receives the advertising packet alone; an active one, the scan response too. */
enum class ScanMode { PASSIVE, ACTIVE }

/**
 * The advertisement recorded in [path], under `probes/`, as a scan in [mode] sees it: the name
 * from the packet that holds one, the services and manufacturer data of both packets.
 */
fun recordedAdvertisement(path: String, mode: ScanMode): Advertisement {
    val probes = checkNotNull(System.getProperty("rotisseur.probes")) {
        "rotisseur.probes is not set: run the tests through Gradle"
    }
    val fixture = Json.parseToJsonElement(File(probes, path).readText()).jsonObject
    val packets = listOfNotNull(
        fixture.getValue("advertising").jsonObject,
        fixture["scan_response"]?.jsonObject?.takeIf { mode == ScanMode.ACTIVE },
    )
    val names = packets.mapNotNull { it["name"]?.jsonPrimitive?.content }
    check(names.size <= 1) { "$path: a name in both packets" }
    return Advertisement(
        localName = names.singleOrNull(),
        serviceUuids = packets.flatMap { serviceUuids(it) },
        manufacturerData = packets.flatMap { manufacturerData(it) },
    )
}

private fun serviceUuids(packet: JsonObject): List<UUID> =
    packet["service_uuids"]?.jsonArray.orEmpty().map { UUID.fromString(it.jsonPrimitive.content) }

private fun manufacturerData(packet: JsonObject): List<ManufacturerData> =
    packet["manufacturer_data"]?.jsonObject.orEmpty().map { (company, data) ->
        ManufacturerData(
            companyId = company.removePrefix("0x").toUShort(16),
            data = data.jsonPrimitive.content.chunked(2).map { it.toInt(16).toByte() }.toByteArray(),
        )
    }

/** The charger's recorded advertisement. */
const val CHARGER = "thermomix-sensor/fixtures/advertisement-charger.json"

/** A synthetic advertisement of an unrelated device. */
const val UNRELATED = "thermomix-sensor/fixtures/advertisement-unrelated.json"

/** The Thermomix Sensor driver's key. */
const val THERMOMIX = "thermomix-sensor"

/** A made-up address, from the range RFC 7042 reserves for documentation. */
fun madeUpAddress(n: Int): String = "00:00:5E:00:53:%02X".format(n)

/** The system's associations, in memory. */
class FakeAssociations(vararg associations: Association) : Associations {
    private val associations = associations.toMutableList()
    val released = mutableListOf<Association>()

    override suspend fun current(): List<Association> = associations.toList()

    override suspend fun release(association: Association) {
        released += association
        associations.remove(association)
    }

    fun add(association: Association) {
        associations += association
    }

    fun removeAll() = associations.clear()
}
