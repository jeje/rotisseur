package org.rotisseur.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver

/** The colour tokens of `docs/UX.md`, one set per theme. */
@Immutable
data class RotisseurColors(
    /** Screen background. */
    val bg: Color,
    /** Cards, rows, tiles, chips, sheets. */
    val surface: Color,
    /** Tonal buttons, icon wells, the progress track. */
    val tile: Color,
    /** Hairlines. */
    val border: Color,
    /** Values, titles. */
    val text: Color,
    /** Body text, and the only colour but [text] for text on [tile]. */
    val text2: Color,
    /** Labels, captions, dimmed values. */
    val muted: Color,
    /** Placeholders, decoration; never information, as it falls below 4.5:1. */
    val faint: Color,
    /** Progress, primary button, cooking chip. */
    val accent: Color,
    /** Text on [accent]. */
    val onAccent: Color,
    /** Target reached. */
    val ok: Color,
    /** Attention: reconnecting, permission. */
    val warn: Color,
    /** Probe lost, forget. */
    val alert: Color,
) {
    /** Every token, under its name in `docs/UX.md`. */
    val tokens: List<Pair<String, Color>>
        get() = listOf(
            "bg" to bg,
            "surface" to surface,
            "tile" to tile,
            "border" to border,
            "text" to text,
            "text2" to text2,
            "muted" to muted,
            "faint" to faint,
            "accent" to accent,
            "on-accent" to onAccent,
            "ok" to ok,
            "warn" to warn,
            "alert" to alert,
        )
}

/** The light theme's tokens. */
val LightColors = RotisseurColors(
    bg = Color(0xFFFFFFFF),
    surface = Color(0xFFF3F3F1),
    tile = Color(0xFFE9E9E6),
    border = Color(0xFF141516).copy(alpha = 0.08f),
    text = Color(0xFF141516),
    text2 = Color(0xFF3C4043),
    muted = Color(0xFF6B7072),
    faint = Color(0xFFA3A8AA),
    accent = Color(0xFF6B4FD8),
    onAccent = Color(0xFFFFFFFF),
    ok = Color(0xFF0E7A57),
    warn = Color(0xFF8A5A00),
    alert = Color(0xFFC0392B),
)

/** The dark theme's tokens. */
val DarkColors = RotisseurColors(
    bg = Color(0xFF111213),
    surface = Color(0xFF1A1B1C),
    tile = Color(0xFF222425),
    border = Color(0xFFFFFFFF).copy(alpha = 0.08f),
    text = Color(0xFFFFFFFF),
    text2 = Color(0xFFCFD4D4),
    muted = Color(0xFF8D9293),
    faint = Color(0xFF5E6262),
    accent = Color(0xFFA58BFF),
    onAccent = Color(0xFF111213),
    ok = Color(0xFF3FD3A3),
    warn = Color(0xFFE9AC35),
    alert = Color(0xFFE4595C),
)

/**
 * The background of a state banner or of the target-reached card: [state] at 14 % over [bg], as
 * `docs/UX.md` sets it. The icon and title on it use [state] itself.
 */
fun RotisseurColors.stateBackground(state: Color): Color = state.copy(alpha = 0.14f).compositeOver(bg)
