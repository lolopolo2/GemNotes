package com.appnotis.agenda.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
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
import androidx.glance.layout.ContentScale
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
 * Estilo "Refinado" (docs/widget/README.md): fondo de cristal (surfaceContainer translúcido),
 * una mancha de primary arriba a la derecha, lo importante en texto grande sin caja, un punto
 * de 8 dp como icono de estado, separador fino y píldora de alto contraste (inverseSurface).
 */

private val Glass = ColorProvider(R.color.widget_glass)
private val Line = ColorProvider(R.color.widget_line)
private val Tint = ColorProvider(R.color.widget_tint)
private val Soft = ColorProvider(R.color.widget_outline)

@Composable
fun RefinadoContent(ctx: Context, m: WidgetModel, compact: Boolean) {
    val c = GlanceTheme.colors
    Box(
        GlanceModifier
            .fillMaxSize()
            .background(Glass)
            .cornerRadius(android.R.dimen.system_app_widget_background_radius)
            .clickable(openApp(ctx)),
    ) {
        // Mancha de color (estática: Glance no anima). Más intensa si hay algo urgente.
        Image(
            ImageProvider(R.drawable.widget_blob), contentDescription = null,
            modifier = GlanceModifier.fillMaxSize(), contentScale = ContentScale.FillBounds,
            colorFilter = ColorFilter.tint(c.primary),
        )
        Column(GlanceModifier.fillMaxSize().padding(if (compact) 14.dp else 18.dp)) {
            when (m.mode) {
                WidgetModel.Mode.CODE -> RCode(m, compact)
                WidgetModel.Mode.ALERT -> RAlert(ctx, m, compact)
                WidgetModel.Mode.MORNING -> if (m.digest != null) RDigest(ctx, m, m.digest, compact) else RMorning(m, compact)
                WidgetModel.Mode.NEXT -> if (m.focus != null) RNext(ctx, m, compact) else RClosed(ctx, m, compact)
                WidgetModel.Mode.CLOSED -> RClosed(ctx, m, compact)
            }
        }
    }
}

@Composable
private fun RHeader(label: String, sub: String?) {
    val c = GlanceTheme.colors
    Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Box(GlanceModifier.size(8.dp).background(c.primary).cornerRadius(4.dp)) {}
        Spacer(GlanceModifier.width(8.dp))
        Text(label, maxLines = 1, style = TextStyle(color = c.primary, fontSize = 13.sp, fontWeight = FontWeight.Bold))
        if (sub != null) Text(
            "  ·  $sub", maxLines = 1,
            style = TextStyle(color = c.onSurfaceVariant, fontSize = 13.sp),
        )
    }
}

@Composable
private fun RTitle(t: String, size: TextUnit = 24.sp, lines: Int = 2) {
    Text(t, maxLines = lines, style = TextStyle(color = GlanceTheme.colors.onSurface, fontSize = size, fontWeight = FontWeight.Bold))
}

@Composable
private fun RSub(t: String) {
    Text(t, maxLines = 1, style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 13.sp))
}

/** Separador fino a todo el ancho, encima de los botones. */
@Composable
private fun androidx.glance.layout.ColumnScope.RDivider() {
    Spacer(GlanceModifier.defaultWeight())
    Box(GlanceModifier.fillMaxWidth().height(1.dp).background(Line)) {}
    Spacer(GlanceModifier.height(10.dp))
}

/** Píldora de alto contraste (blanca en oscuro, negra en claro). */
@Composable
private fun RPrimary(label: String, action: Action, icon: Int? = null) {
    val c = GlanceTheme.colors
    Row(
        GlanceModifier.height(44.dp).background(c.inverseSurface).cornerRadius(22.dp).padding(horizontal = 16.dp).clickable(action),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Image(ImageProvider(icon), null, GlanceModifier.size(16.dp), colorFilter = ColorFilter.tint(c.inverseOnSurface))
            Spacer(GlanceModifier.width(6.dp))
        }
        Text(label, maxLines = 1, style = TextStyle(color = c.inverseOnSurface, fontSize = 14.sp, fontWeight = FontWeight.Bold))
    }
}

