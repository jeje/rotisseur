// `watch-companion` › Stale values say so, on a deterministic clock.
package org.rotisseur.watchmessage

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class StalenessTest {
    @Test
    fun `out of reach`() {
        val received = 1_000_000L
        assertFalse(isStale(received, nowMillis = received))
        assertFalse(isStale(received, nowMillis = received + 119_999))
        assertTrue(isStale(received, nowMillis = received + 120_000))
        assertEquals(received + 120_000, staleAtMillis(received))
    }

    @Test
    fun `back in reach`() {
        // A new message counts from its own reception.
        assertFalse(isStale(receivedAtMillis = 1_200_000, nowMillis = 1_200_500))
    }

    @Test
    fun `the watch's clock went back`() {
        assertTrue(isStale(receivedAtMillis = 1_000_000, nowMillis = 5_000))
    }
}
