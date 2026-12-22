package org.rotisseur.ui

import androidx.compose.runtime.Composable
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.rotisseur.ui.theme.RotisseurTheme
import org.rotisseur.ui.wizard.BatteryScreen
import org.rotisseur.ui.wizard.NearbyRefusal
import org.rotisseur.ui.wizard.PairedScreen
import org.rotisseur.ui.wizard.PermissionsScreen
import org.rotisseur.ui.wizard.ProbeSignal
import org.rotisseur.ui.wizard.SearchRow
import org.rotisseur.ui.wizard.SearchScreen
import org.rotisseur.ui.wizard.SearchStatus
import org.rotisseur.ui.wizard.SupportedProbe
import org.rotisseur.ui.wizard.WelcomeScreen

/** A phone's screen, on which the wizard's screens fill the height as they do on a phone. */
private const val PHONE = "w411dp-h891dp-xhdpi"

/** A folded phone turned on its side, where A5 used to cut its text (docs/UX.md A5). */
private const val PHONE_LANDSCAPE = "w891dp-h411dp-land-xhdpi"

// A made-up address, in the range kept for documentation (RFC 7042).
private fun madeUpAddress(n: Int): String = "00:00:5E:00:53:%02X".format(n)

private val ROWS = listOf(
    SearchRow(madeUpAddress(1), "Thermomix Sensor (2)", "thermomix-sensor", ProbeSignal.Good),
    SearchRow(madeUpAddress(2), "Thermomix Sensor (3)", "thermomix-sensor", ProbeSignal.Weak),
    SearchRow(madeUpAddress(3), "Thermomix Sensor", "thermomix-sensor", ProbeSignal.Fair, alreadySaved = true),
    SearchRow(madeUpAddress(4), "Probe", "unknown-driver", signal = null),
)

/**
 * The wizard's screens and their states, in the light and the dark theme, in English and in
 * French. References are recorded on CI only, as for [ScreenshotTest].
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [SCREENSHOT_SDK], qualifiers = PHONE)
class WizardScreenshotTest(private val theme: String, private val language: String) {
    private val variant = "$theme-$language"

    @Before
    fun configure() {
        RuntimeEnvironment.setQualifiers("+$language-${nightQualifier(theme)}")
    }

    @Test
    fun welcome() = capture("wizard-welcome") {
        WelcomeScreen(firstLaunch = true, listOf(SupportedProbe("Thermomix Sensor", "thermomix-sensor")), onStart = {})
    }

    @Test
    fun welcomeFromPairAProbe() = capture("wizard-welcome-pair") {
        WelcomeScreen(
            firstLaunch = false,
            listOf(SupportedProbe("Thermomix Sensor", "thermomix-sensor"), SupportedProbe("Probe", "unknown-driver")),
            onStart = {},
            onBack = {},
        )
    }

    @Test
    fun permissions() = capture("wizard-permissions") { Permissions(notifications = true, refusal = null) }

    @Test
    fun permissionsNearbyOnly() = capture("wizard-permissions-one") { Permissions(notifications = false, refusal = null) }

    @Test
    fun nearbyRefused() = capture("wizard-permissions-refused") {
        Permissions(notifications = true, refusal = NearbyRefusal.AskAgain)
    }

    @Test
    fun nearbyRefusedForGood() = capture("wizard-permissions-refused-for-good") {
        Permissions(notifications = false, refusal = NearbyRefusal.ForGood)
    }

    @Test
    fun searchPreparing() = capture("wizard-search-preparing") { Search(status = SearchStatus.Preparing) }

    @Test
    fun searchScanning() = capture("wizard-search-scanning") { Search(status = SearchStatus.Scanning, progress = 0.4f) }

    @Test
    fun searchFound() = capture("wizard-search-found") {
        Search(status = SearchStatus.Scanning, rows = ROWS, chosen = ROWS.first().address)
    }

    @Test
    fun bluetoothOff() = capture("wizard-search-bluetooth-off") { Search(status = SearchStatus.Preparing, bluetoothOn = false) }

    @Test
    fun nothingFound() = capture("wizard-search-nothing-found") { Search(status = SearchStatus.NothingFound) }

    @Test
    fun paired() = capture("wizard-paired") { PairedScreen("Thermomix Sensor (2)", onDone = {}) }

    @Test
    @Config(qualifiers = PHONE_LANDSCAPE)
    fun pairedInLandscape() = capture("wizard-paired-landscape") { PairedScreen("Thermomix Sensor (2)", onDone = {}) }

    @Test
    fun battery() = capture("wizard-battery") { BatteryScreen(onAllow = {}, onNotNow = {}) }

    private fun capture(name: String, content: @Composable () -> Unit) =
        captureRoboImage("$name-$variant.png") { RotisseurTheme { content() } }

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}-{1}")
        fun variants(): List<Array<String>> = listOf("en", "fr").flatMap { language ->
            listOf("light", "dark").map { theme -> arrayOf(theme, language) }
        }
    }
}

@Composable
private fun Permissions(notifications: Boolean, refusal: NearbyRefusal?) = PermissionsScreen(
    nearbyDevices = true,
    notifications = notifications,
    refusal = refusal,
    onContinue = {},
    onAllow = {},
    onOpenSettings = {},
    onBack = {},
)

@Composable
private fun Search(
    status: SearchStatus,
    bluetoothOn: Boolean = true,
    progress: Float? = null,
    rows: List<SearchRow> = emptyList(),
    chosen: String? = null,
) = SearchScreen(
    bluetoothOn = bluetoothOn,
    status = status,
    progress = progress,
    rows = rows,
    chosen = chosen,
    canContinue = chosen != null,
    searchSeconds = 30,
    onChoose = {},
    onContinue = {},
    onTurnOn = {},
    onTryAgain = {},
    onCancel = {},
    onBack = {},
)
