// The watch app's one screen. Opening it asks the phone for its cooks (`watch-companion` › When
// the phone sends).
package org.rotisseur.wear

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch

/** Shows the relayed cooks, and asks the phone for them each time it comes to the front. */
class CookActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val store = WatchStore.of(this)
        setContent {
            val received by store.received.collectAsStateWithLifecycle()
            val stale by rememberStale(received)
            WatchTheme { CookScreen(received?.cooks?.cooks.orEmpty(), stale) }
        }
    }

    override fun onStart() {
        super.onStart()
        lifecycleScope.launch { requestCooks(this@CookActivity) }
    }
}
