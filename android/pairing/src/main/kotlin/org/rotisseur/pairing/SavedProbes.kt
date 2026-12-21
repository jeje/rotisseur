// The saved probes, as the DataStore file holds them (`probe-pairing` › Saved probes). The JSON
// names are fixed here, apart from the Kotlin names: a probe saved by one version of the app is
// read by the next.
package org.rotisseur.pairing

import androidx.datastore.core.CorruptionException
import androidx.datastore.core.Serializer
import java.io.InputStream
import java.io.OutputStream
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

/** A Bluetooth LE address type. */
@Serializable
enum class AddressType {
    @SerialName("public")
    PUBLIC,

    @SerialName("random")
    RANDOM,
}

/**
 * A saved probe. [addressType] is null when Android did not tell it, before API 35.
 * [associationId] is null on API 31 and 32, where Android knows an association by its address
 * alone. [lastSeenMillis] is the last time the app heard the probe, since the epoch.
 */
@Serializable
data class SavedProbe(
    @SerialName("driver_key") val driverKey: String,
    @SerialName("address") val address: String,
    @SerialName("address_type") val addressType: AddressType? = null,
    @SerialName("association_id") val associationId: Int? = null,
    @SerialName("last_seen_ms") val lastSeenMillis: Long? = null,
)

/** Every saved probe, in the order they were paired. */
@Serializable
data class SavedProbes(@SerialName("probes") val probes: List<SavedProbe> = emptyList())

/** Reads and writes [SavedProbes] as JSON, for DataStore. */
object SavedProbesSerializer : Serializer<SavedProbes> {
    // A later version may add fields or address types: this one skips what it does not know.
    private val json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
    }

    override val defaultValue: SavedProbes = SavedProbes()

    override suspend fun readFrom(input: InputStream): SavedProbes =
        try {
            json.decodeFromString(SavedProbes.serializer(), input.readBytes().decodeToString())
        } catch (error: SerializationException) {
            throw CorruptionException("Saved probes unreadable", error)
        }

    override suspend fun writeTo(t: SavedProbes, output: OutputStream) {
        output.write(json.encodeToString(SavedProbes.serializer(), t).encodeToByteArray())
    }
}
