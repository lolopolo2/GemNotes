package com.appnotis.agenda.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalSize
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextAlign
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.appnotis.agenda.AppNotisApp
import com.appnotis.agenda.MainActivity
import com.appnotis.agenda.R
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * Widget 2×2 «Progreso» (docs/widget/README.md): anillo ondulado con lo hecho hoy y, debajo,
 * lo siguiente. Mismo estilo (Refinado/Expressive) que el widget grande.
 *
 * Glance no dibuja curvas: el anillo se genera como imagen blanca y se tiñe con el color del
 * sistema, así sigue al tema claro/oscuro sin regenerarla.
 */
class ProgressWidget : GlanceAppWidget() {

    override val sizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        provideContent {
            val state by AppNotisApp.store.state.collectAsState()
            val model = remember(state) { WidgetModel.from(state) }
            GlanceTheme {
                ProgressContent(context, model, state.settings.widgetStyle == GemWidget.STYLE_EXPRESSIVE)
            }
        }
    }
}

class ProgressWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = ProgressWidget()
}

private val Glass = ColorProvider(R.color.widget_glass)

@Composable
private fun ProgressContent(ctx: Context, m: WidgetModel, expressive: Boolean) {
    val c = GlanceTheme.colors
    val size = LocalSize.current
    val ring = (min(size.width.value, size.height.value) - 46f).coerceIn(80f, 150f).dp
    val fraction = if (m.total > 0) m.done.toFloat() / m.total else 0f

    Column(
        GlanceModifier
            .fillMaxSize()
            .background(if (expressive) c.widgetBackground else Glass)
            .cornerRadius(android.R.dimen.system_app_widget_background_radius)
            .padding(10.dp)
            .clickable(openApp(ctx, MainActivity.TAB_TODAY)),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(GlanceModifier.size(ring), contentAlignment = Alignment.Center) {
            // Pista (todo el anillo, tenue) y progreso encima, ambos teñidos de primary.
            Image(
                ImageProvider(Ring.bitmap(1f, track = true)), null, GlanceModifier.size(ring),
                colorFilter = ColorFilter.tint(c.primary),
            )
            if (fraction > 0f) Image(
                ImageProvider(Ring.bitmap(fraction, track = false)), "${m.done} de ${m.total} hechas", GlanceModifier.size(ring),
                colorFilter = ColorFilter.tint(c.primary),
            )
            val label = if (m.total > 0) "${m.done}/${m.total}" else "0"
            if (expressive) {
                val cookie = ring * 0.56f
                Box(GlanceModifier.size(cookie), contentAlignment = Alignment.Center) {
                    Image(ImageProvider(R.drawable.shape_cookie9), null, GlanceModifier.size(cookie), colorFilter = ColorFilter.tint(c.primaryContainer))
                    Text(label, style = TextStyle(color = c.onPrimaryContainer, fontSize = 22.sp, fontWeight = FontWeight.Bold))
                }
            } else {
                Text(label, style = TextStyle(color = c.onSurface, fontSize = 26.sp, fontWeight = FontWeight.Bold))
            }
        }
        Spacer(GlanceModifier.height(6.dp))
        Text(
            m.progressFooter(), maxLines = 1,
            style = TextStyle(color = c.onSurfaceVariant, fontSize = 12.sp, fontWeight = FontWeight.Medium, textAlign = TextAlign.Center),
        )
    }
}

/** "Siguiente · 17:30", "Día completo" o "Nada para hoy". */
private fun WidgetModel.progressFooter(): String {
    val f = focus
    return when {
        allDoneToday -> "Día completo"
        f != null && f.isToday && f.time != null -> "Siguiente · ${f.time}"
        f != null && f.isToday -> f.title
        total == 0 -> "Nada para hoy"
        else -> "Sin hora fija"
    }
}

/** Anillo ondulado de 14 lóbulos: r = 40 + 2,2·sen(14t) sobre un lienzo de 100. */
private object Ring {
    private const val PX = 300
    private const val LOBES = 14
    private val cache = HashMap<Int, Bitmap>()

    fun bitmap(fraction: Float, track: Boolean): Bitmap {
        val key = if (track) -1 else (fraction * 1000).toInt()
        return cache.getOrPut(key) { draw(fraction, track) }
    }

    private fun draw(fraction: Float, track: Boolean): Bitmap {
        val bmp = Bitmap.createBitmap(PX, PX, Bitmap.Config.ARGB_8888)
        val s = PX / 100f
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            strokeWidth = (if (track) 5f else 6.5f) * s
            color = android.graphics.Color.WHITE
            alpha = if (track) 56 else 255 // pista al ~22 %
        }
        val steps = 720
        val end = (steps * fraction.coerceIn(0f, 1f)).toInt().coerceAtLeast(1)
        val path = Path()
        for (i in 0..end) {
            val t = 2 * PI * i / steps
            val r = 40 + 2.2 * sin(LOBES * t)
            // Empieza arriba y va en el sentido de las agujas del reloj.
            val x = (50 + r * sin(t)).toFloat() * s
            val y = (50 - r * cos(t)).toFloat() * s
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        if (track || fraction >= 1f) path.close()
        Canvas(bmp).drawPath(path, paint)
        return bmp
    }
}
