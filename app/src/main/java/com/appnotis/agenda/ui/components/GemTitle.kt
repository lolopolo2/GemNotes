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
import androidx.compose.ui.graphics.drawscope.withTransform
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

private const val WORD = "GemNotes"

/** «GemNotes» de la cabecera: quieto, la G con el color del tema y un halo suave. */
@Composable
fun GemNotesTitle(modifier: Modifier = Modifier) {
    Wordmark(
        style = MaterialTheme.typography.displaySmall,
        drawG = { 1f }, drawRest = { 1f }, fillG = { 1f }, fillRest = { 1f }, glow = { 0.35f }, star = { 0f },
        modifier = modifier
            .onGloballyPositioned { GemIntro.target = it.boundsInRoot() }
            .graphicsLayer { alpha = if (GemIntro.running) 0f else 1f },
    )
}

/**
 * Presentación al abrir la app: una estrellita (el destello de Gemini) dibuja a mano la G con un
 * trazo fino, luego salta de letra en letra dibujando el resto del nombre, todo se rellena y el
 * nombre vuela a su sitio en la cabecera mientras aparece la app. Un toque la salta.
 */
@Composable
fun GemIntroOverlay(onDone: () -> Unit) {
    val drawG = remember { Animatable(0f) }
    val drawRest = remember { Animatable(0f) }
    val fillG = remember { Animatable(0f) }
    val fillRest = remember { Animatable(0f) }
    val glow = remember { Animatable(0f) }
    val star = remember { Animatable(0f) }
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
        star.animateTo(1f, tween(240))
        // La estrella dibuja la G…
        drawG.animateTo(1f, tween(1100, easing = CubicBezierEasing(0.45f, 0f, 0.3f, 1f)))
        // …la G se enciende mientras la estrella sigue con el resto, letra a letra.
        launch { fillG.animateTo(1f, tween(450)) }
        launch { glow.animateTo(1f, tween(300)); glow.animateTo(0.35f, tween(1200)) }
        drawRest.animateTo(1f, tween(1900, easing = CubicBezierEasing(0.3f, 0f, 0.4f, 1f)))
        // Se rellena todo y la estrella se apaga.
        launch { star.animateTo(0f, tween(380)) }
        fillRest.animateTo(1f, tween(450))
        delay(450)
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
            drawG = { drawG.value }, drawRest = { drawRest.value }, fillG = { fillG.value }, fillRest = { fillRest.value },
            glow = { glow.value }, star = { star.value },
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

/** Un tramo del recorrido de la estrella: un trazo de letra (se dibuja) o un salto entre letras (no). */
private class Leg(val pm: android.graphics.PathMeasure?, val from: Offset, val to: Offset, val length: Float)

/** Recorrido de la estrella por unos contornos, saltando del final de uno al principio del siguiente. */
private class Route(path: android.graphics.Path) {
    val legs = mutableListOf<Leg>()
    val total: Float

    init {
        val pm = android.graphics.PathMeasure(path, false)
        var last: Offset? = null
        val pos = FloatArray(2)
        do {
            val len = pm.length
            if (len <= 0f) continue
            val c = android.graphics.Path()
            pm.getSegment(0f, len, c, true)
            val m = android.graphics.PathMeasure(c, false)
            m.getPosTan(0f, pos, null); val start = Offset(pos[0], pos[1])
            m.getPosTan(len, pos, null); val end = Offset(pos[0], pos[1])
            // El salto cuenta menos que su distancia: la estrella vuela rápido de una letra a otra.
            last?.let { legs += Leg(null, it, start, (start - it).getDistance() * 0.5f) }
            legs += Leg(m, start, end, len)
            last = end
        } while (pm.nextContour())
        total = legs.sumOf { it.length.toDouble() }.toFloat()
    }

    /** Lo dibujado hasta [p] (0..1) y dónde está la estrella. */
    fun at(p: Float): Pair<android.graphics.Path, Offset?> {
        val drawn = android.graphics.Path()
        var left = total * p.coerceIn(0f, 1f)
        var tip: Offset? = null
        val pos = FloatArray(2)
        for (leg in legs) {
            if (left <= 0f) break
            val take = minOf(left, leg.length)
            val k = if (leg.length > 0f) take / leg.length else 1f
            if (leg.pm != null) {
                leg.pm.getSegment(0f, take, drawn, true)
                leg.pm.getPosTan(take, pos, null)
                tip = Offset(pos[0], pos[1])
            } else tip = leg.from + (leg.to - leg.from) * k
            left -= take
        }
        return drawn to tip
    }
}

/**
 * El nombre dibujado a partir del contorno real de sus letras (la misma fuente que el resto de la
 * app): la G con el color del tema y «emNotes» con el color del texto. Mientras se dibuja, una
 * estrellita va en la punta del trazo.
 */
@Composable
private fun Wordmark(
    style: TextStyle,
    drawG: () -> Float,
    drawRest: () -> Float,
    fillG: () -> Float,
    fillRest: () -> Float,
    glow: () -> Float,
    star: () -> Float,
    modifier: Modifier = Modifier,
) {
    val cs = MaterialTheme.colorScheme
    val tone = cs.primary
    val toneEnd = lerp(cs.primary, cs.tertiary, 0.35f)
    val ink = Nx.Text
    val dark = cs.background.luminance() < 0.5f
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer()
    val layout = remember(style) { measurer.measure(WORD, style) }
    val resolver = LocalFontFamilyResolver.current
    val fontPx = with(density) { style.fontSize.toPx() }
    val shape = remember(style, layout) {
        val tf = runCatching {
            resolver.resolve(style.fontFamily, style.fontWeight ?: FontWeight.Normal).value as android.graphics.Typeface
        }.getOrNull()
        val paint = android.graphics.Paint().apply {
            typeface = tf
            textSize = fontPx
            isAntiAlias = true
            if (style.letterSpacing.isSp) letterSpacing = style.letterSpacing.value / style.fontSize.value
        }
        val base = layout.firstBaseline
        val g = android.graphics.Path().also { paint.getTextPath(WORD, 0, 1, 0f, base, it) }
        val rest = android.graphics.Path().also { paint.getTextPath(WORD, 1, WORD.length, paint.measureText(WORD, 0, 1), base, it) }
        val width = paint.measureText(WORD)
        WordShape(g, g.asComposePath(), Route(g), rest, rest.asComposePath(), Route(rest), width)
    }

    Canvas(
        modifier
            .semantics { heading(); contentDescription = "GemNotes" }
            .size(with(density) { shape.width.toDp() + 4.dp }, with(density) { layout.size.height.toDp() }),
    ) {
        val fg = fillG()
        val fr = fillRest()
        val g = glow()
        val stroke = Stroke(width = fontPx * 0.03f)
        // Halo de luz alrededor de la G.
        if (g > 0f && fg > 0f) drawIntoCanvas { canvas ->
            val p = android.graphics.Paint().apply {
                isAntiAlias = true
                color = tone.copy(alpha = 0.85f * g * fg).toArgb()
                maskFilter = android.graphics.BlurMaskFilter(fontPx * (0.08f + 0.16f * g), android.graphics.BlurMaskFilter.Blur.NORMAL)
            }
            canvas.nativeCanvas.drawPath(shape.g, p)
        }
        // Rellenos.
        if (fg > 0f) drawPath(shape.gPath, Brush.linearGradient(listOf(tone, toneEnd), Offset.Zero, Offset(size.width * 0.15f, size.height)), alpha = fg)
        if (fr > 0f) drawPath(shape.restPath, ink, alpha = fr)
        // Trazos a mano (se apagan al rellenarse).
        var tip: Offset? = null
        val dg = drawG()
        if (dg > 0f && fg < 1f) {
            val (path, t) = shape.gRoute.at(dg)
            drawPath(path.asComposePath(), tone, alpha = 1f - fg, style = stroke)
            if (dg < 1f) tip = t
        }
        val dr = drawRest()
        if (dr > 0f && fr < 1f) {
            val (path, t) = shape.restRoute.at(dr)
            drawPath(path.asComposePath(), ink, alpha = 1f - fr, style = stroke)
            if (dr < 1f) tip = t
        }
        if (tip == null && dg >= 1f && dr <= 0f) tip = shape.gRoute.at(1f).second
        // La estrellita en la punta del trazo, girando mientras dibuja.
        val s = star()
        val t = tip
        if (s > 0f && t != null) {
            val r = fontPx * 0.17f
            drawCircle(Brush.radialGradient(listOf(tone.copy(alpha = 0.55f * s), Color.Transparent), t, r * 2.2f), r * 2.2f, t)
            val turn = (dg + dr) * 300f
            withTransform({ rotate(turn, t) }) {
                drawPath(starPath(t, r), tone.copy(alpha = s))
                drawPath(starPath(t, r * 0.42f), (if (dark) Color.White else lerp(tone, Color.White, 0.75f)).copy(alpha = s))
            }
        }
    }
}

private class WordShape(
    val g: android.graphics.Path,
    val gPath: Path,
    val gRoute: Route,
    val rest: android.graphics.Path,
    val restPath: Path,
    val restRoute: Route,
    val width: Float,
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
