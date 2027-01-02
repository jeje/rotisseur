package org.rotisseur

import android.bluetooth.BluetoothManager
import android.companion.CompanionDeviceManager
import android.content.Context
import android.content.Intent
import android.net.Uri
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
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import org.rotisseur.cook.MonitorService
import org.rotisseur.cook.MonitoredCook
import org.rotisseur.cook.MonitoredProbe
import org.rotisseur.pairing.FirstScreen
import org.rotisseur.pairing.SavedProbeStore
import org.rotisseur.pairing.WizardOrigin
import org.rotisseur.pairing.firstScreenAtStart
import org.rotisseur.system.CompanionAssociations
import org.rotisseur.system.MonitorAutomatically
import org.rotisseur.system.MonitoredProbesFile
import org.rotisseur.system.PermissionRefusals
import org.rotisseur.system.gatewayProbeStore
import org.rotisseur.system.observeProbes
import org.rotisseur.system.savedProbes
import org.rotisseur.ui.probes.HTTP_LICENCES
import org.rotisseur.ui.probes.LicenceScreen
import org.rotisseur.ui.probes.OpenSourceLicence
import org.rotisseur.ui.probes.SettingsScreen
import org.rotisseur.ui.probes.THEME_LICENCES
import org.rotisseur.ui.probes.coreCratesLicence
import org.rotisseur.ui.probes.playServicesLicence
import org.rotisseur.ui.theme.RotisseurTheme
import uniffi.rotisseur_uniffi.claimant
import uniffi.rotisseur_uniffi.drivers

/**
 * What the app shows: the saved probes, the wizard, opened at start or by "Pair a probe", the
 * gateway's own, opened by "Follow through a gateway", what a saved gateway probe still asks before
 * it is followed, a monitored probe's cook screen, or Settings and one of its licences.
 */
private enum class AppScreen { PROBES, FIRST_LAUNCH, PAIR_A_PROBE, GATEWAY, GATEWAY_PROBE, SETTINGS, LICENCE, COOK }

/**
 * The open-source licences Settings lists: the theme's, the HTTP libraries', then the core's
 * crates and the components inside Google Play services, whose texts the build gathers into the
 * app's assets (docs/RELEASE.md).
 */
@Composable
internal fun licences(): List<OpenSourceLicence> =
    THEME_LICENCES + HTTP_LICENCES + coreCratesLicence() + playServicesLicence()

