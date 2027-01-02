// The two ways to a gateway, the gateway screen without the local network permission, and the rows of the probes saved
// through one (`gateway-pairing` › Gateway reached from the app, Local network permission, Gateway probes in the list).
package org.rotisseur

import android.Manifest
import android.bluetooth.BluetoothManager
import android.companion.CompanionDeviceManager
import android.content.Context
import android.net.nsd.NsdManager
import android.os.Handler
import android.os.Looper
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.core.app.ActivityOptionsCompat
import androidx.datastore.core.DataStore
import java.time.Duration
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Rule
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowSystemClock
import org.rotisseur.pairing.Association
import org.rotisseur.pairing.Associations
import org.rotisseur.pairing.FakeCipher
import org.rotisseur.pairing.GATEWAY_SEARCH_TIMEOUT
import org.rotisseur.pairing.GatewayAddress
import org.rotisseur.pairing.GatewayPasswords
import org.rotisseur.pairing.GatewayProbeStore
import org.rotisseur.pairing.SavedGatewayProbe
import org.rotisseur.pairing.SavedGatewayProbes
import org.rotisseur.pairing.SavedProbeStore
import org.rotisseur.pairing.SavedProbes
import org.rotisseur.pairing.SealedPasswords
import org.rotisseur.pairing.ServiceKind
import org.rotisseur.pairing.WizardOrigin
import org.rotisseur.system.LOCAL_NETWORK_SDK
import org.rotisseur.system.MIN_SDK
import org.rotisseur.system.NEARBY_DEVICES_REQUEST
import org.rotisseur.system.NOTIFICATIONS
import org.rotisseur.system.PermissionRefusals
import org.rotisseur.system.RECENT_SDK
import org.rotisseur.ui.probes.ProbeListRow
import org.rotisseur.ui.theme.RotisseurTheme

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [MIN_SDK, RECENT_SDK], qualifiers = "w411dp-h891dp")
class GatewayEntriesTest {
    @get:Rule
    val compose = createComposeRule()

    private val context: Context = RuntimeEnvironment.getApplication()
    private val bluetooth = context.getSystemService(BluetoothManager::class.java).adapter
    private val permissions = RefusedPermissions()
    private var gateways = 0
    private var answered = 0
    private val opened = mutableListOf<ProbeListRow>()

    @BeforeTest
    fun receiversAllowed() = shadowOf(RuntimeEnvironment.getApplication()).grantPermissions(
        // The one a phone grants on install below API 33, and Robolectric does not (`MonitoredCookTest`).
        "${context.packageName}.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION",
    )

    @Test
    fun `from the list`() {
        show { List() }

        compose.onNodeWithText(ENTRY).performClick()

        assertEquals(1, gateways)
    }

    @Test
    fun `from the first-run wizard`() {
        show { Wizard(WizardOrigin.FIRST_LAUNCH) }

        compose.onNodeWithText(ENTRY).performClick()

        assertEquals(1, gateways)
        assertEquals(emptyList(), permissions.asked)
    }

    @Test
    @Config(sdk = [LOCAL_NETWORK_SDK])
    fun `permission refused`() {
        show { Gateway() }

        compose.onNodeWithText("Local network access").assertIsDisplayed()
        compose.onNodeWithText("Open settings").assertIsDisplayed()
        compose.onNodeWithText("Type an address").assertDoesNotExist()
        assertEquals(listOf(listOf(Manifest.permission.ACCESS_LOCAL_NETWORK)), permissions.asked)
        assertEquals(0, browses())
    }

    @Test
    @Config(sdk = [LOCAL_NETWORK_SDK])
    fun `permission granted with the Nearby devices ones`() {
        shadowOf(RuntimeEnvironment.getApplication()).grantPermissions(*NEARBY_DEVICES_REQUEST.toTypedArray())
        show { Gateway() }

        assertEquals(emptyList(), permissions.asked)
        assertEquals(ServiceKind.entries.size, browses())
    }

    @Test
    fun `nothing found`() {
        show { Gateway() }
        compose.onNodeWithText(NOTHING_FOUND).assertDoesNotExist()

        ShadowSystemClock.advanceBy(Duration.ofMillis(GATEWAY_SEARCH_TIMEOUT.inWholeMilliseconds))
        compose.mainClock.advanceTimeBy(1_000)

        compose.onNodeWithText(NOTHING_FOUND).assertIsDisplayed()
        compose.onNodeWithText("Type an address").performClick()
        compose.onNode(hasSetTextAction()).performTextInput("not an address")
        compose.onNodeWithText("Connect").performClick()
        compose.onNodeWithText("This is neither a name nor an IP address", substring = true).assertIsDisplayed()
    }

    @Test
    fun `notifications asked for once a probe is saved`() {
        show { AskedForNotifications() }

        assertEquals(listOfNotNull(NOTIFICATIONS).map(::listOf), permissions.asked)
        // Refused here: the list of probes follows all the same.
        assertEquals(1, answered)
    }

