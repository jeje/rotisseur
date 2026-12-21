package org.rotisseur

import android.bluetooth.BluetoothManager
import android.companion.CompanionDeviceManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.rotisseur.pairing.FirstScreen
import org.rotisseur.pairing.SavedProbeStore
import org.rotisseur.pairing.WizardOrigin
import org.rotisseur.pairing.firstScreenAtStart
import org.rotisseur.system.CompanionAssociations
import org.rotisseur.system.PermissionRefusals
import org.rotisseur.system.savedProbes
import org.rotisseur.ui.probes.LicenceScreen
import org.rotisseur.ui.probes.OpenSourceLicence
import org.rotisseur.ui.probes.SettingsScreen
import org.rotisseur.ui.probes.THEME_LICENCES
import org.rotisseur.ui.theme.RotisseurTheme
import uniffi.rotisseur_uniffi.claimant
import uniffi.rotisseur_uniffi.drivers

/**
 * What the app shows: the saved probes, the wizard, opened at start or by "Pair a probe", or
 * Settings and one of its licences.
 */
private enum class AppScreen { PROBES, FIRST_LAUNCH, PAIR_A_PROBE, SETTINGS, LICENCE }

/**
 * The open-source licences Settings lists: the theme's. The core's crates, once the build ships
 * their licences, join this list.
 */
private val LICENCES: List<OpenSourceLicence> = THEME_LICENCES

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
        val version = versionName()
        setContent {
            RotisseurTheme {
                Surface(Modifier.fillMaxSize()) {
                    // Null until the saved probes are read, and kept across a configuration change.
                    var screen by rememberSaveable { mutableStateOf<AppScreen?>(null) }
                    // The licence open in Settings, by its asset.
                    var licencePath by rememberSaveable { mutableStateOf<String?>(null) }
                    LaunchedEffect(Unit) {
                        // Forgets the probes whose association went outside the app, every start.
                        val first = store.firstScreenAtStart()
                        if (screen == null) {
                            screen = if (first == FirstScreen.WIZARD) AppScreen.FIRST_LAUNCH else AppScreen.PROBES
                        }
                    }
                    when (val shown = screen) {
                        null -> Unit
                        AppScreen.PROBES -> SavedProbesList(
                            store = store,
                            drivers = drivers,
                            bluetooth = bluetooth,
                            refusals = refusals,
                            showsRationale = ::shouldShowRequestPermissionRationale,
                            onPair = { screen = AppScreen.PAIR_A_PROBE },
                            onSettings = { screen = AppScreen.SETTINGS },
                        )
                        AppScreen.SETTINGS -> {
                            BackHandler { screen = AppScreen.PROBES }
                            SettingsScreen(
                                version = version,
                                licences = LICENCES,
                                onLicence = { licence ->
                                    licencePath = licence.assetPath
                                    screen = AppScreen.LICENCE
                                },
                                onBack = { screen = AppScreen.PROBES },
                            )
                        }
                        AppScreen.LICENCE -> {
                            val licence = LICENCES.firstOrNull { it.assetPath == licencePath }
                            val back = { screen = AppScreen.SETTINGS }
                            BackHandler(onBack = back)
                            if (licence == null) {
                                LaunchedEffect(Unit) { back() }
                            } else {
                                LicenceText(licence, onBack = back)
                            }
                        }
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

/** [licence]'s text, read from the app's assets, under the work's name. */
@Composable
private fun LicenceText(licence: OpenSourceLicence, onBack: () -> Unit) {
    val context = LocalContext.current
    val text by produceState("", licence.assetPath) {
        value = withContext(Dispatchers.IO) {
            context.assets.open(licence.assetPath).bufferedReader().use { it.readText() }
        }
    }
    LicenceScreen(licence.name, text, onBack)
}

/** The app's version as its build names it, then its build number: "0.1.0 (12)". */
private fun Context.versionName(): String {
    val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        packageManager.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(0))
    } else {
        @Suppress("DEPRECATION")
        packageManager.getPackageInfo(packageName, 0)
    }
    return "${info.versionName.orEmpty()} (${info.longVersionCode})"
}
