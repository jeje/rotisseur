// The passwords of the gateways, kept encrypted under a key that never leaves the phone
// (gateway-pairing › Password kept encrypted).
package org.rotisseur.pairing

import androidx.datastore.core.CorruptionException
import androidx.datastore.core.DataStore
import androidx.datastore.core.Serializer
import java.io.InputStream
import java.io.OutputStream
import kotlin.io.encoding.Base64
import kotlinx.coroutines.flow.first
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

/** Encrypts under a key that no one can read out of the phone, behind an interface. */
interface PasswordCipher {
    /** [clear] encrypted, each time differently; null when the key cannot be used. */
    fun seal(clear: ByteArray): ByteArray?

    /** What [seal] encrypted as [sealed]; null when the key is gone or [sealed] was altered. */
    fun open(sealed: ByteArray): ByteArray?
}

/** The sealed user name and password of each gateway, in Base64, by what tells the gateway. */
@Serializable
data class SealedPasswords(
    @SerialName("gateways") val gateways: Map<String, String> = emptyMap(),
)

/** Reads and writes [SealedPasswords] as JSON. */
object SealedPasswordsSerializer : Serializer<SealedPasswords> {
    private val json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
    }

    override val defaultValue: SealedPasswords = SealedPasswords()

    override suspend fun readFrom(input: InputStream): SealedPasswords =
        try {
            json.decodeFromString(input.readBytes().decodeToString())
        } catch (error: SerializationException) {
            throw CorruptionException("Gateway passwords unreadable", error)
        }

    override suspend fun writeTo(t: SealedPasswords, output: OutputStream) =
        output.write(json.encodeToString(t).encodeToByteArray())
}

/** The passwords of the gateways, one entry each, encrypted by [cipher] in [dataStore]. */
class GatewayPasswords(
    private val dataStore: DataStore<SealedPasswords>,
    private val cipher: PasswordCipher,
) {
    /** The user name and password of [gateway]; null without one, or when it cannot be read. */
    suspend fun of(gateway: String): GatewayCredentials? {
        val sealed = dataStore.data.first().gateways[gateway] ?: return null
        return try {
            val clear = cipher.open(Base64.decode(sealed)) ?: return null
            Json.decodeFromString<ClearCredentials>(clear.decodeToString()).let { GatewayCredentials(it.user, it.password) }
        } catch (_: IllegalArgumentException) {
            // Neither Base64 nor what the app once sealed: the person types the password again.
            null
        }
    }

    /** Keeps [credentials] for [gateway], in place of the former ones; null erases them. */
    suspend fun keep(gateway: String, credentials: GatewayCredentials?) {
        val sealed = credentials
            ?.let { cipher.seal(Json.encodeToString(ClearCredentials(it.user, it.password)).encodeToByteArray()) }
            ?.let(Base64::encode)
        dataStore.updateData { saved ->
            saved.copy(gateways = if (sealed == null) saved.gateways - gateway else saved.gateways + (gateway to sealed))
        }
    }

    /** Erases the password of every gateway but [gateways]. */
    suspend fun keepOnly(gateways: Set<String>) {
        dataStore.updateData { saved -> saved.copy(gateways = saved.gateways.filterKeys { it in gateways }) }
    }
}

/** What [PasswordCipher] encrypts: never written as it stands. */
@Serializable
private class ClearCredentials(
    @SerialName("user") val user: String,
    @SerialName("password") val password: String,
)
