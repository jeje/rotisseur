package org.rotisseur.ui

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.Composable
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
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
import org.rotisseur.ui.theme.RotisseurTheme
import org.rotisseur.ui.wizard.SupportedProbe
import org.rotisseur.ui.wizard.WelcomeScreen

private const val PHONE = "w411dp-h891dp-xhdpi"

/**
 * The gateway screens, in both themes and both languages, and in French on a folded phone, by
 * their UX ids. References are recorded on CI only, as for [ScreenshotTest].
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [SCREENSHOT_SDK], qualifiers = PHONE)
class GatewayScreenshotTest(private val phone: String, private val theme: String, private val language: String) {
    private val variant = "$theme-$language"

    @Before
    fun setUp() {
        val night = nightQualifier(theme)
        RuntimeEnvironment.setQualifiers(
            if (phone == "folded") "+$language-w369dp-h905dp-$night-420dpi" else "+$language-$night",
        )
    }

    /** A1 with its second way in. */
    @Test
    fun welcome() = capture("gateway-a1-welcome") {
        WelcomeScreen(true, listOf(SupportedProbe("Thermomix Sensor", "thermomix-sensor")), onStart = {}, onGateway = {})
    }

    /** G1 while it searches: a gateway with its lock, and a device without its web server. */
    @Test
    fun searching() = capture("g1-searching") {
        Search(
            GatewaySearchStatus.Searching,
            gateways = listOf(GatewayRow("1", "Rotisseur gateway", locked = true), GatewayRow("2", "Terrace", locked = false)),
            webServersOff = listOf("Air sensor"),
        )
    }

    /** D13. */
    @Test
    fun nothingFound() = capture("d13-no-gateway") { Search(GatewaySearchStatus.Settled) }

    /** D14. */
    @Test
    fun localNetworkRefused() = capture("d14-local-network") { Search(GatewaySearchStatus.LocalNetworkRefused) }

    /** G2 as it opens. */
    @Test
    fun address() = capture("g2-address") { Address("", null) }

    /** D15, an address outside the local network. */
    @Test
    fun addressOutside() = capture("d15-outside") { Address("203.0.113.7", AddressProblem.OutsideLocalNetwork) }

    /** D15, a `.local` name the phone cannot find. */
    @Test
    fun nameNotFound() = capture("d15-name-not-found") { Address("gateway.local", AddressProblem.NameNotFound) }

    /** G3 as it opens, the gateway package's user name filled in. */
    @Test
    fun password() = capture("g3-password") { Password("", refused = false) }

    /** D16, the password was refused. */
    @Test
    fun passwordRefused() = capture("d16-password-refused") { Password("a wrong one", refused = true) }

    /** D17, a web server that would get the password in clear. */
    @Test
    fun basicAuthentication() = capture("d17-basic-authentication") {
        GatewayBasicAuthenticationScreen("Rotisseur gateway", onTryAgain = {}, onBack = {})
    }

    /** G4: a probe to choose, one already saved, and one this version cannot follow. */
    @Test
    fun probes() = capture("g4-probes") { Probes(needingAnAppUpdate = listOf("Third probe")) }

    /** G4 on a gateway without a password, its probes still coming. */
    @Test
    fun probesOpenToAll() = capture("g4-open") { Probes(openToAll = true, reading = true) }

    /** G4, a gateway whose software is older than the app needs. */
    @Test
    fun gatewayTooOld() = capture("g4-too-old") { Probes(noProbe = NoGatewayProbe.GatewayTooOld) }

    /** G4, a device that follows no probe. */
    @Test
    fun followsNoProbe() = capture("g4-no-probe") { Probes(noProbe = NoGatewayProbe.FollowsNoProbe) }

    @Composable
    private fun Password(typed: String, refused: Boolean) = GatewayPasswordScreen(
        "Rotisseur gateway",
        TextFieldState("rotisseur"),
        TextFieldState(typed),
        refused,
        connecting = false,
        onConnect = {},
        onBack = {},
    )

    @Composable
    private fun Probes(
        openToAll: Boolean = false,
        reading: Boolean = false,
        needingAnAppUpdate: List<String> = emptyList(),
        noProbe: NoGatewayProbe? = null,
    ) = GatewayProbesScreen(
        "Rotisseur gateway",
        reading,
        openToAll,
        listOf("Rotisseur gateway", "Second probe").map { name ->
            GatewayProbeChoice(name, name, "Thermomix Sensor", "thermomix-sensor", alreadySaved = name == "Second probe")
        },
        needingAnAppUpdate,
        noProbe,
        onChoose = {},
        onBack = {},
    )

    @Composable
    private fun Search(
        status: GatewaySearchStatus,
        gateways: List<GatewayRow> = emptyList(),
        webServersOff: List<String> = emptyList(),
    ) = GatewaySearchScreen(
        status,
        gateways,
        webServersOff,
        onChoose = {},
        onTypeAddress = {},
        onOpenSettings = {},
        onBack = {},
        progress = 0.4f,
    )

    @Composable
    private fun Address(typed: String, problem: AddressProblem?) =
        GatewayAddressScreen(TextFieldState(typed), problem, connecting = false, onConnect = {}, onBack = {})

    private fun capture(name: String, content: @Composable () -> Unit) {
        val prefix = if (phone == "folded") "folded-" else ""
        captureRoboImage("$prefix$name-$variant.png") { RotisseurTheme { content() } }
    }

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0} {1} {2}")
        fun variants(): List<Array<String>> =
            listOf("light", "dark").flatMap { theme ->
                listOf("en", "fr").map { arrayOf("phone", theme, it) } + listOf(arrayOf("folded", theme, "fr"))
            }
    }
}
