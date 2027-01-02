// "Follow through a gateway" (`gateway-pairing`, docs/UX.md G1 to G4, D13 to D17): the screens of `:ui` over the
// states of `:pairing`, and what only Android does, the permission and the network's service discovery.
package org.rotisseur

import android.content.Context
import android.net.nsd.NsdManager
import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions
import androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.retain.RetainObserver
import androidx.compose.runtime.retain.retain
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.ui.NavDisplay
import java.io.IOException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.rotisseur.pairing.FoundGateway
import org.rotisseur.pairing.GATEWAY_SEARCH_TIMEOUT
import org.rotisseur.pairing.GatewayAddress
import org.rotisseur.pairing.GatewayClient
import org.rotisseur.pairing.GatewayCredentials
import org.rotisseur.pairing.GatewayProbeStore
import org.rotisseur.pairing.GatewaySearchPhase
import org.rotisseur.pairing.GatewaySetup
import org.rotisseur.pairing.NoProbe
import org.rotisseur.pairing.PermissionRoute
import org.rotisseur.pairing.SavedGatewayProbe
import org.rotisseur.pairing.StreamEnd
import org.rotisseur.pairing.choices
import org.rotisseur.pairing.needingAnAppUpdate
import org.rotisseur.pairing.noProbe
import org.rotisseur.system.NOTIFICATIONS
import org.rotisseur.system.NsdGatewayBrowser
import org.rotisseur.system.PermissionRefusals
import org.rotisseur.system.holds
import org.rotisseur.system.missingLocalNetwork
import org.rotisseur.ui.gateway.AddressProblem
import org.rotisseur.ui.gateway.GatewayAddressScreen
import org.rotisseur.ui.gateway.GatewayBasicAuthenticationScreen
import org.rotisseur.ui.gateway.GatewayPasswordScreen
import org.rotisseur.ui.gateway.GatewayProbeChoice
import org.rotisseur.ui.gateway.GatewayProbesScreen
import org.rotisseur.ui.gateway.GatewayRow
import org.rotisseur.ui.gateway.GatewaySearchScreen
import org.rotisseur.ui.gateway.GatewaySearchStatus
import org.rotisseur.ui.gateway.NoGatewayProbe
import uniffi.rotisseur_uniffi.DriverInfo

private const val TICK_MILLIS = 250L

/** The user name that the gateway's own instructions give to its web server. */
private const val GATEWAY_USER = "rotisseur"

private enum class GatewayStep { SEARCH, ADDRESS, GATEWAY }

