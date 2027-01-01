// When the phone sends its cooks to the watch (`watch-companion` › When the phone sends): on a
// change, every 30 seconds while it follows a cook, and when a watch asks; "nothing followed" once,
// but not while the probes of a cook under way are being restored after the phone's process
// restarted.
package org.rotisseur.watchmessage

/** How long the phone lets pass without a message while it follows a cook. */
const val HEARTBEAT_MILLIS = 30_000L

/**
 * The phone's sending rule, on its monotonic clock. Until [restoringUntilMillis], when the process
 * has probes to restore, the first message waits for a cook: sent with none, it would tell the watch
 * that the cook it shows ended. Not thread-safe: the relay asks it from one coroutine.
 */
class RelaySchedule(private val restoringUntilMillis: Long? = null) {
    private var sent: List<WatchCook>? = null
    private var sentAtMillis = 0L

    /**
     * Whether to send [cooks] at [nowMillis], [requested] when a watch asked for them; a yes counts
     * as sent. The first answer is yes, even with no cook, so that a watch still holding the cooks
     * of an earlier run of the app learns there are none; while restoring, with no cook, it is no,
     * a request included, until a cook comes back or the restoring ends.
     */
    fun shouldSend(cooks: List<WatchCook>, nowMillis: Long, requested: Boolean = false): Boolean {
        val last = sent
        if (last == null && cooks.isEmpty() && restoringUntilMillis != null && nowMillis < restoringUntilMillis) {
            return false
        }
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

    /**
     * How long from [nowMillis] until a message is due with no change: the restoring's end before
     * the first message, the next heartbeat while a cook is followed; null when no cook is followed.
     */
    fun untilDue(nowMillis: Long): Long? {
        val dueAtMillis = when {
            sent == null -> restoringUntilMillis ?: nowMillis
            sent.isNullOrEmpty() -> return null
            else -> sentAtMillis + HEARTBEAT_MILLIS
        }
        return (dueAtMillis - nowMillis).coerceAtLeast(0)
    }
}
