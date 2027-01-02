package org.rotisseur.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import com.github.takahirom.roborazzi.captureRoboImage
import java.io.File
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.rotisseur.ui.cook.CookScreenStage
import org.rotisseur.ui.probes.ForgetSheet
import org.rotisseur.ui.probes.HTTP_LICENCES
import org.rotisseur.ui.probes.LicenceScreen
import org.rotisseur.ui.probes.ListNotice
import org.rotisseur.ui.probes.ProbeListRow
import org.rotisseur.ui.probes.ProbePresence
import org.rotisseur.ui.probes.ProbesNotice
import org.rotisseur.ui.probes.ProbesScreen
import org.rotisseur.ui.probes.RowCook
import org.rotisseur.ui.probes.SettingsScreen
import org.rotisseur.ui.probes.THEME_LICENCES
import org.rotisseur.ui.probes.coreCratesLicence
import org.rotisseur.ui.theme.RotisseurTheme

/** A phone's screen, as for the wizard. */
private const val PHONE = "w411dp-h891dp-xhdpi"

private const val GATEWAY = "Rotisseur gateway"

// A made-up address, in the range kept for documentation (RFC 7042).
private fun madeUpAddress(n: Int): String = "00:00:5E:00:53:%02X".format(n)

private val ROWS = listOf(
    ProbeListRow(madeUpAddress(1), "Thermomix Sensor (1)", "thermomix-sensor", ProbePresence.Nearby),
    ProbeListRow(madeUpAddress(2), "Thermomix Sensor (2)", "thermomix-sensor", ProbePresence.MinutesAgo(2)),
    ProbeListRow(madeUpAddress(3), "Thermomix Sensor (3)", "thermomix-sensor", ProbePresence.Yesterday("20:14")),
    ProbeListRow(madeUpAddress(4), "Probe", "unknown-driver", presence = null),
)

/**
 * The start of the Rust crates' licences, in the layout the app's build writes
 * (android/app/core-licences/about.hbs): the generated file is the app's, not this module's.
 */
private val CRATES_LICENCES = """
    Licences of the Rust crates in Rotisseur's core

    The core of this app links the crates below. Each licence text follows the list of the crates
    it covers.

    MIT License (MIT), used by:
      - bytes 1.12.2
      - siphasher 1.0.5
      - static_assertions 1.1.0

    Copyright (c) 2018 Carl Lerche

    Permission is hereby granted, free of charge, to any
    person obtaining a copy of this software and associated
    documentation files (the "Software"), to deal in the
    Software without restriction, including without
    limitation the rights to use, copy, modify, merge,
    publish, distribute, sublicense, and/or sell copies of
    the Software, and to permit persons to whom the Software
    is furnished to do so, subject to the following
    conditions:

    The above copyright notice and this permission notice
    shall be included in all copies or substantial portions
    of the Software.
""".trimIndent()

