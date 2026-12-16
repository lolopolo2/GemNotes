package com.appnotis.agenda.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.appnotis.agenda.ui.theme.Nx
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.cos
import kotlin.math.sin

/** La animación del título sale una vez por cada arranque de la app (no al cambiar de pestaña). */
private object TitlePlayed { var done = false }

/** Ángulo (grados, 0 = las 3 en punto, positivo en sentido horario) donde empieza el trazo de la G. */
private const val G_START = -38f

/**
 * «GemNotes» con su entrada: una estrella brillante recorre la G y la va dibujando (se descubre la
 * letra de la propia fuente siguiendo el trazo, así la forma es exacta), la G queda iluminada y de
 * ella sale el resto del nombre.
 */
@Composable
fun GemNotesTitle(modifier: Modifier = Modifier) {
    val play = remember { !TitlePlayed.done }
    val draw = remember { Animatable(if (play) 0f else 1f) }    // cuánto de la G está dibujado
    val reveal = remember { Animatable(if (play) 0f else 1f) }  // cuánto ha salido «emNotes»
    val star = remember { Animatable(if (play) 1f else 0f) }    // brillo de la estrella
    val glow = remember { Animatable(if (play) 1f else 0.35f) } // halo de la G
    LaunchedEffect(Unit) {
        if (!play) return@LaunchedEffect
        TitlePlayed.done = true
        delay(180)
        launch {
            delay(900) // el nombre empieza a salir cuando la estrella cierra la G
            reveal.animateTo(1f, spring(dampingRatio = 0.82f, stiffness = 170f))
        }
        draw.animateTo(1f, tween(1150, easing = CubicBezierEasing(0.4f, 0f, 0.2f, 1f)))
        launch { star.animateTo(0f, tween(450)) }
        glow.animateTo(0.35f, tween(1400))
    }

    val style = MaterialTheme.typography.displaySmall
    val colors = listOf(Color(0xFF4F8DF5), Color(0xFF9B72F2), Color(0xFFD96570))
    val fontPx = with(LocalDensity.current) { style.fontSize.toPx() }
    var baseline by remember { mutableFloatStateOf(0f) }

    Row(modifier.semantics(mergeDescendants = true) { heading(); contentDescription = "GemNotes" }) {
        Text(
            "G",
            style = style.copy(
                brush = Brush.linearGradient(colors),
                shadow = Shadow(colors[1].copy(alpha = 0.9f * glow.value), blurRadius = 26f * glow.value + 4f),
            ),
            onTextLayout = { baseline = it.firstBaseline },
            modifier = Modifier
                .clearAndSetSemantics { }
                .drawWithContent {
                    // Centro y radio aproximados de la G (mitad de la altura de las mayúsculas).
                    val r = fontPx * 0.36f
                    val c = Offset(size.width / 2f, (if (baseline > 0f) baseline else size.height * 0.75f) - r)
                    val p = draw.value
                    if (p >= 1f) drawContent() else {
                        // Se descubre la letra con un «quesito» que gira en sentido antihorario desde arriba a la derecha.
                        val big = r * 3f
                        val pie = Path().apply {
                            moveTo(c.x, c.y)
                            arcTo(Rect(c.x - big, c.y - big, c.x + big, c.y + big), G_START, -360f * p, forceMoveTo = false)
                            close()
                        }
                        clipPath(pie) { this@drawWithContent.drawContent() }
                    }
                    // La estrella, en la punta del trazo, con su halo.
                    val a = star.value
                    if (a > 0f) {
                        val ang = Math.toRadians((G_START - 360f * p).toDouble())
                        val tip = Offset(c.x + r * 1.02f * cos(ang).toFloat(), c.y + r * 1.02f * sin(ang).toFloat())
                        drawCircle(
                            Brush.radialGradient(listOf(colors[1].copy(alpha = 0.55f * a), Color.Transparent), tip, r * 0.9f),
                            radius = r * 0.9f, center = tip,
                        )
                        drawPath(starPath(tip, r * 0.42f), Color.White.copy(alpha = a))
                    }
                },
        )
        // «emNotes» sale de detrás de la G.
        Box(Modifier.clipToBounds()) {
            Text(
                "emNotes",
                style = style,
                color = Nx.Text,
                modifier = Modifier
                    .clearAndSetSemantics { }
                    .graphicsLayer {
                        translationX = -(1f - reveal.value) * size.width * 0.9f
                        alpha = reveal.value.coerceIn(0f, 1f)
                    },
            )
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
