// `cook-monitoring › Reconnection to a gateway`: when Android's connectivity service says that the
// phone is back on a network a gateway may be on.
package org.rotisseur.system

import android.net.ConnectivityManager
import android.net.Network
import kotlin.test.Test
import kotlin.test.assertEquals
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowNetwork

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [MIN_SDK, RECENT_SDK])
class LocalNetworkWatchTest {
    private val connectivity = RuntimeEnvironment.getApplication().getSystemService(ConnectivityManager::class.java)
    private val present: Network = checkNotNull(connectivity.activeNetwork)
    private val another: Network = ShadowNetwork.newInstance(4_242)
    private var backs = 0
    private val watch = LocalNetworkWatch(connectivity).watch { backs++ }
    private val android = shadowOf(connectivity).networkCallbacks.single()

    @Test
    fun `the network the phone is on already is not one it joins`() {
        android.onAvailable(present)

        assertEquals(0, backs)
    }

    @Test
    fun `back on the same network`() {
        android.onAvailable(present)
        android.onLost(present)
        android.onAvailable(present)

        assertEquals(1, backs)
    }

    @Test
    fun `another network joined`() {
        android.onAvailable(present)
        android.onAvailable(another)

        assertEquals(1, backs)
    }

    @Test
    fun `nothing asked of Android once closed`() {
        watch.close()

        assertEquals(emptySet(), shadowOf(connectivity).networkCallbacks)
    }
}
