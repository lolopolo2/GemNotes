package com.appnotis.agenda.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/** Qué está haciendo la IA: cada estado mueve la luz de los puntos de una forma. */
enum class AiState { IDLE, THINKING, SEARCHING, READING, DONE }

/** Un punto de la retícula en forma de estrella (coordenadas -1..1). */
private class Dot(val x: Float, val y: Float, val edge: Float, val seed: Float)

/** Estrella de cuatro puntas hecha de puntos (lados cóncavos, como el destello de Gemini). */
private fun lattice(n: Int): List<Dot> {
    val r = n / 2
    val out = ArrayList<Dot>()
    for (j in -r..r) for (i in -r..r) {
        val x = i / r.toFloat(); val y = j / r.toFloat()
        val d = abs(x).pow(0.62f) + abs(y).pow(0.62f)
        if (d <= 1.02f) out += Dot(x, y, d.coerceAtMost(1f), ((i * 73 + j * 151) and 0xff) / 255f)
    }
    return out
}

/** Brillo 0..1 de un punto en el instante [t] (0..1, en bucle). */
private fun glow(d: Dot, state: AiState, t: Float): Float {
    val falloff = (1f - d.edge).coerceIn(0f, 1f).pow(0.8f)
    val k = when (state) {
        // En reposo: una onda lenta y suave que respira desde el centro.
        AiState.IDLE -> {
            val r = sqrt(d.x * d.x + d.y * d.y)
            val wave = 0.5f + 0.5f * sin(2f * PI.toFloat() * (t - r * 0.6f))
            0.35f + 0.65f * wave.pow(1.6f)
        }
        // Ondas que salen del centro, con algún punto que titila.
        AiState.THINKING -> {
            val r = sqrt(d.x * d.x + d.y * d.y)
            val wave = 0.5f + 0.5f * sin(2f * PI.toFloat() * (t - r * 0.9f))
            val twinkle = 0.5f + 0.5f * sin(2f * PI.toFloat() * (t * 2f + d.seed))
            0.15f + 0.7f * wave.pow(2.2f) + 0.15f * twinkle
        }
        // Una franja de luz que barre de lado a lado.
        AiState.SEARCHING -> {
            val s = sin(2f * PI.toFloat() * t) * 1.15f
            0.12f + 0.88f * exp(-((d.x - s) * (d.x - s)) / 0.05f)
        }
        // Líneas que se encienden de arriba abajo, como leyendo.
        AiState.READING -> {
            val s = -1.2f + 2.4f * t
            0.12f + 0.88f * exp(-((d.y - s) * (d.y - s)) / 0.03f)
        }
        AiState.DONE -> 0.85f
    }
    return k.coerceIn(0f, 1f) * (0.5f + 0.5f * falloff)
}

/**
 * Animación de "la IA está trabajando": una estrella de puntos cuya luz se mueve
 * según el estado. Colores del tema (primario → terciario).
 */
@Composable
fun AiLoader(
    modifier: Modifier = Modifier,
    size: Dp = 64.dp,
    state: AiState = AiState.THINKING,
    colors: List<Color> = listOf(MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.tertiary),
    density: Int = if (size < 32.dp) 11 else if (size < 56.dp) 15 else 21,
) {
    val dots = remember(density) { lattice(density) }
    val period = when (state) { AiState.SEARCHING -> 2200; AiState.READING -> 1800; AiState.IDLE -> 3200; else -> 1600 }
    val tr = rememberInfiniteTransition(label = "ai")
    val t by tr.animateFloat(0f, 1f, infiniteRepeatable(tween(period, easing = LinearEasing), RepeatMode.Restart), label = "t")
    val a = colors.first(); val b = colors.last()
    val hi = MaterialTheme.colorScheme.onSurface
    // Halo suave que late detrás de la estrella para que se vea sobre cualquier fondo.
    val pulse = 0.5f + 0.5f * sin(2f * PI.toFloat() * t)
    Canvas(modifier.size(size)) {
        val cell = this.size.minDimension / density
        val half = this.size.minDimension / 2f
        drawCircle(
            brush = androidx.compose.ui.graphics.Brush.radialGradient(
                listOf(a.copy(alpha = 0.16f + 0.14f * pulse), b.copy(alpha = 0.06f), Color.Transparent),
                center = center, radius = half,
            ),
            radius = half,
        )
        dots.forEach { d ->
            val g = glow(d, state, t)
            val c = lerp(lerp(a, b, ((d.x - d.y) / 4f + 0.5f).coerceIn(0f, 1f)), hi, 0.75f * g)
            drawCircle(
                color = c.copy(alpha = (0.32f + 0.68f * g).coerceIn(0f, 1f)),
                radius = cell * (0.20f + 0.30f * g),
                center = Offset(center.x + d.x * (half - cell / 2), center.y + d.y * (half - cell / 2)),
            )
        }
    }
}
