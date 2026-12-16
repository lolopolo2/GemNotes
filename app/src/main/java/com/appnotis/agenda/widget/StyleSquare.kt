package com.appnotis.agenda.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.ColorFilter
import androidx.glance.GlanceModifier
import androidx.glance.LocalSize
import androidx.glance.appwidget.AndroidRemoteViews
import android.widget.RemoteViews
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
    val tab = if (m.mode == WidgetModel.Mode.MORNING) MainActivity.TAB_NIGHT else null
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
                WidgetModel.Mode.ALERT -> SAlert(ctx, m)
                WidgetModel.Mode.MORNING -> SMorning(ctx, m)
                WidgetModel.Mode.NEXT -> if (m.focus != null) SNext(ctx, m, expressive) else SClosed(m)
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
private fun ColumnScope.SNext(ctx: Context, m: WidgetModel, expressive: Boolean) {
    val c = GlanceTheme.colors
    val f = m.focus ?: return
    val tag = when {
        f.overdue -> "Se te pasó"
        f.isEvent -> "Calendario"
        m.level == WidgetModel.Level.SOON -> "Ahora"
        else -> "Lo siguiente"
    }
    // Arriba la etiqueta sola (a todo lo ancho, para que no se corte); debajo la hora grande y, a su
    // derecha, el botón de hecho (o el icono del calendario). En un 2×2 estrecho (Pixel con la pantalla
    // ampliada) la hora baja un poco de tamaño para caber junto al botón.
    val narrow = LocalSize.current.width < 175.dp
    SLabel(tag, strong = f.overdue)
    Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(
            f.time ?: if (f.isToday) "Hoy" else "Pronto", maxLines = 1,
            style = TextStyle(color = c.onSurface, fontSize = if (narrow) 28.sp else 32.sp, fontWeight = FontWeight.Bold),
            modifier = GlanceModifier.defaultWeight(),
        )
        if (f.isEvent) SEventBadge(ctx, f) else SDone(f.id, expressive, if (narrow) 38.dp else 42.dp)
    }
    Spacer(GlanceModifier.defaultWeight())
    Text(f.title, maxLines = 2, style = TextStyle(color = c.onSurface, fontSize = 16.sp, fontWeight = FontWeight.Medium))
    val sub = listOfNotNull(f.relative?.takeIf { !f.overdue }, f.location).joinToString(" · ")
        .ifEmpty { if (m.total > 0) m.progressLabel() else "" }
    // La línea de abajo se alterna (con un fundido) con lo que viene después, si lo hay hoy.
    val after = m.next.firstOrNull { it.isToday }?.let { n -> "Después · " + listOfNotNull(n.time, n.title).joinToString(" ") }
    val lines = listOf(sub, after.orEmpty()).filter { it.isNotEmpty() }
    if (lines.isNotEmpty()) {
        Spacer(GlanceModifier.height(2.dp))
        if (lines.size > 1) SFlip(ctx, lines, big = false, GlanceModifier.fillMaxWidth()) else SSub(lines.first())
    }
}

/**
 * Texto que va rotando con un fundido dentro del 2×2. Glance no sabe animar, así que es un
 * ViewFlipper normal (RemoteViews) metido en el widget: lo anima el launcher, sin gastar batería.
 */
