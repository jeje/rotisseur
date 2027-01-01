// What the phone relays of its cooks to the watch companion (`watch-companion`): the values of each
// cook's notification, as the phone's core and monitoring computed them, field for field. The
// watch puts them in words and lays them out; it computes none of them.
package org.rotisseur.watchmessage

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

/** The paths and the capability that link the phone's relay and the watch companion. */
object WatchPaths {
    /** The phone's cooks, from the phone to the watch. */
    const val COOKS = "/rotisseur/cook"

    /** The watch asking for the phone's cooks, when its companion starts. */
    const val REQUEST = "/rotisseur/cook/request"

    /** The capability the watch companion declares, so that the phone sends only to watches that have it. */
    const val CAPABILITY = "rotisseur_watch"
}

/**
 * The phone's cooks at [sentAtMillis], on the phone's wall clock, the [sequence]th message of the
 * relay's [run]: the watch drops a message older than the fresh one it holds, see [isNewerThan]. No
 * cook says that the phone follows none. A phone whose relay numbers nothing, as the first release
 * that relays, sends neither number, read as 0.
 */
@Serializable
data class WatchCooks(
    val sentAtMillis: Long,
    val cooks: List<WatchCook>,
    /** The relay's run: drawn at random when the phone's process starts, never 0. */
    val run: Long = 0,
    /** The message's rank in its [run], from 1. */
    val sequence: Long = 0,
)

/**
 * One cook: its probe's [label] only when the phone follows several, as the phone's notification
 * names a probe only then; never an address or another identifier of the probe.
 */
@Serializable
data class WatchCook(val label: String? = null, val state: WatchState)

/** A cook under way or ended, as the phone's notification shows it. */
@Serializable
sealed interface WatchState {
    /** Under way: the phone's ongoing notification, E1 to E5. */
    @Serializable
    @SerialName("ongoing")
    data class Ongoing(
        val coreCelsius: Int?,
        val targetCelsius: Int?,
        val line: WatchLine,
        val progress: WatchProgress?,
        /** The Live Update chip's text, which the complication shows; null for none. */
        val chip: String?,
        val ambientCelsius: Int?,
        val elapsedMinutes: Int?,
    ) : WatchState

    /** Ended: the summary, E8, and the core while it cools and the probe is heard. */
    @Serializable
    @SerialName("ended")
    data class Ended(
        val targetCelsius: Int?,
        val targetReached: Boolean,
        val minutesToTarget: Int?,
        val peakCoreCelsius: Int?,
        val coreCelsius: Int?,
    ) : WatchState
}

/** The ongoing notification's line, by stage or by link. */
@Serializable
sealed interface WatchLine {
    /** No cook under way. */
    @Serializable
    @SerialName("no-cook")
    data object NoCook : WatchLine

    /** A target set, the cook not started. */
    @Serializable
    @SerialName("not-started")
    data object NotStarted : WatchLine

    /** The core estimating, cooking for [elapsedMinutes]. */
    @Serializable
    @SerialName("estimating")
    data class Estimating(val elapsedMinutes: Int?) : WatchLine

    /** About [minutes] left. */
    @Serializable
    @SerialName("about")
    data class About(val minutes: Int) : WatchLine

    /**
     * [minutesLeft], rounded up as the phone shows them, and the time the dish will be ready,
     * [readyAtMillis] on the phone's wall clock: the two devices share no monotonic clock.
     */
    @Serializable
    @SerialName("countdown")
    data class Countdown(val minutesLeft: Int, val readyAtMillis: Long) : WatchLine

    /** The target reached, in [minutesToTarget] when the core has a time to target. */
    @Serializable
    @SerialName("target-reached")
    data class TargetReached(val minutesToTarget: Int?) : WatchLine

    /** The probe lost. */
    @Serializable
    @SerialName("probe-lost")
    data object ProbeLost : WatchLine

    /** The charger serving two devices already. */
    @Serializable
    @SerialName("charger-busy")
    data object ChargerBusy : WatchLine
}

/** The progress from the starting core to the target: [current] out of [max]. */
@Serializable
data class WatchProgress(val max: Int, val current: Int) {
    val reached: Boolean get() = current >= max
}

private val json = Json {
    ignoreUnknownKeys = true
    classDiscriminator = "type"
}

/** This message as the bytes the phone sends. */
fun WatchCooks.encode(): ByteArray = json.encodeToString(WatchCooks.serializer(), this).encodeToByteArray()

/**
 * The message in [bytes], or null when they hold none this watch app reads: a newer phone's fields
 * are skipped, but a stage it does not know drops the whole message.
 */
fun decodeWatchCooks(bytes: ByteArray): WatchCooks? = try {
    json.decodeFromString(WatchCooks.serializer(), bytes.decodeToString())
} catch (_: SerializationException) {
    null
} catch (_: IllegalArgumentException) {
    null
}