/** Botón secundario discreto. */
@Composable
private fun RSecondary(label: String, action: Action) {
    val c = GlanceTheme.colors
    Box(
        GlanceModifier.height(44.dp).background(Soft).cornerRadius(22.dp).padding(horizontal = 16.dp).clickable(action),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, maxLines = 1, style = TextStyle(color = c.onSurface, fontSize = 14.sp, fontWeight = FontWeight.Bold))
    }
}

/** Botón redondo de hecho, en primary. */
@Composable
private fun RDone(id: String, size: Dp = 46.dp) {
    val c = GlanceTheme.colors
    // La zona que responde al toque mide al menos 48 dp aunque el círculo sea más pequeño.
    Box(
        GlanceModifier.size(maxOf(size, TOUCH)).clickable(doneAction(id)).semantics { contentDescription = "Marcar como hecha" },
        contentAlignment = Alignment.Center,
    ) {
        Box(GlanceModifier.size(size).background(c.primary).cornerRadius(size / 2), contentAlignment = Alignment.Center) {
            Image(ImageProvider(R.drawable.ic_widget_check), null, GlanceModifier.size(size * 0.45f), colorFilter = ColorFilter.tint(c.onPrimary))
        }
    }
}

/** Fila "+15 min · +1 h · Mañana" para mover la tarea sin abrir la app. */
@Composable
private fun RPostpone(id: String) {
    val c = GlanceTheme.colors
    Row(GlanceModifier.fillMaxWidth()) {
        POSTPONE_OPTIONS.forEachIndexed { k, (label, how, spoken) ->
            if (k > 0) Spacer(GlanceModifier.width(6.dp))
            Box(
                GlanceModifier.defaultWeight().height(44.dp).background(Soft).cornerRadius(22.dp)
                    .clickable(postponeAction(id, how)).semantics { contentDescription = spoken },
                contentAlignment = Alignment.Center,
            ) {
                Text(label, maxLines = 1, style = TextStyle(color = c.onSurface, fontSize = 13.sp, fontWeight = FontWeight.Bold))
            }
        }
    }
}

/** Fila "19:00  Inglés" con la hora en primary. */
@Composable
private fun RTimeRow(i: WidgetModel.Item, modifier: GlanceModifier = GlanceModifier) {
    val c = GlanceTheme.colors
    Row(modifier.padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            i.time ?: if (i.isEvent) "Hoy" else "—", maxLines = 1,
            style = TextStyle(color = c.primary, fontSize = 14.sp, fontWeight = FontWeight.Bold),
            modifier = GlanceModifier.width(52.dp),
        )
        Text(i.title, maxLines = 1, style = TextStyle(color = c.onSurface, fontSize = 14.sp))
    }
}

// ---------------------------------------------------------------- estados

