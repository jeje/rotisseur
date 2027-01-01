// Which of two messages the watch keeps (`watch-companion` › The phone relays its cooks): within one
// run of the phone's relay, the later in its sequence, whatever the phone's clock did meanwhile;
// across runs, as after the phone's process restarted, the later on the phone's wall clock.
package org.rotisseur.watchmessage

import kotlin.random.Random

/**
 * Whether this message is newer than [held]: by sequence when both come from the same run, by the
 * phone's wall clock otherwise, a tie going to this one. A phone that numbers nothing, run 0, is
 * ordered by its wall clock alone.
 */
fun WatchCooks.isNewerThan(held: WatchCooks): Boolean =
    if (run != 0L && run == held.run) sequence > held.sequence else sentAtMillis >= held.sentAtMillis

/**
 * Whether the watch keeps [incoming], received at [nowMillis], over [held], received at
 * [heldAtMillis], both on the watch's wall clock: when it holds nothing, when what it holds is
 * stale, so that a phone whose clock went back across a restart is heard again, or when [incoming]
 * is newer.
 */
fun keeps(held: WatchCooks?, heldAtMillis: Long, incoming: WatchCooks, nowMillis: Long): Boolean =
    held == null || isStale(heldAtMillis, nowMillis) || incoming.isNewerThan(held)

/**
 * The messages of one run of the phone's relay: [run], drawn at random by default, and a sequence
 * counting from 1. Not thread-safe: the relay numbers its messages from one coroutine.
 */
class RelayRun(private val run: Long = Random.nextLong(1, Long.MAX_VALUE)) {
    private var sequence = 0L

    init {
        require(run != 0L) { "Run 0 is a phone that numbers nothing" }
    }

    /** The next message of this run: [cooks] at [sentAtMillis], on the phone's wall clock. */
    fun message(sentAtMillis: Long, cooks: List<WatchCook>): WatchCooks =
        WatchCooks(sentAtMillis, cooks, run, ++sequence)
}
