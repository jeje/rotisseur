package org.rotisseur

import android.bluetooth.BluetoothManager
import android.companion.CompanionDeviceManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import org.rotisseur.pairing.FirstScreen
import org.rotisseur.pairing.SavedProbeStore
import org.rotisseur.pairing.WizardOrigin
import org.rotisseur.pairing.firstScreenAtStart
import org.rotisseur.system.CompanionAssociations
import org.rotisseur.system.PermissionRefusals
import org.rotisseur.system.savedProbes
import org.rotisseur.ui.theme.RotisseurTheme
import uniffi.rotisseur_uniffi.claimant
import uniffi.rotisseur_uniffi.drivers

/** What the app shows: the saved probes, or the wizard, opened at start or by "Pair a probe". */
private enum class AppScreen { PROBES, FIRST_LAUNCH, PAIR_A_PROBE }

/** The app: the first-run wizard, then the saved probes, over the core's drivers. */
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
                    // Null until the saved probes are read, and kept across a configuration change.
                    var screen by rememberSaveable { mutableStateOf<AppScreen?>(null) }
                    LaunchedEffect(Unit) {
                        // Forgets the probes whose association went outside the app, every start.
                        val first = store.firstScreenAtStart()
                        if (screen == null) {
                            screen = if (first == FirstScreen.WIZARD) AppScreen.FIRST_LAUNCH else AppScreen.PROBES
                        }
                    }
                    when (val shown = screen) {
                        null -> Unit
                        AppScreen.PROBES -> ProbesScreen(store, onPair = { screen = AppScreen.PAIR_A_PROBE })
                        AppScreen.FIRST_LAUNCH, AppScreen.PAIR_A_PROBE -> PairingWizard(
                            origin = if (shown == AppScreen.FIRST_LAUNCH) WizardOrigin.FIRST_LAUNCH else WizardOrigin.PAIR_A_PROBE,
                            drivers = drivers,
                            claimant = ::claimant,
                            store = store,
                            refusals = refusals,
                            manager = manager,
                            bluetooth = bluetooth,
                            showsRationale = ::shouldShowRequestPermissionRationale,
                            onLeave = { if (shown == AppScreen.FIRST_LAUNCH) finish() else screen = AppScreen.PROBES },
                            onDone = { screen = AppScreen.PROBES },
                        )
                    }
                }
            }
        }
    }
}
