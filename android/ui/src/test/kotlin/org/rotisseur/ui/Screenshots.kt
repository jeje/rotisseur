package org.rotisseur.ui

/**
 * The Android release the screenshot tests run on. Robolectric renders blank screenshots on
 * the release the module compiles against (37), so they run on the one before.
 */
internal const val SCREENSHOT_SDK = 36

/** A phone 411 dp wide, tall enough that each sheet fits in one screenshot. */
internal const val SCREENSHOT_DEVICE = "w411dp-h2400dp-xhdpi"

/** The night-mode qualifier of a theme, "light" or "dark". */
internal fun nightQualifier(theme: String): String = when (theme) {
    "light" -> "notnight"
    "dark" -> "night"
    else -> error("Unknown theme: $theme")
}