/**
 * The list of saved probes (docs/UX.md B), Forget and Settings, in the light and the dark theme,
 * in English and in French. References are recorded on CI only, as for [ScreenshotTest].
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [SCREENSHOT_SDK], qualifiers = PHONE)
class ProbeListScreenshotTest(private val theme: String, private val language: String) {
    private val variant = "$theme-$language"

    @Before
    fun configure() {
        RuntimeEnvironment.setQualifiers("+$language-${nightQualifier(theme)}")
    }

    @Test
    fun empty() = capture("probes-empty") { Probes(emptyList()) }

    @Test
    fun list() = capture("probes-list") { Probes(ROWS) }

    @Test
    fun earlierAndToday() = capture("probes-list-earlier") {
        Probes(
            listOf(
                ProbeListRow(madeUpAddress(1), "Thermomix Sensor", "thermomix-sensor", ProbePresence.Today("09:00")),
                ProbeListRow(madeUpAddress(2), "Probe", "unknown-driver", ProbePresence.Earlier("20 Dec")),
            ),
        )
    }

    // B2 and B3: a probe followed through a gateway says so, with when it was last followed, or its cook.
    @Test
    fun gatewayRow() = capture("probes-gateway") {
        Probes(
            listOf(
                ROWS[0],
                ProbeListRow("gateway-1", "Second probe", "thermomix-sensor", ProbePresence.Today("18:05"), gateway = GATEWAY),
                ProbeListRow(
                    "gateway-2",
                    GATEWAY,
                    "thermomix-sensor",
                    presence = null,
                    cook = RowCook(CookScreenStage.Countdown(754, "19:42"), 52),
                    gateway = GATEWAY,
                ),
            ),
            onGateway = {},
        )
    }

    // B4 of a gateway's probe, whose password goes with it.
    @Test
    fun forgetGatewayProbe() = capture("probes-forget-gateway") {
        Box(Modifier.fillMaxSize()) {
            ForgetSheet("Second probe", {}, {}, Modifier.align(Alignment.BottomCenter), throughGateway = true)
        }
    }

    // While the list cannot scan, no probe is said to be nearby.
    @Test
    fun bluetoothOff() = capture("probes-bluetooth-off") { Probes(UNHEARD, ListNotice.BluetoothOff) }

    @Test
    fun nearbyRefusedForGood() = capture("probes-nearby-refused") { Probes(UNHEARD, ListNotice.NearbyRefusedForGood) }

    @Test
    fun searchInterrupted() = capture("probes-search-interrupted") { Probes(UNHEARD, ListNotice.SearchInterrupted) }

    // Monitoring ended with nothing to monitor, no cook or no signal: the row says so, and the
    // message shows as the list does.
    @Test
    fun nothingToMonitor() = capture("probes-nothing-to-monitor") {
        Probes(
            listOf(
                ROWS[0].copy(presence = ProbePresence.NothingToMonitor(30)),
                ROWS[1].copy(presence = ProbePresence.NothingToMonitor(30, noSignal = true)),
            ),
            message = ProbesNotice.NothingToMonitor(30),
        )
    }

    @Test
    fun forget() = capture("probes-forget") {
        // The sheet over the dimmed list, as the app's modal bottom sheet shows it.
        Box(Modifier.fillMaxSize()) {
            Probes(ROWS)
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.32f)))
            ForgetSheet("Thermomix Sensor (2)", onForget = {}, onCancel = {}, Modifier.align(Alignment.BottomCenter))
        }
    }

    @Test
    fun settings() = capture("settings") {
        SettingsScreen(true, {}, "0.1.0 (1)", THEME_LICENCES + HTTP_LICENCES + coreCratesLicence(), onLicence = {}, onBack = {})
    }

    @Test
    fun settingsManual() = capture("settings-manual") {
        SettingsScreen(false, {}, "0.1.0 (1)", THEME_LICENCES + HTTP_LICENCES + coreCratesLicence(), onLicence = {}, onBack = {})
    }

    @Test
    fun licence() = capture("settings-licence") {
        LicenceScreen("Lucide", File("src/main/assets/licenses/Lucide-LICENSE.txt").readText(), onBack = {})
    }

    // Settings, which has no identifier: a licence of the HTTP libraries gateway mode brings.
    @Test
    fun httpLicence() = capture("settings-licence-http") {
        val okHttp = HTTP_LICENCES.first()
        LicenceScreen(okHttp.name, File("src/main/assets", okHttp.assetPath).readText(), onBack = {})
    }

    @Test
    fun crateLicences() = capture("settings-licence-crates") {
        LicenceScreen(coreCratesLicence().name, CRATES_LICENCES, onBack = {})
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

/** [ROWS] while the list cannot scan: the nearby probe shows its last-seen time. */
private val UNHEARD = ROWS.map { if (it.presence == ProbePresence.Nearby) it.copy(presence = ProbePresence.MinutesAgo(1)) else it }

@Composable
private fun Probes(
    rows: List<ProbeListRow>,
    notice: ListNotice? = null,
    message: ProbesNotice? = null,
    onGateway: (() -> Unit)? = null,
) = ProbesScreen(
    rows,
    onPair = {},
    onOpen = {},
    onForget = {},
    onSettings = {},
    notice = notice,
    message = message,
    onGateway = onGateway,
)
