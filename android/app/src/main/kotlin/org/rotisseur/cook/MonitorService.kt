// The foreground service of type `connectedDevice` that holds the probes' connections, over Bluetooth
// or through their gateways, while their cooks are monitored, screen off and app in the background
// (`cook-monitoring` › Background monitoring). It runs the timer that calls the core every second,
// shows each cook's ongoing notification, the one Android requires among them, raises and withdraws
// the alerts of the core's cook events (`cook-notification`, `cook-alerts`), and stops once no probe
// is monitored. It keeps its probes on disk: a service Android killed comes back with them,
// `START_STICKY`, and monitors them again; so does the app's process when it starts, or when a
// watched probe's charger appears, since Android does not always restart the service. When Bluetooth
// comes back on, it has its links connect again.
package org.rotisseur.cook

import android.Manifest
import android.app.ForegroundServiceStartNotAllowedException
import android.app.Notification
import android.app.Service
import android.bluetooth.BluetoothAdapter
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import org.rotisseur.monitoring.AlertChange
import org.rotisseur.monitoring.CookNotification
import org.rotisseur.monitoring.CookStage
import org.rotisseur.monitoring.Ending
import org.rotisseur.monitoring.LinkView
import org.rotisseur.monitoring.MonitorState
import org.rotisseur.monitoring.StreamState
import org.rotisseur.monitoring.notification
import org.rotisseur.monitoring.sameAs
import org.rotisseur.system.EndedProbesFile
import org.rotisseur.system.GattProbeLink
import org.rotisseur.system.KeptProbe
import org.rotisseur.system.MonitoredProbesFile
import org.rotisseur.system.NothingToMonitor
import org.rotisseur.system.NothingToMonitorFile
import org.rotisseur.system.StreamProbeLink
import org.rotisseur.system.holds
import org.rotisseur.system.missingLocalNetwork
import org.rotisseur.ui.R as UiR
import uniffi.rotisseur_uniffi.BindingException

/** Builds the link of a probe, for the service, with what a previous run kept of its cook. */
fun interface ProbeLinkFactory {
    fun link(context: Context, kept: KeptProbe): ProbeLink
}

class MonitorService : Service() {
    private val links = linkedMapOf<String, ProbeLink>()
    private val notified = mutableMapOf<String, Int>()

    /** The ongoing notification last posted, by probe: Android is told only of a change. */
    private val posted = mutableMapOf<String, MonitorState?>()

    /** Whether that notification names its probe, by probe: only while several cooks are followed. */
    private val named = mutableMapOf<String, Boolean>()

    /** The probes whose cook ended and whose summary, E8, was posted while monitoring goes on. */
    private val summarized = mutableSetOf<String>()

    /** The gateway's stream that the lost alert of each probe was posted with, while it is out. */
    private val lostThrough = mutableMapOf<String, StreamState?>()
    private lateinit var notifications: CookNotifications
    private val kept = mutableMapOf<String, KeptProbe>()
    private val file by lazy { MonitoredProbesFile(this) }
    private val ended by lazy { EndedProbesFile(this) }
    private val idle by lazy { NothingToMonitorFile(this) }

    /** The probes forgotten while monitored: their monitoring ends without holding them. */
    private val forgetting = mutableSetOf<String>()
    private var nextNotification = FIRST_NOTIFICATION

    /** The latest start Android delivered: stopping at it leaves running a start still on its way. */
    private var lastStart = 0

    /**
     * Whether a start asked with `startForegroundService` still waits for the service to go in the
     * foreground: Android ends the app when such a service stops before it does.
     */
    private var foregroundOwed = false

    /** The notification the service is in the foreground under, which only leaving it removes. */
    private var foreground: Int? = null
    private val handler = Handler(Looper.getMainLooper())
    private val ticking = object : Runnable {
        override fun run() {
            tick()
            if (links.isNotEmpty()) handler.postDelayed(this, TICK_MILLIS)
        }
    }