@Composable
private fun androidx.glance.layout.ColumnScope.RNext(ctx: Context, m: WidgetModel, compact: Boolean) {
    val c = GlanceTheme.colors
    val f = m.focus ?: return
    val label = when {
        f.overdue -> "Se te pasó"
        f.isEvent -> "Calendario"
        m.level == WidgetModel.Level.SOON -> "Ahora"
        else -> "Lo siguiente"
    }
    RHeader(label, m.progressLabel())
    Spacer(GlanceModifier.height(if (compact) 8.dp else 12.dp))
    Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(GlanceModifier.defaultWeight()) {
            RTitle(f.title, if (compact) 21.sp else 25.sp, if (compact) 1 else 2)
            val sub = listOfNotNull(f.whenLabel, f.location, f.relative).joinToString(" · ")
            if (sub.isNotEmpty()) RSub(sub)
        }
        Spacer(GlanceModifier.width(10.dp))
        if (f.isEvent) Box(
            GlanceModifier.size(TOUCH).clickable(openItem(ctx, f)).semantics { contentDescription = "Abrir en el calendario" },
            contentAlignment = Alignment.Center,
        ) {
            Box(GlanceModifier.size(42.dp).background(c.secondaryContainer).cornerRadius(21.dp), contentAlignment = Alignment.Center) {
                Image(ImageProvider(R.drawable.ic_w_event), null, GlanceModifier.size(20.dp), colorFilter = ColorFilter.tint(c.onSecondaryContainer))
            }
        } else RDone(f.id)
    }
    if (!compact && m.context != null) {
        Spacer(GlanceModifier.height(12.dp))
        Row(
            GlanceModifier.fillMaxWidth().background(Tint).cornerRadius(16.dp).padding(horizontal = 12.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Image(ImageProvider(R.drawable.ic_sparkle), null, GlanceModifier.size(15.dp), colorFilter = ColorFilter.tint(c.primary))
            Spacer(GlanceModifier.width(8.dp))
            Text(m.context, maxLines = 2, style = TextStyle(color = c.onSurface, fontSize = 14.sp))
        }
    }
    // Si ya toca o se pasó, lo útil es poder moverla; si no, lo que viene después.
    if (!f.isEvent && (f.overdue || m.level == WidgetModel.Level.SOON)) {
        if (compact) Spacer(GlanceModifier.height(8.dp)) else RDivider()
        RPostpone(f.id)
        return
    }
    val after = m.next.filter { it.isToday }.take(2)
    if (after.isNotEmpty()) {
        RDivider()
        Row(GlanceModifier.fillMaxWidth()) {
            after.forEachIndexed { k, i ->
                RTimeRow(i, GlanceModifier.defaultWeight())
                if (k == 0 && after.size > 1) Spacer(GlanceModifier.width(8.dp))
            }
        }
    }
}

@Composable
private fun androidx.glance.layout.ColumnScope.RCode(m: WidgetModel, compact: Boolean) {
    val c = GlanceTheme.colors
    val code = m.code ?: return
    RHeader("Urgente", "${code.app} · ${code.agoLabel()}")
    if (!compact) {
        Spacer(GlanceModifier.height(12.dp))
        RTitle(code.purpose, 20.sp, 1)
    }
    Text(
        code.code, maxLines = 1,
        style = TextStyle(color = c.onSurface, fontSize = if (compact) 40.sp else 52.sp, fontWeight = FontWeight.Bold),
    )
    RSub(code.expiryLabel())
    RDivider()
    Row(verticalAlignment = Alignment.CenterVertically) {
        RPrimary("Copiar código", actionRunCallback<CopyCodeAction>(), R.drawable.ic_w_copy)
        Spacer(GlanceModifier.width(8.dp))
        RSecondary("Ya está", actionRunCallback<ClearCodeAction>())
    }
}

@Composable
private fun androidx.glance.layout.ColumnScope.RAlert(ctx: Context, m: WidgetModel, compact: Boolean) {
    val c = GlanceTheme.colors
    val a = m.alerts.firstOrNull() ?: return
    val live = a.kind == Signals.Alert.Kind.TORCH || a.kind == Signals.Alert.Kind.BATTERY
    RHeader(a.label, if (live) null else listOfNotNull(a.app?.takeIf { it != a.label }, a.agoLabel()).joinToString(" · "))
    Spacer(GlanceModifier.height(if (compact) 8.dp else 12.dp))
    Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Image(ImageProvider(a.icon()), null, GlanceModifier.size(if (compact) 22.dp else 26.dp), colorFilter = ColorFilter.tint(if (a.kind == Signals.Alert.Kind.BANK) c.primary else c.error))
        Spacer(GlanceModifier.width(10.dp))
        Column(GlanceModifier.defaultWeight()) {
            RTitle(a.title, if (compact) 19.sp else 22.sp, if (compact) 1 else 2)
            a.detail?.let { RSub(it) }
        }
    }
    if (!compact && m.alerts.size > 1) {
        Spacer(GlanceModifier.height(6.dp))
        m.alerts.drop(1).take(2).forEach { o ->
            Text("${o.label}: ${o.title}", maxLines = 1, style = TextStyle(color = c.onSurfaceVariant, fontSize = 13.sp))
        }
    }
    RDivider()
    Row(verticalAlignment = Alignment.CenterVertically) {
        RPrimary(a.actionLabel(), alertAction(ctx, a), a.icon())
        if (!live) {
            Spacer(GlanceModifier.width(8.dp))
            RSecondary("Ya está", dismissAlertAction(a))
        }
    }
}

