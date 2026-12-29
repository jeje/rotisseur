// When the phone sends its cooks to the watch (`watch-companion` › When the phone sends): on a
// change, every 30 seconds while it follows a cook, and when a watch asks; "nothing followed" once.
package org.rotisseur.watchmessage

/** How long the phone lets pass without a message while it follows a cook. */
const val HEARTBEAT_MILLIS = 30_000L

/**
 * The phone's sending rule, on its monotonic clock. Not thread-safe: the relay asks it from one
 * coroutine.
 */
class RelaySchedule {
    private var sent: List<WatchCook>? = null
    private var sentAtMillis = 0L

    /**
     * Whether to send [cooks] at [nowMillis], [requested] when a watch asked for them; a yes counts
     * as sent. The first answer is always yes, even with no cook, so that a watch still holding the
     * cooks of an earlier run of the app learns there are none.
     */
    fun shouldSend(cooks: List<WatchCook>, nowMillis: Long, requested: Boolean = false): Boolean {
        val last = sent
        val due = requested ||
            last == null ||
            cooks != last ||
            (cooks.isNotEmpty() && nowMillis - sentAtMillis >= HEARTBEAT_MILLIS)
        if (due) {
            sent = cooks
            sentAtMillis = nowMillis
        }
        return due
    }

    /** How long from [nowMillis] until the next heartbeat is due; null when no cook is followed. */
    fun untilHeartbeat(nowMillis: Long): Long? {
        if (sent.isNullOrEmpty()) return null
        return (sentAtMillis + HEARTBEAT_MILLIS - nowMillis).coerceAtLeast(0)
    }
}
