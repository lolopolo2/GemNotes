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

/** Curvatura del destello: puntas finas y cuerpo redondeado, como la estrella de Gemini. */
private const val BODY = 0.55f

/** Borde del destello en el primer cuadrante: para una x (0..1) devuelve la y del borde (curva de Bézier). */
private val bound: FloatArray = run {
    // Curva de (0,1) a (1,0) con controles (0,BODY) y (BODY,0): tangentes en los ejes → puntas afiladas.
    val xs = FloatArray(129); val ys = FloatArray(129)
    for (k in 0..128) {
        val t = k / 128f; val u = 1 - t
        xs[k] = 3 * u * t * t * BODY + t * t * t
        ys[k] = u * u * u + 3 * u * u * t * BODY
    }
    FloatArray(101) { i ->
        val x = i / 100f
        var k = 0
        while (k < 127 && xs[k + 1] < x) k++
        val f = ((x - xs[k]) / (xs[k + 1] - xs[k]).coerceAtLeast(1e-6f)).coerceIn(0f, 1f)
        ys[k] + (ys[k + 1] - ys[k]) * f
    }
}

private fun edgeY(ax: Float): Float = bound[(ax.coerceIn(0f, 1f) * 100).toInt()]

/** 0 en el centro, 1 justo en el borde del destello (más de 1: fuera). */
private fun edgeOf(x: Float, y: Float): Float {
    val ax = abs(x); val ay = abs(y)
    if (ax > 1f || ay > 1f) return 2f
    return maxOf(ay / edgeY(ax).coerceAtLeast(1e-3f), ax / edgeY(ay).coerceAtLeast(1e-3f)).coerceAtMost(2f)
}

/** Silueta del destello (para rellenarla), centrada y con radio [r]. */
internal fun sparklePath(cx: Float, cy: Float, r: Float) = androidx.compose.ui.graphics.Path().apply {
    val k = BODY * r
    moveTo(cx, cy - r)
    cubicTo(cx, cy - k, cx + k, cy, cx + r, cy)
    cubicTo(cx + k, cy, cx, cy + k, cx, cy + r)
    cubicTo(cx, cy + k, cx - k, cy, cx - r, cy)
    cubicTo(cx - k, cy, cx, cy - k, cx, cy - r)
    close()
}

/** Estrella de cuatro puntas hecha de puntos, con la forma del destello de Gemini. */
private fun lattice(n: Int): List<Dot> {
    val r = n / 2
    val out = ArrayList<Dot>()
    for (j in -r..r) for (i in -r..r) {
        val x = i / r.toFloat(); val y = j / r.toFloat()
        val e = edgeOf(x, y)
        if (e <= 0.95f) out += Dot(x, y, e, ((i * 73 + j * 151) and 0xff) / 255f)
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
    density: Int = if (size < 32.dp) 13 else if (size < 56.dp) 19 else 25,
) {
    val dots = remember(density) { lattice(density) }
    val period = when (state) { AiState.SEARCHING -> 2200; AiState.READING -> 1800; AiState.IDLE -> 3200; else -> 1600 }
    // Batería: en reposo (IDLE) la luz da dos vueltas al aparecer y se queda quieta; un bucle
    // infinito aquí redibujaba sin parar mientras la app estaba abierta. Los demás estados son de
    // trabajo de la IA (duran poco) y sí van en bucle.
    val t: Float = if (state == AiState.IDLE) {
        val once = remember { androidx.compose.animation.core.Animatable(0f) }
        androidx.compose.runtime.LaunchedEffect(Unit) { once.animateTo(2f, tween(period * 2, easing = LinearEasing)) }
        once.value % 1f
    } else {
        val tr = rememberInfiniteTransition(label = "ai")
        tr.animateFloat(0f, 1f, infiniteRepeatable(tween(period, easing = LinearEasing), RepeatMode.Restart), label = "t").value
    }
    val a = colors.first(); val b = colors.last()
    val hi = MaterialTheme.colorScheme.onSurface
    // La silueta rellena late suavemente detrás de los puntos para que la forma se lea siempre.
    val pulse = 0.5f + 0.5f * sin(2f * PI.toFloat() * t)
    Canvas(modifier.size(size)) {
        val cell = this.size.minDimension / density
        val half = this.size.minDimension / 2f
        drawPath(
            sparklePath(center.x, center.y, half),
            brush = androidx.compose.ui.graphics.Brush.linearGradient(
                listOf(a.copy(alpha = 0.30f + 0.12f * pulse), b.copy(alpha = 0.30f + 0.12f * pulse)),
                start = Offset(0f, 0f), end = Offset(this.size.width, this.size.height),
            ),
        )
        dots.forEach { d ->
            val g = glow(d, state, t)
            val c = lerp(lerp(a, b, ((d.x - d.y) / 4f + 0.5f).coerceIn(0f, 1f)), hi, 0.75f * g)
            // Los puntos del borde son más pequeños: así el contorno queda redondo y no escalonado.
            val taper = (0.35f + 0.65f * ((1.05f - d.edge) / 0.3f)).coerceIn(0.35f, 1f)
            drawCircle(
                color = c.copy(alpha = (0.32f + 0.68f * g).coerceIn(0f, 1f)),
                radius = cell * (0.20f + 0.30f * g) * taper,
                center = Offset(center.x + d.x * (half - cell / 2), center.y + d.y * (half - cell / 2)),
            )
        }
    }
}
