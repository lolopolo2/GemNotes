package com.appnotis.agenda.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFontFamilyResolver
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.appnotis.agenda.ui.theme.Nx
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Estado compartido entre la presentación y la cabecera de Hoy. */
object GemIntro {
    /** Mientras suena la presentación, la cabecera se esconde (el logo de la presentación vuela hasta ella). */
    var running by mutableStateOf(false)
    /** Dónde está el «GemNotes» de la cabecera (coordenadas de la ventana). */
    var target by mutableStateOf<Rect?>(null)
}

private const val NAME = "emNotes"

/** «GemNotes» de la cabecera: quieto, la G con el color del tema y un halo suave. */
@Composable
fun GemNotesTitle(modifier: Modifier = Modifier) {
    Wordmark(
        style = MaterialTheme.typography.displaySmall,
        draw = { 1f }, fill = { 1f }, glow = { 0.35f }, star = { 0f }, letter = { 1f },
        modifier = modifier
            .onGloballyPositioned { GemIntro.target = it.boundsInRoot() }
            .graphicsLayer { alpha = if (GemIntro.running) 0f else 1f },
    )
}

/**
 * Presentación al abrir la app: una estrella recorre el contorno de la G y la dibuja, la G se
 * enciende con el color del tema, de ella salen una a una las letras de «emNotes» y el nombre
 * entero vuela a su sitio en la cabecera mientras aparece la app. Un toque la salta.
 */
@Composable
fun GemIntroOverlay(onDone: () -> Unit) {
    val draw = remember { Animatable(0f) }
    val fill = remember { Animatable(0f) }
    val glow = remember { Animatable(0f) }
    val star = remember { Animatable(0f) }
    val letters = remember { List(NAME.length) { Animatable(0f) } }
    val fly = remember { Animatable(0f) }
    val veil = remember { Animatable(1f) }
    var finished by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    fun finish() {
        if (finished) return
        finished = true
        GemIntro.running = false
        onDone()
    }

    LaunchedEffect(Unit) {
        GemIntro.running = true
        delay(200)
        star.animateTo(1f, tween(220))
        // La estrella dibuja la G…
        draw.animateTo(1f, tween(1250, easing = CubicBezierEasing(0.45f, 0f, 0.25f, 1f)))
        // …y la G se enciende.
        launch { star.animateTo(0f, tween(380)) }
        launch { fill.animateTo(1f, tween(420)) }
        glow.animateTo(1f, tween(260))
        launch { glow.animateTo(0.35f, tween(1100)) }
        // Las letras salen de la G, una detrás de otra.
        letters.forEachIndexed { i, a -> launch { delay(i * 75L); a.animateTo(1f, spring(dampingRatio = 0.72f, stiffness = 260f)) } }
        delay(NAME.length * 75L + 700)
        // El nombre vuela a la cabecera mientras se descubre la app.
        launch { veil.animateTo(0f, tween(600, delayMillis = 380)) }
        fly.animateTo(1f, tween(1000, easing = CubicBezierEasing(0.5f, 0f, 0.2f, 1f)))
        finish()
    }

    val big = MaterialTheme.typography.displaySmall.let { it.copy(fontSize = it.fontSize * 1.9f, lineHeight = it.lineHeight * 1.9f, letterSpacing = it.letterSpacing * 1.9f) }
    var me by remember { mutableStateOf<Rect?>(null) }
    Box(
        Modifier
            .fillMaxSize()
            .graphicsLayer { alpha = veil.value.coerceIn(0f, 1f) }
            .background(MaterialTheme.colorScheme.background)
            .pointerInput(Unit) { detectTapGestures { scope.launch { finish() } } },
    )
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Wordmark(
            style = big,
            draw = { draw.value }, fill = { fill.value }, glow = { glow.value }, star = { star.value },
            letter = { i -> letters[i].value },
            modifier = Modifier
                .onPlaced { if (me == null) me = it.boundsInRoot() }
                .graphicsLayer {
                    val t = GemIntro.target
                    val m = me
                    val f = fly.value
                    transformOrigin = TransformOrigin(0f, 0f)
                    if (t != null && m != null && m.height > 0f) {
                        val s = 1f + (t.height / m.height - 1f) * f
                        scaleX = s; scaleY = s
                        translationX = (t.left - m.left) * f
                        translationY = (t.top - m.top) * f
                    } else alpha = 1f - f
                },
        )
    }
}

/**
 * El nombre: la G dibujada a partir del contorno real de la letra (así su forma es exacta) y
 * «emNotes» en letras sueltas que pueden salir de detrás de ella.
 */
