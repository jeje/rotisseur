package org.rotisseur.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp

private val LocalColors = staticCompositionLocalOf<RotisseurColors> { error("No RotisseurTheme") }
private val LocalTypography = staticCompositionLocalOf<RotisseurTypography> { error("No RotisseurTheme") }
private val LocalShapes = staticCompositionLocalOf<RotisseurShapes> { error("No RotisseurTheme") }

/**
 * The app's theme: the tokens of `docs/UX.md`, light or dark as the system setting says. The
 * components read them from [RotisseurTheme]; Material is themed from them too, for the system
 * components the app uses (dialogs, permission requests), and nothing else.
 */
@Composable
fun RotisseurTheme(darkTheme: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    val colors = if (darkTheme) DarkColors else LightColors
    CompositionLocalProvider(
        LocalColors provides colors,
        LocalTypography provides DefaultTypography,
        LocalShapes provides DefaultShapes,
    ) {
        MaterialTheme(
            colorScheme = colors.toColorScheme(darkTheme),
            typography = MaterialTypography,
            shapes = MaterialShapes,
            content = content,
        )
    }
}

/** The tokens of the current [RotisseurTheme]. */
object RotisseurTheme {
    val colors: RotisseurColors
        @Composable @ReadOnlyComposable
        get() = LocalColors.current

    val typography: RotisseurTypography
        @Composable @ReadOnlyComposable
        get() = LocalTypography.current

    val shapes: RotisseurShapes
        @Composable @ReadOnlyComposable
        get() = LocalShapes.current
}

private fun RotisseurColors.toColorScheme(dark: Boolean): ColorScheme {
    val scheme = if (dark) darkColorScheme() else lightColorScheme()
    return scheme.copy(
        primary = accent,
        onPrimary = onAccent,
        primaryContainer = surface,
        onPrimaryContainer = text,
        inversePrimary = accent,
        secondary = accent,
        onSecondary = onAccent,
        secondaryContainer = tile,
        onSecondaryContainer = text,
        tertiary = ok,
        onTertiary = bg,
        background = bg,
        onBackground = text,
        surface = bg,
        onSurface = text,
        surfaceVariant = tile,
        onSurfaceVariant = text2,
        surfaceTint = accent,
        inverseSurface = text,
        inverseOnSurface = bg,
        error = alert,
        onError = bg,
        outline = muted,
        outlineVariant = border,
        surfaceBright = surface,
        surfaceDim = bg,
        surfaceContainerLowest = bg,
        surfaceContainerLow = surface,
        surfaceContainer = surface,
        surfaceContainerHigh = surface,
        surfaceContainerHighest = tile,
    )
}

private fun TextStyle.inSora() = copy(fontFamily = Sora)

private val MaterialTypography = Typography().run {
    Typography(
        displayLarge = displayLarge.inSora(),
        displayMedium = displayMedium.inSora(),
        displaySmall = displaySmall.inSora(),
        headlineLarge = headlineLarge.inSora(),
        headlineMedium = headlineMedium.inSora(),
        headlineSmall = headlineSmall.inSora(),
        titleLarge = titleLarge.inSora(),
        titleMedium = titleMedium.inSora(),
        titleSmall = titleSmall.inSora(),
        bodyLarge = bodyLarge.inSora(),
        bodyMedium = bodyMedium.inSora(),
        bodySmall = bodySmall.inSora(),
        labelLarge = labelLarge.inSora(),
        labelMedium = labelMedium.inSora(),
        labelSmall = labelSmall.inSora(),
    )
}

private val MaterialShapes = Shapes(
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(22.dp),
)
