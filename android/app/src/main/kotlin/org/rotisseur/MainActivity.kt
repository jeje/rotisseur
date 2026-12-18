package org.rotisseur

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import uniffi.rotisseur_uniffi.DriverInfo
import uniffi.rotisseur_uniffi.drivers

/** The app's skeleton: the probe drivers the core knows, read through its bindings. */
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val drivers = drivers()
        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                Surface(Modifier.fillMaxSize()) {
                    DriverList(drivers)
                }
            }
        }
    }
}

@Composable
private fun DriverList(drivers: List<DriverInfo>) {
    LazyColumn(contentPadding = WindowInsets.safeDrawing.asPaddingValues()) {
        items(drivers, key = { it.key }) { driver ->
            ListItem(supportingContent = { Text(driver.key) }) { Text(driver.name) }
        }
    }
}
