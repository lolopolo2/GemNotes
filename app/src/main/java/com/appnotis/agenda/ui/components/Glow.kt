package com.appnotis.agenda.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.setValue
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import kotlinx.coroutines.launch
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shader
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.appnotis.agenda.ui.theme.Nx


/**
 * Fondo de las pantallas: el color liso del sistema.
 */
@Composable
fun AuroraBackground(modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    Box(modifier.background(Nx.Bg), content = content)
}


/** Tarjeta translúcida: contenedor del tema semitransparente + borde fino. */
@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    corner: Dp = 28.dp,
    highlighted: Boolean = false,
    tint: Color = Color.Transparent,
    padding: Dp = 16.dp,
    /** Color opaco de base (para tarjetas que flotan sobre otras apps). */
    base: Color = Color.Transparent,
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = RoundedCornerShape(corner)
    val ink = Nx.Ink
    val fill = if (tint == Color.Transparent) Nx.Card else androidx.compose.ui.graphics.lerp(Nx.Card, tint, 0.08f)
    val rim = Nx.RimTop
    Column(
        modifier
            .softShadow(shape)
            .clip(shape)
            .background(base)
            .background(fill)
            .border(1.dp, rim, shape)
            .padding(padding),
        content = content,
    )
}

/** Destello de cuatro puntas con degradado Gemini. */
@Composable
fun Sparkle(modifier: Modifier = Modifier, size: Dp = 18.dp, spinning: Boolean = false, colors: List<Color> = Nx.gemini) {
    // Al aparecer, la estrella "brota": crece con un pequeño rebote y gira un octavo de vuelta.
    val pop = androidx.compose.runtime.remember { androidx.compose.animation.core.Animatable(0f) }
    androidx.compose.runtime.LaunchedEffect(Unit) {
        pop.animateTo(1f, androidx.compose.animation.core.spring(dampingRatio = 0.5f, stiffness = 260f))
    }
    // Batería: la transición infinita solo existe mientras gira; quieta no pide fotogramas.
    var rot = 0f
    var pulse = 1f
    if (spinning) {
        val t = rememberInfiniteTransition(label = "sparkle")
        rot = t.animateFloat(0f, 360f, infiniteRepeatable(tween(2400, easing = LinearEasing)), label = "rot").value
        pulse = t.animateFloat(0.85f, 1.1f, infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "pulse").value
    }
    Canvas(modifier.size(size)) {
        val p0 = pop.value
        val s = this.size.minDimension * pulse * (0.4f + 0.6f * p0)
        val c = center
        // Misma forma que la estrella de carga: destello de cuatro puntas con el cuerpo redondeado.
        val p = sparklePath(c.x, c.y, s / 2)
        rotate(rot - 45f * (1f - p0)) {
            drawPath(
                p, Brush.linearGradient(colors, Offset(c.x - s / 2, c.y - s / 2), Offset(c.x + s / 2, c.y + s / 2)),
                alpha = p0.coerceIn(0f, 1f),
            )
        }
    }
}

/** Anillo de progreso con los colores del tema. */
@Composable
fun ProgressRing(progress: Float, modifier: Modifier = Modifier, size: Dp = 52.dp, stroke: Dp = 5.dp, center: @Composable BoxScope.() -> Unit = {}) {
    val track = Nx.Ink.copy(alpha = 0.10f)
    val cs = MaterialTheme.colorScheme
    val colors = listOf(cs.primary, cs.tertiary, cs.primary)
    Box(modifier.size(size), contentAlignment = androidx.compose.ui.Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val sw = stroke.toPx()
            val inset = sw / 2
            val arcSize = Size(this.size.width - sw, this.size.height - sw)
            drawArc(track, 0f, 360f, false, Offset(inset, inset), arcSize, style = Stroke(sw))
            rotate(-90f) {
                drawArc(
                    Brush.sweepGradient(colors, this.center), 0f, 360f * progress.coerceIn(0f, 1f), false,
                    Offset(inset, inset), arcSize, style = Stroke(sw, cap = StrokeCap.Round),
                )
            }
        }
        center()
    }
}

/** Pequeña etiqueta tipo chip. */
@Composable
fun Pill(modifier: Modifier = Modifier, color: Color = Nx.SoftBlue, filled: Boolean = false, content: @Composable () -> Unit) {
    val shape = RoundedCornerShape(50)
    Box(
        modifier
            .clip(shape)
            .background(if (filled) color else MaterialTheme.colorScheme.secondaryContainer)
            .padding(horizontal = 10.dp, vertical = 4.dp),
    ) { content() }
}

/** Sombra suave y difusa (como las tarjetas de la app de Claude). En oscuro, casi nada. */
fun Modifier.softShadow(shape: Shape, elevation: Dp = 6.dp): Modifier = composed {
    val dark = Nx.isDark
    this.shadow(
        elevation = if (dark) elevation / 3 else elevation,
        shape = shape,
        clip = false,
        ambientColor = Color.Black.copy(alpha = if (dark) 0.3f else 0.06f),
        spotColor = Color.Black.copy(alpha = if (dark) 0.3f else 0.10f),
    )
}

/** Lo que va dentro de un grupo de burbujas: cada [item] es una burbuja. */
class BubbleScope {
    internal val items = mutableListOf<Pair<Dp, @Composable ColumnScope.() -> Unit>>()
    fun item(padding: Dp = 16.dp, content: @Composable ColumnScope.() -> Unit) { items += padding to content }
}

/**
 * Lista en burbujas separadas (Material 3 Expressive): cada opción en su propia burbuja,
 * con poco hueco entre ellas; las esquinas de fuera muy redondas y las de dentro más cerradas.
 */
@Composable
fun Bubbles(modifier: Modifier = Modifier, build: BubbleScope.() -> Unit) {
    val items = BubbleScope().apply(build).items
    Column(modifier.fillMaxWidth(), verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(4.dp)) {
        items.forEachIndexed { i, (pad, content) ->
            val big = 24.dp; val small = 8.dp
            val shape = RoundedCornerShape(
                topStart = if (i == 0) big else small, topEnd = if (i == 0) big else small,
                bottomStart = if (i == items.lastIndex) big else small, bottomEnd = if (i == items.lastIndex) big else small,
            )
            Column(
                Modifier.fillMaxWidth().enterUp(i).softShadow(shape, 3.dp).clip(shape).background(Nx.Card).padding(pad),
                content = content,
            )
        }
    }
}