@Composable
private fun Wordmark(
    style: TextStyle,
    draw: () -> Float,
    fill: () -> Float,
    glow: () -> Float,
    star: () -> Float,
    letter: (Int) -> Float,
    modifier: Modifier = Modifier,
) {
    val cs = MaterialTheme.colorScheme
    val tone = cs.primary
    val toneEnd = lerp(cs.primary, cs.tertiary, 0.35f)
    // La estrella brilla en blanco sobre fondo oscuro; en tema claro sería invisible, así que va del color del tema.
    val starColor = if (cs.background.luminance() < 0.5f) Color.White else cs.primary
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer()
    val layout = remember(style) { measurer.measure("G", style) }
    val resolver = LocalFontFamilyResolver.current
    // Contorno de la G con la misma fuente que el texto, separado en sus trazos.
    val glyph = remember(style, layout) {
        val tf = runCatching {
            resolver.resolve(style.fontFamily, style.fontWeight ?: FontWeight.Normal).value as android.graphics.Typeface
        }.getOrNull()
        val paint = android.graphics.Paint().apply {
            typeface = tf
            textSize = with(density) { style.fontSize.toPx() }
            isAntiAlias = true
        }
        val whole = android.graphics.Path()
        paint.getTextPath("G", 0, 1, 0f, layout.firstBaseline, whole)
        val pm = android.graphics.PathMeasure(whole, false)
        val parts = mutableListOf<android.graphics.PathMeasure>()
        do {
            val c = android.graphics.Path()
            if (pm.length > 0f && pm.getSegment(0f, pm.length, c, true)) parts += android.graphics.PathMeasure(c, false)
        } while (pm.nextContour())
        Glyph(whole.asComposePath(), whole, parts, parts.sumOf { it.length.toDouble() }.toFloat())
    }
    val xs = remember { mutableStateListOf(*Array(NAME.length) { 0f }) }
    val fontPx = with(density) { style.fontSize.toPx() }

    Row(modifier.semantics(mergeDescendants = true) { heading(); contentDescription = "GemNotes" }) {
        Canvas(
            Modifier
                .zIndex(1f)
                .clearAndSetSemantics { }
                .size(with(density) { layout.size.width.toDp() }, with(density) { layout.size.height.toDp() }),
        ) {
            val f = fill()
            val g = glow()
            // Halo de luz alrededor de la G.
            if (g > 0f && f > 0f) drawIntoCanvas { canvas ->
                val p = android.graphics.Paint().apply {
                    isAntiAlias = true
                    color = tone.copy(alpha = 0.85f * g * f).toArgb()
                    maskFilter = android.graphics.BlurMaskFilter(fontPx * (0.08f + 0.16f * g), android.graphics.BlurMaskFilter.Blur.NORMAL)
                }
                canvas.nativeCanvas.drawPath(glyph.native, p)
            }
            if (f > 0f) drawPath(glyph.path, Brush.linearGradient(listOf(tone, toneEnd), Offset.Zero, Offset(size.width, size.height)), alpha = f)
            // El trazo que va dejando la estrella.
            val d = draw()
            if (d > 0f && f < 1f) {
                var left = glyph.total * d
                var tip: Offset? = null
                val seg = android.graphics.Path()
                for (pm in glyph.parts) {
                    if (left <= 0f) break
                    val take = minOf(left, pm.length)
                    pm.getSegment(0f, take, seg, true)
                    val pos = FloatArray(2)
                    pm.getPosTan(take, pos, null)
                    tip = Offset(pos[0], pos[1])
                    left -= take
                }
                drawPath(seg.asComposePath(), tone, alpha = 1f - f, style = Stroke(width = fontPx * 0.035f))
                val s = star()
                if (s > 0f && tip != null) {
                    drawCircle(Brush.radialGradient(listOf(tone.copy(alpha = 0.6f * s), Color.Transparent), tip, fontPx * 0.3f), fontPx * 0.3f, tip)
                    drawPath(starPath(tip, fontPx * 0.15f), starColor.copy(alpha = s))
                }
            }
        }
        Box {
            Row {
                NAME.forEachIndexed { i, ch ->
                    Text(
                        ch.toString(), style = style, color = Nx.Text,
                        modifier = Modifier
                            .zIndex(-i.toFloat())
                            .clearAndSetSemantics { }
                            .onPlaced { xs[i] = it.positionInParent().x }
                            .graphicsLayer {
                                val p = letter(i)
                                compositingStrategy = CompositingStrategy.ModulateAlpha
                                alpha = p.coerceIn(0f, 1f)
                                // En cadena: la primera sale de detrás de la G y cada una de detrás de la
                                // anterior, así ninguna se cruza con otra.
                                val from = if (i == 0) xs[0] + size.width * 0.5f else xs[i] - xs[i - 1]
                                translationX = -from * (1f - p)
                                val k = 0.6f + 0.4f * p
                                scaleX = k; scaleY = k
                            },
                    )
                }
            }
        }
    }
}

private class Glyph(
    val path: Path,
    val native: android.graphics.Path,
    val parts: List<android.graphics.PathMeasure>,
    val total: Float,
)

/** Estrella de cuatro puntas (como el destello de Gemini) centrada en [c]. */
private fun starPath(c: Offset, r: Float) = Path().apply {
    val k = r * 0.22f
    moveTo(c.x, c.y - r)
    quadraticTo(c.x + k, c.y - k, c.x + r, c.y)
    quadraticTo(c.x + k, c.y + k, c.x, c.y + r)
    quadraticTo(c.x - k, c.y + k, c.x - r, c.y)
    quadraticTo(c.x - k, c.y - k, c.x, c.y - r)
    close()
}
