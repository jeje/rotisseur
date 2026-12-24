// `app-identity` › Adaptive launcher icon: Android loads the app's icon as an adaptive icon, the
// logo on plain teal, with a monochrome layer for themed icons.
package org.rotisseur

import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.ColorDrawable
import android.os.Build
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.rotisseur.system.MIN_SDK
import org.rotisseur.system.RECENT_SDK

/** The logo's teal. */
private const val TEAL = 0xFF134B4F.toInt()

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [MIN_SDK, RECENT_SDK])
class LauncherIconTest {
    private val context = RuntimeEnvironment.getApplication()

    @Test
    fun `launcher icon loaded - the logo on plain teal, with a monochrome layer`() {
        // The icon the manifest names, as Android loads it.
        val icon = assertIs<AdaptiveIconDrawable>(context.getDrawable(context.applicationInfo.icon))

        assertEquals(TEAL, assertIs<ColorDrawable>(icon.background).color)
        assertNotNull(icon.foreground)
        // Themed icons came with Android 13, and their layer with them.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) assertNotNull(icon.monochrome)
    }
}
