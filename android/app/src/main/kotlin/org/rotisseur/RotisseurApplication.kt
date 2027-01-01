// The app's process. When it starts, the probes kept on disk come back to the monitoring service:
// Android does not always restart the service it killed with the process (`cook-monitoring` ›
// Monitoring survives the app's process). The watch relay starts with it, and sends the cooks to a
// nearby watch for as long as the process lives (`watch-companion`).
package org.rotisseur

import android.app.Application
import org.rotisseur.cook.MonitorService
import org.rotisseur.system.WatchRelay

class RotisseurApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        MonitorService.resume(this)
        WatchRelay.start(this)
    }
}