/** The app: the first-run wizard, then the saved probes, over the core's drivers. */
class MainActivity : ComponentActivity() {
    /** The probe whose cook screen a notification asked for, by its address, until shown. */
    private var openedCook by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Before the first screen draws, which would otherwise end the logo's lighting.
        leaveSplashOnceLogoLit()
        // Not again once recreated: the screen shown since was kept.
        if (savedInstanceState == null) openedCook = intent.cookAddress()
        enableEdgeToEdge()
        val drivers = drivers()
        val manager = getSystemService(CompanionDeviceManager::class.java)
        val bluetooth = checkNotNull(getSystemService(BluetoothManager::class.java).adapter) {
            "The manifest requires Bluetooth LE"
        }
        val store = SavedProbeStore(savedProbes, CompanionAssociations(manager))
        val gatewayStore = gatewayProbeStore()
        val refusals = PermissionRefusals(this)
        val monitorAutomatically = MonitorAutomatically(this)
        val version = versionName()
        setContent {
            RotisseurTheme {
                Surface(Modifier.fillMaxSize()) {
                    // Null until the saved probes are read, and kept across a configuration change.
                    var screen by rememberSaveable { mutableStateOf<AppScreen?>(null) }
                    // The licence open in Settings, by its asset.
                    var licencePath by rememberSaveable { mutableStateOf<String?>(null) }
                    // The probe whose cook screen shows, by its address.
                    var cookAddress by rememberSaveable { mutableStateOf<String?>(null) }
                    // Where the gateway's wizard was opened from, which Back returns to.
                    var gatewayFrom by rememberSaveable { mutableStateOf(AppScreen.PROBES) }
                    // The gateway probe being opened, by its key.
                    var gatewayProbe by rememberSaveable { mutableStateOf<String?>(null) }
                    // Whether its cook screen sent there, for a password the gateway no longer accepts.
                    var passwordRefused by rememberSaveable { mutableStateOf(false) }
                    // Settings' "Follow automatically", as saved.
                    var monitorsAutomatically by remember { mutableStateOf(monitorAutomatically.on) }
                    LaunchedEffect(Unit) {
                        // Forgets the probes whose association went outside the app, every start.
                        val throughGateways = gatewayStore.probes.first()
                        val first = store.firstScreenAtStart(throughGateways)
                        // Nor are they monitored any more, as a probe forgotten from the list.
                        val saved = store.probes.first().map { it.address } + throughGateways.map { it.key }
                        MonitoredProbesFile(this@MainActivity).read().map { it.probe.address }
                            .filter { it !in saved }
                            .forEach { MonitorService.forgotten(this@MainActivity, it) }
                        if (screen == null) {
                            screen = if (first == FirstScreen.WIZARD) AppScreen.FIRST_LAUNCH else AppScreen.PROBES
                        }
                    }
                    // A touch on a cook's notification opens its cook screen, over any other; a probe
                    // no longer monitored leaves it for the list, as the cook screen does.
                    openedCook?.let { address ->
                        LaunchedEffect(address) {
                            cookAddress = address
                            screen = AppScreen.COOK
                            openedCook = null
                        }
                    }
                    // Every time the list shows, after a pairing too: Android watches every probe
                    // paired, so that monitoring starts when one is taken out of its charger.
                    if (screen == AppScreen.PROBES) LaunchedEffect(Unit) { manager.observeProbes() }
                    fun follow(probe: MonitoredProbe) {
                        if (MonitorService.monitor(this@MainActivity, probe)) {
                            cookAddress = probe.address
                            screen = AppScreen.COOK
                        } else {
                            screen = AppScreen.PROBES
                        }
                    }
                    when (val shown = screen) {
                        null -> Unit
                        AppScreen.PROBES -> SavedProbesList(
                            store = store,
                            gatewayStore = gatewayStore,
                            drivers = drivers,
                            bluetooth = bluetooth,
                            refusals = refusals,
                            showsRationale = ::shouldShowRequestPermissionRationale,
                            onPair = { screen = AppScreen.PAIR_A_PROBE },
                            onGateway = {
                                gatewayFrom = AppScreen.PROBES
                                screen = AppScreen.GATEWAY
                            },
                            onOpen = { row ->
                                if (row.gateway != null && row.cook == null) {
                                    gatewayProbe = row.address
                                    passwordRefused = false
                                    screen = AppScreen.GATEWAY_PROBE
                                } else {
                                    follow(MonitoredProbe(row.address, row.label, row.driverKey))
                                }
                            },
                            onSettings = { screen = AppScreen.SETTINGS },
                        )
                        AppScreen.COOK -> {
                            val leave = { screen = AppScreen.PROBES }
                            BackHandler(onBack = leave)
                            val address = cookAddress
                            if (address == null) {
                                LaunchedEffect(Unit) { leave() }
                            } else {
                                MonitoredCook(
                                    address = address,
                                    bluetooth = bluetooth,
                                    onTypePassword = {
                                        gatewayProbe = address
                                        passwordRefused = true
                                        screen = AppScreen.GATEWAY_PROBE
                                    },
                                    onLeave = leave,
                                )
                            }
                        }
                        AppScreen.SETTINGS -> {
                            BackHandler { screen = AppScreen.PROBES }
                            SettingsScreen(
                                monitorAutomatically = monitorsAutomatically,
                                onMonitorAutomatically = {
                                    monitorAutomatically.on = it
                                    monitorsAutomatically = it
                                },
                                version = version,
                                licences = licences(),
                                onLicence = { licence ->
                                    licencePath = licence.assetPath
                                    screen = AppScreen.LICENCE
                                },
                                onBack = { screen = AppScreen.PROBES },
                            )
                        }
                        AppScreen.LICENCE -> {
                            val licence = licences().firstOrNull { it.assetPath == licencePath }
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
                            onGateway = {
                                gatewayFrom = AppScreen.FIRST_LAUNCH
                                screen = AppScreen.GATEWAY
                            },
                            onLeave = { if (shown == AppScreen.FIRST_LAUNCH) finish() else screen = AppScreen.PROBES },
                            onDone = { screen = AppScreen.PROBES },
                        )
                        AppScreen.GATEWAY -> GatewayWizard(
                            store = gatewayStore,
                            drivers = drivers,
                            refusals = refusals,
                            showsRationale = ::shouldShowRequestPermissionRationale,
                            onLeave = { screen = gatewayFrom },
                            onDone = { screen = AppScreen.PROBES },
                        )
                        AppScreen.GATEWAY_PROBE -> {
                            val saved by gatewayStore.probes.collectAsStateWithLifecycle(null)
                            val probe = saved?.firstOrNull { it.key == gatewayProbe }
                            if (probe != null) {
                                GatewayProbeOpening(
                                    probe = probe,
                                    refused = passwordRefused,
                                    store = gatewayStore,
                                    refusals = refusals,
                                    showsRationale = ::shouldShowRequestPermissionRationale,
                                    onLeave = { screen = if (passwordRefused) AppScreen.COOK else AppScreen.PROBES },
                                    onReady = { follow(MonitoredProbe(probe.key, probe.label, probe.driverKey)) },
                                )
                            } else if (saved != null) {
                                LaunchedEffect(Unit) { screen = AppScreen.PROBES }
                            }
                        }
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        intent.cookAddress()?.let { openedCook = it }
    }

    companion object {
        private const val EXTRA_COOK = "org.rotisseur.extra.COOK"

        /** The scheme of the data that tells one probe's cook screen from another's. */
        private const val COOK_SCHEME = "rotisseur-cook"

        /**
         * Opens the cook screen of the probe at [address], from a notification: in the app's task,
         * on top of what it showed. The address is also the intent's data, which keeps each probe's
         * pending intent apart.
         */
        fun cookScreen(context: Context, address: String): Intent = Intent(context, MainActivity::class.java)
            .setData(Uri.fromParts(COOK_SCHEME, address, null))
            .putExtra(EXTRA_COOK, address)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)

        /**
         * The probe whose cook screen [cookScreen] asked for, if this intent is one. Not when the
         * app is relaunched from Recents, which hands back the task's first intent, perhaps a
         * notification's touched long ago, for a cook since ended.
         */
        fun Intent.cookAddress(): String? =
            if (flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) null else getStringExtra(EXTRA_COOK)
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
