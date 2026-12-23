package com.appnotis.agenda.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import com.appnotis.agenda.ui.theme.Nx
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.util.Locale
import kotlin.math.PI
import kotlin.math.sin

/** Estado compartido entre la presentación y la cabecera de Hoy. */
object AngoIntro {
    /** Mientras suena la presentación, la cabecera se esconde (el nombre de la presentación vuela hasta ella). */
    var running by mutableStateOf(false)
    /** Dónde está el «Ango» de la cabecera (coordenadas de la ventana). */
    var target by mutableStateOf<Rect?>(null)
}

private const val WORD = "Ango"

/** «Ango» de la cabecera, con la A del color del tema y un halo suave. */
@Composable
fun AngoTitle(modifier: Modifier = Modifier) {
    Wordmark(
        MaterialTheme.typography.displaySmall,
        modifier
            .onGloballyPositioned { AngoIntro.target = it.boundsInRoot() }
            .graphicsLayer { alpha = if (AngoIntro.running) 0f else 1f },
    )
}

/** El nombre: la A con el color del tema (y su halo) y el resto con el color del texto. */
@Composable
private fun Wordmark(style: TextStyle, modifier: Modifier = Modifier) {
    val cs = MaterialTheme.colorScheme
    val ink = Nx.Text
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer()
    val layout = remember(style) { measurer.measure(WORD, style) }
    val first = remember(style) { measurer.measure(WORD.take(1), style) }
    Canvas(
        modifier
            .semantics { heading(); contentDescription = WORD }
            .size(with(density) { layout.size.width.toDp() }, with(density) { layout.size.height.toDp() }),
    ) {
        val split = layout.getBoundingBox(0).right
        drawIntoCanvas {
            val p = android.graphics.Paint().apply {
                isAntiAlias = true
                color = cs.primary.copy(alpha = 0.22f).toArgb()
                maskFilter = android.graphics.BlurMaskFilter(size.height * 0.16f, android.graphics.BlurMaskFilter.Blur.NORMAL)
            }
            it.nativeCanvas.drawCircle(split / 2, layout.firstBaseline - size.height * 0.24f, size.height * 0.2f, p)
        }
        // El nombre entero en tinta y la A encima con el color del tema (así conserva su espaciado real).
        drawContextClip(split, size.width) { drawText(layout, ink) }
        drawText(first, Brush.linearGradient(listOf(cs.primary, lerp(cs.primary, cs.tertiary, 0.35f)), Offset.Zero, Offset(split, size.height)))
    }
}

private fun DrawScope.drawContextClip(from: Float, to: Float, block: DrawScope.() -> Unit) {
    drawContext.canvas.save()
    drawContext.canvas.clipRect(from, 0f, to, size.height)
    block()
    drawContext.canvas.restore()
}

// ---------------------------------------------------------------- presentación

private val SheetW = 252.dp
private val SheetH = 268.dp
private val Band = 58.dp
private val Corner = 26.dp

/** El mes de hoy repartido en recuadros, como en un calendario de pared, y los días que visita la estrella. */
private class MonthGrid(today: LocalDate) {
    private val first = today.withDayOfMonth(1)
    val length = today.lengthOfMonth()
    val lead = first.dayOfWeek.value - 1
    val rows = (lead + length + 6) / 7
    val name: String = today.month.getDisplayName(java.time.format.TextStyle.FULL_STANDALONE, Locale.forLanguageTag("es-ES")).replaceFirstChar { it.uppercase() }
    /** Dos días de paso (de otras semanas, si caben) y, al final, hoy. */
    val stops: List<Int> = today.dayOfMonth.let { d -> if (d > 11) listOf(d - 11, d - 5, d) else listOf(d + 5, d + 11, d) }

    /** El recuadro del día [d] dentro de la hoja. */
    fun cell(d: Int, w: Float, top: Float, h: Float): Rect {
        val i = lead + d - 1
        val cw = w / 7; val ch = (h - top) / rows
        return Rect(Offset((i % 7) * cw, top + (i / 7) * ch), Size(cw, ch))
    }
}
/**
 * Presentación al abrir la app: la estrellita dibuja a mano una agenda, salta por sus días y los deja
 * encendidos, y la hoja se pasa: debajo está «Ango», que vuela a su sitio en la cabecera. Un toque la salta.
 */
