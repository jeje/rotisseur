// When the app leaves the splash screen, against a fixed clock: once the logo is lit, at once when
// it already is, and at once when the phone removes animations.
package org.rotisseur

import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.ZoneOffset
import kotlin.test.Test
import kotlin.test.assertEquals

/** The logo's lighting, as the splash screen's animated icon lasts. */
private val LIGHTING: Duration = Duration.ofMillis(800)

/** When the logo started lighting up, on the wall clock. */
private val LIT_FROM: Instant = Instant.parse("2026-12-24T18:00:00Z")

/** The wall clock when the app's first screen is ready, [millis] after the logo started lighting up. */
private fun firstScreenAfter(millis: Long): Clock = Clock.fixed(LIT_FROM.plusMillis(millis), ZoneOffset.UTC)

class LaunchSplashTest {
    @Test
    fun `first screen ready while the logo lights up - removed once the logo is lit`() {
        assertEquals(
            Duration.ofMillis(500),
            splashRemaining(LIT_FROM, LIGHTING, firstScreenAfter(300), animated = true),
        )
    }

    @Test
    fun `first screen ready after the logo is lit - removed at once`() {
        assertEquals(Duration.ZERO, splashRemaining(LIT_FROM, LIGHTING, firstScreenAfter(900), animated = true))
    }

    @Test
    fun `animations removed - removed at once`() {
        assertEquals(Duration.ZERO, splashRemaining(LIT_FROM, LIGHTING, firstScreenAfter(0), animated = false))
    }

    @Test
    fun `lighting unknown - removed at once`() {
        assertEquals(Duration.ZERO, splashRemaining(null, LIGHTING, firstScreenAfter(300), animated = true))
        assertEquals(Duration.ZERO, splashRemaining(LIT_FROM, null, firstScreenAfter(300), animated = true))
    }
}