    @Test
    fun `notifications refused before are not asked for again`() {
        NOTIFICATIONS?.let { PermissionRefusals(context).record(mapOf(it to false), showsRationale = { true }) }
        show { AskedForNotifications() }

        assertEquals(emptyList(), permissions.asked)
        assertEquals(1, answered)
    }

    @Test
    fun `list with only gateway probes`() {
        show { List(throughGateways = listOf(GATEWAY_PROBE)) }

        compose.onNodeWithText("Through Rotisseur gateway", substring = true).assertIsDisplayed()
        // It needs neither Bluetooth nor its permissions.
        compose.onNodeWithText(NEARBY_REFUSED).assertDoesNotExist()

        compose.onNodeWithText("Second probe").performClick()
        assertEquals(GATEWAY_PROBE.key, opened.single().address)
    }

    /** What the list of gateway probes alone is spared. */
    @Test
    fun `a list without a probe still says what Bluetooth misses`() {
        show { List() }

        compose.onNodeWithText(NEARBY_REFUSED).assertIsDisplayed()
    }

    private fun show(screen: @Composable () -> Unit) {
        compose.setContent {
            CompositionLocalProvider(LocalActivityResultRegistryOwner provides permissions) {
                RotisseurTheme { screen() }
            }
        }
        compose.waitForIdle()
    }

    @Composable
    private fun List(throughGateways: List<SavedGatewayProbe> = emptyList()) = SavedProbesList(
        store = probeStore(),
        gatewayStore = gatewayStore(throughGateways),
        drivers = emptyList(),
        bluetooth = bluetooth,
        refusals = PermissionRefusals(context),
        showsRationale = { false },
        onPair = {},
        onGateway = { gateways++ },
        onOpen = { opened += it },
        onSettings = {},
    )

    @Composable
    private fun Wizard(origin: WizardOrigin) = PairingWizard(
        origin = origin,
        drivers = emptyList(),
        claimant = { null },
        store = probeStore(),
        refusals = PermissionRefusals(context),
        manager = context.getSystemService(CompanionDeviceManager::class.java),
        bluetooth = bluetooth,
        showsRationale = { false },
        onGateway = { gateways++ },
        onLeave = {},
        onDone = {},
    )

    @Composable
    private fun AskedForNotifications() {
        val ask = rememberNotifications(PermissionRefusals(context), { false }, onAnswered = { answered++ })
        LaunchedEffect(Unit) { ask() }
    }

    @Composable
    private fun Gateway() = GatewayWizard(
        store = gatewayStore(emptyList()),
        drivers = emptyList(),
        refusals = PermissionRefusals(context),
        showsRationale = { false },
        onLeave = {},
        onDone = {},
    )

    /** How many kinds of service the system is asked for. */
    private fun browses(): Int {
        val nsd = shadowOf(context.getSystemService(NsdManager::class.java))
        return ServiceKind.entries.sumOf { nsd.getDiscoveryListeners(it.type).orEmpty().size }
    }

    private companion object {
        const val ENTRY = "Follow through a gateway"
        const val NOTHING_FOUND = "No gateway found"
        const val NEARBY_REFUSED = "Rotisseur can't reach your probe"

        val GATEWAY_PROBE = SavedGatewayProbe(
            driverKey = "thermomix-sensor",
            device = "Second probe",
            address = GatewayAddress("169.254.7.40"),
            announcedName = "rotisseur-gateway",
            gatewayName = "Rotisseur gateway",
        )
    }
}

/** An Android that refuses every permission it is [asked] for. */
private class RefusedPermissions : ActivityResultRegistryOwner {
    val asked = mutableListOf<List<String>>()

    override val activityResultRegistry = object : ActivityResultRegistry() {
        override fun <I, O> onLaunch(
            requestCode: Int,
            contract: ActivityResultContract<I, O>,
            input: I,
            options: ActivityOptionsCompat?,
        ) {
            check(contract is RequestMultiplePermissions) { "$contract launched" }
            val requested = (input as Array<*>).map { it as String }
            asked += requested
            // As Android does, the answer comes once the launch is over.
            Handler(Looper.getMainLooper()).post { dispatchResult(requestCode, requested.associateWith { false }) }
        }
    }
}

private class MemoryStore<T>(initial: T) : DataStore<T> {
    override val data = MutableStateFlow(initial)
    override suspend fun updateData(transform: suspend (T) -> T): T = transform(data.value).also { data.value = it }
}

private object NoAssociation : Associations {
    override suspend fun current() = emptyList<Association>()
    override suspend fun release(association: Association) = Unit
}

private fun probeStore() = SavedProbeStore(MemoryStore(SavedProbes()), NoAssociation, addressKeyOf = { it })

private fun gatewayStore(saved: List<SavedGatewayProbe>) = GatewayProbeStore(
    MemoryStore(SavedGatewayProbes(saved)),
    GatewayPasswords(MemoryStore(SealedPasswords()), FakeCipher()),
)