@Composable
private fun SFlip(ctx: Context, lines: List<String>, big: Boolean, modifier: GlanceModifier) {
    val root = RemoteViews(ctx.packageName, R.layout.widget_square_flip)
    root.removeAllViews(R.id.sq_flipper)
    lines.forEach { t ->
        root.addView(
            R.id.sq_flipper,
            RemoteViews(ctx.packageName, if (big) R.layout.widget_square_line else R.layout.widget_square_sub).apply {
                setTextViewText(R.id.sq_line, t)
                if (big) setTextViewTextSize(R.id.sq_line, android.util.TypedValue.COMPLEX_UNIT_SP, if (t.length > 40) 15f else 17f)
            },
        )
    }
    AndroidRemoteViews(root, modifier)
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
private fun SEventBadge(ctx: Context, f: WidgetModel.Item) {
    val c = GlanceTheme.colors
    Box(
        GlanceModifier.size(TOUCH).clickable(openItem(ctx, f)).semantics { contentDescription = "Abrir en el calendario" },
        contentAlignment = Alignment.Center,
    ) {
        Box(GlanceModifier.size(40.dp).background(c.secondaryContainer).cornerRadius(14.dp), contentAlignment = Alignment.Center) {
            Image(ImageProvider(R.drawable.ic_w_event), null, GlanceModifier.size(20.dp), colorFilter = ColorFilter.tint(c.onSecondaryContainer))
        }
    }
}

/** Aviso importante: qué es, lo que se lee en grande y un botón (Apagar, Llamar, Ver, Ahorro). */
@Composable
private fun ColumnScope.SAlert(ctx: Context, m: WidgetModel) {
    val c = GlanceTheme.colors
    val a = m.alerts.firstOrNull() ?: return
    val strong = a.kind != Signals.Alert.Kind.BANK
    Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Image(ImageProvider(a.icon()), null, GlanceModifier.size(18.dp), colorFilter = ColorFilter.tint(if (strong) c.error else c.primary))
        Spacer(GlanceModifier.width(7.dp))
        Text(
            a.label,
            maxLines = 1, style = TextStyle(color = if (strong) c.error else c.primary, fontSize = 13.sp, fontWeight = FontWeight.Bold),
            modifier = GlanceModifier.defaultWeight(),
        )
        // Si hay más avisos, un «+N» pequeño arriba a la derecha (una línea aparte no cabe en el Pixel).
        if (m.alerts.size > 1) {
            Box(GlanceModifier.background(c.secondaryContainer).cornerRadius(9.dp).padding(horizontal = 7.dp, vertical = 2.dp)) {
                Text("+${m.alerts.size - 1}", maxLines = 1, style = TextStyle(color = c.onSecondaryContainer, fontSize = 12.sp, fontWeight = FontWeight.Bold))
            }
        }
    }
    Spacer(GlanceModifier.height(6.dp))
    // En un 2×2 estrecho (Pixel) el titular va a dos líneas como mucho, para que el botón quepa entero.
    val size = when { a.title.length > 24 -> 16.sp; a.title.length > 14 -> 18.sp; else -> 20.sp }
    Text(a.title, maxLines = 2, style = TextStyle(color = c.onSurface, fontSize = size, fontWeight = FontWeight.Bold))
    val live = a.kind == Signals.Alert.Kind.TORCH || a.kind == Signals.Alert.Kind.BATTERY
    // La linterna no necesita explicación: el botón ya dice «Apagar».
    if (a.kind != Signals.Alert.Kind.TORCH) {
        listOfNotNull(a.detail, if (live) null else a.agoLabel()).joinToString(" · ").takeIf { it.isNotEmpty() }?.let { SSub(it) }
    }
    Spacer(GlanceModifier.defaultWeight())
    SButton(a.actionLabel(), alertAction(ctx, a), a.icon())
}

@Composable
private fun ColumnScope.SMorning(ctx: Context, m: WidgetModel) {
    val c = GlanceTheme.colors
    val d = m.digest
    SLabel(listOfNotNull("Mientras dormías", m.slept).joinToString(" · "))
    Spacer(GlanceModifier.height(8.dp))
    // El titular y luego cada punto importante de la noche, pasando solos con un fundido.
    val head = d?.headline ?: m.morning.firstOrNull()?.text ?: "Noche tranquila"
    val lines = listOf(head) + (d?.points.orEmpty().take(3).map { "${it.app}: ${it.text}" })
    if (lines.size > 1) {
        SFlip(ctx, lines, big = true, GlanceModifier.fillMaxWidth().defaultWeight())
    } else {
        Text(head, maxLines = 3, style = TextStyle(color = c.onSurface, fontSize = 18.sp, fontWeight = FontWeight.Bold))
        Spacer(GlanceModifier.defaultWeight())
    }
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
