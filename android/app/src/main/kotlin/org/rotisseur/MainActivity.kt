package org.rotisseur

import android.bluetooth.BluetoothManager
import android.companion.CompanionDeviceManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import org.rotisseur.pairing.SavedProbeStore
import org.rotisseur.system.CompanionAssociations
import org.rotisseur.system.PermissionRefusals
import org.rotisseur.system.savedProbes
import org.rotisseur.ui.theme.RotisseurTheme
import uniffi.rotisseur_uniffi.claimant
import uniffi.rotisseur_uniffi.drivers

/** The app: for now, the temporary pairing screen over the core's drivers. */
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val drivers = drivers()
        val manager = getSystemService(CompanionDeviceManager::class.java)
        val bluetooth = checkNotNull(getSystemService(BluetoothManager::class.java).adapter) {
            "The manifest requires Bluetooth LE"
        }
        val store = SavedProbeStore(savedProbes, CompanionAssociations(manager))
        val refusals = PermissionRefusals(this)
        setContent {
            RotisseurTheme {
                Surface(Modifier.fillMaxSize()) {
                    PairingScreen(
                        drivers = drivers,
                        claimant = ::claimant,
                        store = store,
                        refusals = refusals,
                        manager = manager,
                        bluetooth = bluetooth,
                        showsRationale = ::shouldShowRequestPermissionRationale,
                    )
                }
            }
        }
    }
}