@Composable
fun AngoIntroOverlay(onDone: () -> Unit) {
    val star = remember { Animatable(0f) }
    val trace = remember { Animatable(0f) }
    val fill = remember { Animatable(0f) }
    val hop = remember { Animatable(0f) }
    val turn = remember { Animatable(0f) }
    val sheet = remember { Animatable(1f) }
    val fly = remember { Animatable(0f) }
    val veil = remember { Animatable(1f) }
    var finished by remember { mutableStateOf(false) }
    val month = remember { MonthGrid(LocalDate.now()) }
    fun finish() {
        if (finished) return
        finished = true
        AngoIntro.running = false
        onDone()
    }

    // Si se corta a medias (se recrea la app, se cierra), el nombre de la cabecera vuelve igualmente.
    DisposableEffect(Unit) {
        AngoIntro.running = true
        onDispose { AngoIntro.running = false }
    }
    LaunchedEffect(Unit) {
        delay(120)
        launch { star.animateTo(1f, spring(dampingRatio = 0.5f, stiffness = 400f)) }
        // La estrella dibuja el contorno de la agenda…
        trace.animateTo(1f, tween(820, delayMillis = 80, easing = CubicBezierEasing(0.45f, 0f, 0.3f, 1f)))
        // …la hoja se rellena con sus días…
        launch { fill.animateTo(1f, tween(420, easing = FastOutSlowInEasing)) }
        delay(120)
        // …y va saltando de semana en semana.
        for (k in 1..month.stops.size) hop.animateTo(k.toFloat(), tween(250, easing = LinearEasing))
        delay(60)
        // Se pasa la hoja y debajo está el nombre.
        turn.animateTo(1f, tween(620, easing = CubicBezierEasing(0.4f, 0f, 0.25f, 1f)))
        delay(260)
        // La agenda se va y el nombre vuela a la cabecera mientras se descubre la app.
        launch { sheet.animateTo(0f, tween(320)) }
        launch { star.animateTo(0f, tween(320)) }
        launch { veil.animateTo(0f, tween(480, delayMillis = 260)) }
        fly.animateTo(1f, tween(780, easing = CubicBezierEasing(0.5f, 0f, 0.2f, 1f)))
        finish()
    }

    val cs = MaterialTheme.colorScheme
    val card = Nx.Card
    val rim = Nx.Ink.copy(alpha = 0.16f)
    val accent = cs.primary
    val accentEnd = lerp(cs.primary, cs.tertiary, 0.5f)
    val big = MaterialTheme.typography.displaySmall.let { it.copy(fontSize = it.fontSize * 1.9f, lineHeight = it.lineHeight * 1.9f, letterSpacing = it.letterSpacing * 1.9f) }
    var me by remember { mutableStateOf<Rect?>(null) }
    // Todo el texto de la hoja, medido una sola vez.
    val measurer = rememberTextMeasurer()
    val type = MaterialTheme.typography
    val labels = remember(type) { (1..month.length).map { measurer.measure("$it", type.labelMedium) } }
    val letters = remember(type) { listOf("L", "M", "X", "J", "V", "S", "D").map { measurer.measure(it, type.labelSmall) } }
    val title = remember(type) { measurer.measure(month.name, type.titleMedium) }

    Box(
        Modifier.fillMaxSize()
            .graphicsLayer { alpha = veil.value }
            .background(Nx.Bg)
            .pointerInput(Unit) { detectTapGestures { finish() } },
    )
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        // La hoja de debajo: sube un poco para que el nombre quede centrado bajo la banda.
        Canvas(Modifier.offset(y = -Band / 2).size(SheetW, SheetH).graphicsLayer { alpha = sheet.value }) {
            page(fill.value, card, rim, accent, accentEnd)
        }
        Wordmark(
            big,
            Modifier
                .onPlaced { if (me == null) me = it.boundsInRoot() }
                .graphicsLayer {
                    val t = AngoIntro.target
                    val m = me
                    val f = fly.value
                    // Aparece al levantarse la hoja, con un pequeño impulso hacia arriba.
                    val seen = ((turn.value - 0.12f) / 0.4f).coerceIn(0f, 1f)
                    alpha = seen
                    transformOrigin = TransformOrigin(0f, 0f)
                    if (t != null && m != null && m.height > 0f) {
                        val s = 1f + (t.height / m.height - 1f) * f
                        scaleX = s; scaleY = s
                        translationX = (t.left - m.left) * f
                        translationY = (t.top - m.top) * f + (1f - seen) * 14.dp.toPx()
                    } else alpha = seen * (1f - f)
                },
        )
        // La hoja de arriba, con los días: gira por las anillas como la de un calendario de pared.
        Canvas(
            Modifier.offset(y = -Band / 2).size(SheetW, SheetH).graphicsLayer {
                val a = turn.value * 170f
                transformOrigin = TransformOrigin(0.5f, 0.04f)
                cameraDistance = 14f * density
                rotationX = a
                alpha = if (turn.value > 0.55f) ((1f - turn.value) / 0.45f).coerceIn(0f, 1f) else 1f
            },
        ) {
            page(fill.value, card, rim, accent, accentEnd)
            // Por detrás la hoja está en blanco.
            if (turn.value * 170f < 90f) days(
                month, labels, letters, title, fill.value, hop.value,
                rim, cs.onSurfaceVariant, accent, accentEnd, cs.onPrimary,
            )
        }
        // El trazo a mano, las anillas y la estrella, siempre encima.
        Canvas(Modifier.fillMaxSize()) {
            val w = SheetW.toPx(); val h = SheetH.toPx()
            val origin = Offset(center.x - w / 2, center.y - h / 2 - Band.toPx() / 2)
            val outline = outline(origin, w, h)
            val pm = PathMeasure().apply { setPath(outline, false) }
            val t = trace.value
            if (t > 0f && fill.value < 1f) {
                val seg = Path()
                pm.getSegment(0f, pm.length * t, seg, true)
                drawPath(seg, accent.copy(alpha = 1f - fill.value), style = Stroke(3.dp.toPx(), cap = StrokeCap.Round))
            }
            rings(origin, fill.value, sheet.value, accentEnd, cs.onPrimary)

            // Dónde está la estrella: en la punta del trazo, saltando entre días o, al pasar la hoja, junto al nombre.
            val spots = month.stops.map { origin + month.cell(it, w, Band.toPx(), h).center }
            val end = pm.getPosition(pm.length)
            val rest = Offset(center.x + 92.dp.toPx(), center.y - 34.dp.toPx())
            val at = when {
                turn.value > 0f -> arc(spots.last(), rest, turn.value, 40.dp.toPx())
                hop.value > 0f -> {
                    val k = hop.value.toInt().coerceAtMost(month.stops.size - 1)
                    arc(if (k == 0) end else spots[k - 1], spots[k], hop.value - k, 34.dp.toPx())
                }
                else -> pm.getPosition(pm.length * t)
            }
            if (star.value > 0.01f) {
                val spin = t * 200f + hop.value * 90f + turn.value * 180f
                val r = (17.dp.toPx() + 3.dp.toPx() * sin(turn.value * PI).toFloat()) * star.value
                drawCircle(Brush.radialGradient(listOf(accent.copy(alpha = 0.45f * star.value.coerceIn(0f, 1f)), Color.Transparent), at, r * 2.1f), r * 2.1f, at)
                rotate(spin, at) { drawPath(sparklePath(at.x, at.y, r), Brush.linearGradient(listOf(accent, accentEnd), at - Offset(r, r), at + Offset(r, r))) }
            }
        }
    }
}

