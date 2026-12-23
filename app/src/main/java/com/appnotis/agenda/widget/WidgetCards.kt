package com.appnotis.agenda.widget

import com.appnotis.agenda.R
import com.appnotis.agenda.calendar.CalendarRepo
import com.appnotis.agenda.weather.Forecast

/** Qué pasa al tocar una tarjeta del widget. */
sealed interface Tap {
    data object Today : Tap
    data class Event(val id: Long) : Tap
    data class App(val pkg: String?) : Tap
    data object Phone : Tap
    data object Saver : Tap
    data object Torch : Tap
    data object Copy : Tap
    data class Undo(val id: String) : Tap
}

/** Una cosa que contar: una tarjeta en la línea, una fila en la lista. */
data class Card(
    val icon: Int, val title: String, val sub: String?, val tap: Tap,
    /** Si es una tarea, su id: el icono es el círculo de «Hecho». */
    val task: String? = null,
    /** La hora, aparte: en una fila va debajo, para que lo importante quepa en grande. */
    val time: String? = null,
    /** Cuántas cosas más hay detrás. */
    val more: Int = 0,
)

/** El botón de la derecha: apuntar, salvo que haya algo más urgente que hacer con un toque. */
enum class WidgetButton { ADD, COPY, TORCH }

/** [solo]: en una línea, la primera tarjeta va sola (un código o la linterna son para ya). */
data class WidgetContent(val cards: List<Card>, val button: WidgetButton, val solo: Boolean = false)

private const val MAX = 8

/** Todo lo que cuenta el widget, lo más importante primero. Solo lógica: no sabe cómo se dibuja. */
fun widgetContent(
    m: WidgetModel, now: Long,
    undo: Signals.Done? = null, copied: Boolean = false,
    forecast: Forecast? = null, parcels: List<Signals.Alert> = emptyList(),
    /** Cumpleaños y festivos: los de hoy y los de mañana. */
    today: List<CalendarRepo.Event> = emptyList(), tomorrow: List<CalendarRepo.Event> = emptyList(),
    hour: Int = java.time.LocalTime.now().hour,
): WidgetContent {
    val out = mutableListOf<Card>()
    var button = WidgetButton.ADD
    if (m.alerts.firstOrNull()?.kind == Signals.Alert.Kind.TORCH) {
        out += Card(R.drawable.ic_w_flashlight, "Linterna encendida", "Toca para apagarla", Tap.Torch)
        button = WidgetButton.TORCH
    }
    m.code?.let { c ->
        val until = com.appnotis.agenda.data.Fmt.time(c.expiresAt)
        out.add(0, Card(R.drawable.ic_w_star, c.code, if (copied) "Copiado" else "${c.app}, hasta las $until", Tap.Copy))
        button = WidgetButton.COPY
    }
    undo?.let { out += Card(R.drawable.ic_w_check, it.title, "Hecho. Toca para deshacer", Tap.Undo(it.id)) }
    val alerts = m.alerts.filter { it.kind != Signals.Alert.Kind.TORCH }.map { a ->
        when (a.kind) {
            Signals.Alert.Kind.BATTERY -> Card(R.drawable.ic_w_battery, a.label, a.detail, Tap.Saver)
            Signals.Alert.Kind.CALL -> Card(R.drawable.ic_w_call_missed, a.title, "${a.label}, ${ago(a.at, now)}", if (a.pkg != null) Tap.App(a.pkg) else Tap.Phone)
            else -> Card(R.drawable.ic_w_bank, a.title, "${a.label}, ${ago(a.at, now)}", Tap.App(a.pkg))
        }
    }
    val mine = (listOfNotNull(m.focus) + m.next)
    val todo = mine.filter { it.isToday || it.overdue || it.at == null }
    val rain = forecast?.rain(now)
    val rainCard = rain?.let { Card(if (it.snow) R.drawable.ic_wx_snow else R.drawable.ic_wx_rain, it.title, it.detail, Tap.Today) }

    if (todo.isEmpty()) {
        out += alerts
        rainCard?.let { out += it }
        out += Card(R.drawable.ic_w_star, if (m.allDoneToday) "Todo listo por hoy" else "Nada para hoy", if (m.allDoneToday) "${m.done} de ${m.total} hechas" else "Toca + para apuntar algo", Tap.Today)
    } else {
        // Lo más próximo, siempre lo primero y en grande; los avisos, justo detrás.
        out += card(todo.first(), first = true, more = todo.size - 1, soon = m.level == WidgetModel.Level.SOON, note = m.context)
        out += alerts
        rainCard?.let { out += it }
    }
    today.forEach { e -> out += celebration(e, "Hoy") }
    parcels.forEach { p -> out += Card(R.drawable.ic_w_box, p.title, p.label, Tap.App(p.pkg)) }
    todo.drop(1).forEach { out += card(it, first = false, more = 0, soon = false, note = null) }
    m.countdowns.forEach { (what, left) -> out += Card(R.drawable.ic_w_event, what, left, Tap.Today) }
    tomorrow.forEach { e -> out += celebration(e, "Mañana") }
    // Lo de mañana cuando ya no queda nada, o por la noche.
    if (todo.isEmpty() || hour >= 20) m.tomorrow.filter { t -> out.none { it.title == t.title } }.take(2).forEach {
        out += Card(if (it.isEvent) R.drawable.ic_w_event else R.drawable.ic_w_circle, it.title, "Mañana" + (it.location?.let { l -> " · $l" } ?: ""), it.eventId?.let(Tap::Event) ?: Tap.Today, it.id.takeIf { _ -> !it.isEvent }, hour(it))
    }
    if (hour >= 20 && forecast?.fresh(now) == true) forecast.tomorrow()?.let { out += Card(wxIcon(forecast.days[1].code, true), it.replaceFirstChar { c -> c.uppercase() }, "Mañana", Tap.Today) }
    return WidgetContent(out.take(MAX), button, solo = button != WidgetButton.ADD)
}

