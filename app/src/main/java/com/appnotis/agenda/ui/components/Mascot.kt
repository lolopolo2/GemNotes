package com.appnotis.agenda.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.appnotis.agenda.ui.theme.Nx
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random

/** Cómo está Gemi, la estrellita de Ango. */
enum class Mood { Idle, Sleep, Happy, Private }

/**
 * Gemi: la estrella de cuatro puntas de la app con cara. Flota, parpadea y mira a los lados;
 * dormida respira despacio y le salen «z»; contenta da saltitos entre destellos; en privado lleva
 * antifaz. Si la tocas se aplasta, salta y se alegra un momento (y si dormía, se despierta y vuelve
 * a dormirse). Es decoración: no se anuncia al lector de pantalla.
 */
@Composable
fun Gemi(modifier: Modifier = Modifier, size: Dp = 64.dp, mood: Mood = Mood.Idle) {
    val cs = MaterialTheme.colorScheme
    // En tema oscuro el color principal ya es claro; en el claro se aclara un poco para que los ojos se vean.
    val colors = if (cs.primary.luminance() > 0.4f) listOf(cs.primary, cs.tertiary)
    else listOf(androidx.compose.ui.graphics.lerp(cs.primary, cs.primaryContainer, 0.3f), androidx.compose.ui.graphics.lerp(cs.tertiary, cs.tertiaryContainer, 0.3f))
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    var poked by remember { mutableStateOf(false) }
    val shown = if (poked) Mood.Happy else mood

    // Aparece brotando, como la estrella normal.
    val pop = remember { Animatable(0f) }
    LaunchedEffect(Unit) { pop.animateTo(1f, spring(dampingRatio = 0.5f, stiffness = 220f)) }

    // Batería: al aparecer (o si la tocas) se mueve un rato y luego descansa; cada tanto da señales de
    // vida con una sola vuelta. En reposo no pide fotogramas. Las vueltas empiezan y acaban en la misma pose.
    val floatAnim = remember { Animatable(0f) }
    val loopAnim = remember { Animatable(0f) }
    LaunchedEffect(shown) {
        val lap = if (shown == Mood.Sleep) 4200 else 2800
        suspend fun laps(n: Int) = coroutineScope {
            launch { repeat(n) { floatAnim.snapTo(0f); floatAnim.animateTo(1f, tween(lap, easing = LinearEasing)) } }
            launch { repeat(n) { loopAnim.snapTo(0f); loopAnim.animateTo(1f, tween(lap, easing = LinearEasing)) } }
        }
        laps(3)
        while (true) { delay(Random.nextLong(20_000, 35_000)); laps(1) }
    }
    val float = floatAnim.value
    val loop = loopAnim.value

    // Parpadeo a ratos (no en fila) y mirada que se va a un lado y vuelve.
    val blink = remember { Animatable(1f) }
    val look = remember { Animatable(0f) }
    LaunchedEffect(shown) {
        if (shown != Mood.Idle && shown != Mood.Happy) return@LaunchedEffect
        while (true) {
            delay(Random.nextLong(3_000, 6_500))
            blink.animateTo(0.08f, tween(70)); blink.animateTo(1f, tween(110))
            if (Random.nextFloat() < 0.25f) { delay(140); blink.animateTo(0.08f, tween(60)); blink.animateTo(1f, tween(100)) }
            if (Random.nextFloat() < 0.5f) look.animateTo(listOf(-1f, 0f, 1f).random(), tween(240))
        }
    }
    // Aplastarse y saltar al tocarla.
    val squash = remember { Animatable(0f) }
    val hop = remember { Animatable(0f) }
    val src = remember { MutableInteractionSource() }

    Canvas(
        modifier
            .size(size)
            .graphicsLayer { } // en su propia capa: al moverse no obliga a redibujar lo de alrededor
            .clearAndSetSemantics { }
            .clickable(src, indication = null) {
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                scope.launch {
                    poked = true
                    squash.snapTo(1f)
                    launch { squash.animateTo(0f, spring(dampingRatio = 0.35f, stiffness = 380f)) }
                    hop.animateTo(1f, tween(170)); hop.animateTo(0f, spring(dampingRatio = 0.45f, stiffness = 300f))
                    delay(900)
                    poked = false
                }
            },
    ) {
        val s = this.size.minDimension
        val p0 = pop.value
        val r = s * 0.35f * (0.4f + 0.6f * p0)
        val bob = sin(float * 2 * PI).toFloat() * s * (if (shown == Mood.Sleep) 0.012f else 0.03f)
        val happyHop = if (shown == Mood.Happy && !poked) -kotlin.math.abs(sin(loop * 4 * PI)).toFloat() * s * 0.05f else 0f
        val c = Offset(s * 0.46f, s * 0.56f + bob - hop.value * s * 0.12f + happyHop)
        val breathe = if (shown == Mood.Sleep) 1f + 0.035f * sin(float * 2 * PI).toFloat() else 1f
        val sq = squash.value
        val sx = breathe * (1f + 0.18f * sq)
        val sy = breathe * (1f - 0.16f * sq)

        // Halo suave detrás.
        drawCircle(
            Brush.radialGradient(listOf(colors.first().copy(alpha = 0.22f * p0), Color.Transparent), c, r * 1.9f),
            r * 1.9f, c,
        )
        withTransform({ scale(sx, sy, Offset(c.x, c.y + r)) }) {
            drawPath(chubbyStar(c, r), Brush.linearGradient(colors, Offset(c.x - r, c.y - r), Offset(c.x + r, c.y + r)), alpha = p0)
            // Brillo arriba a la izquierda, como un caramelo.
            drawCircle(Color.White.copy(alpha = 0.35f * p0), r * 0.09f, Offset(c.x - r * 0.22f, c.y - r * 0.34f))
            face(c, r, shown, blink.value, look.value, loop)
        }
        when (shown) {
            Mood.Sleep -> zzz(c, r, loop, colors.last())
            Mood.Happy -> burst(c, r, loop, colors)
            else -> Unit
        }
    }
}

