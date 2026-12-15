package com.appnotis.agenda.widget

import android.content.Context
import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalSize
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.text.TextDecoration
import com.appnotis.agenda.AppNotisApp
import com.appnotis.agenda.MainActivity
import com.appnotis.agenda.R
import com.appnotis.agenda.data.TaskOps

/**
 * Widget de la pantalla de inicio (fase 1): lo que toca ahora, lo siguiente y el progreso del día.
 * Línea del día con los colores del sistema. 4×2 por defecto.
 */
class GemWidget : GlanceAppWidget() {

    override val sizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        provideContent {
            // Se lee dentro de la composición: mientras la sesión de Glance sigue viva, cualquier
            // cambio del Store redibuja el widget al momento.
            val state by AppNotisApp.store.state.collectAsState()
            val model = remember(state) { WidgetModel.from(state) }
            GlanceTheme { Content(context, model) }
        }
    }

    companion object {
        val SMALL = DpSize(180.dp, 110.dp)
        val MEDIUM = DpSize(250.dp, 180.dp)
        val LARGE = DpSize(250.dp, 260.dp)
    }
}

class GemWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = GemWidget()
}

/** Botón "Hecho" del widget. */
class DoneAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val id = parameters[TASK_ID] ?: return
        TaskOps.setDone(context, id, true)
        // El Store avisa al widget (WidgetUpdater); aquí no hace falta nada más.
    }

    companion object {
        val TASK_ID = ActionParameters.Key<String>("taskId")
    }
}

private fun openApp(ctx: Context, tab: String? = null) = actionStartActivity(
    Intent(ctx, MainActivity::class.java)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        .apply { tab?.let { putExtra(MainActivity.EXTRA_TAB, it) } }
)

// ---------------------------------------------------------------------------------------------
// "Línea del día": fecha a la izquierda y completadas a la derecha; debajo, el día en filas
// (hora · tarea). Lo que toca ahora va resaltado en una píldora con su botón de hecho.
// Colores del sistema (Material You), igual que el resto del móvil.
// ---------------------------------------------------------------------------------------------

private const val ROW_DP = 28
private const val FOCUS_DP = 50

@Composable
private fun Content(ctx: Context, m: WidgetModel) {
    val c = GlanceTheme.colors
    val size = LocalSize.current
    // Filas que caben: alto - márgenes (28) - cabecera (28) - foco.
    val spare = ((size.height.value - 28 - 28 - FOCUS_DP) / ROW_DP).toInt().coerceAtLeast(0)
    // Antes del foco, como mucho una ya hecha (la última); sin nada pendiente, las que quepan.
    val before = when {
        m.focus == null -> m.doneToday.takeLast(spare)
        spare >= 2 -> m.doneToday.takeLast(1)
        else -> emptyList()
    }
    val after = m.next.take(spare - before.size)

    Column(
        GlanceModifier
            .fillMaxSize()
            .background(c.widgetBackground)
            .cornerRadius(android.R.dimen.system_app_widget_background_radius)
            .padding(14.dp)
            .clickable(openApp(ctx)),
    ) {
        Header(m)
        Spacer(GlanceModifier.height(6.dp))
        Column(GlanceModifier.fillMaxWidth().defaultWeight(), verticalAlignment = Alignment.CenterVertically) {
            before.forEach { Line(it) }
            val f = m.focus
            if (f == null) EmptyPill(ctx, m) else FocusPill(m, f)
            after.forEach { Line(it) }
        }
    }
}

@Composable
private fun Header(m: WidgetModel) {
    val c = GlanceTheme.colors
    Row(GlanceModifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            m.dateLabel, maxLines = 1,
            style = TextStyle(color = c.onSurface, fontSize = 14.sp, fontWeight = FontWeight.Bold),
            modifier = GlanceModifier.defaultWeight(),
        )
        if (m.total > 0) {
            Box(
                GlanceModifier
                    .background(if (m.allDoneToday) c.primary else c.secondaryContainer)
                    .cornerRadius(10.dp)
                    .padding(horizontal = 9.dp, vertical = 2.dp),
            ) {
                Text(
                    if (m.allDoneToday) "✓ ${m.total}/${m.total}" else "${m.done}/${m.total}",
                    style = TextStyle(
                        color = if (m.allDoneToday) c.onPrimary else c.onSecondaryContainer,
                        fontSize = 12.sp, fontWeight = FontWeight.Bold,
                    ),
                )
            }
        }
    }
}

