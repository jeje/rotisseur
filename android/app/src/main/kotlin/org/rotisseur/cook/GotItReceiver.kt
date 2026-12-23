// "Got it" on E6, from the phone or a watch (`cook-alerts` › Target reached; design.md, D-73).
package org.rotisseur.cook

import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * Silences the target-reached alert of a probe and has its monitoring take note: the alert goes
 * even when no service monitors the probe any more, since an alert never rings on unanswered.
 */
class GotItReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val address = intent.getStringExtra(MonitorService.EXTRA_ADDRESS) ?: return
        context.getSystemService(NotificationManager::class.java).cancel(address, ProbeNotice.TARGET_REACHED.id)
        MonitorService.acknowledge(context, address)
    }
}
