// The splash screen at launch: the logo lights up once, and the app leaves it once the logo is lit
// and the first screen is ready, never holding it for anything else.
package org.rotisseur

import android.animation.ValueAnimator
import android.app.Activity
import java.time.Clock
import java.time.Duration
import java.time.Instant

/**
 * How long the splash screen still shows once the app's first screen is ready: what remains of the
 * logo's lighting, which started at [start] for [duration], read on [clock]. Nothing when the
 * lighting is over or unknown, or when the phone removes animations, since the logo then stands
 * whole and still.
 */
fun splashRemaining(start: Instant?, duration: Duration?, clock: Clock, animated: Boolean): Duration {
    if (!animated || start == null || duration == null) return Duration.ZERO
    return duration.minus(Duration.between(start, clock.instant())).coerceIn(Duration.ZERO, duration)
}

/**
 * Takes the splash screen over from Android: keeps it until the logo is lit, then fades it out over
 * the phone's short animation time. Called in `onCreate`, before the first screen is drawn. Android
 * stamps the start of the logo's lighting on the wall clock, which [clock] reads.
 */
fun Activity.leaveSplashOnceLogoLit(clock: Clock = Clock.systemUTC()) {
    splashScreen.setOnExitAnimationListener { view ->
        val remaining = splashRemaining(
            start = view.iconAnimationStart,
            duration = view.iconAnimationDuration,
            clock = clock,
            animated = ValueAnimator.areAnimatorsEnabled(),
        )
        val fade = resources.getInteger(android.R.integer.config_shortAnimTime).toLong()
        view.postDelayed(
            {
                // The lit logo is drawn on a surface of its own, which the splash's alpha does not
                // reach: it fades alongside, or it would stay whole until the splash is removed.
                view.iconView?.animate()?.alpha(0f)?.setDuration(fade)
                view.animate().alpha(0f).setDuration(fade).withEndAction(view::remove)
            },
            remaining.toMillis(),
        )
    }
}
