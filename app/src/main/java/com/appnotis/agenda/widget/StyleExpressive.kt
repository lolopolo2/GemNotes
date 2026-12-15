package com.appnotis.agenda.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.ColorFilter
import androidx.glance.GlanceModifier
import androidx.glance.semantics.semantics
import androidx.glance.semantics.contentDescription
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
import androidx.glance.unit.ColorProvider
import com.appnotis.agenda.MainActivity
import com.appnotis.agenda.R

/*
 * Estilo "Material 3 Expressive" (docs/widget/README.md): fondo sólido surfaceContainer,
 * bloques de color tonal (primaryContainer, secondaryContainer…), iconos dentro de formas
 * Expressive (galleta, trébol, sol), listas segmentadas y botones grandes.
 */

@Composable
fun ExpressiveContent(ctx: Context, m: WidgetModel, compact: Boolean) {
    val c = GlanceTheme.colors
    Column(
        GlanceModifier
            .fillMaxSize()
            .background(c.widgetBackground)
            .cornerRadius(android.R.dimen.system_app_widget_background_radius)
            .padding(if (compact) 12.dp else 16.dp)
            .clickable(openApp(ctx)),
    ) {
        when (m.mode) {
            WidgetModel.Mode.CODE -> ECode(m, compact)
            WidgetModel.Mode.ALERT -> EAlert(ctx, m, compact)
            WidgetModel.Mode.MORNING -> if (m.digest != null) EDigest(ctx, m, m.digest, compact) else EMorning(m, compact)
            WidgetModel.Mode.NEXT -> if (m.focus != null) ENext(ctx, m, compact) else EClosed(ctx, m, compact)
            WidgetModel.Mode.CLOSED -> EClosed(ctx, m, compact)
        }
    }
}

/** Icono dentro de una forma Expressive, en un contenedor tonal. */
@Composable
private fun EBadge(shape: Int, icon: Int, bg: ColorProvider, fg: ColorProvider, size: Dp = 34.dp) {
    Box(GlanceModifier.size(size), contentAlignment = Alignment.Center) {
        Image(ImageProvider(shape), null, GlanceModifier.size(size), colorFilter = ColorFilter.tint(bg))
        Image(ImageProvider(icon), null, GlanceModifier.size(size * 0.5f), colorFilter = ColorFilter.tint(fg))
    }
}

@Composable
private fun EHeader(shape: Int, icon: Int, title: String, right: String?, tone: Tone = Tone.Secondary) {
    val c = GlanceTheme.colors
    val (bg, fg) = tone.colors()
    Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        EBadge(shape, icon, bg, fg)
        Spacer(GlanceModifier.width(10.dp))
        Text(
            title, maxLines = 1, modifier = GlanceModifier.defaultWeight(),
            style = TextStyle(color = c.onSurface, fontSize = 15.sp, fontWeight = FontWeight.Medium),
        )
        if (right != null) Text(right, maxLines = 1, style = TextStyle(color = c.onSurfaceVariant, fontSize = 13.sp))
    }
}

private enum class Tone { Primary, Secondary, Tertiary, Error }

@Composable
private fun Tone.colors(): Pair<ColorProvider, ColorProvider> {
    val c = GlanceTheme.colors
    return when (this) {
        Tone.Primary -> c.primaryContainer to c.onPrimaryContainer
        Tone.Secondary -> c.secondaryContainer to c.onSecondaryContainer
        Tone.Tertiary -> c.tertiaryContainer to c.onTertiaryContainer
        Tone.Error -> c.errorContainer to c.onErrorContainer
    }
}

/** Botón principal: píldora primary. */
@Composable
private fun EPrimary(label: String, action: Action, modifier: GlanceModifier = GlanceModifier, icon: Int? = null, h: Dp = 46.dp) {
    val c = GlanceTheme.colors
    Row(
        modifier.height(h).background(c.primary).cornerRadius(h / 2).padding(horizontal = 18.dp).clickable(action),
        verticalAlignment = Alignment.CenterVertically, horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (icon != null) {
            Image(ImageProvider(icon), null, GlanceModifier.size(18.dp), colorFilter = ColorFilter.tint(c.onPrimary))
            Spacer(GlanceModifier.width(8.dp))
        }
        Text(label, maxLines = 1, style = TextStyle(color = c.onPrimary, fontSize = 15.sp, fontWeight = FontWeight.Medium))
    }
}

