// The first-run wizard without Android (`probe-pairing` › First-run wizard, Scan list; docs/UX.md
// A1 to A6, D1, D9): its steps, the permission cards, and the search with its states. The app
// feeds it Android's answers and draws what it decides.
package org.rotisseur.pairing

import kotlin.time.ComparableTimeMark
import uniffi.rotisseur_uniffi.DriverInfo

/** Who opened the wizard: the app at start with no probe saved, or the person, for one more probe. */
enum class WizardOrigin { FIRST_LAUNCH, PAIR_A_PROBE }

/** The wizard's screens, docs/UX.md A1 to A6; A4 is Android's dialog, drawn over the search. */
enum class WizardStep { WELCOME, PERMISSIONS, SEARCH, PAIRED, BATTERY }

/** A permission card on A2. */
enum class PermissionCard { NEARBY_DEVICES, NOTIFICATIONS }

/**
 * The cards A2 shows: one per permission still missing, none for a permission the phone grants
 * without asking. Nearby devices is needed to search, so while it is missing A2 asks for both.
 * Without it missing, A2 asks for notifications alone, unless the person refused them before:
 * the wizard does not insist, D3 says it on the cook screen. No card skips A2.
 */
fun permissionCards(
    nearbyDevicesMissing: Boolean,
    notificationsMissing: Boolean,
    notificationsRefusedBefore: Boolean,
): List<PermissionCard> = when {
    nearbyDevicesMissing -> listOfNotNull(
        PermissionCard.NEARBY_DEVICES,
        PermissionCard.NOTIFICATIONS.takeIf { notificationsMissing },
    )
    notificationsMissing && !notificationsRefusedBefore -> listOf(PermissionCard.NOTIFICATIONS)
    else -> emptyList()
}

/** The step after A1: A2 while it has a card to show, the search otherwise. */
fun stepAfterWelcome(cards: List<PermissionCard>): WizardStep =
    if (cards.isEmpty()) WizardStep.SEARCH else WizardStep.PERMISSIONS

/** The step after A5: A6 while Android reports the app as battery-optimised, or the end, null. */
fun stepAfterPaired(batteryOptimised: Boolean): WizardStep? =
    if (batteryOptimised) WizardStep.BATTERY else null

/**
 * The wizard's back stack once it shows [step]. Once a probe is paired there is no way back to
 * the search: A5 and A6 each start a stack of their own, and going back from them ends the wizard.
 * A step already on top stays once, so that a second tap before the screen changes adds nothing.
 */
fun List<WizardStep>.forward(step: WizardStep): List<WizardStep> = when {
    lastOrNull() == step -> this
    step == WizardStep.PAIRED || step == WizardStep.BATTERY -> listOf(step)
    else -> this + step
}

/**
 * The back stack once the permissions are granted: the search in place of A2, so that going back
 * from the search skips A2. Unchanged when A2 is no longer on top, as Android's answer and the
 * check on resume may both report the same grant.
 */
fun List<WizardStep>.permissionsGranted(): List<WizardStep> =
    if (lastOrNull() == WizardStep.PERMISSIONS) back().forward(WizardStep.SEARCH) else this

/** The wizard's back stack after going back from its top step: empty when the wizard ends. */
fun List<WizardStep>.back(): List<WizardStep> = dropLast(1)

/** The supported probe types A1 names: each registered driver's probe name, in their order. */
fun supportedProbes(drivers: List<DriverInfo>): List<String> = drivers.map { it.name }

/**
 * The first screen at start, after forgetting the probes whose system association was removed
 * outside the app (`probe-pairing` › Saved probes): the wizard once the last one is gone, and none
 * is left [throughGateways] (`gateway-pairing` › Gateway probes in the list).
 */
suspend fun SavedProbeStore.firstScreenAtStart(throughGateways: List<SavedGatewayProbe> = emptyList()): FirstScreen =
    firstScreen(cleanUp(), throughGateways)

/** Where the search stands. */
enum class SearchPhase {
    /** The scan waits its turn ([ScanStarts]): "Preparing the search…". */
    PREPARING,

    /** The scan runs since [SearchState.startedAt]. */
    SCANNING,

    /** The scan ran [SEARCH_TIMEOUT] without a probe, or failed: D9. */
    NOTHING_FOUND,

    /** Android's dialog looks for the picked probe, then asks the person (A4); no scan meanwhile. */
    PAIRING,
}

/**
 * The search step, A3, with D1 and D9. Every change is a new state, made by the functions below
 * from what Android tells; the app starts a scan while [wantsScan], and stops it otherwise.
 * [chosen] is the address of the picked probe, which stays among [probes].
 */