/** La hora delante, salvo si es de otro día que ya pasó: ahí solo estorba. */
private fun hour(i: WidgetModel.Item) = i.time.takeUnless { i.overdue && i.day != null }

private fun card(i: WidgetModel.Item, first: Boolean, more: Int, soon: Boolean, note: String?): Card {
    val state = when {
        i.overdue -> if (i.day != null) "Atrasado, ${i.day.lowercase()}" else "Se te pasó, ${i.relative ?: "era hoy"}"
        i.relative != null -> i.relative.replaceFirstChar { it.uppercase() }
        i.at == null -> "Sin fecha"
        i.time == null -> "Para hoy"
        first && soon -> "Ahora"
        first -> "Lo siguiente"
        else -> "Después"
    }
    val extra = note ?: i.location
    return Card(
        icon = if (i.isEvent) R.drawable.ic_w_event else R.drawable.ic_w_circle,
        title = i.title,
        sub = listOfNotNull(state, extra).joinToString(" · "),
        tap = i.eventId?.let(Tap::Event) ?: Tap.Today,
        task = i.id.takeIf { !i.isEvent },
        time = hour(i), more = more,
    )
}

private fun celebration(e: CalendarRepo.Event, day: String) = Card(
    if (e.special == CalendarRepo.Special.BIRTHDAY) R.drawable.ic_w_cake else R.drawable.ic_w_star,
    e.title, if (e.special == CalendarRepo.Special.HOLIDAY) "$day, festivo" else "$day, todo el día", Tap.Event(e.id),
)

private fun ago(at: Long, now: Long): String = ((now - at) / 60_000).let { if (it < 1) "ahora mismo" else if (it < 60) "hace $it min" else "hace ${it / 60} h" }

/** El dibujo que corresponde a cada código de tiempo. */
fun wxIcon(code: Int, day: Boolean): Int = when {
    code >= 95 -> R.drawable.ic_wx_storm
    Forecast.isSnow(code) -> R.drawable.ic_wx_snow
    Forecast.isWet(code) -> R.drawable.ic_wx_rain
    code in 45..48 -> R.drawable.ic_wx_fog
    code == 3 -> R.drawable.ic_wx_cloud
    code == 2 -> if (day) R.drawable.ic_wx_partly else R.drawable.ic_wx_cloud
    else -> if (day) R.drawable.ic_wx_sun else R.drawable.ic_wx_moon
}
