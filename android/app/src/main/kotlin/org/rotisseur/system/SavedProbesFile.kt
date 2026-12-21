// The saved probes' file, in the app's private storage (`probe-pairing` › Saved probes).
package org.rotisseur.system

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.dataStore
import org.rotisseur.pairing.SavedProbes
import org.rotisseur.pairing.SavedProbesSerializer

/**
 * The saved probes. The file name never changes, or an update would lose them. A file that cannot
 * be read starts over empty: the clean-up at start cannot see the associations it held.
 */
val Context.savedProbes: DataStore<SavedProbes> by dataStore(
    fileName = "saved-probes.json",
    serializer = SavedProbesSerializer,
    corruptionHandler = ReplaceFileCorruptionHandler { SavedProbes() },
)