/** Hora corta para la columna de la izquierda ("18:30", "Mañ." o "—"). */
private fun shortWhen(i: WidgetModel.Item): String = when {
    i.whenLabel == null -> "—"
    i.isToday -> i.whenLabel
    else -> i.whenLabel.substringBefore(" ·")
}

/** Fila normal: hecha (tachada) o pendiente. */
@Composable
private fun Line(i: WidgetModel.Item) {
    val c = GlanceTheme.colors
    val col = if (i.done) c.outline else c.onSurface
    Row(
        GlanceModifier.fillMaxWidth().height(ROW_DP.dp).padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            shortWhen(i), maxLines = 1,
            style = TextStyle(color = if (i.done) c.outline else c.onSurfaceVariant, fontSize = 13.sp),
            modifier = GlanceModifier.width(48.dp),
        )
        Text(
            i.title, maxLines = 1,
            style = TextStyle(
                color = col, fontSize = 14.sp,
                textDecoration = if (i.done) TextDecoration.LineThrough else TextDecoration.None,
            ),
            modifier = GlanceModifier.defaultWeight(),
        )
        if (i.done) Image(
            ImageProvider(R.drawable.ic_widget_check), contentDescription = null,
            modifier = GlanceModifier.size(14.dp), colorFilter = ColorFilter.tint(c.outline),
        )
    }
}

/** Lo que toca: píldora resaltada con su botón de hecho. */
@Composable
private fun FocusPill(m: WidgetModel, f: WidgetModel.Item) {
    val c = GlanceTheme.colors
    val bg = if (f.overdue) c.errorContainer else c.primaryContainer
    val fg = if (f.overdue) c.onErrorContainer else c.onPrimaryContainer
    val btn = if (f.overdue) c.error else c.primary
    val onBtn = if (f.overdue) c.onError else c.onPrimary
    Row(
        GlanceModifier.fillMaxWidth().height(FOCUS_DP.dp).padding(vertical = 3.dp)
            .background(bg).cornerRadius(22.dp).padding(start = 12.dp, end = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            if (m.level == WidgetModel.Level.SOON && f.whenLabel == null) "Ya" else shortWhen(f), maxLines = 1,
            style = TextStyle(color = fg, fontSize = 13.sp, fontWeight = FontWeight.Bold),
            modifier = GlanceModifier.width(48.dp),
        )
        Text(
            f.title, maxLines = 1,
            style = TextStyle(color = fg, fontSize = 15.sp, fontWeight = FontWeight.Bold),
            modifier = GlanceModifier.defaultWeight(),
        )
        Spacer(GlanceModifier.width(6.dp))
        Box(
            GlanceModifier.size(34.dp).background(btn).cornerRadius(13.dp)
                .clickable(actionRunCallback<DoneAction>(actionParametersOf(DoneAction.TASK_ID to f.id))),
            contentAlignment = Alignment.Center,
        ) {
            Image(
                ImageProvider(R.drawable.ic_widget_check), contentDescription = "Hecho",
                modifier = GlanceModifier.size(18.dp), colorFilter = ColorFilter.tint(onBtn),
            )
        }
    }
}

/** Nada pendiente: píldora para apuntar algo (abre la app en Hoy). */
@Composable
private fun EmptyPill(ctx: Context, m: WidgetModel) {
    val c = GlanceTheme.colors
    Row(
        GlanceModifier.fillMaxWidth().height(FOCUS_DP.dp).padding(vertical = 3.dp)
            .background(c.secondaryContainer).cornerRadius(22.dp).padding(start = 16.dp, end = 6.dp)
            .clickable(openApp(ctx, MainActivity.TAB_TODAY)),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            if (m.allDoneToday) "Todo hecho por hoy" else "Nada pendiente hoy", maxLines = 1,
            style = TextStyle(color = c.onSecondaryContainer, fontSize = 15.sp, fontWeight = FontWeight.Bold),
            modifier = GlanceModifier.defaultWeight(),
        )
        Box(
            GlanceModifier.size(34.dp).background(c.secondary).cornerRadius(13.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text("+", style = TextStyle(color = c.onSecondary, fontSize = 20.sp, fontWeight = FontWeight.Bold))
        }
    }
}