data class SearchState(
    val bluetoothOn: Boolean,
    val phase: SearchPhase = SearchPhase.PREPARING,
    val probes: List<NearbyProbe> = emptyList(),
    val chosen: String? = null,
    val startedAt: ComparableTimeMark? = null,
) {
    /** Whether a scan should run: Bluetooth on, and neither D9 nor Android's dialog showing. */
    val wantsScan: Boolean
        get() = bluetoothOn && (phase == SearchPhase.PREPARING || phase == SearchPhase.SCANNING)

    /** Whether Continue is enabled: a probe is picked and listed, and Android's dialog is not up. */
    val canContinue: Boolean
        get() = chosenProbe != null && phase != SearchPhase.PAIRING && phase != SearchPhase.NOTHING_FOUND

    /** The picked probe, if any. */
    val chosenProbe: NearbyProbe?
        get() = chosen?.let { address -> probes.firstOrNull { sameAddress(it.address, address) } }

    /** The scan started at [now], after its wait: the time limit and the progress count from here. */
    fun scanStarted(now: ComparableTimeMark): SearchState =
        if (phase == SearchPhase.PREPARING) copy(phase = SearchPhase.SCANNING, startedAt = now) else this

    /**
     * The scan lists [found]. A saved probe counts as found: the search goes on while it is in
     * reach, rather than end in D9 with a probe in sight. A pick that left the list, or that shows
     * as saved, is dropped; one not listed yet, as after [restored], waits for the scan to list it.
     */
    fun seen(found: List<NearbyProbe>): SearchState {
        val kept = chosen?.takeIf { address ->
            val now = found.firstOrNull { sameAddress(it.address, address) }
            if (now == null) probes.none { sameAddress(it.address, address) } else !now.alreadySaved
        }
        return copy(probes = found, chosen = kept)
    }

    /**
     * This search as the screen comes back after Android remade it, with Bluetooth [on]: the pick
     * and D9 are kept, and a new scan lists the probes again; the search goes on as Android's
     * dialog when it shows for [pairing].
     */
    fun restored(on: Boolean, pairing: NearbyProbe?): SearchState = when {
        pairing != null -> SearchState(on, SearchPhase.PAIRING, listOf(pairing), pairing.address)
        !on -> SearchState(bluetoothOn = false)
        phase == SearchPhase.NOTHING_FOUND -> SearchState(on, SearchPhase.NOTHING_FOUND)
        else -> SearchState(on, chosen = chosen)
    }

    /** The time is [now]: D9 once the scan ran [SEARCH_TIMEOUT] with nothing listed. */
    fun tick(now: ComparableTimeMark): SearchState {
        val started = startedAt ?: return this
        return if (phase == SearchPhase.SCANNING && probes.isEmpty() && now - started >= SEARCH_TIMEOUT) {
            nothingFound()
        } else {
            this
        }
    }

    /**
     * How far the search's time limit has run at [now], from 0 to 1, for the progress bar: while
     * the scan runs with nothing listed; null otherwise, the bar hidden.
     */
    fun progress(now: ComparableTimeMark): Float? {
        val started = startedAt ?: return null
        if (phase != SearchPhase.SCANNING || probes.isNotEmpty()) return null
        return ((now - started) / SEARCH_TIMEOUT).toFloat().coerceIn(0f, 1f)
    }

    /**
     * The screen left the foreground: the scan stops, and the search's time starts over with the
     * next scan, rather than run out while nobody looks.
     */
    fun paused(): SearchState =
        if (phase == SearchPhase.SCANNING) copy(phase = SearchPhase.PREPARING, startedAt = null) else this

    /** The scan could not start, or Android ended it with an error: D9. */
    fun scanFailed(): SearchState = nothingFound()

    /** The person picks the probe at [address]; a probe already saved cannot be picked. */
    fun choose(address: String): SearchState {
        val probe = probes.firstOrNull { sameAddress(it.address, address) } ?: return this
        return if (probe.alreadySaved || phase == SearchPhase.PAIRING) this else copy(chosen = probe.address)
    }

    /** Continue: Android's dialog takes over, and the scan stops. */
    fun pairing(): SearchState = if (canContinue) copy(phase = SearchPhase.PAIRING) else this

    /** The person cancelled Android's dialog: back to the search, the list and the pick kept. */
    fun cancelled(): SearchState =
        if (phase == SearchPhase.PAIRING) copy(phase = SearchPhase.PREPARING, startedAt = null) else this

    /** Android's dialog did not find the picked probe again: D9. */
    fun notFoundAgain(): SearchState = nothingFound()

    /** Try again, from D9: a new search. */
    fun retry(): SearchState = SearchState(bluetoothOn = bluetoothOn)

    /**
     * Bluetooth turned on or off. Off, D1 shows and the search stops; back on, a new search starts.
     * Android's dialog is left alone: it handles Bluetooth itself.
     */
    fun bluetooth(on: Boolean): SearchState = when {
        on == bluetoothOn -> this
        phase == SearchPhase.PAIRING -> copy(bluetoothOn = on)
        else -> SearchState(bluetoothOn = on)
    }

    private fun nothingFound(): SearchState =
        copy(phase = SearchPhase.NOTHING_FOUND, probes = emptyList(), chosen = null, startedAt = null)
}

/**
 * The association Android made for the probe at [address]: the one its dialog returned, or else,
 * when Android returns none (API 31 and 32), the newest of [current] at that address.
 */
fun pairedAssociation(address: String, fromResult: Association?, current: List<Association>): Association? =
    fromResult ?: current.filter { sameAddress(it.address, address) }.maxByOrNull { it.id ?: Int.MIN_VALUE }

/** This probe as saved once paired through [association], heard last at [nowMillis]. */
fun NearbyProbe.toSaved(association: Association, nowMillis: Long): SavedProbe = SavedProbe(
    driverKey = driverKey,
    address = association.address,
    addressType = addressType,
    associationId = association.id,
    lastSeenMillis = nowMillis,
)