/** Salto en arco de [a] a [b] que sube [lift] a mitad de camino. */
private fun arc(a: Offset, b: Offset, p: Float, lift: Float): Offset {
    val k = p.coerceIn(0f, 1f)
    return a + (b - a) * k - Offset(0f, 4 * lift * k * (1 - k))
}

/** El contorno de la agenda, empezando por arriba a la izquierda. */
private fun DrawScope.outline(o: Offset, w: Float, h: Float) = Path().apply {
    val r = Corner.toPx()
    addRoundRect(RoundRect(o.x, o.y, o.x + w, o.y + h, CornerRadius(r)))
}

/** La hoja: tarjeta con la banda del mes en el color del tema. */
private fun DrawScope.page(p: Float, card: Color, rim: Color, accent: Color, accentEnd: Color) {
    if (p <= 0f) return
    val r = CornerRadius(Corner.toPx())
    drawRoundRect(card, cornerRadius = r, alpha = p)
    val band = Path().apply {
        addRoundRect(RoundRect(0f, 0f, size.width, Band.toPx(), topLeftCornerRadius = r, topRightCornerRadius = r))
    }
    drawPath(band, Brush.horizontalGradient(listOf(accent, accentEnd)), alpha = p)
    drawRoundRect(rim, cornerRadius = r, style = Stroke(1.dp.toPx()), alpha = p)
}