/** Finds a gateway, or takes its address, and saves the probe chosen on it. */
@Composable
fun GatewayWizard(
    store: GatewayProbeStore,
    drivers: List<DriverInfo>,
    refusals: PermissionRefusals,
    showsRationale: (String) -> Boolean,
    onLeave: () -> Unit,
    onDone: () -> Unit,
) {
    val visit = rememberVisit()
    val setup = visit.setup
    val state by setup.state.collectAsStateWithLifecycle()
    val saved by store.probes.collectAsStateWithLifecycle(emptyList())
    val scope = rememberCoroutineScope()
    val address = rememberTextFieldState()
    var notAnAddress by rememberSaveable { mutableStateOf(false) }
    var stack by rememberSaveable(stateSaver = stepsSaver) { mutableStateOf(listOf(GatewayStep.SEARCH)) }
    val step = stack.last()
    val network = rememberLocalNetwork(refusals, showsRationale)
    val askForNotifications = rememberNotifications(refusals, showsRationale, onAnswered = onDone)

    // A rotation starts the search over; the gateway chosen stays.
    LifecycleStartEffect(step, network.granted) {
        if (step == GatewayStep.SEARCH) setup.show(network.granted)
        onStopOrDispose { setup.hide() }
    }
    var startedAt by remember(state.phase == GatewaySearchPhase.SEARCHING) {
        mutableLongStateOf(SystemClock.elapsedRealtime())
    }
    var now by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    LaunchedEffect(Unit) {
        while (isActive) {
            setup.tick()
            now = SystemClock.elapsedRealtime()
            delay(TICK_MILLIS)
        }
    }

    val chosen = state.chosen
    LaunchedEffect(step, chosen, network.refused) {
        when {
            network.refused -> stack = listOf(GatewayStep.SEARCH)
            // A gateway typed by its address waits on that screen until its gateway answers.
            step == GatewayStep.ADDRESS && chosen != null && chosen.answered && !chosen.failed ->
                stack = stack + GatewayStep.GATEWAY
            // What failed is said under the address, where the person can try again or correct it.
            step == GatewayStep.GATEWAY && chosen != null && chosen.failed -> {
                address.setTextAndPlaceCursorAtEnd(chosen.address.toString())
                stack = listOf(GatewayStep.SEARCH, GatewayStep.ADDRESS)
            }
            // The app was closed meanwhile: the steps were kept, the gateway was not.
            step == GatewayStep.GATEWAY && chosen == null -> stack = listOf(GatewayStep.SEARCH)
        }
    }

    fun connect(to: GatewayAddress, announcedName: String?, then: () -> Unit = {}) {
        scope.launch {
            val credentials = store.credentials(announcedName, to)
            visit.forgetTyped()
            setup.show(network.granted)
            setup.connect(to, announcedName, credentials)
            then()
        }
    }

    fun back() {
        setup.leave()
        if (stack.size == 1) onLeave() else stack = stack.dropLast(1)
    }

    // An entry keeps the content it was made with as long as the stack does not move: it reads the current one here.
    val screen by rememberUpdatedState<@Composable (GatewayStep) -> Unit> { shown ->
        when (shown) {
            GatewayStep.SEARCH -> GatewaySearchScreen(
                status = when {
                    network.refused -> GatewaySearchStatus.LocalNetworkRefused
                    state.phase == GatewaySearchPhase.SETTLED -> GatewaySearchStatus.Settled
                    else -> GatewaySearchStatus.Searching
                },
                gateways = state.gateways.map { GatewayRow(it.id, it.label, it.locked) },
                webServersOff = state.webServersOff,
                onChoose = { row ->
                    state.gateways.firstOrNull { it.id == row.id }?.let { found ->
                        connect(found.address, found.announcedName) {
                            if (stack.last() == GatewayStep.SEARCH) stack = stack + GatewayStep.GATEWAY
                        }
                    }
                },
                onTypeAddress = { if (stack.last() == GatewayStep.SEARCH) stack = stack + GatewayStep.ADDRESS },
                onOpenSettings = network.openSettings,
                onBack = { if (stack.last() == GatewayStep.SEARCH) back() },
                progress = ((now - startedAt).toFloat() / GATEWAY_SEARCH_TIMEOUT.inWholeMilliseconds)
                    .coerceIn(0f, 1f),
            )
            GatewayStep.ADDRESS -> GatewayAddressScreen(
                address = address,
                problem = if (notAnAddress) AddressProblem.NotAnAddress else chosen?.addressProblem(),
                connecting = chosen != null && chosen.end == null && !chosen.answered,
                onConnect = {
                    val typed = GatewayAddress.parse(address.text.toString())
                    notAnAddress = typed == null
                    // A listed gateway that failed fills in its address: tried again, it keeps its name.
                    val announcedName = chosen?.takeIf { it.address == typed }?.announcedName
                    if (typed != null) connect(typed, announcedName)
                },
                onBack = { if (stack.last() == GatewayStep.ADDRESS) back() },
            )
            GatewayStep.GATEWAY -> if (chosen != null) {
                ChosenGateway(
                    visit = visit,
                    chosen = chosen,
                    saved = saved,
                    drivers = drivers,
                    onChoose = { probe ->
                        scope.launch {
                            try {
                                withContext(NonCancellable) { store.save(chosen, probe) }
                                askForNotifications()
                            } catch (_: IOException) {
                                // The probe is not saved: the screen stays, to choose it again.
                            }
                        }
                    },
                    onBack = { if (stack.last() == GatewayStep.GATEWAY) back() },
                )
            }
        }
    }
    BackHandler(enabled = stack.size == 1) { back() }
    NavDisplay(
        backStack = stack,
        onBack = { back() },
        entryProvider = { shown -> NavEntry(shown) { screen(shown) } },
    )
}

/**
 * What a probe saved through a gateway needs before it is followed: the local network permission (D14), and the
 * gateway's password when the app can no longer read it, or when the gateway has just refused it ([refused], D16).
 */
