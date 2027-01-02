package org.rotisseur.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.rotisseur.ui.cook.CookScreen
import org.rotisseur.ui.cook.CookScreenLink
import org.rotisseur.ui.cook.CookScreenStage
import org.rotisseur.ui.cook.CookScreenState
import org.rotisseur.ui.cook.GatewayLink
import org.rotisseur.ui.cook.IncompleteData
import org.rotisseur.ui.cook.IncompleteDataSheet
import org.rotisseur.ui.cook.MissingData
import org.rotisseur.ui.cook.SignalLevel
import org.rotisseur.ui.probes.ProbeListRow
import org.rotisseur.ui.probes.ProbePresence
import org.rotisseur.ui.probes.ProbesNotice
import org.rotisseur.ui.probes.ProbesScreen
import org.rotisseur.ui.probes.RowCook
import org.rotisseur.ui.theme.RotisseurTheme

/** A phone's screen, as for the list. */
private const val PHONE = "w411dp-h891dp-xhdpi"

// A made-up address, in the range kept for documentation (RFC 7042).
private fun madeUpAddress(n: Int): String = "00:00:5E:00:53:%02X".format(n)

/** A cook under way, heard, its values those of docs/UX.md's examples. */
internal val COOK_UNDER_WAY = CookScreenState(
    probeName = "Thermomix Sensor",
    driverKey = "thermomix-sensor",
    stage = CookScreenStage.Countdown(remainingSeconds = 8 * 60 + 25, readyAround = "19:42"),
    link = CookScreenLink.Heard,
    coreCelsius = 52,
    targetCelsius = 65,
    startCelsius = 6,
    ambientCelsius = 182,
    elapsedMinutes = 38,
    linkSignal = SignalLevel.Good,
    probeSignal = SignalLevel.Fair,
)

/** Status frames cut short, 122 in a row, as before the larger MTU. */
private val CUT_STATUS = IncompleteData("F1", "F1 · status · 122", damaged = false, MissingData.CookStatus)

