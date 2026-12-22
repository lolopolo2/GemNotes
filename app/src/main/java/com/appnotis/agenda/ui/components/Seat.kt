package com.appnotis.agenda.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.dp
import com.appnotis.agenda.ui.theme.Nx

/** La pantalla respecto a la que se miden los sitios de An. */
val LocalHome = staticCompositionLocalOf<() -> LayoutCoordinates?> { { null } }

/** Un hueco reservado para An: dice dónde está dentro de la pantalla (null cuando deja de estar a la vista). */
@Composable
fun Modifier.seat(onPlace: (Rect?) -> Unit): Modifier {
    val home = LocalHome.current
    DisposableEffect(Unit) { onDispose { onPlace(null) } }
    return onGloballyPositioned { c -> home()?.takeIf { it.isAttached && c.isAttached }?.let { onPlace(it.localBoundingBoxOf(c, clipBounds = false)) } }
}

/** Degradado para que las listas se fundan bajo la barra de menús. */
@Composable
fun BoxScope.BottomFade() = Box(
    Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(148.dp)
        .background(Brush.verticalGradient(listOf(Color.Transparent, Nx.Bg.copy(alpha = 0.85f), Nx.Bg, Nx.Bg))),
)
