package com.appnotis.agenda.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Pulsable "con cuerpo", como en la app de Claude: al tocar, el elemento se hunde un poco
 * y vuelve con un pequeño rebote al soltar.
 */
fun Modifier.pressable(enabled: Boolean = true, scale: Float = 0.96f, onClick: () -> Unit): Modifier = composed {
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val s by animateFloatAsState(
        if (pressed && enabled) scale else 1f,
        if (pressed) spring(stiffness = 1400f) else spring(dampingRatio = 0.45f, stiffness = 600f),
        label = "press",
    )
    this.graphicsLayer { scaleX = s; scaleY = s }.clickable(src, androidx.compose.material3.ripple(), enabled = enabled, onClick = onClick)
}

/** Solo el hundimiento (para elementos que ya gestionan su propio toque). */
fun Modifier.pressScale(src: MutableInteractionSource, scale: Float = 0.96f): Modifier = composed {
    val pressed by src.collectIsPressedAsState()
    val s by animateFloatAsState(
        if (pressed) scale else 1f,
        if (pressed) spring(stiffness = 1400f) else spring(dampingRatio = 0.45f, stiffness = 600f),
        label = "press",
    )
    this.graphicsLayer { scaleX = s; scaleY = s }
}

/**
 * Entrada escalonada: el elemento sube un poco y aparece, con un retraso según su posición
 * en la lista. Solo se anima la primera vez que se compone.
 */
fun Modifier.enterUp(index: Int = 0): Modifier = composed {
    val shift = with(LocalDensity.current) { 18.dp.toPx() }
    val p = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        delay((index.coerceAtMost(10) * 35).toLong())
        launch { p.animateTo(1f, tween(360, easing = FastOutSlowInEasing)) }
    }
    this.graphicsLayer {
        alpha = p.value
        translationY = (1f - p.value) * shift
    }
}
