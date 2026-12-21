package org.rotisseur.ui.theme

import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp

/** The shapes of `docs/UX.md`. */
@Immutable
data class RotisseurShapes(
    /** Cards. */
    val card: Shape,
    /** Rows and tiles. */
    val tile: Shape,
    /** Banners. */
    val banner: Shape,
    /** The top of bottom sheets. */
    val sheet: Shape,
    /** Buttons and chips. */
    val pill: Shape,
)

/** The theme's shapes, the same in both themes. */
val DefaultShapes = RotisseurShapes(
    card = RoundedCornerShape(22.dp),
    tile = RoundedCornerShape(20.dp),
    banner = RoundedCornerShape(18.dp),
    sheet = RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp),
    pill = CircleShape,
)

/** The sizes of `docs/UX.md` that do not change with the theme. */
object RotisseurDimensions {
    /** Screen margins. */
    val margin = 20.dp

    /** The smallest touch target. */
    val touchTarget = 48.dp

    /** The height of primary and tonal buttons. */
    val buttonHeight = 54.dp

    /** The size of an icon. */
    val icon = 24.dp

    /**
     * The widest a screen's content grows, centred, so that cards and lines stay readable on an
     * unfolded phone or a tablet.
     */
    val contentMaxWidth = 600.dp
}