/**
 * The cook screen (docs/UX.md C1 to C7, D1, D3, D5, D6 and D8), with incomplete data, its sheet
 * and "Code copied", the same through a gateway (C5, D5 and D6 with its three links, and D16),
 * and the list while a probe is monitored (B3, D7), in the light and the dark
 * theme, in English and in French; the ambient tile's hint, with the ambient equal to the core and
 * for a probe without it. References are recorded on CI only, as for [ScreenshotTest].
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [SCREENSHOT_SDK], qualifiers = PHONE)
class CookScreenScreenshotTest(private val theme: String, private val language: String) {
    private val variant = "$theme-$language"

    @Before
    fun configure() {
        RuntimeEnvironment.setQualifiers("+$language-${nightQualifier(theme)}")
    }

    @Test
    fun noCook() = cook("following-c1") {
        copy(stage = CookScreenStage.NoCook, targetCelsius = null, startCelsius = null, elapsedMinutes = null)
    }

    @Test
    fun notStarted() = cook("following-c2") {
        copy(stage = CookScreenStage.NotStarted, coreCelsius = 7, startCelsius = null, elapsedMinutes = null)
    }

    @Test
    fun estimating() = cook("following-c3") {
        copy(stage = CookScreenStage.Estimating(elapsedMinutes = 4), coreCelsius = 9, elapsedMinutes = 4)
    }

    @Test
    fun about() = cook("following-c4") { copy(stage = CookScreenStage.About(minutes = 25), coreCelsius = 31) }

    @Test
    fun countdown() = cook("following-c5") { this }

    @Test
    fun targetReached() = cook("following-c6") {
        copy(stage = CookScreenStage.TargetReached(minutesToTarget = 27, acknowledged = false), coreCelsius = 65)
    }

    @Test
    fun ended() = cook("following-c7") {
        copy(stage = CookScreenStage.Ended(minutesToTarget = 27, peakCoreCelsius = 67), coreCelsius = 61)
    }

    /** C7 while the probe is unheard: the cooling chip dimmed, like the readout. */
    @Test
    fun endedUnheard() = cook("following-c7-unheard") {
        copy(
            stage = CookScreenStage.Ended(minutesToTarget = 27, peakCoreCelsius = 67),
            coreCelsius = 61,
            link = CookScreenLink.Lost(lastReadingAt = "19:31"),
            linkSignal = null,
            probeSignal = null,
        )
    }

    /** C1 with the probe out of its charger, away from any heat: its ambient reads as its core. */
    @Test
    fun ambientEqualToCore() = cook("following-c1-ambient-equal") {
        copy(
            stage = CookScreenStage.NoCook,
            coreCelsius = 27,
            ambientCelsius = 27,
            targetCelsius = null,
            startCelsius = null,
            elapsedMinutes = null,
        )
    }

    /** C5 for a probe whose driver says nothing of its ambient: no line under it. */
    @Test
    fun otherProbe() = cook("following-c5-other-probe") { copy(probeName = "Probe", driverKey = "other-probe") }

    @Test
    fun bluetoothOff() = cook("following-d1") { copy(link = CookScreenLink.BluetoothOff, linkSignal = null, probeSignal = null) }

    @Test
    fun waiting() = cook("following-d5") { copy(link = CookScreenLink.Waiting(secondsAgo = 18), linkSignal = null, probeSignal = null) }

    @Test
    fun lost() = cook("following-d6") { copy(link = CookScreenLink.Lost(lastReadingAt = "19:31"), linkSignal = null, probeSignal = null) }

    @Test
    fun busy() = cook("following-d8") {
        copy(stage = CookScreenStage.NoCook, link = CookScreenLink.Busy, coreCelsius = null, linkSignal = null, probeSignal = null)
    }

    /** C5 through a gateway: the three links, its stream open. */
    @Test
    fun gatewayHeard() = cook("following-c5-gateway") { copy(gateway = GatewayLink.Reached) }

    /** D5 through a gateway whose stream has just closed. */
    @Test
    fun gatewayWaiting() = cook("following-d5-gateway") { throughGateway(GatewayLink.Unreachable, CookScreenLink.Waiting(secondsAgo = 18)) }

    /** D6 through a gateway whose stream stays closed: the gateway is what the phone lost. */
    @Test
    fun gatewayUnreachable() = cook("following-d6-gateway-unreachable") {
        throughGateway(GatewayLink.Unreachable, CookScreenLink.Lost(lastReadingAt = "19:31"))
    }

    /** D6 through a gateway the phone hears, which hears the probe no more. */
    @Test
    fun probeLostByGateway() = cook("following-d6-gateway") {
        throughGateway(GatewayLink.Reached, CookScreenLink.Lost(lastReadingAt = "19:31")).copy(linkSignal = SignalLevel.Weak)
    }

    /** D16: the gateway's password changed during the cook. */
    @Test
    fun passwordRefused() = cook("following-d16") { throughGateway(GatewayLink.PasswordRefused, CookScreenLink.Waiting(secondsAgo = 18)) }

    @Test
    fun notificationsOff() = capture("following-d3") {
        CookScreen(COOK_UNDER_WAY, onBack = {}, onGotIt = {}, onDone = {}, onStop = {}, onRetry = {}, onTurnOnBluetooth = {}, notificationsOff = true)
    }

    /** The amber chip under the state chip, as the probe's status frames arrive cut short. */
    @Test
    fun incompleteData() = cook("following-incomplete-data") { copy(incompleteData = CUT_STATUS) }

    @Test
    fun incompleteDataSheet() = capture("following-incomplete-data-sheet") {
        // The sheet over the dimmed screen, as the app's modal bottom sheet shows it.
        Box(Modifier.fillMaxSize()) {
            CookScreen(
                COOK_UNDER_WAY.copy(incompleteData = CUT_STATUS),
                onBack = {},
                onGotIt = {},
                onDone = {},
                onStop = {},
                onRetry = {},
                onTurnOnBluetooth = {},
            )
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.32f)))
            IncompleteDataSheet(CUT_STATUS, onCopy = {}, Modifier.align(Alignment.BottomCenter))
        }
    }

    /** "Code copied" over "Stop following", as Android 12L and earlier show it after the copy. */
    @Test
    fun codeCopied() = capture("following-code-copied") {
        CookScreen(
            COOK_UNDER_WAY.copy(incompleteData = CUT_STATUS),
            onBack = {},
            onGotIt = {},
            onDone = {},
            onStop = {},
            onRetry = {},
            onTurnOnBluetooth = {},
            codeCopied = true,
        )
    }

    @Test
    fun list() = capture("following-b3") { MonitoringList() }

    private fun cook(name: String, state: CookScreenState.() -> CookScreenState) = capture(name) {
        CookScreen(COOK_UNDER_WAY.state(), onBack = {}, onGotIt = {}, onDone = {}, onStop = {}, onRetry = {}, onTurnOnBluetooth = {})
    }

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

/** This cook followed through a gateway, nothing heard: neither the charger's signal nor the probe's. */
internal fun CookScreenState.throughGateway(gateway: GatewayLink, link: CookScreenLink) =
    copy(link = link, linkSignal = null, probeSignal = null, gateway = gateway)

/** The list while two of three probes are monitored (docs/UX.md B3). */
@Composable
internal fun MonitoringList() =
    ProbesScreen(
        listOf(
            ProbeListRow(
                madeUpAddress(1),
                "Thermomix Sensor (1)",
                "thermomix-sensor",
                ProbePresence.Nearby,
                RowCook(CookScreenStage.Countdown(8 * 60 + 25, "19:42"), coreCelsius = 52),
            ),
            ProbeListRow(
                madeUpAddress(2),
                "Thermomix Sensor (2)",
                "thermomix-sensor",
                ProbePresence.Nearby,
                RowCook(CookScreenStage.About(25), coreCelsius = 31),
            ),
            ProbeListRow(madeUpAddress(3), "Thermomix Sensor (3)", "thermomix-sensor", ProbePresence.InCharger),
        ),
        onPair = {},
        onOpen = {},
        onForget = {},
        onSettings = {},
        message = ProbesNotice.MonitoringEnded,
    )