    private val bluetoothState = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.getIntExtra(BluetoothAdapter.EXTRA_STATE, BluetoothAdapter.ERROR) == BluetoothAdapter.STATE_ON) {
                links.values.forEach(ProbeLink::bluetoothOn)
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        notifications = CookNotifications(this)
        notifications.createChannels()
        notifications.cancelOngoing()
        ContextCompat.registerReceiver(
            this,
            bluetoothState,
            IntentFilter(BluetoothAdapter.ACTION_STATE_CHANGED),
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        lastStart = startId
        // A service that monitors a probe is in the foreground already.
        if (intent?.action in FOREGROUND_ACTIONS && links.isEmpty()) foregroundOwed = true
        if (intent == null) {
            // Android restarted the service it killed: its probes come back from disk.
            monitorKept()
            tick()
            return START_STICKY
        }
        val address = intent.getStringExtra(EXTRA_ADDRESS)
        when (intent.action) {
            ACTION_RESUME -> monitorKept()
            ACTION_MONITOR -> {
                val label = intent.getStringExtra(EXTRA_LABEL)
                val driverKey = intent.getStringExtra(EXTRA_DRIVER)
                if (address != null && label != null && driverKey != null) {
                    // A probe kept on disk, opened before it was resumed, keeps what was kept of its cook.
                    val stored = file.read().firstOrNull { it.probe.address == address }
                    val probe = MonitoredProbe(address, label, driverKey)
                    ended.clear(address)
                    idle.clear(address)
                    monitorAll(listOf(stored?.copy(probe = probe) ?: KeptProbe(probe, acknowledged = false)))
                }
            }
            ACTION_ACKNOWLEDGE -> if (address != null) {
                links[address]?.acknowledge()
                // Withdrawn even with no probe monitored: an alert never rings on unanswered.
                notifications.cancel(address, ProbeNotice.TARGET_REACHED)
            }
            ACTION_RETRY -> address?.let(links::get)?.retry()
            ACTION_STOP -> address?.let(links::get)?.stop(Ending.STOPPED)
            ACTION_FORGET -> address?.let { forgotten ->
                links[forgotten]?.let { link ->
                    forgetting += forgotten
                    link.stop(Ending.STOPPED)
                }
            }
            ACTION_DONE -> address?.let(links::get)?.stop(Ending.DONE)
        }
        tick()
        return START_STICKY
    }

    override fun onDestroy() {
        handler.removeCallbacks(ticking)
        unregisterReceiver(bluetoothState)
        // Destroyed in order, not killed: its probes are no longer monitored.
        links.keys.forEach(file::forget)
        links.values.forEach(ProbeLink::close)
        links.clear()
        // No alert or progress outlives the monitoring that kept it up to date, nor a summary that
        // opens a cook screen.
        notified.forEach { (address, id) -> withdraw(address, id) }
        notified.clear()
        summarized.forEach { notifications.cancel(it, ProbeNotice.ENDED) }
        summarized.clear()
        Monitors.publish(emptyMap())
        super.onDestroy()
    }

    /** Monitors again the probes kept on disk that this service does not monitor yet. */
    private fun monitorKept() {
        // Without the permission a probe needs, or with Android refusing the foreground, the probes
        // stay on disk: the person opens them again, as before the service was killed.
        monitorAll(file.read().filter { it.probe.address !in links && canMonitor(this, it.probe) })
    }

    /**
     * Monitors [probes]. With Android refusing the foreground, none is: the ones kept on disk stay
     * there, and the service stops once it has handled its start.
     */
    private fun monitorAll(probes: List<KeptProbe>) {
        try {
            probes.forEach(::monitor)
        } catch (refused: ForegroundServiceStartNotAllowedException) {
            Log.w(TAG, "Android refused to monitor in the foreground", refused)
            links.values.forEach(ProbeLink::close)
            links.clear()
        }
    }

    /**
     * Monitors [probe]; one already monitored is woken instead, see [ProbeLink.wake]. A link whose
     * monitoring ended since the last tick is let go first, and the probe monitored anew.
     */
    private fun monitor(kept: KeptProbe) {
        val probe = kept.probe
        links[probe.address]?.let { link ->
            val state = link.state(SystemClock.elapsedRealtime())
            val ending = state.ended ?: return link.wake()
            end(link, state, ending)
        }
        if (!canMonitor(this, probe)) return
        val link = try {
            factory.link(this, kept)
        } catch (unknown: BindingException) {
            // A driver this version of the app does not have: the probe cannot be monitored, and
            // is not kept, or every restart would fail on it again.
            Log.w(TAG, "No driver to monitor the probe with", unknown)
            file.forget(probe.address)
            return
        }
        val id = nextNotification++
        // Named when another probe is monitored already; that one's is named on the next tick.
        val several = links.isNotEmpty()
        val shown = notifications.ongoing(probe, null, several)
        if (links.isEmpty()) {
            try {
                ServiceCompat.startForeground(this, id, shown, ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE)
            } catch (refused: ForegroundServiceStartNotAllowedException) {
                link.close()
                throw refused
            }
            foreground = id
            foregroundOwed = false
        } else {
            notifications.post(id, shown)
        }
        // Once monitoring starts, not before: with Android refusing the foreground, they stay. A
        // summary left by an earlier cook of this probe goes: a new one starts. So do the alerts a
        // service Android killed left: this link's core never raised them, so it would never
        // withdraw them, and raises its own if they are still due.
        notifications.cancel(probe.address, ProbeNotice.ENDED)
        notifications.cancel(probe.address, ProbeNotice.TARGET_REACHED)
        notifications.cancel(probe.address, ProbeNotice.PROBE_LOST)
        notified[probe.address] = id
        posted[probe.address] = null
        named[probe.address] = several
        keep(kept)
        links[probe.address] = link
        link.start()
        handler.removeCallbacks(ticking)
        handler.postDelayed(ticking, TICK_MILLIS)
    }

    /**
     * Calls every link on the timer, publishes their states, updates their notifications and
     * alerts, and lets the ended ones go.
     */
    private fun tick() {
        val now = SystemClock.elapsedRealtime()
        val shown = linkedMapOf<String, MonitorReading>()
        for (link in links.values.toList()) {
            link.tick(now)
            val state = link.state(now)
            val ending = state.ended
            if (ending == null) {
                // Not once monitoring ends: an alert raised then would ring, then go at once.
                alert(link.probe, link.takeAlerts(), state.stream)
                summarize(link.probe, state)
                shown[link.probe.address] = MonitorReading(link.probe, state, now)
                keepCook(link.probe, state)
                show(link.probe, state)
            } else {
                end(link, state, ending)
            }
        }
        Monitors.publish(shown)
        if (links.isEmpty()) stopIdle()
    }

    /**
     * Stops the service, which monitors nothing, unless a start Android has not delivered yet
     * keeps it. A start that still waits for the foreground gets it first, for a moment: Android
     * shows a connected-device service's notification only after some seconds.
     */
    private fun stopIdle() {
        if (foregroundOwed) {
            foregroundOwed = false
            try {
                val placeholder = Notification.Builder(this, CookNotifications.CHANNEL_ONGOING).setSmallIcon(UiR.drawable.ic_notification).build()
                ServiceCompat.startForeground(this, IDLE_NOTIFICATION, placeholder, ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE)
            } catch (refused: RuntimeException) {
                Log.w(TAG, "Android refused the foreground to a service about to stop", refused)
            }
        }
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        foreground = null
        stopSelf(lastStart)
    }

    /** Withdraws the ongoing notification [id] of the probe at [address], and its alerts. */
    private fun withdraw(address: String, id: Int) {
        notifications.cancel(id)
        notifications.cancel(address, ProbeNotice.TARGET_REACHED)
        notifications.cancel(address, ProbeNotice.PROBE_LOST)
    }

    /**
     * Posts the ongoing notification of [probe] when what it says changed: a countdown's minutes
     * left, or the minute of the phone's clock it ends in, so at most twice a minute. So does its
     * probe's name once the count of cooks crosses one.
     */
    private fun show(probe: MonitoredProbe, state: MonitorState) {
        val id = notified[probe.address] ?: return
        val content = state.notification()
        val several = links.size > 1
        // Not shown without the permission: the next tick shows it once the person allows it.
        if (!notifications.canPost()) return
        val toWallClock = wallClock(0)
        val minuteOf = { atMillis: Long -> (atMillis + toWallClock) / 60_000 }
        if (content.sameAs(posted[probe.address]?.notification(), minuteOf) && named[probe.address] == several) return
        posted[probe.address] = state
        named[probe.address] = several
        notifications.post(id, notifications.ongoing(probe, state, several))
    }

    /**
     * E6 and E7, raised or withdrawn as the core's cook events say; "Got it" also withdraws E6.
     * Through a gateway, its [stream] gives E7 its words, which change in silence with the link that
     * is broken. Swiped away, E7 stays away.
     */
    private fun alert(probe: MonitoredProbe, changes: List<AlertChange>, stream: StreamState?) {
        if (probe.address !in notified) return
        for (change in changes) {
            when (change) {
                is AlertChange.TargetReached ->
                    notifications.post(probe, ProbeNotice.TARGET_REACHED, notifications.targetReached(probe, change.targetCelsius))
                AlertChange.ProbeLost -> {
                    lostThrough[probe.address] = stream
                    notifications.post(probe, ProbeNotice.PROBE_LOST, notifications.probeLost(probe, stream))
                }
                AlertChange.ProbeLostWithdrawn -> {
                    lostThrough.remove(probe.address)
                    notifications.cancel(probe.address, ProbeNotice.PROBE_LOST)
                }
                AlertChange.TargetReachedWithdrawn -> notifications.cancel(probe.address, ProbeNotice.TARGET_REACHED)
            }
        }
        if (probe.address !in lostThrough || lostThrough[probe.address] == stream) return
        lostThrough[probe.address] = stream
        if (!notifications.isShown(probe.address, ProbeNotice.PROBE_LOST)) return
        notifications.post(probe, ProbeNotice.PROBE_LOST, notifications.probeLost(probe, stream, reworded = true))
    }

    /**
     * E8 once the cook of [probe] ended, posted once, apart from the ongoing notification, which
     * follows the cool-down's core; withdrawn when a new cook starts. Swiped away, it stays away.
     */
    private fun summarize(probe: MonitoredProbe, state: MonitorState) {
        if (probe.address !in notified) return
        val summary = state.notification() as? CookNotification.Ended
        if (summary == null) {
            if (summarized.remove(probe.address)) notifications.cancel(probe.address, ProbeNotice.ENDED)
            return
        }
        // Not posted without the permission: the next tick posts it once the person allows it.
        if (probe.address in summarized || !notifications.canPost()) return
        summarized += probe.address
        notifications.post(probe, ProbeNotice.ENDED, notifications.ended(probe, summary.copy(coreCelsius = null), monitored = true))
    }

    private fun end(link: ProbeLink, state: MonitorState, ending: Ending) {
        val probe = link.probe
        val address = probe.address
        val heard = state.link == LinkView.Heard
        links.remove(address)
        posted.remove(address)
        named.remove(address)
        lostThrough.remove(address)
        link.close()
        kept.remove(address)
        file.forget(address)
        // Ended away from its charger, the probe waits to be back in it to start on its own again;
        // unheard, its charger may already be out of sight, and Android says so no more. A probe
        // followed through its gateway never starts on its own.
        when {
            forgetting.remove(address) || probe.throughGateway || ending !in AWAY_FROM_CHARGER -> ended.clear(address)
            heard -> ended.ended(address)
            else -> ended.ended(address, chargerGoneSinceMillis = System.currentTimeMillis())
        }
        // Ended with nothing to monitor, the list says so and why, and its message waits for the list
        // to show.
        if (ending == Ending.NOTHING_TO_MONITOR) {
            idle.ended(address, if (heard) NothingToMonitor.Cause.NO_COOK else NothingToMonitor.Cause.NO_SIGNAL)
        } else {
            idle.clear(address)
        }
        val endedId = notified.remove(address)
        val wasSummarized = summarized.remove(address)
        endedId?.let { id ->
            withdraw(address, id)
            // E8 outlives monitoring once its cook ended, whether the probe went back in its
            // charger or its cool-down's 2 hours passed, its touch now opening the app; updated
            // quietly, or posted when the cook ended on this very tick. Swiped away, it stays away;
            // "Stop following" and "Done" take it away.
            val summary = state.notification() as? CookNotification.Ended
            when {
                ending !in SUMMARY_KEPT || summary == null -> notifications.cancel(address, ProbeNotice.ENDED)
                wasSummarized && !notifications.isShown(address, ProbeNotice.ENDED) -> Unit
                else -> notifications.post(probe, ProbeNotice.ENDED, notifications.ended(probe, summary.copy(coreCelsius = null), monitored = false))
            }
        }
        Monitors.ended(address, ending)
        // The service's own notification goes with its probe: another probe's takes its place.
        val next = links.values.firstOrNull() ?: return
        val id = checkNotNull(notified[next.probe.address])
        val several = links.size > 1
        val shown = notifications.ongoing(next.probe, posted[next.probe.address], several)
        named[next.probe.address] = several
        try {
            ServiceCompat.startForeground(this, id, shown, ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE)
            foreground = id
        } catch (refused: RuntimeException) {
            Log.w(TAG, "Android refused to move the foreground to the next probe", refused)
            // The service stays in the foreground under the ended probe's notification, which
            // Android does not let it withdraw: the next probe's shows there instead of twice.
            val held = foreground
            if (held != null && held == endedId) {
                notifications.cancel(id)
                notifications.post(held, shown)
                notified[next.probe.address] = held
            }
        }
    }

    /**
     * Keeps on disk what a restart cannot learn again of a cook under way: "Got it" while the
     * target is reached, forgotten once a new cook starts, and the core the cook started from.
     */
    private fun keepCook(probe: MonitoredProbe, state: MonitorState) {
        val stage = state.stage
        val acknowledged = when (stage) {
            is CookStage.TargetReached -> stage.acknowledged
            // No cook known yet, after a restart, says nothing about a "Got it" given before.
            CookStage.NoCook -> kept[probe.address]?.acknowledged ?: false
            else -> false
        }
        val cook = KeptProbe(probe, acknowledged, state.values.startCoreCelsius)
        if (kept[probe.address] != cook) keep(cook)
    }

    private fun keep(probe: KeptProbe) {
        kept[probe.probe.address] = probe
        file.keep(probe)
    }

    companion object {
        private const val TAG = "MonitorService"
        private const val FIRST_NOTIFICATION = 1
        private const val IDLE_NOTIFICATION = Int.MAX_VALUE
        private const val TICK_MILLIS = 1_000L
        internal const val ACTION_MONITOR = "org.rotisseur.action.MONITOR"
        internal const val ACTION_RESUME = "org.rotisseur.action.RESUME"
        internal const val ACTION_ACKNOWLEDGE = "org.rotisseur.action.ACKNOWLEDGE"
        internal const val ACTION_RETRY = "org.rotisseur.action.RETRY"
        internal const val ACTION_STOP = "org.rotisseur.action.STOP"
        internal const val ACTION_FORGET = "org.rotisseur.action.FORGET"
        internal const val ACTION_DONE = "org.rotisseur.action.DONE"
        internal const val EXTRA_ADDRESS = "address"
        internal const val EXTRA_LABEL = "label"
        internal const val EXTRA_DRIVER = "driver"
        private val FOREGROUND_ACTIONS = setOf(ACTION_MONITOR, ACTION_RESUME)

        /** The endings the person chose with the probe out of its charger. */
        private val AWAY_FROM_CHARGER = setOf(Ending.STOPPED, Ending.DONE, Ending.COOL_DOWN_OVER)

        /** The endings that leave a cook's summary behind them, once its cook ended. */
        private val SUMMARY_KEPT = setOf(Ending.DOCKED, Ending.COOL_DOWN_OVER)

        /** How the service builds its links: over Bluetooth, through a gateway, or a test's. */
        internal var factory: ProbeLinkFactory = ProbeLinkFactory { context, kept ->
            if (kept.probe.throughGateway) {
                StreamProbeLink(StreamProbeLink.streams(context), kept.probe, kept.acknowledged, kept.startCoreCelsius)
            } else {
                GattProbeLink(context, kept.probe, kept.acknowledged, kept.startCoreCelsius)
            }
        }

        /**
         * Monitors [probe], from a screen the person sees: Android lets it start the service then.
         * Returns false without the permission the probe needs, see [canMonitor], or when Android
         * refuses the start.
         */
        fun monitor(context: Context, probe: MonitoredProbe): Boolean {
            if (!canMonitor(context, probe)) return false
            val intent = Intent(context, MonitorService::class.java)
                .setAction(ACTION_MONITOR)
                .putExtra(EXTRA_ADDRESS, probe.address)
                .putExtra(EXTRA_LABEL, probe.label)
                .putExtra(EXTRA_DRIVER, probe.driverKey)
            return try {
                ContextCompat.startForegroundService(context, intent)
                true
            } catch (refused: IllegalStateException) {
                // ForegroundServiceStartNotAllowedException, or the background start refused: from
                // a charger appearing while Android allows no start, the probe waits for the next.
                Log.w(TAG, "Android refused to start monitoring", refused)
                false
            }
        }

        /**
         * Monitors again the probes kept on disk that no service monitors, when the app's process
         * starts or a watched probe's charger appears: Android does not always restart the service
         * it killed. Nothing kept, nothing left to monitor or no permission for it: it starts
         * nothing. A start Android refuses leaves the probes on disk, for the next chance.
         */
        fun resume(context: Context) {
            val monitored = Monitors.probes.value.keys
            val waiting = MonitoredProbesFile(context).read().map(KeptProbe::probe).filter { it.address !in monitored }
            if (waiting.none { canMonitor(context, it) }) return
            try {
                ContextCompat.startForegroundService(context, Intent(context, MonitorService::class.java).setAction(ACTION_RESUME))
            } catch (refused: IllegalStateException) {
                // ForegroundServiceStartNotAllowedException, or the background start refused.
                Log.w(TAG, "Android refused to resume monitoring", refused)
            }
        }

        /**
         * Whether the person allowed what following [probe] takes: connecting to its charger, or
         * reaching its gateway on the local network, which needs no Bluetooth. Android also wants
         * one of them for a service of type `connectedDevice`; `CHANGE_NETWORK_STATE`, granted at
         * installation, satisfies it for a person who never allowed Bluetooth.
         */
        private fun canMonitor(context: Context, probe: MonitoredProbe): Boolean =
            if (probe.throughGateway) {
                context.missingLocalNetwork().isEmpty()
            } else {
                context.holds(Manifest.permission.BLUETOOTH_CONNECT)
            }

        /**
         * "Got it" on C6 or E6 for the probe at [address]. With no service monitoring it, as when
         * Android ended the app's process, it is kept on disk for the service that resumes the
         * probe, or its core would raise E6 again.
         */
        fun acknowledge(context: Context, address: String) {
            if (address in Monitors.probes.value) return send(context, ACTION_ACKNOWLEDGE, address)
            val file = MonitoredProbesFile(context)
            file.read().firstOrNull { it.probe.address == address }?.let { file.keep(it.copy(acknowledged = true)) }
        }

        /** "Try again" on D8 for the probe at [address]. */
        fun retry(context: Context, address: String) = send(context, ACTION_RETRY, address)

        /** "Stop following" the probe at [address]. */
        fun stop(context: Context, address: String) = send(context, ACTION_STOP, address)

        /**
         * The probe at [address] was forgotten: its monitoring ends, and it is no longer kept to
         * monitor again when the process starts.
         */
        fun forgotten(context: Context, address: String) {
            MonitoredProbesFile(context).forget(address)
            EndedProbesFile(context).clear(address)
            NothingToMonitorFile(context).clear(address)
            send(context, ACTION_FORGET, address)
        }

        /** "Done" on C7 for the probe at [address]. */
        fun done(context: Context, address: String) = send(context, ACTION_DONE, address)

        private fun send(context: Context, action: String, address: String) {
            // Only while the service runs: a command for a probe no longer monitored has nothing to do.
            if (address !in Monitors.probes.value) return
            context.startService(Intent(context, MonitorService::class.java).setAction(action).putExtra(EXTRA_ADDRESS, address))
        }
    }
}