/** Botón secundario: más cuadrado, secondaryContainer. */
@Composable
private fun ESecondary(label: String, action: Action, modifier: GlanceModifier = GlanceModifier, h: Dp = 46.dp) {
    val c = GlanceTheme.colors
    Box(
        modifier.height(h).background(c.secondaryContainer).cornerRadius(16.dp).padding(horizontal = 18.dp).clickable(action),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, maxLines = 1, style = TextStyle(color = c.onSecondaryContainer, fontSize = 15.sp, fontWeight = FontWeight.Medium))
    }
}

/** Botón de hecho con forma de galleta. */
@Composable
private fun ECookieDone(id: String, size: Dp, bg: ColorProvider, fg: ColorProvider) {
    // La zona que responde al toque mide al menos 48 dp aunque la galleta sea más pequeña.
    Box(
        GlanceModifier.size(maxOf(size, TOUCH)).clickable(doneAction(id)).semantics { contentDescription = "Marcar como hecha" },
        contentAlignment = Alignment.Center,
    ) {
        Box(GlanceModifier.size(size), contentAlignment = Alignment.Center) {
            Image(ImageProvider(R.drawable.shape_cookie9), null, GlanceModifier.size(size), colorFilter = ColorFilter.tint(bg))
            Image(ImageProvider(R.drawable.ic_widget_check), null, GlanceModifier.size(size * 0.42f), colorFilter = ColorFilter.tint(fg))
        }
    }
}

/** Chip "19:00 Inglés" en secondaryContainer. */
@Composable
private fun EChip(i: WidgetModel.Item, modifier: GlanceModifier = GlanceModifier) {
    val c = GlanceTheme.colors
    Row(
        modifier.height(38.dp).background(c.secondaryContainer).cornerRadius(16.dp).padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (i.isEvent) {
            Image(ImageProvider(R.drawable.ic_w_event), null, GlanceModifier.size(14.dp), colorFilter = ColorFilter.tint(c.onSecondaryContainer))
            Spacer(GlanceModifier.width(6.dp))
        }
        if (i.time != null) {
            Text(i.time, maxLines = 1, style = TextStyle(color = c.onSecondaryContainer, fontSize = 14.sp, fontWeight = FontWeight.Bold))
            Spacer(GlanceModifier.width(6.dp))
        }
        Text(i.title, maxLines = 1, style = TextStyle(color = c.onSecondaryContainer, fontSize = 14.sp))
    }
}

/** Fila "+15 min · +1 h · Mañana" para mover la tarea sin abrir la app. */
@Composable
private fun EPostpone(id: String) {
    val c = GlanceTheme.colors
    Row(GlanceModifier.fillMaxWidth()) {
        POSTPONE_OPTIONS.forEachIndexed { k, (label, how, spoken) ->
            if (k > 0) Spacer(GlanceModifier.width(6.dp))
            Box(
                GlanceModifier.defaultWeight().height(44.dp).background(c.secondaryContainer).cornerRadius(16.dp)
                    .clickable(postponeAction(id, how)).semantics { contentDescription = spoken },
                contentAlignment = Alignment.Center,
            ) {
                Text(label, maxLines = 1, style = TextStyle(color = c.onSecondaryContainer, fontSize = 14.sp, fontWeight = FontWeight.Medium))
            }
        }
    }
}

/**
 * Lista segmentada: cada fila es un bloque surfaceContainerHigh con 2 dp de hueco.
 * Glance solo redondea las cuatro esquinas a la vez, así que los extremos van a 16 y el centro a 6.
 */