@Composable
private fun androidx.glance.layout.ColumnScope.RMorning(m: WidgetModel, compact: Boolean) {
    val c = GlanceTheme.colors
    RHeader("Buenos días", m.shortDate)
    Spacer(GlanceModifier.height(if (compact) 6.dp else 10.dp))
    RTitle("Mientras dormías", if (compact) 20.sp else 24.sp, 1)
    Spacer(GlanceModifier.height(if (compact) 4.dp else 6.dp))
    Column(GlanceModifier.fillMaxWidth()) { m.morning.take(if (compact) 1 else 3).forEach { l ->
        Row(GlanceModifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(GlanceModifier.size(22.dp).background(c.secondaryContainer).cornerRadius(11.dp), contentAlignment = Alignment.Center) {
                Text(l.initial, style = TextStyle(color = c.onSecondaryContainer, fontSize = 11.sp, fontWeight = FontWeight.Bold))
            }
            Spacer(GlanceModifier.width(10.dp))
            Text(l.text, maxLines = 1, style = TextStyle(color = c.onSurface, fontSize = 14.sp))
        }
    }
    }
    RDivider()
    Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        val first = m.firstLabel()
        Text(
            if (first != null) "Primero: $first" else "Nada pendiente hoy", maxLines = 1,
            style = TextStyle(color = c.onSurface, fontSize = 14.sp, fontWeight = FontWeight.Bold),
            modifier = GlanceModifier.defaultWeight(),
        )
        val f = m.focus
        if (f != null && f.isToday && !f.isEvent) RDone(f.id, 36.dp)
        else RSecondary("Vale", actionRunCallback<DismissMorningAction>())
    }
}

@Composable
private fun androidx.glance.layout.ColumnScope.RClosed(ctx: Context, m: WidgetModel, compact: Boolean) {
    val c = GlanceTheme.colors
    // Con poca altura (widget de 2 filas) todo va más junto y "Mañana" se pone en la misma línea
    // que la tarea; si es aún más bajo, solo lo esencial. Así el botón de abajo nunca se corta.
    val tight = androidx.glance.LocalSize.current.height < 168.dp
    RHeader(if (m.allDoneToday) "Día completo" else "Día libre", if (m.total > 0) "${m.done} de ${m.total}" else m.shortDate)
    Spacer(GlanceModifier.height(if (compact) 6.dp else 10.dp))
    RTitle(if (m.allDoneToday) "Todo listo por hoy" else "Nada para hoy", if (compact) 21.sp else 25.sp, 1)
    if (compact) {
        val first = m.tomorrow.firstOrNull()
        if (first != null && !tight) {
            Spacer(GlanceModifier.height(4.dp))
            Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(if (first.time != null) "Mañana" else "Sin fecha", maxLines = 1, style = TextStyle(color = c.onSurfaceVariant, fontSize = 13.sp, fontWeight = FontWeight.Bold))
                Spacer(GlanceModifier.width(10.dp))
                RTimeRow(first)
            }
        }
    } else if (m.tomorrow.isNotEmpty()) {
        Spacer(GlanceModifier.height(8.dp))
        val tomorrowLabel = if (m.tomorrow.first().time != null) "Mañana" else "Sin fecha"
        Text(tomorrowLabel, style = TextStyle(color = c.onSurfaceVariant, fontSize = 13.sp, fontWeight = FontWeight.Bold))
        Column(GlanceModifier.fillMaxWidth()) { m.tomorrow.take(if (compact) 1 else 3).forEach { RTimeRow(it) } }
    } else if (!compact) {
        Spacer(GlanceModifier.height(6.dp))
        RSub("Mañana no tienes nada apuntado")
    }
    RDivider()
    Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        if (m.pendingPlans > 0) {
            Text(
                if (m.pendingPlans == 1) "1 plan por revisar" else "${m.pendingPlans} planes por revisar", maxLines = 1,
                style = TextStyle(color = c.onSurface, fontSize = 14.sp, fontWeight = FontWeight.Bold),
                modifier = GlanceModifier.defaultWeight(),
            )
            RPrimary("Revisar", openApp(ctx, MainActivity.TAB_SUGGESTIONS))
        } else {
            Spacer(GlanceModifier.defaultWeight())
            RPrimary("Apuntar algo", openApp(ctx, MainActivity.TAB_TODAY))
        }
    }
}

