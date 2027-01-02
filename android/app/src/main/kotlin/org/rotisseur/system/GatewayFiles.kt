// The files of the probes followed through a gateway, in the app's private storage: `gateway-pairing` › Gateway probe
// saved and Password kept encrypted.
package org.rotisseur.system

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.dataStore
import org.rotisseur.pairing.GatewayPasswords
import org.rotisseur.pairing.GatewayProbeStore
import org.rotisseur.pairing.SavedGatewayProbes
import org.rotisseur.pairing.SavedGatewayProbesSerializer
import org.rotisseur.pairing.SealedPasswords
import org.rotisseur.pairing.SealedPasswordsSerializer

private val Context.savedGatewayProbes: DataStore<SavedGatewayProbes> by dataStore(
    fileName = "gateway-probes.json",
    serializer = SavedGatewayProbesSerializer,
    corruptionHandler = ReplaceFileCorruptionHandler { SavedGatewayProbes() },
)

/** Left out of backups, by this name, in `res/xml/data_extraction_rules.xml`: its key never leaves the phone. */
private val Context.sealedPasswords: DataStore<SealedPasswords> by dataStore(
    fileName = "gateway-passwords.json",
    serializer = SealedPasswordsSerializer,
    corruptionHandler = ReplaceFileCorruptionHandler { SealedPasswords() },
)

/** The probes saved through a gateway, with their gateways' passwords. */
fun Context.gatewayProbeStore() =
    GatewayProbeStore(savedGatewayProbes, GatewayPasswords(sealedPasswords, KeystoreCipher))
