// When the watch's values go stale (`watch-companion` › Stale values say so): 2 minutes after the
// last message, on the watch's own wall clock, which its tile's and complication's timelines also
// follow and which outlives a restart; the phone's clock never enters it.
package org.rotisseur.watchmessage

/** How long the watch shows the last values as fresh after receiving them. */
const val STALE_AFTER_MILLIS = 120_000L

/** When values received at [receivedAtMillis] go stale, on the same clock. */
fun staleAtMillis(receivedAtMillis: Long): Long = receivedAtMillis + STALE_AFTER_MILLIS

/**
 * Whether values received at [receivedAtMillis] are stale at [nowMillis], both on the watch's wall
 * clock: 2 minutes on, or when the clock went back, as after the watch's time was set back.
 */
fun isStale(receivedAtMillis: Long, nowMillis: Long): Boolean =
    nowMillis < receivedAtMillis || nowMillis >= staleAtMillis(receivedAtMillis)
