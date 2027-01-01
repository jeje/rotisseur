package org.rotisseur.wear

import android.graphics.drawable.ColorDrawable
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color

/**
 * A round watch screen, black, with nothing outside it: Robolectric emulates a square screen, whose
 * corners would otherwise show the window's light background. The references keep the corners
 * transparent, so that the watch reads round on a light page as on a dark one.
 */
@Composable
internal fun RoundScreen(content: @Composable BoxScope.() -> Unit) {
    val window = checkNotNull(LocalActivity.current).window
    SideEffect { window.setBackgroundDrawable(ColorDrawable(android.graphics.Color.TRANSPARENT)) }
    Box(Modifier.fillMaxSize().clip(CircleShape).background(Color.Black), content = content)
}
