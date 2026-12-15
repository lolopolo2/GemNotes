package com.appnotis.agenda.widget

import android.content.Context
import android.view.View
import android.widget.RemoteViews
import androidx.compose.runtime.Composable
import androidx.glance.GlanceModifier
import androidx.glance.action.clickable
import androidx.glance.appwidget.AndroidRemoteViews
import androidx.glance.layout.Box
import androidx.glance.layout.fillMaxSize
import com.appnotis.agenda.MainActivity
import com.appnotis.agenda.R
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/*
 * Widget 4×1 transparente (sustituye a la línea "De un vistazo" / Now Brief): sin fondo, texto
 * blanco con sombra suave sobre el fondo de pantalla. Si hay varias cosas que contar, las tarjetas
 * pasan solas cada 15 s con un fundido (ViewFlipper): la animación la hace el launcher, no la app.
 * Glance no sabe dibujar esto, así que son RemoteViews normales dentro de AndroidRemoteViews.
 */

/** Una tarjeta del carrusel: etiqueta pequeña ("Lo siguiente") y texto grande. */
data class BriefPage(val label: String, val text: String, val loading: Boolean = false, val icon: Int? = null)

private val HM = DateTimeFormatter.ofPattern("HH:mm")

/** Qué cuenta el widget 4×1, por orden: lo más importante primero (máximo 4 tarjetas). */
fun briefPages(m: WidgetModel, ai: String?): List<BriefPage> {
    // Mientras Gemini Nano trabaja, solo eso (con la estrella animada).
    if (ai != null) return listOf(BriefPage("Gemini Nano", ai, loading = true))
    // "Martes 15" (como la línea "De un vistazo"; "Mar 15" se confunde con marzo).
    val date = java.time.LocalDate.now().format(DateTimeFormatter.ofPattern("EEEE d", java.util.Locale.forLanguageTag("es")))
        .replaceFirstChar { it.uppercase() }
    fun line(i: WidgetModel.Item) = listOfNotNull(i.time, i.title).joinToString("   ")
    val out = mutableListOf<BriefPage>()
    when (m.mode) {
        WidgetModel.Mode.CODE -> m.code?.let { c ->
            val until = Instant.ofEpochMilli(c.expiresAt).atZone(ZoneId.systemDefault()).format(HM)
            // Un código es urgente: una sola tarjeta, sin carrusel.
            return listOf(BriefPage("Código · ${c.app} · hasta $until", c.code))
        }
        WidgetModel.Mode.ALERT -> {
            // La linterna es una sola tarjeta (tocarla la apaga); el resto, un aviso por tarjeta y luego tu día.
            if (m.alerts.first().kind == Signals.Alert.Kind.TORCH) {
                return listOf(BriefPage("Linterna encendida", "Toca aquí para apagarla", icon = R.drawable.ic_w_flashlight))
            }
            m.alerts.take(3).forEach { a ->
                out += when (a.kind) {
                    Signals.Alert.Kind.BATTERY -> BriefPage(a.label, a.detail ?: a.title, icon = R.drawable.ic_w_battery)
                    Signals.Alert.Kind.CALL -> BriefPage("${a.label} · ${a.agoLabel()}", a.title, icon = R.drawable.ic_w_call_missed)
                    else -> BriefPage("${a.label} · ${a.agoLabel()}", a.title, icon = R.drawable.ic_w_bank)
                }
            }
            m.focus?.let { f -> out += BriefPage(listOfNotNull("Lo siguiente", f.relative).joinToString(" · "), line(f), icon = if (f.isEvent) R.drawable.ic_w_event else null) }
        }
        WidgetModel.Mode.MORNING -> {
            val d = m.digest
            val head = listOfNotNull("Mientras dormías", m.slept).joinToString(" · ")
            if (d != null) {
                out += BriefPage(head, d.headline)
                d.points.take(2).forEach { p -> out += BriefPage(p.app, p.text) }
            } else {
                m.morning.firstOrNull()?.let { out += BriefPage(head, it.text) }
            }
            m.firstLabel()?.let { out += BriefPage("Hoy primero", it) }
        }
        WidgetModel.Mode.NEXT, WidgetModel.Mode.CLOSED -> {
            val f = m.focus
            if (f != null && m.mode == WidgetModel.Mode.NEXT) {
                val tag = when {
                    f.overdue -> "Se te pasó"
                    f.isEvent -> "Calendario"
                    m.level == WidgetModel.Level.SOON -> "Ahora"
                    else -> "Lo siguiente"
                }
                val rel = f.relative?.takeIf { !f.overdue && !(f.isEvent && it == "ahora") }
                out += BriefPage(listOfNotNull("$date · $tag", rel).joinToString(" · "), line(f), icon = if (f.isEvent) R.drawable.ic_w_event else null)
                // La nota de la tarea ("Cierra a las 20:00…") o dónde es.
                (m.context ?: f.location)?.let { out += BriefPage(if (f.isEvent) "Dónde · ${f.title}" else "Recuerda · ${f.title}", it) }
                // Lo de todo el día del calendario (cumpleaños, festivos…) en una tarjeta aparte.
                val allDay = (listOf(f) + m.next).filter { it.isEvent && it.isToday && it.time == null }
                if (allDay.isNotEmpty()) out += BriefPage("Hoy · calendario", allDay.joinToString(" · ") { it.title }, icon = R.drawable.ic_w_event)
                m.next.filter { it.isToday && !(it.isEvent && it.time == null) }.take(1).forEach {
                    out += BriefPage(if (it.isEvent) "Después · calendario" else "Después", line(it), icon = if (it.isEvent) R.drawable.ic_w_event else null)
                }
                if (m.total > 1) out += BriefPage("Tu día", "${m.done} de ${m.total} hechas" + if (m.total > m.done) " · quedan ${m.total - m.done}" else "")
            } else {
                out += BriefPage(
                    "$date · ${if (m.allDoneToday) "${m.done} de ${m.total} hechas" else "Día libre"}",
                    if (m.allDoneToday) "Todo listo por hoy" else "Nada para hoy",
                )
                // Lo de mañana (hasta dos cosas): así también sale lo del calendario aunque haya una tarea antes.
                m.tomorrow.take(2).forEach {
                    val label = when {
                        it.isEvent -> "Mañana · calendario"
                        it.time != null -> "Mañana"
                        else -> "Sin fecha"
                    }
                    out += BriefPage(label, line(it), icon = if (it.isEvent) R.drawable.ic_w_event else null)
                }
            }
            if (m.pendingPlans > 0) out += BriefPage(
                "Planes", if (m.pendingPlans == 1) "1 plan por revisar" else "${m.pendingPlans} planes por revisar",
            )
        }
    }
    if (out.isEmpty()) out += BriefPage(date, "Nada pendiente")
    return out.take(4)
}