/** Estrella de cuatro puntas más redondita que la del logo, para que quepa una cara. */
private fun chubbyStar(c: Offset, r: Float, k: Float = 0.64f) = Path().apply {
    val b = k * r
    moveTo(c.x, c.y - r)
    cubicTo(c.x, c.y - b, c.x + b, c.y, c.x + r, c.y)
    cubicTo(c.x + b, c.y, c.x, c.y + b, c.x, c.y + r)
    cubicTo(c.x, c.y + b, c.x - b, c.y, c.x - r, c.y)
    cubicTo(c.x - b, c.y, c.x, c.y - b, c.x, c.y - r)
    close()
}

private fun DrawScope.face(c: Offset, r: Float, mood: Mood, blink: Float, look: Float, loop: Float) {
    val ink = Color(0xFF1A1B24)
    val ex = r * 0.21f
    val ey = c.y - r * 0.04f
    val w = r * 0.085f
    val h = r * 0.13f
    val dx = look * r * 0.04f
    val stroke = Stroke(width = r * 0.055f, cap = StrokeCap.Round)
    for (side in listOf(-1f, 1f)) {
        val x = c.x + side * ex + dx
        when (mood) {
            Mood.Idle -> {
                val hh = h * blink
                drawOval(ink, Offset(x - w, ey - hh), Size(2 * w, 2 * hh))
                if (blink > 0.5f) drawCircle(Color.White, w * 0.38f, Offset(x - w * 0.3f, ey - hh * 0.4f))
            }
            Mood.Happy -> {
                // Ojos ^ ^
                val p = Path().apply { moveTo(x - w * 1.1f, ey + h * 0.35f); quadraticTo(x, ey - h * 1.1f, x + w * 1.1f, ey + h * 0.35f) }
                drawPath(p, ink, style = stroke)
            }
            Mood.Sleep -> {
                // Ojos cerrados ‿
                val p = Path().apply { moveTo(x - w * 1.1f, ey); quadraticTo(x, ey + h * 0.9f, x + w * 1.1f, ey) }
                drawPath(p, ink, style = stroke)
            }
            Mood.Private -> Unit
        }
    }
    // Mofletes.
    val blush = Color(0xFFFF8FA3).copy(alpha = if (mood == Mood.Happy) 0.55f else 0.38f)
    drawOval(blush, Offset(c.x - ex * 1.75f - w, ey + h * 0.95f), Size(w * 2.2f, h * 0.9f))
    drawOval(blush, Offset(c.x + ex * 1.75f - w * 1.2f, ey + h * 0.95f), Size(w * 2.2f, h * 0.9f))
    // Boca.
    val my = ey + h * 1.55f
    when (mood) {
        Mood.Happy -> {
            val p = Path().apply {
                moveTo(c.x - r * 0.1f, my - r * 0.02f)
                quadraticTo(c.x, my + r * 0.17f, c.x + r * 0.1f, my - r * 0.02f)
                close()
            }
            drawPath(p, ink)
        }
        Mood.Sleep -> drawCircle(ink, r * 0.035f + r * 0.012f * sin(loop * 2 * PI).toFloat(), Offset(c.x, my + r * 0.02f))
        else -> {
            val p = Path().apply { moveTo(c.x - r * 0.07f, my); quadraticTo(c.x, my + r * 0.08f, c.x + r * 0.07f, my) }
            drawPath(p, ink, style = Stroke(width = r * 0.045f, cap = StrokeCap.Round))
        }
    }
    if (mood == Mood.Private) {
        // Antifaz: una banda oscura con dos ojitos que miran de reojo.
        val band = Path().apply {
            moveTo(c.x - r * 0.46f, ey - h * 0.9f)
            quadraticTo(c.x, ey - h * 1.5f, c.x + r * 0.46f, ey - h * 0.9f)
            lineTo(c.x + r * 0.42f, ey + h * 0.9f)
            quadraticTo(c.x, ey + h * 0.4f, c.x - r * 0.42f, ey + h * 0.9f)
            close()
        }
        drawPath(band, ink)
        for (side in listOf(-1f, 1f)) {
            val x = c.x + side * ex + look * r * 0.05f
            drawOval(Color.White, Offset(x - w * 0.75f, ey - h * 0.42f * blink), Size(w * 1.5f, h * 0.84f * blink))
        }
    }
}

