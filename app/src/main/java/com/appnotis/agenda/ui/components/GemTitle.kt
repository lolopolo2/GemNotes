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
import androidx.compose.ui.graphics.drawscope.clipRect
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
        drawG = { 1f }, fillG = { 1f }, glow = { 0.35f }, star = { 0f }, letter = { 1f },
        modifier = modifier
            .onGloballyPositioned { GemIntro.target = it.boundsInRoot() }
            .graphicsLayer { alpha = if (GemIntro.running) 0f else 1f },
    )
}

/**
 * Presentación al abrir la app: una estrellita (el destello de Gemini) dibuja a mano la G, la G se
 * enciende con el color del tema y de su boca salen las letras de «emNotes» en orden: la «e» sale de
 * la G, la «m» de detrás de la «e», y así hasta la «s». Después el nombre vuela a su sitio en la
 * cabecera. Un toque la salta.
 */
@Composable
fun GemIntroOverlay(onDone: () -> Unit) {
    val drawG = remember { Animatable(0f) }
    val fillG = remember { Animatable(0f) }
    val glow = remember { Animatable(0f) }
    val star = remember { Animatable(0f) }
    val letters = remember { List(WORD.length - 1) { Animatable(0f) } }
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
        drawG.animateTo(1f, tween(1150, easing = CubicBezierEasing(0.45f, 0f, 0.3f, 1f)))
        // …la G se enciende y la estrella se apaga…
        launch { star.animateTo(0f, tween(350)) }
        launch { glow.animateTo(1f, tween(300)); glow.animateTo(0.35f, tween(1400)) }
        fillG.animateTo(1f, tween(380))
        // …y de la G salen las letras, una detrás de otra.
        letters.forEachIndexed { i, a -> launch { delay(i * 95L); a.animateTo(1f, spring(dampingRatio = 0.68f, stiffness = 190f)) } }
        delay(letters.size * 95L + 750)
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
            drawG = { drawG.value }, fillG = { fillG.value }, glow = { glow.value }, star = { star.value }, letter = { letters[it].value },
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

/** Un tramo del recorrido de la estrella: un trazo de la letra (se dibuja) o un salto entre trazos (no). */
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

/** Una letra de «emNotes»: su forma ya colocada en su sitio final, su centro y sus bordes. */
private class Letter(val path: Path, val center: Offset, val left: Float, val right: Float)

private class WordShape(
    val g: android.graphics.Path,
    val gPath: Path,
    val gRoute: Route,
    val letters: List<Letter>,
    /** Por dónde salen las letras: la boca de la G (pasado su centro, hacia la derecha). */
    val mouth: Float,
    val width: Float,
)

/**
 * El nombre dibujado a partir del contorno real de sus letras (la misma fuente que el resto de la
 * app): la G con el color del tema y «emNotes» con el color del texto. [letter] (0..1 por letra)
 * las saca en cadena: la primera sale de la boca de la G y cada una de detrás de la anterior, recortada
 * por ella, así que nunca se cruzan.
 */
@Composable
private fun Wordmark(
    style: TextStyle,
    drawG: () -> Float,
    fillG: () -> Float,
    glow: () -> Float,
    star: () -> Float,
    letter: (Int) -> Float,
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
        val gBounds = android.graphics.RectF().also { g.computeBounds(it, true) }
        val letters = (1 until WORD.length).map { i ->
            val x = paint.measureText(WORD, 0, i)
            val p = android.graphics.Path().also { paint.getTextPath(WORD, i, i + 1, x, base, it) }
            val b = android.graphics.RectF().also { p.computeBounds(it, true) }
            Letter(p.asComposePath(), Offset(b.centerX(), b.centerY()), b.left, b.right)
        }
        WordShape(g, g.asComposePath(), Route(g), letters, gBounds.left + gBounds.width() * 0.62f, paint.measureText(WORD))
    }

    Canvas(
        modifier
            .semantics { heading(); contentDescription = "GemNotes" }
            .size(with(density) { shape.width.toDp() + 4.dp }, with(density) { layout.size.height.toDp() }),
    ) {
        val fg = fillG()
        val g = glow()
        // Las letras salen en cadena: la primera de la boca de la G y cada una de detrás de la
        // anterior (recortada por su borde, así que nunca se cruzan). Se pintan antes que la G.
        var dx = 0f
        var gate = shape.mouth
        var prev: Letter? = null
        var sum = 0f
        shape.letters.forEachIndexed { i, l ->
            val p = letter(i)
            sum += p.coerceIn(0f, 1f)
            // De dónde sale: con su borde derecho escondido tras la G o tras la letra anterior.
            val hidden = (prev?.right ?: shape.mouth) - l.right
            dx += hidden * (1f - p)
            // Dónde se recorta: la boca de la G o el borde derecho actual de la anterior (dejando
            // el pequeño solape que tengan en reposo para no comerse nada al final).
            val overlap = prev?.let { (it.right - l.left).coerceAtLeast(0f) } ?: 0f
            val clip = gate - overlap
            if (p > 0f) {
                val v = p.coerceIn(0f, 1f)
                val s = 0.55f + 0.45f * v
                clipRect(left = clip) {
                    withTransform({
                        translate(left = dx)
                        scale(s, s, l.center)
                    }) { drawPath(l.path, ink, alpha = v) }
                }
            }
            gate = l.right + dx
            prev = l
        }
        // Un destello en la boca de la G mientras salen las letras.
        if (shape.letters.isNotEmpty()) {
            val e = sum / shape.letters.size
            val burst = kotlin.math.sin(Math.PI * e).toFloat()
            if (burst > 0.02f) {
                val c = Offset(shape.mouth, shape.letters.first().center.y)
                val r = fontPx * 0.5f
                drawCircle(Brush.radialGradient(listOf(tone.copy(alpha = 0.35f * burst), Color.Transparent), c, r), r, c)
            }
        }

        // Halo de luz alrededor de la G.
        if (g > 0f && fg > 0f) drawIntoCanvas { canvas ->
            val p = android.graphics.Paint().apply {
                isAntiAlias = true
                color = tone.copy(alpha = 0.85f * g * fg).toArgb()
                maskFilter = android.graphics.BlurMaskFilter(fontPx * (0.08f + 0.16f * g), android.graphics.BlurMaskFilter.Blur.NORMAL)
            }
            canvas.nativeCanvas.drawPath(shape.g, p)
        }
        // La G rellena.
        if (fg > 0f) drawPath(shape.gPath, Brush.linearGradient(listOf(tone, toneEnd), Offset.Zero, Offset(size.width * 0.15f, size.height)), alpha = fg)
        // El trazo a mano de la G (se apaga al rellenarse) y la estrellita en su punta.
        val dg = drawG()
        var tip: Offset? = null
        if (dg > 0f && fg < 1f) {
            val (path, t) = shape.gRoute.at(dg)
            drawPath(path.asComposePath(), tone, alpha = 1f - fg, style = Stroke(width = fontPx * 0.03f))
            tip = if (dg < 1f) t else shape.gRoute.at(1f).second
        }
        val st = star()
        val at = tip
        if (st > 0f && at != null) {
            val r = fontPx * 0.17f
            drawCircle(Brush.radialGradient(listOf(tone.copy(alpha = 0.55f * st), Color.Transparent), at, r * 2.2f), r * 2.2f, at)
            withTransform({ rotate(dg * 300f, at) }) {
                drawPath(starPath(at, r), tone.copy(alpha = st))
                drawPath(starPath(at, r * 0.42f), (if (dark) Color.White else lerp(tone, Color.White, 0.75f)).copy(alpha = st))
            }
        }
    }
}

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