@Composable
fun GatewayProbeOpening(
    probe: SavedGatewayProbe,
    refused: Boolean,
    store: GatewayProbeStore,
    refusals: PermissionRefusals,
    showsRationale: (String) -> Boolean,
    onLeave: () -> Unit,
    onReady: () -> Unit,
) {
    val visit = rememberVisit()
    val state by visit.setup.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val network = rememberLocalNetwork(refusals, showsRationale)
    var asksPassword by rememberSaveable { mutableStateOf(refused) }
    val chosen = state.chosen

    LaunchedEffect(network.granted) {
        if (network.granted && !asksPassword) {
            if (store.needsPassword(probe)) asksPassword = true else onReady()
        }
    }
    LaunchedEffect(chosen) {
        when {
            chosen == null -> Unit
            chosen.opened -> try {
                withContext(NonCancellable) { store.keepCredentials(probe, chosen.credentials) }
                onReady()
            } catch (_: IOException) {
                visit.setup.leave()
            }
            // A gateway out of reach says nothing about the password, which stays as it was: the cook screen takes
            // over, and asks again if need be.
            chosen.failed -> onReady()
        }
    }
    LaunchedEffect(Unit) {
        while (isActive) {
            visit.setup.tick()
            delay(TICK_MILLIS)
        }
    }
    BackHandler(onBack = onLeave)

    when {
        network.refused -> GatewaySearchScreen(
            status = GatewaySearchStatus.LocalNetworkRefused,
            gateways = emptyList(),
            webServersOff = emptyList(),
            onChoose = {},
            onTypeAddress = {},
            onOpenSettings = network.openSettings,
            onBack = onLeave,
        )
        network.granted && asksPassword -> {
            val connect = { credentials: GatewayCredentials? ->
                scope.launch {
                    visit.setup.show(permitted = true)
                    visit.setup.connect(probe.address, probe.announcedName, credentials)
                }
                Unit
            }
            if (chosen?.end == StreamEnd.BASIC_AUTHENTICATION) {
                GatewayBasicAuthenticationScreen(probe.gatewayName, onTryAgain = { connect(null) }, onBack = onLeave)
            } else {
                GatewayPasswordScreen(
                    gateway = probe.gatewayName,
                    user = visit.user,
                    password = visit.password,
                    refused = if (chosen == null) refused else chosen.end == StreamEnd.PASSWORD_REFUSED,
                    connecting = chosen != null && chosen.end == null,
                    onConnect = { connect(visit.typed()) },
                    onBack = onLeave,
                )
            }
        }
    }
}

/** G3 or D17 while the gateway keeps its probes to itself, then G4. */
@Composable
private fun ChosenGateway(
    visit: Visit,
    chosen: FoundGateway,
    saved: List<SavedGatewayProbe>,
    drivers: List<DriverInfo>,
    onChoose: (uniffi.rotisseur_uniffi.GatewayProbe) -> Unit,
    onBack: () -> Unit,
) {
    val connecting = visit.submitted && chosen.end == null && !chosen.opened
    when {
        chosen.end == StreamEnd.BASIC_AUTHENTICATION -> GatewayBasicAuthenticationScreen(
            gateway = chosen.label,
            onTryAgain = {
                visit.forgetTyped()
                visit.setup.connect(chosen.address, chosen.announcedName)
            },
            onBack = onBack,
        )
        chosen.locked || connecting -> GatewayPasswordScreen(
            gateway = chosen.label,
            user = visit.user,
            password = visit.password,
            refused = chosen.end == StreamEnd.PASSWORD_REFUSED,
            connecting = connecting,
            onConnect = {
                visit.submitted = true
                visit.setup.connect(chosen.address, chosen.announcedName, visit.typed())
            },
            onBack = onBack,
        )
        else -> {
            val choices = chosen.choices(saved)
            GatewayProbesScreen(
                gateway = chosen.label,
                reading = !chosen.complete,
                openToAll = chosen.openToAll,
                probes = choices.map { choice ->
                    val key = choice.probe.driverKey
                    GatewayProbeChoice(
                        id = choice.probe.device.orEmpty(),
                        name = choice.label,
                        probeType = drivers.firstOrNull { it.key == key }?.name ?: key,
                        driverKey = key,
                        alreadySaved = choice.alreadySaved,
                    )
                },
                needingAnAppUpdate = chosen.needingAnAppUpdate,
                noProbe = when (chosen.noProbe) {
                    NoProbe.GATEWAY_TOO_OLD -> NoGatewayProbe.GatewayTooOld
                    NoProbe.FOLLOWS_NO_PROBE -> NoGatewayProbe.FollowsNoProbe
                    null -> null
                },
                onChoose = { row ->
                    choices.firstOrNull { it.probe.device.orEmpty() == row.id }?.let { onChoose(it.probe) }
                },
                onBack = onBack,
            )
        }
    }
}

/** What identifies a gateway found in the list. */
private val FoundGateway.id: String get() = announcedName ?: address.toString()

