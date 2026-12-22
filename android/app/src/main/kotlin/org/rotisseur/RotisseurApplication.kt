// The app's process. When it starts, the probes kept on disk come back to the monitoring service:
// Android does not always restart the service it killed with the process (`cook-monitoring` ›
// Monitoring survives the app's process).
package org.rotisseur

import android.app.Application
import org.rotisseur.cook.MonitorService

class RotisseurApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        MonitorService.resume(this)
    }
}