/**
 * Resumen de la noche: titular grande y puntos con más o menos peso según lo importantes que sean.
 * Al tocarlo se abre la pantalla "Tu noche" de la app, donde Gemini Nano lo rehace con animación.
 */
@Composable
private fun androidx.glance.layout.ColumnScope.RDigest(ctx: Context, m: WidgetModel, d: com.appnotis.agenda.digest.Digest, compact: Boolean) {
    val c = GlanceTheme.colors
    val night = openApp(ctx, MainActivity.TAB_NIGHT)
    Column(GlanceModifier.fillMaxWidth().clickable(night)) {
        Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Box(GlanceModifier.size(8.dp).background(c.primary).cornerRadius(4.dp)) {}
            Spacer(GlanceModifier.width(8.dp))
            Text("Mientras dormías", maxLines = 1, style = TextStyle(color = c.primary, fontSize = 13.sp, fontWeight = FontWeight.Bold))
            Text(
                "  ·  " + listOfNotNull(m.slept, if (d.total > 0) "${d.total} avisos" else null).joinToString(" · "), maxLines = 1,
                style = TextStyle(color = c.onSurfaceVariant, fontSize = 13.sp), modifier = GlanceModifier.defaultWeight(),
            )
            if (d.byNano) Image(ImageProvider(R.drawable.ic_sparkle), "Gemini Nano", GlanceModifier.size(14.dp), colorFilter = ColorFilter.tint(c.primary))
        }
        Spacer(GlanceModifier.height(if (compact) 6.dp else 10.dp))
        RTitle(d.headline, if (compact) 19.sp else 23.sp, if (compact) 1 else 2)
        Spacer(GlanceModifier.height(if (compact) 4.dp else 8.dp))
        Column(GlanceModifier.fillMaxWidth()) {
            d.points.take(if (compact) 1 else 3).forEach { p -> RPoint(p) }
        }
    }
    RDivider()
    Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        val first = m.firstLabel()
        Text(
            if (first != null) "Primero: $first" else d.footer.substringAfter(" · ", d.footer), maxLines = 1,
            style = TextStyle(color = c.onSurfaceVariant, fontSize = 13.sp), modifier = GlanceModifier.defaultWeight(),
        )
        Spacer(GlanceModifier.width(8.dp))
        RSecondary("Vale", actionRunCallback<DismissMorningAction>())
    }
}

/** Un punto del resumen: la letra de la app y el texto, más grande cuanto más importa. */
@Composable
private fun RPoint(p: com.appnotis.agenda.digest.DigestPoint) {
    val c = GlanceTheme.colors
    val strong = p.weight >= 3
    Row(GlanceModifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(
            GlanceModifier.size(22.dp).background(if (strong) c.primary else c.secondaryContainer).cornerRadius(11.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(p.initial, style = TextStyle(color = if (strong) c.onPrimary else c.onSecondaryContainer, fontSize = 11.sp, fontWeight = FontWeight.Bold))
        }
        Spacer(GlanceModifier.width(10.dp))
        Text(
            p.text, maxLines = 1,
            style = when (p.weight) {
                3 -> TextStyle(color = c.onSurface, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                2 -> TextStyle(color = c.onSurface, fontSize = 14.sp)
                else -> TextStyle(color = c.onSurfaceVariant, fontSize = 12.sp)
            },
        )
    }
}
