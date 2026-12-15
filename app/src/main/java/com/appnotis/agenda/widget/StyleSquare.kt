package com.appnotis.agenda.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.ColorFilter
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.action.Action
import androidx.glance.action.clickable
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.cornerRadius
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.ColumnScope
import androidx.glance.layout.ContentScale
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.semantics.contentDescription
import androidx.glance.semantics.semantics
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.appnotis.agenda.MainActivity
import com.appnotis.agenda.R

/*
 * Widget en 2×2: una tarjeta cuadrada con lo importante en grande, para tenerlo al lado del de
 * Progreso. Usa el mismo fondo que el estilo elegido (cristal en Refinado, tonal en Expressive).
 */

private val SGlass = ColorProvider(R.color.widget_glass)

@Composable
fun SquareContent(ctx: Context, m: WidgetModel, expressive: Boolean) {
    val c = GlanceTheme.colors
    val tab = when (m.mode) {
        WidgetModel.Mode.MORNING -> MainActivity.TAB_NIGHT
        WidgetModel.Mode.MENTION -> MainActivity.TAB_SUGGESTIONS
        else -> null
    }
    Box(
        GlanceModifier
            .fillMaxSize()
            .background(if (expressive) c.widgetBackground else SGlass)
            .cornerRadius(android.R.dimen.system_app_widget_background_radius)
            .clickable(openApp(ctx, tab)),
    ) {
        if (!expressive) Image(
            ImageProvider(R.drawable.widget_blob), contentDescription = null,
            modifier = GlanceModifier.fillMaxSize(), contentScale = ContentScale.FillBounds,
            colorFilter = ColorFilter.tint(c.primary),
        )
        Column(GlanceModifier.fillMaxSize().padding(16.dp)) {
            when (m.mode) {
                WidgetModel.Mode.CODE -> SCode(m)
                WidgetModel.Mode.MENTION -> SMention(ctx, m)
                WidgetModel.Mode.MORNING -> SMorning(m)
                WidgetModel.Mode.NEXT -> if (m.focus != null) SNext(m, expressive) else SClosed(m)
                WidgetModel.Mode.CLOSED -> SClosed(m)
            }
        }
    }
}

/** Punto de color y etiqueta pequeña ("Lo siguiente"). */
@Composable
private fun SLabel(text: String, strong: Boolean = false) {
    val c = GlanceTheme.colors
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(GlanceModifier.size(7.dp).background(if (strong) c.error else c.primary).cornerRadius(4.dp)) {}
        Spacer(GlanceModifier.width(7.dp))
        Text(text, maxLines = 1, style = TextStyle(color = if (strong) c.error else c.primary, fontSize = 13.sp, fontWeight = FontWeight.Bold))
    }
}

@Composable
private fun SSub(text: String, lines: Int = 1) = Text(
    text, maxLines = lines,
    style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 12.sp),
)

/** Botón de hecho: círculo (Refinado) o galleta (Expressive), con zona táctil de 48 dp. */
@Composable
private fun SDone(id: String, expressive: Boolean, size: Dp = 42.dp) {
    val c = GlanceTheme.colors
    Box(
        GlanceModifier.size(TOUCH).clickable(doneAction(id)).semantics { contentDescription = "Marcar como hecha" },
        contentAlignment = Alignment.Center,
    ) {
        if (expressive) {
            Box(GlanceModifier.size(size), contentAlignment = Alignment.Center) {
                Image(ImageProvider(R.drawable.shape_cookie9), null, GlanceModifier.size(size), colorFilter = ColorFilter.tint(c.primary))
                Image(ImageProvider(R.drawable.ic_widget_check), null, GlanceModifier.size(size * 0.44f), colorFilter = ColorFilter.tint(c.onPrimary))
            }
        } else {
            Box(GlanceModifier.size(size).background(c.primary).cornerRadius(size / 2), contentAlignment = Alignment.Center) {
                Image(ImageProvider(R.drawable.ic_widget_check), null, GlanceModifier.size(size * 0.45f), colorFilter = ColorFilter.tint(c.onPrimary))
            }
        }
    }
}

/** Píldora de ancho completo (Copiar, Guardar plan…). */
@Composable
private fun SButton(label: String, action: Action, icon: Int? = null) {
    val c = GlanceTheme.colors
    Row(
        GlanceModifier.fillMaxWidth().height(44.dp).background(c.primary).cornerRadius(22.dp).clickable(action),
        verticalAlignment = Alignment.CenterVertically, horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (icon != null) {
            Image(ImageProvider(icon), null, GlanceModifier.size(16.dp), colorFilter = ColorFilter.tint(c.onPrimary))
            Spacer(GlanceModifier.width(6.dp))
        }
        Text(label, maxLines = 1, style = TextStyle(color = c.onPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold))
    }
}

