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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.setValue
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import kotlinx.coroutines.launch
import androidx.compose.ui.draw.clip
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
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeEffect
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.materials.ExperimentalHazeMaterialsApi
import dev.chrisbanes.haze.materials.HazeMaterials

/** Estado de desenfoque compartido: lo que hay detrás de barras y píldoras. */
val LocalHaze = staticCompositionLocalOf<HazeState?> { null }

/**
 * Fondo con el color del sistema y unas manchas suaves del tema (primario, terciario)
 * que se mueven muy despacio. Todo lo que hay dentro sirve de fuente para el desenfoque.
 */
@Composable
fun AuroraBackground(modifier: Modifier = Modifier, intensity: Float = 1f, haze: HazeState? = null, content: @Composable BoxScope.() -> Unit) {
    // Batería: las manchas se acomodan al abrir y se quedan quietas (nada de redibujar
    // el fondo y el desenfoque 120 veces por segundo).
    var settled by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf(false) }
    androidx.compose.runtime.LaunchedEffect(Unit) { settled = true }
    val a by androidx.compose.animation.core.animateFloatAsState(if (settled) 0.55f else 0.15f, tween(2600), label = "a")
    val b by androidx.compose.animation.core.animateFloatAsState(if (settled) 0.45f else 0.85f, tween(3200), label = "b")
    val cs = MaterialTheme.colorScheme
    val dark = Nx.isDark
    // Claro: lavado pastel de los contenedores del tema. Oscuro: tonos del acento muy tenues.
    // Claro: lavado de los contenedores del tema con un poco de su tono fuerte (como las apps de Google).
    val c1 = if (dark) cs.primary else androidx.compose.ui.graphics.lerp(cs.primaryContainer, cs.primary, 0.35f)
    val c2 = if (dark) cs.tertiary else androidx.compose.ui.graphics.lerp(cs.tertiaryContainer, cs.tertiary, 0.35f)
    val c3 = if (dark) cs.secondary else cs.secondaryContainer
    val k = (if (dark) 0.9f else 2.3f) * intensity
    Box(modifier.background(cs.surface)) {
        Box(Modifier.fillMaxSize().then(if (haze != null) Modifier.hazeSource(haze, zIndex = 0f) else Modifier)) {
            Canvas(Modifier.fillMaxSize()) {
                val w = size.width; val h = size.height
                fun blob(c: Color, x: Float, y: Float, r: Float, alpha: Float) = drawCircle(
                    Brush.radialGradient(listOf(c.copy(alpha = alpha * k), Color.Transparent), Offset(x, y), r),
                    radius = r, center = Offset(x, y),
                )
                blob(c1, w * (0.0f + 0.25f * a), h * (0.05f + 0.1f * b), w * 1.25f, 0.20f)
                blob(c2, w * (1.0f - 0.3f * b), h * (0.45f + 0.15f * a), w * 1.15f, 0.16f)
                blob(c3, w * (0.3f + 0.4f * b), h * (0.95f - 0.08f * a), w * 1.2f, 0.14f)
            }
        }
        CompositionLocalProvider(LocalHaze provides haze) { content() }
    }
}

/** Marca el contenido como "lo que se ve detrás" del cristal esmerilado. */
fun Modifier.frostSource(state: HazeState?): Modifier = if (state == null) this else this.hazeSource(state, zIndex = 1f)

/**
 * Cristal esmerilado real (desenfoque de lo que hay detrás + tinte del tema),
 * como las barras y paneles de Android. Si no hay estado de desenfoque, usa un velo.
 */
@OptIn(ExperimentalHazeMaterialsApi::class)
fun Modifier.frosted(shape: Shape, tint: Color? = null): Modifier = composed {
    val state = LocalHaze.current
    val base = tint ?: MaterialTheme.colorScheme.surfaceContainer
    val m = this.clip(shape)
    if (state != null) m.hazeEffect(state, style = HazeMaterials.thin(base))
    else m.background(Nx.Float)
}

/** Degradado cónico cuyo ángulo giramos sin mover la forma. */
private class RotatingSweep(private val angle: Float, private val c: Offset, private val colors: List<Color>) : ShaderBrush() {
    override fun createShader(size: Size): Shader {
        val shader = android.graphics.SweepGradient(c.x, c.y, colors.map { it.toArgb() }.toIntArray(), null)
        shader.setLocalMatrix(android.graphics.Matrix().apply { setRotate(angle, c.x, c.y) })
        return shader
    }
}