private fun page(ctx: Context, p: BriefPage) = RemoteViews(ctx.packageName, R.layout.widget_brief_page).apply {
    setTextViewText(R.id.brief_label, p.label)
    setTextViewText(R.id.brief_text, p.text)
    // Un mensaje largo cabe en dos líneas con letra algo menor; lo corto va en grande.
    val long = p.text.length > 30
    setTextViewTextSize(R.id.brief_text, android.util.TypedValue.COMPLEX_UNIT_SP, if (long) 17f else 22f)
    setInt(R.id.brief_text, "setMaxLines", if (long) 2 else 1)
    setViewVisibility(R.id.brief_icon, if (p.loading) View.GONE else View.VISIBLE)
    p.icon?.let { setImageViewResource(R.id.brief_icon, it) }
    setViewVisibility(R.id.brief_loader, if (p.loading) View.VISIBLE else View.GONE)
}

@Composable
fun BriefContent(ctx: Context, m: WidgetModel, ai: String?) {
    val all = briefPages(m, ai)
    val pages = WidgetLayoutOverride.briefPage?.let { listOf(all[it.coerceIn(0, all.lastIndex)]) } ?: all
    val root = RemoteViews(ctx.packageName, if (pages.size > 1) R.layout.widget_brief else R.layout.widget_brief_static)
    root.removeAllViews(R.id.brief_flipper)
    pages.forEach { root.addView(R.id.brief_flipper, page(ctx, it)) }
    WidgetLayoutOverride.flipMs?.let { if (pages.size > 1) root.setInt(R.id.brief_flipper, "setFlipInterval", it) }
    // Sin fondo: el widget es solo texto sobre el fondo de pantalla. Tocarlo abre la app (o, con un
    // aviso, lo que toca: apagar la linterna, la app del banco o el teléfono).
    val tap = when {
        m.mode == WidgetModel.Mode.ALERT -> alertAction(ctx, m.alerts.first())
        m.mode == WidgetModel.Mode.MORNING -> openApp(ctx, MainActivity.TAB_NIGHT)
        else -> openApp(ctx)
    }
    Box(GlanceModifier.fillMaxSize().clickable(tap)) {
        AndroidRemoteViews(root, GlanceModifier.fillMaxSize())
    }
}