@Composable
private fun ColumnScope.SNext(m: WidgetModel, expressive: Boolean) {
    val c = GlanceTheme.colors
    val f = m.focus ?: return
    val tag = when {
        f.overdue -> "Se te pasó"
        m.level == WidgetModel.Level.SOON -> "Ahora"
        else -> "Lo siguiente"
    }
    // Arriba: etiqueta y hora grande; a la derecha, el botón de hecho.
    Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
        Column(GlanceModifier.defaultWeight()) {
            SLabel(tag, strong = f.overdue)
            Spacer(GlanceModifier.height(4.dp))
            Text(
                f.time ?: if (f.isToday) "Hoy" else "Pronto", maxLines = 1,
                style = TextStyle(color = c.onSurface, fontSize = 32.sp, fontWeight = FontWeight.Bold),
            )
        }
        SDone(f.id, expressive)
    }
    Spacer(GlanceModifier.defaultWeight())
    Text(f.title, maxLines = 2, style = TextStyle(color = c.onSurface, fontSize = 16.sp, fontWeight = FontWeight.Medium))
    val sub = listOfNotNull(f.relative?.takeIf { !f.overdue }, f.location).joinToString(" · ")
        .ifEmpty { if (m.total > 0) m.progressLabel() else "" }
    if (sub.isNotEmpty()) {
        Spacer(GlanceModifier.height(2.dp))
        SSub(sub)
    }
}

@Composable
private fun ColumnScope.SCode(m: WidgetModel) {
    val c = GlanceTheme.colors
    val code = m.code ?: return
    SLabel("Código · ${code.app}", strong = true)
    Spacer(GlanceModifier.defaultWeight())
    Text(code.code, maxLines = 1, style = TextStyle(color = c.onSurface, fontSize = 30.sp, fontWeight = FontWeight.Bold))
    SSub(code.purpose)
    Spacer(GlanceModifier.height(10.dp))
    SButton("Copiar", actionRunCallback<CopyCodeAction>(), R.drawable.ic_w_copy)
}

@Composable
private fun ColumnScope.SMention(ctx: Context, m: WidgetModel) {
    val c = GlanceTheme.colors
    val x = m.mention ?: return
    SLabel(listOfNotNull(x.app, x.from).joinToString(" · "))
    Spacer(GlanceModifier.height(8.dp))
    Text(x.text, maxLines = 3, style = TextStyle(color = c.onSurface, fontSize = 15.sp, fontWeight = FontWeight.Medium))
    Spacer(GlanceModifier.defaultWeight())
    if (x.plan != null) SButton(
        "Guardar plan",
        if (x.suggestionId.isEmpty()) openApp(ctx, MainActivity.TAB_SUGGESTIONS) else acceptAction(x.suggestionId),
    ) else SSub(x.ago)
}

@Composable
private fun ColumnScope.SMorning(m: WidgetModel) {
    val c = GlanceTheme.colors
    val d = m.digest
    SLabel(listOfNotNull("Mientras dormías", m.slept).joinToString(" · "))
    Spacer(GlanceModifier.height(8.dp))
    Text(
        d?.headline ?: m.morning.firstOrNull()?.text ?: "Noche tranquila", maxLines = 3,
        style = TextStyle(color = c.onSurface, fontSize = 18.sp, fontWeight = FontWeight.Bold),
    )
    Spacer(GlanceModifier.defaultWeight())
    val foot = listOfNotNull(
        d?.total?.takeIf { it > 0 }?.let { "$it avisos" },
        if (d?.byNano == true) "Gemini Nano" else null,
    ).joinToString(" · ")
    if (foot.isNotEmpty()) Row(verticalAlignment = Alignment.CenterVertically) {
        if (d?.byNano == true) {
            Image(ImageProvider(R.drawable.ic_gem_sparkle), null, GlanceModifier.size(12.dp), colorFilter = ColorFilter.tint(c.primary))
            Spacer(GlanceModifier.width(5.dp))
        }
        SSub(foot)
    }
}

@Composable
private fun ColumnScope.SClosed(m: WidgetModel) {
    val c = GlanceTheme.colors
    SLabel(if (m.allDoneToday) "Día completo" else "Día libre")
    Spacer(GlanceModifier.height(4.dp))
    Text(
        if (m.allDoneToday) "Todo listo" else "Nada para hoy", maxLines = 2,
        style = TextStyle(color = c.onSurface, fontSize = 24.sp, fontWeight = FontWeight.Bold),
    )
    if (m.total > 0) SSub(m.progressLabel())
    Spacer(GlanceModifier.defaultWeight())
    val t = m.tomorrow.firstOrNull()
    if (t != null) {
        // Lo de mañana en una cajita suave, para que no se mezcle con el titular.
        Column(GlanceModifier.fillMaxWidth().background(c.secondaryContainer).cornerRadius(14.dp).padding(horizontal = 10.dp, vertical = 7.dp)) {
            Text(
                listOfNotNull(if (t.time != null) "Mañana" else "Sin fecha", t.time).joinToString(" · "), maxLines = 1,
                style = TextStyle(color = c.onSecondaryContainer, fontSize = 11.sp, fontWeight = FontWeight.Bold),
            )
            Text(t.title, maxLines = 1, style = TextStyle(color = c.onSecondaryContainer, fontSize = 13.sp, fontWeight = FontWeight.Medium))
        }
    } else if (m.pendingPlans > 0) {
        SSub(if (m.pendingPlans == 1) "1 plan por revisar" else "${m.pendingPlans} planes por revisar")
    }
}
