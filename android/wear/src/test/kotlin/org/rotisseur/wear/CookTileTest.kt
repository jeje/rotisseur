package org.rotisseur.wear

import android.widget.FrameLayout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.viewinterop.AndroidView
import androidx.wear.protolayout.DeviceParametersBuilders
import androidx.wear.protolayout.DeviceParametersBuilders.DeviceParameters
import androidx.wear.protolayout.LayoutElementBuilders.Layout
import androidx.wear.protolayout.LayoutElementBuilders.LayoutElement
import androidx.wear.protolayout.LayoutElementBuilders.Text
import androidx.wear.protolayout.ResourceBuilders.Resources
import androidx.wear.protolayout.TypeBuilders.StringProp
import androidx.wear.protolayout.expression.VersionBuilders.VersionInfo
import androidx.wear.protolayout.material3.materialScope
import androidx.wear.tiles.renderer.TileRenderer
import com.github.takahirom.roborazzi.RobolectricDeviceQualifiers
import com.github.takahirom.roborazzi.captureRoboImage
import java.util.TimeZone
import kotlin.test.assertEquals
import kotlin.test.assertNull
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.rotisseur.watchmessage.WatchCook
import org.rotisseur.watchmessage.WatchCooks
import org.rotisseur.watchmessage.staleAtMillis

/** When the tile shows the fresh cook and when the dimmed one (`watch-companion` › Stale values say so). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [SCREENSHOT_SDK])
class CookTileTimelineTest {
    @Test
    fun `the fresh cook shows from the phone's message to the stale time, the dimmed one after`() {
        val received = Received(WatchCooks(sentAtMillis = RECEIVED_AT, cooks = listOf(WatchCook(state = COUNTDOWN))), RECEIVED_AT)
        val (dimmed, fresh) = cookTimeline(received, ::named).timelineEntries

        // A timeline shows the entry of shortest validity: the fresh one while it lasts.
        assertNull(dimmed.validity)
        assertEquals("stale", dimmed.layout?.root?.name())
        assertEquals(RECEIVED_AT, fresh.validity?.startMillis)
        assertEquals(staleAtMillis(RECEIVED_AT), fresh.validity?.endMillis)
        assertEquals("fresh", fresh.layout?.root?.name())
    }

    @Test
    fun `with no cook followed, the tile never goes stale`() {
        val received = Received(WatchCooks(sentAtMillis = RECEIVED_AT, cooks = emptyList()), RECEIVED_AT)
        val entry = cookTimeline(received, ::named).timelineEntries.single()
        assertNull(entry.validity)
        assertEquals("none", entry.layout?.root?.name())
    }

    @Test
    fun `a probe at rest before a cook under way, the tile shows the cook under way`() {
        val (_, fresh) = cookTimeline(received(AT_REST_THEN_COUNTDOWN), ::labelled).timelineEntries
        assertEquals("Thermomix (2)", fresh.layout?.root?.name())
    }

    @Test
    fun `with nothing under way, the tile shows the first cook relayed`() {
        val (_, fresh) = cookTimeline(received(NOTHING_UNDER_WAY), ::labelled).timelineEntries
        assertEquals("Thermomix", fresh.layout?.root?.name())
    }

    /** A layout that says which one [cookTimeline] asked for. */
    private fun named(cook: WatchCook?, stale: Boolean): LayoutElement =
        Text.Builder().setText(StringProp.Builder(if (cook == null) "none" else if (stale) "stale" else "fresh").build()).build()

    /** A layout that names the cook [cookTimeline] laid out. */
    private fun labelled(cook: WatchCook?, @Suppress("UNUSED_PARAMETER") stale: Boolean): LayoutElement =
        Text.Builder().setText(StringProp.Builder(cook?.label ?: "none").build()).build()

    private fun LayoutElement.name(): String? = (this as? Text)?.text?.value
}

/**
 * The tile (docs/UX.md › On a paired watch), inflated by the system's tile renderer, on a large and a
 * small round watch, in English and in French.
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
abstract class CookTileScreenshot(private val size: String, private val language: String) {
    @get:Rule
    val compose = createComposeRule()

    private val defaultZone = TimeZone.getDefault()

    @Before
    fun configure() {
        RuntimeEnvironment.setQualifiers("+$language")
        TimeZone.setDefault(ZONE)
    }

    @After
    fun restore() = TimeZone.setDefault(defaultZone)

    @Test
    fun countdown() = capture("watch-tile-countdown", WatchCook(state = COUNTDOWN), stale = false)

    /** The phone unheard for two minutes: what it last said, dimmed. */
    @Test
    fun stale() = capture("watch-tile-stale", WatchCook(state = COUNTDOWN), stale = true)

    /** Two cooks followed: the tile shows the first, under its probe's name. */
    @Test
    fun twoCooks() = capture("watch-tile-two-cooks", TWO_COOKS.first(), stale = false)

    @Test
    fun nothingFollowed() = capture("watch-tile-nothing-followed", null, stale = false)

    private fun capture(name: String, cook: WatchCook?, stale: Boolean) {
        val context = RuntimeEnvironment.getApplication()
        val layout = Layout.fromLayoutElement(
            materialScope(context, deviceParameters(), allowDynamicTheme = false) { cookTileLayout(cook, stale) },
        )
        compose.setContent {
            RoundScreen {
                AndroidView(
                    factory = { FrameLayout(it) },
                    modifier = Modifier.fillMaxSize(),
                    update = { TileRenderer(it.context, it.context.mainExecutor) {}.inflateAsync(layout, RESOURCES, it) },
                )
            }
        }
        compose.onRoot().captureRoboImage("$name-$size-$language.png")
    }

    /** The screen Robolectric emulates, with the renderer of the oldest watch the app runs on. */
    private fun deviceParameters(): DeviceParameters {
        val resources = RuntimeEnvironment.getApplication().resources
        return DeviceParameters.Builder()
            .setScreenWidthDp(resources.configuration.screenWidthDp)
            .setScreenHeightDp(resources.configuration.screenHeightDp)
            .setScreenDensity(resources.displayMetrics.density)
            .setFontScale(1f)
            .setScreenShape(DeviceParametersBuilders.SCREEN_SHAPE_ROUND)
            .setDevicePlatform(DeviceParametersBuilders.DEVICE_PLATFORM_WEAR_OS)
            .setRendererSchemaVersion(VersionInfo.Builder().setMajor(1).setMinor(300).build())
            .build()
    }

    private companion object {
        /** The tile shows no image. */
        val RESOURCES: Resources = Resources.Builder().setVersion("1").build()
    }
}

@Config(sdk = [SCREENSHOT_SDK], qualifiers = RobolectricDeviceQualifiers.WearOSLargeRound)
class CookTileLargeScreenshotTest(language: String) : CookTileScreenshot("large", language) {
    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun languages(): List<String> = LANGUAGES
    }
}

@Config(sdk = [SCREENSHOT_SDK], qualifiers = RobolectricDeviceQualifiers.WearOSSmallRound)
class CookTileSmallScreenshotTest(language: String) : CookTileScreenshot("small", language) {
    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun languages(): List<String> = LANGUAGES
    }
}