/**
 * Los recuadros del mes con sus números: las líneas se trazan de arriba abajo, los números van saliendo
 * y el recuadro donde se posa la estrella se enciende con su check.
 */
private fun DrawScope.days(
    m: MonthGrid, labels: List<TextLayoutResult>, letters: List<TextLayoutResult>, title: TextLayoutResult,
    p: Float, hop: Float, line: Color, ink: Color, accent: Color, accentEnd: Color, onAccent: Color,
) {
    val top = Band.toPx()
    // La banda: el nombre del mes y las iniciales de los días.
    drawText(title, onAccent.copy(alpha = p), Offset((size.width - title.size.width) / 2, 13.dp.toPx()))
    val cw = size.width / 7
    letters.forEachIndexed { i, l -> drawText(l, onAccent.copy(alpha = 0.75f * p), Offset(cw * i + (cw - l.size.width) / 2, top - l.size.height - 4.dp.toPx())) }

    val page = Path().apply { addRoundRect(RoundRect(0f, 0f, size.width, size.height, CornerRadius(Corner.toPx()))) }
    clipPath(page) {
        val ch = (size.height - top) / m.rows
        val stroke = 1.dp.toPx()
        for (r in 1 until m.rows) drawLine(line, Offset(0f, top + r * ch), Offset(size.width * p, top + r * ch), stroke)
        for (c in 1 until 7) drawLine(line, Offset(c * cw, top), Offset(c * cw, top + (size.height - top) * p), stroke)

        for (d in 1..m.length) {
            val cell = m.cell(d, size.width, top, size.height)
            val born = (p * 2f - (cell.top - top) / size.height - cell.left / size.width * 0.5f).coerceIn(0f, 1f)
            val k = m.stops.indexOf(d)
            val lit = k >= 0 && hop >= k + 1f
            if (lit) {
                val box = cell.deflate(3.dp.toPx())
                val r = CornerRadius(9.dp.toPx())
                drawRoundRect(Brush.linearGradient(listOf(accent, accentEnd), box.topLeft, box.bottomRight), box.topLeft, box.size, r)
                // Una onda que se abre al aterrizar.
                val wave = ((hop - (k + 1)) * 1.6f).coerceIn(0f, 1f)
                if (wave > 0f && wave < 1f) {
                    val out = box.inflate(9.dp.toPx() * wave)
                    drawRoundRect(accent.copy(alpha = 0.55f * (1f - wave)), out.topLeft, out.size, r, style = Stroke(2.dp.toPx()))
                }
                val c = box.center; val s = 7.dp.toPx()
                val check = Path().apply { moveTo(c.x - s, c.y); lineTo(c.x - s * 0.25f, c.y + s * 0.7f); lineTo(c.x + s, c.y - s * 0.65f) }
                drawPath(check, onAccent, style = Stroke(2.4.dp.toPx(), cap = StrokeCap.Round))
            } else {
                val l = labels[d - 1]
                drawText(l, ink.copy(alpha = ink.alpha * born), cell.center - Offset(l.size.width / 2f, l.size.height / 2f))
            }
        }
    }
}

/** Las dos anillas de arriba, que caen con un rebote. */
private fun DrawScope.rings(o: Offset, p: Float, alpha: Float, color: Color, shine: Color) {
    if (p <= 0f || alpha <= 0f) return
    val w = SheetW.toPx()
    val rw = 9.dp.toPx(); val rh = 26.dp.toPx()
    for (f in listOf(0.28f, 0.72f)) {
        val top = Offset(o.x + w * f - rw / 2, o.y - rh * 0.5f - (1f - p) * 26.dp.toPx())
        drawRoundRect(color, top, Size(rw, rh), CornerRadius(rw / 2), alpha = p * alpha)
        drawRoundRect(shine.copy(alpha = 0.35f), top + Offset(rw * 0.22f, rh * 0.16f), Size(rw * 0.24f, rh * 0.5f), CornerRadius(rw / 4), alpha = p * alpha)
    }
}
