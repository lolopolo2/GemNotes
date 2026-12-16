package com.appnotis.agenda.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

/**
 * Cómo entran y salen las tareas de la lista: al crearla llega desde abajo con un muelle y un
 * destello en el borde; al borrarla se va hacia un lado encogiéndose. Sustituye a los avisos
 * («Tarea guardada», «Tarea eliminada»): ya se ve en la propia lista.
 */
object TaskMotion {
    /** Tareas que se están yendo (se anima la salida y luego se borran de verdad). */
    val leaving = MutableStateFlow<Set<String>>(emptySet())

    /** Anima la salida de [id] y después ejecuta [remove] (lo deja como estaba si falla). */
    suspend fun leave(id: String, remove: suspend () -> Unit) {
        delay(220) // que se cierre antes la hoja de edición y se vea la salida
        leaving.update { it + id }
        delay(460)
        try { remove() } finally { leaving.update { it - id } }
    }

    /** Una tarea recién creada (hace menos de esto) entra animada la primera vez que aparece. */
    const val NEW_MS = 2_500L
}

@Composable
fun Modifier.taskMotion(id: String, createdAt: Long): Modifier {
    val isNew = remember(id) { System.currentTimeMillis() - createdAt in 0..TaskMotion.NEW_MS }
    val enter = remember(id) { Animatable(if (isNew) 0f else 1f) }
    val flash = remember(id) { Animatable(if (isNew) 1f else 0f) }
    LaunchedEffect(id) {
        if (!isNew) return@LaunchedEffect
        delay(120)
        enter.animateTo(1f, spring(dampingRatio = 0.62f, stiffness = 300f))
        flash.animateTo(0f, tween(1300))
    }
    val leaving by TaskMotion.leaving.collectAsState()
    val out by animateFloatAsState(if (id in leaving) 1f else 0f, tween(440, easing = FastOutLinearInEasing), label = "leave")
    val colors = listOf(Color(0xFF4F8DF5), Color(0xFF9B72F2), Color(0xFFD96570))
    return this
        .graphicsLayer {
            val e = enter.value
            val s = (0.88f + 0.12f * e) * (1f - 0.12f * out)
            scaleX = s; scaleY = s
            alpha = e.coerceIn(0f, 1f) * (1f - out)
            translationY = (1f - e) * 36.dp.toPx()
            translationX = out * 72.dp.toPx()
            rotationZ = out * 2.5f
        }
        .drawWithContent {
            drawContent()
            val f = flash.value
            if (f > 0f) drawRoundRect(
                Brush.linearGradient(colors), alpha = f,
                cornerRadius = CornerRadius(20.dp.toPx()), style = Stroke(2.dp.toPx()),
            )
        }
}