@Composable
private fun ESegmented(rows: List<Pair<String, String>>, accent: Boolean = false) {
    val c = GlanceTheme.colors
    // Glance admite como mucho 10 hijos por columna: la lista va aparte para no comerse el pie.
    Column(GlanceModifier.fillMaxWidth()) { rows.forEachIndexed { k, (lead, text) ->
        val r = if (k == 0 || k == rows.lastIndex) 14.dp else 6.dp
        if (k > 0) Spacer(GlanceModifier.height(2.dp))
        Row(
            GlanceModifier.fillMaxWidth().height(34.dp).background(c.surfaceVariant).cornerRadius(r).padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                lead, maxLines = 1, modifier = GlanceModifier.width(if (lead.length > 2) 50.dp else 26.dp),
                style = TextStyle(color = if (accent) c.primary else c.onSurfaceVariant, fontSize = 13.sp, fontWeight = FontWeight.Bold),
            )
            Text(text, maxLines = 1, style = TextStyle(color = c.onSurface, fontSize = 14.sp))
        }
    }
    }
}

// ---------------------------------------------------------------- estados

@Composable
private fun androidx.glance.layout.ColumnScope.ENext(ctx: Context, m: WidgetModel, compact: Boolean) {
    val c = GlanceTheme.colors
    val f = m.focus ?: return
    val urgent = f.overdue
    val label = when {
        urgent -> "Se te pasó"
        f.isEvent -> "Calendario"
        m.level == WidgetModel.Level.SOON -> "Ahora"
        else -> "Lo siguiente"
    }
    EHeader(R.drawable.shape_clover4, if (f.isEvent) R.drawable.ic_w_event else R.drawable.ic_w_clock, label, m.progressLabel(), if (urgent) Tone.Error else Tone.Primary)
    Spacer(GlanceModifier.height(if (compact) 8.dp else 12.dp))
    val bg = if (urgent) c.errorContainer else c.primaryContainer
    val fg = if (urgent) c.onErrorContainer else c.onPrimaryContainer
    Row(
        GlanceModifier.fillMaxWidth().background(bg).cornerRadius(24.dp).padding(start = 16.dp, end = 10.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(GlanceModifier.defaultWeight()) {
            Text(f.title, maxLines = if (compact) 1 else 2, style = TextStyle(color = fg, fontSize = if (compact) 20.sp else 23.sp, fontWeight = FontWeight.Bold))
            val sub = listOfNotNull(f.whenLabel, f.location, f.relative).joinToString(" · ")
            if (sub.isNotEmpty()) Text(sub, maxLines = 1, style = TextStyle(color = fg, fontSize = 14.sp))
        }
        Spacer(GlanceModifier.width(8.dp))
        if (f.isEvent) {
            // Un evento del calendario no se marca como hecho: el botón lo abre en el calendario.
            Box(GlanceModifier.size(TOUCH).clickable(openItem(ctx, f)).semantics { contentDescription = "Abrir en el calendario" }, contentAlignment = Alignment.Center) {
                EBadge(R.drawable.shape_clover4, R.drawable.ic_w_event, c.primary, c.onPrimary, if (compact) 42.dp else 48.dp)
            }
        } else ECookieDone(f.id, if (compact) 46.dp else 54.dp, if (urgent) c.error else c.primary, if (urgent) c.onError else c.onPrimary)
    }
    if (!compact && m.context != null) {
        Spacer(GlanceModifier.height(8.dp))
        Row(
            GlanceModifier.fillMaxWidth().background(c.surfaceVariant).cornerRadius(20.dp).padding(horizontal = 14.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Image(ImageProvider(R.drawable.ic_sparkle), null, GlanceModifier.size(15.dp), colorFilter = ColorFilter.tint(c.primary))
            Spacer(GlanceModifier.width(8.dp))
            Text(m.context, maxLines = 2, style = TextStyle(color = c.onSurface, fontSize = 14.sp))
        }
    }
    // Si ya toca o se pasó, lo útil es poder moverla; si no, lo que viene después.
    if (!f.isEvent && (f.overdue || m.level == WidgetModel.Level.SOON)) {
        Spacer(GlanceModifier.height(6.dp))
        Spacer(GlanceModifier.defaultWeight())
        EPostpone(f.id)
        return
    }
    val after = m.next.filter { it.isToday }.take(2)
    if (after.isNotEmpty()) {
        Spacer(GlanceModifier.height(6.dp))
        Spacer(GlanceModifier.defaultWeight())
        Row(GlanceModifier.fillMaxWidth()) {
            after.forEachIndexed { k, i ->
                EChip(i, GlanceModifier.defaultWeight())
                if (k == 0 && after.size > 1) Spacer(GlanceModifier.width(6.dp))
            }
        }
    }
}

@Composable
private fun androidx.glance.layout.ColumnScope.ECode(m: WidgetModel, compact: Boolean) {
    val c = GlanceTheme.colors
    val code = m.code ?: return
    EHeader(R.drawable.shape_sun12, R.drawable.ic_w_key, "Código · ${code.app}", if (compact) code.expiryLabel().removePrefix("Caduca a las ").let { "hasta $it" } else code.agoLabel(), Tone.Tertiary)
    Spacer(GlanceModifier.height(if (compact) 6.dp else 10.dp))
    Column(
        GlanceModifier.fillMaxWidth().background(c.primaryContainer).cornerRadius(24.dp).padding(horizontal = 16.dp, vertical = if (compact) 6.dp else 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (!compact) Text(code.purpose, maxLines = 1, style = TextStyle(color = c.onPrimaryContainer, fontSize = 14.sp))
        Text(code.code, maxLines = 1, style = TextStyle(color = c.onPrimaryContainer, fontSize = if (compact) 38.sp else 44.sp, fontWeight = FontWeight.Bold))
        if (!compact) Text(code.expiryLabel(), maxLines = 1, style = TextStyle(color = c.onPrimaryContainer, fontSize = 13.sp))
    }
    Spacer(GlanceModifier.defaultWeight())
    Row(GlanceModifier.fillMaxWidth()) {
        EPrimary("Copiar", actionRunCallback<CopyCodeAction>(), GlanceModifier.defaultWeight(), R.drawable.ic_w_copy, h = if (compact) 40.dp else 46.dp)
        Spacer(GlanceModifier.width(8.dp))
        ESecondary("Ya está", actionRunCallback<ClearCodeAction>(), h = if (compact) 40.dp else 46.dp)
    }
}

@Composable
private fun androidx.glance.layout.ColumnScope.EAlert(ctx: Context, m: WidgetModel, compact: Boolean) {
    val c = GlanceTheme.colors
    val a = m.alerts.firstOrNull() ?: return
    val live = a.kind == Signals.Alert.Kind.TORCH || a.kind == Signals.Alert.Kind.BATTERY
    val tone = if (a.kind == Signals.Alert.Kind.BANK) Tone.Tertiary else Tone.Error
    val (bg, fg) = tone.colors()
    EHeader(R.drawable.shape_sun12, a.icon(), a.label, if (live) null else a.agoLabel(), tone)
    Spacer(GlanceModifier.height(if (compact) 6.dp else 10.dp))
    Column(GlanceModifier.fillMaxWidth().background(bg).cornerRadius(24.dp).padding(horizontal = 16.dp, vertical = if (compact) 8.dp else 12.dp)) {
        Text(a.title, maxLines = if (compact) 1 else 2, style = TextStyle(color = fg, fontSize = if (compact) 19.sp else 22.sp, fontWeight = FontWeight.Bold))
        a.detail?.let { Text(it, maxLines = 1, style = TextStyle(color = fg, fontSize = 14.sp)) }
    }
    if (!compact && m.alerts.size > 1) {
        Spacer(GlanceModifier.height(6.dp))
        m.alerts.drop(1).take(2).forEach { o ->
            Row(GlanceModifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                Image(ImageProvider(o.icon()), null, GlanceModifier.size(14.dp), colorFilter = ColorFilter.tint(c.onSurfaceVariant))
                Spacer(GlanceModifier.width(8.dp))
                Text("${o.label}: ${o.title}", maxLines = 1, style = TextStyle(color = c.onSurfaceVariant, fontSize = 13.sp))
            }
        }
    }
    Spacer(GlanceModifier.defaultWeight())
    Row(GlanceModifier.fillMaxWidth()) {
        EPrimary(a.actionLabel(), alertAction(ctx, a), GlanceModifier.defaultWeight(), a.icon(), h = if (compact) 40.dp else 46.dp)
        if (!live) {
            Spacer(GlanceModifier.width(8.dp))
            ESecondary("Ya está", dismissAlertAction(a), h = if (compact) 40.dp else 46.dp)
        }
    }
}

@Composable
private fun androidx.glance.layout.ColumnScope.EMorning(m: WidgetModel, compact: Boolean) {
    val c = GlanceTheme.colors
    EHeader(R.drawable.shape_sun12, R.drawable.ic_w_sun, "Buenos días", m.shortDate, Tone.Tertiary)
    Spacer(GlanceModifier.height(8.dp))
    Text("Mientras dormías", maxLines = 1, style = TextStyle(color = c.onSurface, fontSize = if (compact) 18.sp else 22.sp, fontWeight = FontWeight.Bold))
    Spacer(GlanceModifier.height(6.dp))
    ESegmented(m.morning.take(if (compact) 1 else 3).map { it.initial to it.text })
    Spacer(GlanceModifier.defaultWeight())
    Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        val first = m.firstLabel()
        Column(GlanceModifier.defaultWeight()) {
            Text("Primero", style = TextStyle(color = c.onSurfaceVariant, fontSize = 12.sp))
            Text(first ?: "Nada pendiente", maxLines = 1, style = TextStyle(color = c.onSurface, fontSize = 15.sp, fontWeight = FontWeight.Bold))
        }
        val f = m.focus
        if (f != null && f.isToday && !f.isEvent) EPrimary("Hecho", doneAction(f.id), icon = R.drawable.ic_widget_check, h = if (compact) 40.dp else 46.dp)
        else ESecondary("Vale", actionRunCallback<DismissMorningAction>(), h = if (compact) 40.dp else 46.dp)
    }
}

@Composable
private fun androidx.glance.layout.ColumnScope.EClosed(ctx: Context, m: WidgetModel, compact: Boolean) {
    val c = GlanceTheme.colors
    EHeader(
        R.drawable.shape_cookie9, R.drawable.ic_w_done_all,
        if (m.allDoneToday) "Día completo" else "Día libre",
        if (m.total > 0) "${m.done} de ${m.total}" else m.shortDate, Tone.Primary,
    )
    Spacer(GlanceModifier.height(if (compact) 6.dp else 8.dp))
    Text(
        if (m.allDoneToday) "Todo listo por hoy" else "Nada para hoy", maxLines = 1,
        style = TextStyle(color = c.onSurface, fontSize = if (compact) 18.sp else 24.sp, fontWeight = FontWeight.Bold),
    )
    val first = m.tomorrow.firstOrNull()
    if (first != null && compact && androidx.glance.LocalSize.current.height >= 168.dp) {
        // En 4×2 bajito cabe una fila con lo primero de mañana (así no queda un hueco vacío).
        Spacer(GlanceModifier.height(6.dp))
        Row(
            GlanceModifier.fillMaxWidth().height(34.dp).background(c.surfaceVariant).cornerRadius(14.dp).padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                if (first.time != null) "Mañana" else "Sin fecha", maxLines = 1, modifier = GlanceModifier.width(64.dp),
                style = TextStyle(color = c.primary, fontSize = 13.sp, fontWeight = FontWeight.Bold),
            )
            Text(
                listOfNotNull(first.time, first.title).joinToString(" · "), maxLines = 1,
                style = TextStyle(color = c.onSurface, fontSize = 14.sp),
            )
        }
    }
    if (m.tomorrow.isNotEmpty() && !compact) {
        Spacer(GlanceModifier.height(6.dp))
        val label = if (m.tomorrow.first().time != null) "Mañana" else "Sin fecha"
        Text(label, style = TextStyle(color = c.onSurfaceVariant, fontSize = 13.sp, fontWeight = FontWeight.Medium))
        Spacer(GlanceModifier.height(4.dp))
        ESegmented(m.tomorrow.take(2).map { (it.time ?: "·") to it.title }, accent = true)
    } else if (!compact) {
        Spacer(GlanceModifier.height(6.dp))
        Text("Mañana no tienes nada apuntado", style = TextStyle(color = c.onSurfaceVariant, fontSize = 14.sp))
    }
    Spacer(GlanceModifier.defaultWeight())
    Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        if (m.pendingPlans > 0) {
            Text(
                if (m.pendingPlans == 1) "1 plan por revisar" else "${m.pendingPlans} planes por revisar", maxLines = 1,
                modifier = GlanceModifier.defaultWeight(),
                style = TextStyle(color = c.onSurface, fontSize = 14.sp, fontWeight = FontWeight.Medium),
            )
            EPrimary("Revisar", openApp(ctx, MainActivity.TAB_SUGGESTIONS), h = if (compact) 40.dp else 46.dp)
        } else {
            EPrimary("Apuntar algo", openApp(ctx, MainActivity.TAB_TODAY), GlanceModifier.defaultWeight(), h = if (compact) 40.dp else 46.dp)
        }
    }
}