/** Tres «z» que suben en diagonal y se desvanecen, una detrás de otra. */
private fun DrawScope.zzz(c: Offset, r: Float, loop: Float, color: Color) {
    for (k in 0 until 3) {
        val p = (loop + k / 3f) % 1f
        val size = r * (0.16f + 0.12f * p)
        val x = c.x + r * (0.55f + 0.55f * p)
        val y = c.y - r * (0.45f + 0.95f * p)
        val a = (if (p < 0.2f) p / 0.2f else 1f - (p - 0.2f) / 0.8f).coerceIn(0f, 1f)
        val z = Path().apply {
            moveTo(x, y); lineTo(x + size, y); lineTo(x, y + size); lineTo(x + size, y + size)
        }
        rotate(-12f, Offset(x, y)) {
            drawPath(z, color.copy(alpha = a * 0.9f), style = Stroke(width = r * 0.06f, cap = StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round))
        }
    }
}

/** Destellitos que brotan alrededor cuando está contenta. */
private fun DrawScope.burst(c: Offset, r: Float, loop: Float, colors: List<Color>) {
    for (k in 0 until 5) {
        val p = (loop * 1.5f + k / 5f) % 1f
        val ang = (k * 72f + 20f) * PI.toFloat() / 180f
        val d = r * (1.05f + 0.45f * p)
        val at = Offset(c.x + d * kotlin.math.cos(ang), c.y + d * kotlin.math.sin(ang))
        val a = sin(p * PI).toFloat()
        drawPath(chubbyStar(at, r * 0.13f * a, 0.45f), colors[k % colors.size].copy(alpha = a))
    }
}

/**
 * Estallido de destellos (al completar el día): cada vez que [key] cambia a un valor no nulo,
 * salen 10 estrellitas del centro que giran y se apagan. Se dibuja encima de lo que envuelve.
 */
@Composable
fun Modifier.sparkleBurst(key: Any?, colors: List<Color> = Nx.gemini, from: Dp = 24.dp, spread: Dp = 22.dp): Modifier {
    val anim = remember { Animatable(1f) }
    var first by remember { mutableStateOf(true) }
    LaunchedEffect(key) {
        if (first) { first = false; return@LaunchedEffect }
        if (key == null) return@LaunchedEffect
        anim.snapTo(0f)
        anim.animateTo(1f, tween(1100, easing = androidx.compose.animation.core.CubicBezierEasing(0.1f, 0.7f, 0.3f, 1f)))
    }
    return this.drawWithContent {
        drawContent()
        val p = anim.value
        if (p >= 1f) return@drawWithContent
        val c = Offset(size.width / 2, size.height / 2)
        val start = from.toPx()
        val reach = spread.toPx()
        for (k in 0 until 10) {
            val ang = (k * 36f + 9f) * PI.toFloat() / 180f
            val dist = start + reach * p * (0.7f + 0.3f * ((k * 7) % 3) / 2f)
            val at = Offset(c.x + dist * kotlin.math.cos(ang), c.y + dist * kotlin.math.sin(ang))
            val a = (1f - p).coerceIn(0f, 1f)
            val rr = (if (k % 2 == 0) 7.dp else 4.5.dp).toPx() * (0.5f + 0.7f * sin(p * PI).toFloat().coerceAtLeast(0f))
            rotate(p * 180f, at) { drawPath(chubbyStar(at, rr, 0.42f), colors[k % colors.size].copy(alpha = a)) }
        }
    }
}
