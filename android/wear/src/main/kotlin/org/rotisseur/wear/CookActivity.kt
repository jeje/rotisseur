// The watch app's one screen. Opening it asks the phone for its cooks (`watch-companion` › When
// the phone sends), and, the first time, for the permission the ongoing activity needs.
package org.rotisseur.wear

import android.Manifest
import android.annotation.SuppressLint
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch

/** Shows the relayed cooks, and asks the phone for them each time it comes to the front. */
class CookActivity : ComponentActivity() {
    // Granted: the ongoing activity shows the cook held at once, without waiting for the next message.
    // The lint warns of the old fragment's result bug, which hits a FragmentActivity's fragments; this
    // screen is a ComponentActivity, which the fragment the libraries bring does not take part in.
    @SuppressLint("InvalidFragmentVersionForActivityResult")
    private val askNotifications = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) CookOngoing.update(this, WatchStore.of(this).received.value, System.currentTimeMillis())
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val store = WatchStore.of(this)
        setContent {
            val received by store.received.collectAsStateWithLifecycle()
            val stale by rememberStale(received)
            WatchTheme { CookScreen(received?.cooks?.cooks.orEmpty(), stale) }
        }
        // Asked when the screen opens without it; the system stops showing the prompt after two
        // refusals, and the screen, the tile and the complication work without it.
        if (savedInstanceState == null && !CookOngoing.canPost(this)) {
            askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    override fun onStart() {
        super.onStart()
        lifecycleScope.launch { requestCooks(this@CookActivity) }
    }
}