/** Resumen de la noche en Expressive: titular en un contenedor tonal y puntos segmentados por peso. */
@Composable
private fun androidx.glance.layout.ColumnScope.EDigest(ctx: Context, m: WidgetModel, d: com.appnotis.agenda.digest.Digest, compact: Boolean) {
    val c = GlanceTheme.colors
    val night = openApp(ctx, MainActivity.TAB_NIGHT)
    EHeader(
        R.drawable.shape_sun12, if (d.byNano) R.drawable.ic_sparkle else R.drawable.ic_w_sun,
        "Mientras dormías", listOfNotNull(m.slept, if (d.total > 0) "${d.total} avisos" else null).joinToString(" · "), Tone.Tertiary,
    )
    Spacer(GlanceModifier.height(if (compact) 6.dp else 8.dp))
    Column(
        GlanceModifier.fillMaxWidth().background(c.tertiaryContainer).cornerRadius(18.dp)
            .padding(horizontal = 14.dp, vertical = if (compact) 8.dp else 12.dp).clickable(night),
    ) {
        Text(
            d.headline, maxLines = 2,
            style = TextStyle(color = c.onTertiaryContainer, fontSize = if (compact) 18.sp else 22.sp, fontWeight = FontWeight.Bold),
        )
    }
    // En 4×2 caben dos filas; en 4×3, tres.
    val pts = d.points.take(if (compact) 1 else if (androidx.glance.LocalSize.current.height < 260.dp) 2 else 3)
    if (pts.isNotEmpty()) {
        Spacer(GlanceModifier.height(4.dp))
        Column(GlanceModifier.fillMaxWidth().clickable(night)) { pts.forEachIndexed { k, p ->
            val r = if (k == 0 || k == pts.lastIndex) 14.dp else 6.dp
            if (k > 0) Spacer(GlanceModifier.height(2.dp))
            Row(
                GlanceModifier.fillMaxWidth().height(if (p.weight >= 3) 36.dp else 32.dp).background(c.surfaceVariant).cornerRadius(r).padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    p.app, maxLines = 1, modifier = GlanceModifier.width(70.dp),
                    style = TextStyle(color = if (p.weight >= 3) c.primary else c.onSurfaceVariant, fontSize = 12.sp, fontWeight = FontWeight.Bold),
                )
                Text(
                    p.text, maxLines = 1,
                    style = when (p.weight) {
                        3 -> TextStyle(color = c.onSurface, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                        2 -> TextStyle(color = c.onSurface, fontSize = 14.sp)
                        else -> TextStyle(color = c.onSurfaceVariant, fontSize = 12.sp)
                    },
                )
            }
        }
        }
    }
    Spacer(GlanceModifier.defaultWeight())
    if (!compact) Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(d.footer, maxLines = 1, style = TextStyle(color = c.onSurfaceVariant, fontSize = 12.sp), modifier = GlanceModifier.defaultWeight())
        Spacer(GlanceModifier.width(8.dp))
        ESecondary("Vale", actionRunCallback<DismissMorningAction>(), h = 36.dp)
    }
}