private fun FoundGateway.addressProblem(): AddressProblem? = when (end) {
    StreamEnd.OUTSIDE_LOCAL_NETWORK -> AddressProblem.OutsideLocalNetwork
    StreamEnd.UNRESOLVED -> AddressProblem.NameNotFound
    StreamEnd.UNREACHABLE, StreamEnd.CLOSED -> AddressProblem.Unreachable
    StreamEnd.NO_EVENT_STREAM -> AddressProblem.NotAGateway
    StreamEnd.PASSWORD_NEEDED, StreamEnd.PASSWORD_REFUSED, StreamEnd.BASIC_AUTHENTICATION, null -> null
}

/**
 * The gateways found, and what the person types to reach one. A rotation keeps it; a password is never written in the
 * activity's saved state.
 */
private class Visit(context: Context) : RetainObserver {
    val setup = GatewaySetup(
        NsdGatewayBrowser(checkNotNull(context.getSystemService(NsdManager::class.java))),
        GatewayClient(),
        SystemClock::elapsedRealtime,
    )
    val user = TextFieldState(GATEWAY_USER)
    val password = TextFieldState()

    /** Whether the gateway is being tried with what the person has just typed. */
    var submitted by mutableStateOf(false)

    fun typed() = GatewayCredentials(user.text.toString(), password.text.toString())

    fun forgetTyped() {
        submitted = false
        password.setTextAndPlaceCursorAtEnd("")
    }

    override fun onRetained() = Unit
    override fun onEnteredComposition() = Unit
    override fun onExitedComposition() = Unit
    override fun onRetired() = setup.close()
    override fun onUnused() = setup.close()
}

@Composable
private fun rememberVisit(): Visit {
    val context = LocalContext.current.applicationContext
    return retain { Visit(context) }
}

/** The local network permission: [granted], or [refused] with the way to the app's settings. */
private class LocalNetwork(val granted: Boolean, val refused: Boolean, val openSettings: () -> Unit)

/**
 * Asks for the local network permission as soon as the screen needs it, unless Android no longer shows its dialog
 * (`gateway-pairing` › Local network permission).
 */
@Composable
private fun rememberLocalNetwork(
    refusals: PermissionRefusals,
    showsRationale: (String) -> Boolean,
): LocalNetwork {
    val context = LocalContext.current
    var checks by remember { mutableIntStateOf(0) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { checks++ }
    val missing = remember(checks) { context.missingLocalNetwork() }
    var asked by retain { mutableStateOf(false) }
    var refused by retain { mutableStateOf(false) }

    val request = rememberLauncherForActivityResult(RequestMultiplePermissions()) { granted ->
        refusals.record(granted, showsRationale)
        refused = true
        checks++
    }
    val settings = rememberLauncherForActivityResult(StartActivityForResult()) {
        refusals.forgetGranted(context::holds)
        checks++
    }
    LaunchedEffect(Unit) {
        if (missing.isNotEmpty() && !asked) {
            asked = true
            if (refusals.route(missing, showsRationale) == PermissionRoute.REQUEST) {
                request.launch(missing.toTypedArray())
            } else {
                refused = true
            }
        }
    }
    return LocalNetwork(
        granted = missing.isEmpty(),
        refused = missing.isNotEmpty() && refused,
        openSettings = { settings.launch(context.appSettings()) },
    )
}

/**
 * Asks for the notifications, which the alerts of a cook need, then calls [onAnswered] whatever the answer. A person
 * who already allowed or refused them is not asked: the cook screen says what is off (`gateway-pairing` › Notifications
 * asked for with a gateway probe).
 */
@Composable
internal fun rememberNotifications(
    refusals: PermissionRefusals,
    showsRationale: (String) -> Boolean,
    onAnswered: () -> Unit,
): () -> Unit {
    val context = LocalContext.current
    val request = rememberLauncherForActivityResult(RequestMultiplePermissions()) { granted ->
        refusals.record(granted, showsRationale)
        onAnswered()
    }
    return {
        val notifications = NOTIFICATIONS
        if (notifications == null || context.holds(notifications) || refusals.deniedBefore(notifications)) {
            onAnswered()
        } else {
            request.launch(arrayOf(notifications))
        }
    }
}

/** The steps by their names, which outlive an update. */
private val stepsSaver = listSaver<List<GatewayStep>, String>(
    save = { steps -> steps.map { it.name } },
    restore = { names -> names.map(GatewayStep::valueOf) },
)
