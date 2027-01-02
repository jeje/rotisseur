// The probes saved through a gateway and the file that keeps them, apart from the probes paired
// over Bluetooth (gateway-pairing › Gateway probe saved).
package org.rotisseur.pairing

import androidx.datastore.core.CorruptionException
import androidx.datastore.core.Serializer
import java.io.InputStream
import java.io.OutputStream
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.Json

/**
 * A probe followed through a gateway.
 *
 * @property driverKey The driver that reads the probe, such as `thermomix-sensor`.
 * @property device The name of the gateway's sub-device that publishes the probe; null for the
 *   gateway's own device.
 * @property address Where the gateway answered last.
 * @property announcedName The name the gateway announces itself under on the local network, by which
 *   the app finds it again at another address; null for a gateway whose address was typed.
 * @property gatewayName The gateway's name as a person reads it.
 * @property passwordProtected Whether the gateway asked for a password. When none can be read any
 *   more, the app asks for it before connecting.
 * @property lastFollowedMillis When the app last heard the probe through the gateway, in Unix
 *   milliseconds; null before the first time.
 */
@Serializable
data class SavedGatewayProbe(
    @SerialName("driver_key") val driverKey: String,
    @SerialName("device") val device: String? = null,
    @SerialName("address")
    @Serializable(with = GatewayAddressSerializer::class)
    val address: GatewayAddress,
    @SerialName("announced_name") val announcedName: String? = null,
    @SerialName("gateway_name") val gatewayName: String,
    @SerialName("password_protected") val passwordProtected: Boolean = false,
    @SerialName("last_followed_ms") val lastFollowedMillis: Long? = null,
) {
    /**
     * What tells this probe's gateway from the others: the name it announces, which its address can
     * change under, else its address.
     */
    val gateway: String
        get() = gatewayKey(announcedName, address)

    /**
     * What tells this probe from every other one the app follows. No Bluetooth address reads like
     * it.
     */
    val key: String
        get() = "$GATEWAY_KEY_PREFIX$gateway/${device.orEmpty()}"

    /** The probe's name: its device's, else the gateway's. */
    val label: String
        get() = device ?: gatewayName

    /** Whether this probe is followed through the gateway [announcedName] names, or at [address]. */
    fun isOn(announcedName: String?, address: GatewayAddress): Boolean =
        if (this.announcedName != null && announcedName != null) {
            this.announcedName == announcedName
        } else {
            this.address == address
        }
}

/** Whether [key] is that of a probe followed through a gateway, rather than a Bluetooth address. */
fun isGatewayProbeKey(key: String): Boolean = key.startsWith(GATEWAY_KEY_PREFIX)

private const val GATEWAY_KEY_PREFIX = "gateway:"

/** What tells a gateway from the others: [announcedName] when it has one, else its [address]. */
internal fun gatewayKey(announcedName: String?, address: GatewayAddress): String =
    announcedName ?: address.toString()

/** The saved gateway probes, in the order the person chose them. */
@Serializable
data class SavedGatewayProbes(
    @SerialName("probes") val probes: List<SavedGatewayProbe> = emptyList(),
)

/** Keeps an address as the text a person would type. */
internal object GatewayAddressSerializer : KSerializer<GatewayAddress> {
    override val descriptor: SerialDescriptor =
        PrimitiveSerialDescriptor("org.rotisseur.pairing.GatewayAddress", PrimitiveKind.STRING)

    override fun serialize(encoder: Encoder, value: GatewayAddress) = encoder.encodeString(value.toString())

    override fun deserialize(decoder: Decoder): GatewayAddress =
        GatewayAddress.parse(decoder.decodeString()) ?: throw SerializationException("no gateway address")
}

/** Reads and writes [SavedGatewayProbes] as JSON, skipping what a later version added. */
object SavedGatewayProbesSerializer : Serializer<SavedGatewayProbes> {
    private val json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
    }

    override val defaultValue: SavedGatewayProbes = SavedGatewayProbes()

    override suspend fun readFrom(input: InputStream): SavedGatewayProbes =
        try {
            json.decodeFromString(input.readBytes().decodeToString())
        } catch (error: SerializationException) {
            throw CorruptionException("Saved gateway probes unreadable", error)
        }

    override suspend fun writeTo(t: SavedGatewayProbes, output: OutputStream) =
        output.write(json.encodeToString(t).encodeToByteArray())
}