/** Borde con degradado Gemini que gira, con halo suave alrededor (solo para lo que hace la IA). */
fun Modifier.geminiGlow(
    active: Boolean = true,
    corner: Dp = 24.dp,
    width: Dp = 1.5.dp,
    glow: Dp = 10.dp,
    speedMs: Int = 4000,
    alpha: Float = 1f,
): Modifier = composed {
    if (!active) return@composed this
    // Batería: el brillo da dos vueltas y, mientras gira, se desvanece suavemente hasta
    // desaparecer (nada de quedarse congelado). Solo gira sin parar mientras la IA está
    // "pensando" (velocidades rápidas).
    val spin = androidx.compose.runtime.remember { androidx.compose.animation.core.Animatable(0f) }
    val fade = androidx.compose.runtime.remember { androidx.compose.animation.core.Animatable(1f) }
    val endless = speedMs <= 2000
    androidx.compose.runtime.LaunchedEffect(endless, speedMs) {
        if (endless) {
            fade.animateTo(1f, tween(300))
            while (true) spin.animateTo(spin.value + 360f, tween(speedMs, easing = LinearEasing))
        } else {
            fade.snapTo(1f)
            kotlinx.coroutines.coroutineScope {
                launch { spin.animateTo(spin.value + 720f, tween(speedMs * 2, easing = LinearEasing)) }
                launch {
                    kotlinx.coroutines.delay(speedMs * 6L / 5)
                    fade.animateTo(0f, tween(speedMs * 4 / 5, easing = androidx.compose.animation.core.FastOutSlowInEasing))
                }
            }
        }
    }
    val angle = spin.value
    val fadeK = fade.value
    if (fadeK <= 0f) return@composed this
    val haloAlpha = (if (Nx.isDark) 0.16f else 0.10f) * fadeK
    val alpha = alpha * fadeK
    val loop = Nx.geminiLoop
    this.drawWithContent {
        val r = corner.toPx()
        val brush = RotatingSweep(angle, center, loop)
        val glowPx = glow.toPx()
        val steps = 6
        for (i in steps downTo 1) {
            val g = glowPx * i / steps
            drawRoundRect(
                brush = brush,
                topLeft = Offset(-g, -g),
                size = Size(size.width + 2 * g, size.height + 2 * g),
                cornerRadius = CornerRadius(r + g, r + g),
                style = Stroke(glowPx / steps * 1.6f),
                alpha = (alpha * haloAlpha * (1f - i / (steps + 1f))).coerceIn(0f, 1f),
            )
        }
        drawContent()
        val sw = width.toPx()
        drawRoundRect(
            brush = brush,
            topLeft = Offset(sw / 2, sw / 2),
            size = Size(size.width - sw, size.height - sw),
            cornerRadius = CornerRadius(r, r),
            style = Stroke(sw),
            alpha = alpha.coerceIn(0f, 1f),
        )
    }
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
    val top = if (tint == Color.Transparent) Nx.GlassHi else lerpOver(Nx.GlassHi, tint, 0.10f)
    val bottom = if (tint == Color.Transparent) Nx.Glass else lerpOver(Nx.Glass, tint, 0.05f)
    val rimTop = Nx.RimTop; val rimBottom = Nx.RimBottom
    Column(
        modifier
            .geminiGlow(active = highlighted, corner = corner)
            .clip(shape)
            .background(base)
            .background(Brush.verticalGradient(listOf(top, bottom)))
            .border(1.dp, Brush.verticalGradient(listOf(rimTop, rimBottom)), shape)
            .padding(padding),
        content = content,
    )
}

private fun lerpOver(base: Color, tint: Color, amount: Float): Color =
    androidx.compose.ui.graphics.lerp(base, tint.copy(alpha = base.alpha), amount)

/** Destello de cuatro puntas con degradado Gemini. */
@Composable
fun Sparkle(modifier: Modifier = Modifier, size: Dp = 18.dp, spinning: Boolean = false, colors: List<Color> = Nx.gemini) {
    // Batería: la transición infinita solo existe mientras gira; quieta no pide fotogramas.
    var rot = 0f
    var pulse = 1f
    if (spinning) {
        val t = rememberInfiniteTransition(label = "sparkle")
        rot = t.animateFloat(0f, 360f, infiniteRepeatable(tween(2400, easing = LinearEasing)), label = "rot").value
        pulse = t.animateFloat(0.85f, 1.1f, infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "pulse").value
    }
    Canvas(modifier.size(size)) {
        val s = this.size.minDimension * pulse
        val c = center
        val p = Path().apply {
            moveTo(c.x, c.y - s / 2)
            quadraticTo(c.x + s * 0.06f, c.y - s * 0.06f, c.x + s / 2, c.y)
            quadraticTo(c.x + s * 0.06f, c.y + s * 0.06f, c.x, c.y + s / 2)
            quadraticTo(c.x - s * 0.06f, c.y + s * 0.06f, c.x - s / 2, c.y)
            quadraticTo(c.x - s * 0.06f, c.y - s * 0.06f, c.x, c.y - s / 2)
            close()
        }
        rotate(rot) {
            drawPath(p, Brush.linearGradient(colors, Offset(c.x - s / 2, c.y - s / 2), Offset(c.x + s / 2, c.y + s / 2)))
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
            .background(if (filled) color.copy(alpha = 0.9f) else color.copy(alpha = 0.08f))
            .border(1.dp, color.copy(alpha = if (filled) 0f else 0.16f), shape)
            .padding(horizontal = 10.dp, vertical = 4.dp),
    ) { content() }
}
