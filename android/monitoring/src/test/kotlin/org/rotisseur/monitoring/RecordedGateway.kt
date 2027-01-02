// A gateway that hears a probe recording, and writes what its web server streams, as
// esphome/components/rotisseur publishes it: every second, the entities that changed.
package org.rotisseur.monitoring

import java.util.Locale
import org.rotisseur.pairing.event
import uniffi.rotisseur_uniffi.ChannelKind
import uniffi.rotisseur_uniffi.CookState
import uniffi.rotisseur_uniffi.FrameException
import uniffi.rotisseur_uniffi.LinkState
import uniffi.rotisseur_uniffi.ProbeMonitor
import uniffi.rotisseur_uniffi.RemainingTime

/** The gateway of one Thermomix Sensor, its own device, fed by a recording instead of a charger. */
class RecordedGateway : AutoCloseable {
    private val heard = ProbeMonitor(SENSOR)
    private var published = emptyMap<Entity, String?>()
    private var connected = false

    /** The gateway receives [line] of the recording. */
    fun hear(line: Recorded) {
        val at = line.atMillis.toULong()
        if (line.name == null) {
            heard.onDisconnected(at)
            connected = false
            return
        }
        if (!connected) heard.onConnected(at)
        connected = true
        try {
            line.characteristic?.let { heard.onFrame(it, line.value, at) }
        } catch (_: FrameException) {
            // The gateway drops a damaged frame, as the app does.
        }
    }

    /** What the gateway's timer publishes at [atMillis]: the events of the entities that changed. */
    fun publish(atMillis: Long): String {
        heard.tick(atMillis.toULong())
        val entities = entities(atMillis.toULong())
        val changed = entities.filter { (entity, value) -> entity !in published || published[entity] != value }
        // The listing names each entity; the events after it only identify it.
        val listing = published.isEmpty()
        published = entities
        return changed.entries.joinToString("") { (entity, value) -> event("state", entity.data(value, listing)) }
    }

    override fun close() = heard.close()

    private fun entities(now: ULong): Map<Entity, String?> {
        val snapshot = heard.snapshot()
        val cook = snapshot.cook
        fun celsius(kind: ChannelKind) = snapshot.channels.firstOrNull { it.kind == kind }?.celsius?.toString()
        return mapOf(
            Entity("Core temperature", "°C", 1) to celsius(ChannelKind.CORE),
            Entity("Ambient temperature", "°C", 1) to celsius(ChannelKind.AMBIENT),
            Entity("Target temperature", "°C", 1) to cook?.targetCelsius?.toString(),
            Entity("Remaining time", "min") to minutes(heard.remainingTime(now)),
            Entity("Estimate", "s") to cook?.remainingSeconds?.toString(),
            Entity("Elapsed cooking time", "s") to cook?.elapsedCookingSeconds?.toString(),
            Entity("Probe battery", "%") to snapshot.batteryPercent?.toString(),
            Entity("Probe signal", "dBm") to snapshot.signalDbm?.toString(),
            Entity("Link signal", "dBm") to LINK_SIGNAL.takeIf { connected },
            Entity("Cook state") to cook?.state.published(),
            Entity("Link state") to heard.linkState(now).published(),
            Entity("Incomplete data") to "none",
            Entity("Driver") to SENSOR,
        )
    }

    private fun minutes(remaining: RemainingTime): String? = when (remaining) {
        is RemainingTime.Approximate -> remaining.minutes.toString()
        is RemainingTime.Precise -> ((remaining.remainingSeconds + 59u) / 60u).toString()
        RemainingTime.Done -> "0"
        else -> null
    }

    private fun CookState?.published(): String = when (this) {
        null -> "unknown"
        CookState.Idle -> "idle"
        CookState.TargetSet -> "target_set"
        CookState.Cooking -> "cooking"
        CookState.TargetReached -> "target_reached"
        CookState.Resting -> "resting"
        CookState.Ended -> "ended"
        is CookState.Unknown -> "unrecognized"
    }

    private fun LinkState.published(): String = when (this) {
        LinkState.Waiting -> "waiting"
        LinkState.Connected -> "connected"
        is LinkState.Silent -> "silent"
        LinkState.Lost -> "lost"
        LinkState.Docked -> "docked"
    }

    /** An entity of the gateway: a number in [unit] with so many [decimals], or a text without one. */
    private data class Entity(val name: String, val unit: String? = null, val decimals: Int = 0) {
        private val domain = if (unit == null) "text_sensor" else "sensor"

        /** The data of the event that gives [value], null for a sensor without a state. */
        fun data(value: String?, listing: Boolean): String {
            val described = if (listing) """"domain":"$domain","name":"$name",""" else ""
            return """{"id":"$domain/$name",$described${state(value)}}"""
        }

        private fun state(value: String?): String = when {
            value == null -> """"value":null,"state":"NA""""
            unit == null -> """"value":"$value","state":"$value""""
            else -> """"value":$value,"state":"${"%.${decimals}f".format(Locale.ROOT, value.toFloat())} $unit""""
        }
    }

    private companion object {
        /** The charger's signal at the gateway, in dBm. */
        const val LINK_SIGNAL = "-60"
    }
}
