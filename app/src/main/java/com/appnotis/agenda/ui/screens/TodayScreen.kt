package com.appnotis.agenda.ui.screens

import java.time.temporal.ChronoUnit
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.outlined.Search
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Event
import androidx.compose.material.icons.outlined.EventRepeat
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Repeat
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.appnotis.agenda.ai.TaskDraft
import com.appnotis.agenda.calendar.CalendarRepo
import com.appnotis.agenda.data.Agenda
import com.appnotis.agenda.data.AppState
import com.appnotis.agenda.data.Fmt
import com.appnotis.agenda.data.Repeat
import com.appnotis.agenda.data.Task
import com.appnotis.agenda.ui.Tweak
import com.appnotis.agenda.ui.components.AngoTitle
import com.appnotis.agenda.ui.components.DrawnCheck
import com.appnotis.agenda.ui.components.An
import com.appnotis.agenda.ui.components.BottomFade
import com.appnotis.agenda.ui.components.GlassCard
import com.appnotis.agenda.ui.components.LocalHome
import com.appnotis.agenda.ui.components.Mood
import com.appnotis.agenda.ui.components.Sparkle
import com.appnotis.agenda.ui.components.Yard
import com.appnotis.agenda.ui.components.enterUp
import com.appnotis.agenda.ui.components.pressScale
import com.appnotis.agenda.ui.components.rememberRestingMood
import com.appnotis.agenda.ui.components.seat
import com.appnotis.agenda.ui.components.softShadow
import com.appnotis.agenda.ui.components.taskMotion
import com.appnotis.agenda.ui.theme.Nx
import kotlinx.coroutines.delay
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

/** Un hueco de la línea del día: una tarea, un evento o la próxima vez de algo que se repite. */
private class Slot(val at: Long, val task: Task? = null, val event: CalendarRepo.Event? = null, val ghost: Boolean = false) {
    val key = when {
        event != null -> "ev-${event.id}-${event.begin}"
        ghost -> "re-${task!!.id}"
        else -> task!!.id
    }
}

/**
 * Hoy, con aspecto de agenda: An te cuenta cómo va el día, el calendario (semana o mes) y debajo el
 * día elegido, por horas, con tus tareas y los eventos de Google Calendar. En el día de hoy salen además
 * lo atrasado, lo que no tiene fecha y lo que viene.
 */
@Composable
fun TodayScreen(
    state: AppState,
    contentPadding: PaddingValues,
    /** Lo que ocupa la barra de menús de abajo (sin contar la zona de gestos). */
    navHeight: androidx.compose.ui.unit.Dp,
    onToggle: (Task) -> Unit,
    onEdit: (Task) -> Unit,
    onTweak: (String, Tweak) -> Unit,
    /** Abre Planes para apuntar algo en ese día. */
    onAdd: (LocalDate) -> Unit,
    setupNeeded: Boolean,
    onSetup: () -> Unit,
) {
    val ctx = LocalContext.current
    // La hora, minuto a minuto: mueve la línea de «ahora» y cambia de día a medianoche.
    val now by produceState(System.currentTimeMillis()) {
        while (true) { value = System.currentTimeMillis(); delay(60_000 - value % 60_000 + 50) }
    }
    val today = Fmt.date(now)
    var picked by remember { mutableStateOf<LocalDate?>(null) }
    val day = picked ?: today
    var expanded by remember { mutableStateOf(false) }
    var month by remember { mutableStateOf(YearMonth.from(today)) }

    // Los eventos del mes que se ve (con una semana de margen) y los de los próximos días.
    val calendarVersion by CalendarRepo.version.collectAsState()
    val events by produceState(emptyList<CalendarRepo.Event>(), month, calendarVersion, state.settings.calendar) {
        value = CalendarRepo.between(ctx, month.atDay(1).minusDays(7), month.atEndOfMonth().plusDays(7))
    }
    val soon by produceState(emptyList<CalendarRepo.Event>(), today, calendarVersion, state.settings.calendar) {
        value = CalendarRepo.between(ctx, today, today.plusDays(7))
    }
    val byDay = remember(events, state.tasks) { CalendarRepo.unclaimed(events, state.tasks).groupBy { it.date } }

    val overdue = Agenda.overdue(state.tasks)
    val undated = Agenda.undated(state.tasks)
    val dayTasks = Agenda.onDay(state.tasks, day)
    val repeats = Agenda.repeatsOn(state.tasks, day)
    val dayEvents = byDay[day].orEmpty()
    val timed = (
        dayTasks.filter { !it.noTime && it.dueAt != null }.map { Slot(it.dueAt!!, it) } +
            repeats.filter { !it.noTime }.map { Slot(at(day, it), it, ghost = true) } +
            dayEvents.filter { !it.allDay }.map { Slot(it.begin, event = it) }
        ).sortedBy { it.at }
    val loose = dayTasks.filter { it.noTime || it.dueAt == null }.sortedBy { it.done }
    val looseRepeats = repeats.filter { it.noTime }
    val allDay = dayEvents.filter { it.allDay }
    val done = state.tasks.filter { it.done && !Fmt.isToday(it.dueAt) && !(it.dueAt == null && Fmt.isToday(it.doneAt)) }.sortedByDescending { it.doneAt ?: 0 }.take(20)
    var showDone by remember { mutableStateOf(false) }
    var allLate by remember { mutableStateOf(false) }
    var searching by remember { mutableStateOf(false) }
    val countdowns = Agenda.countdowns(state.tasks, today)

    val cs = MaterialTheme.colorScheme
    val green = Nx.Green
    val marks: (LocalDate) -> List<Color> = { d ->
        val t = Agenda.onDay(state.tasks, d)
        buildList {
            if (t.any { !it.done }) add(if (d < today) cs.error else cs.primary)
            // Lo de cada día no se marca: llenaría el mes de puntos sin decir nada.
            else if (Agenda.repeatsOn(state.tasks, d).any { it.repeat != Repeat.DAILY && it.repeat != Repeat.WEEKDAYS }) add(cs.primary.copy(alpha = 0.45f))
            else if (t.isNotEmpty()) add(green)
            byDay[d].orEmpty().map { e -> e.color?.let { Color(it) } ?: cs.tertiary }.distinct().take(2).forEach { add(it) }
        }
    }

    // An tiene su sitio en la cabecera, pero se dibuja encima de todo para poder corretear por la pantalla.
    var home by remember { mutableStateOf<LayoutCoordinates?>(null) }
    var seat by remember { mutableStateOf<Rect?>(null) }
    val density = LocalDensity.current
    val yard = remember(density) { Yard(with(density) { AnSize.toPx() } * 0.76f) }
    val gestures = WindowInsets.navigationBars.getBottom(density)
    CompositionLocalProvider(LocalHome provides { home }) {
    Box(Modifier.fillMaxSize().onGloballyPositioned { home = it }.onSizeChanged {
        yard.area = Size(it.width.toFloat(), it.height.toFloat())
        yard.floor = it.height - gestures - with(density) { navHeight.toPx() } - yard.body / 2
    }) {
    LazyColumn(contentPadding = contentPadding, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item(key = "head") { Head(state.tasks, soon, now, today, onSearch = { searching = true }) { seat = it } }
        if (setupNeeded) item(key = "setup") {
            GlassCard(Modifier.fillMaxWidth().clickable(onClick = onSetup), tint = Nx.Amber, corner = 20.dp, padding = 14.dp) {
                Text("Termina de configurar Ango", style = MaterialTheme.typography.titleSmall, color = Nx.Text)
                Text("Faltan permisos para poder avisarte a tiempo. Toca para revisarlos.", style = MaterialTheme.typography.bodySmall, color = Nx.TextDim)
            }
        }
        item(key = "calendar") {
            CalendarCard(
                today, day, expanded, marks,
                onSelect = { picked = it.takeIf { d -> d != today } },
                onExpand = { expanded = it }, onMonth = { month = it },
                modifier = Modifier.enterUp(2),
            )
        }

        if (day == today && countdowns.isNotEmpty()) item(key = "countdowns") { Countdowns(countdowns, today, Modifier.animateItem(), onEdit) }

        if (day == today && overdue.isNotEmpty()) {
            section("overdue", "Atrasado", Tone.LATE, if (overdue.size > 1) "Pasar todo a hoy" else null) { overdue.forEach { onTweak(it.id, Tweak.TODAY) } }
            // Con muchas atrasadas, las primeras: que no escondan el día.
            val few = overdue.size <= 4 || allLate
            items(if (few) overdue else overdue.take(3), key = { it.id }) { t ->
                TaskRow(t, false, onToggle, onEdit, Fmt.day(t.dueAt!!), Modifier.move(this), onMove = { onTweak(t.id, it) })
            }
            if (!few) item(key = "more-late") {
                TextButton(onClick = { allLate = true }, modifier = Modifier.animateItem()) { Text("Ver ${overdue.size - 3} más") }
            }
        }

        val nothing = timed.isEmpty() && loose.isEmpty() && looseRepeats.isEmpty() && allDay.isEmpty()
        if (nothing) item(key = "empty-$day") {
            Empty(day, today, alone = overdue.isEmpty() && undated.isEmpty(), Modifier.animateItem()) { onAdd(day) }
        }
        if (allDay.isNotEmpty() || timed.isNotEmpty()) section("day", if (day == today) "Tu día" else Fmt.longDate(day))
        items(allDay, key = { "all-${it.id}-${it.date}" }) { EventRow(it, now, Modifier.move(this)) }
        // La línea de «ahora» va entre lo que ya ha pasado y lo que falta.
        val line = if (day == today) timed.indexOfFirst { it.at > now }.let { if (it < 0) timed.size else it } else -1
        val next = timed.firstOrNull { it.task != null && !it.task.done && it.at > now && day == today }
        timed.forEachIndexed { i, s ->
            if (i == line) item(key = "now") { NowLine(now, Modifier.move(this)) }
            item(key = s.key) {
                Hour(Fmt.time(s.at), Modifier.move(this)) {
                    when {
                        s.event != null -> EventRow(s.event, now)
                        s.ghost -> RepeatRow(s.task!!, onEdit)
                        else -> TaskRow(s.task!!, s === next, onToggle, onEdit, null)
                    }
                }
            }
        }
        if (line == timed.size && timed.isNotEmpty()) item(key = "now") { NowLine(now, Modifier.move(this)) }

        if (loose.isNotEmpty() || looseRepeats.isNotEmpty()) {
            val alone = allDay.isEmpty() && timed.isEmpty()
            section("loose", if (day == today) "Hoy, sin hora" else if (alone) Fmt.longDate(day) else "Sin hora")
            items(loose, key = { it.id }) { TaskRow(it, false, onToggle, onEdit, null, Modifier.move(this)) }
            items(looseRepeats, key = { "re-${it.id}" }) { RepeatRow(it, onEdit, Modifier.move(this)) }
        }

        if (day > today && !nothing) item(key = "add-$day") {
            TextButton(onClick = { onAdd(day) }, modifier = Modifier.animateItem()) { Text("Apuntar en ese día") }
        }

        if (day == today) {
            if (undated.isNotEmpty()) {
                section("undated", "Sin fecha")
                items(undated, key = { it.id }) { TaskRow(it, false, onToggle, onEdit, null, Modifier.move(this)) }
            }
            val coming = coming(state.tasks, soon, today)
            if (coming.isNotEmpty()) {
                section("coming", "Lo que viene")
                item(key = "coming-card") { Coming(coming, Modifier.animateItem()) { picked = it } }
            }
            if (done.isNotEmpty()) {
                item(key = "done-head") {
                    Row(
                        Modifier.fillMaxWidth().animateItem().clip(RoundedCornerShape(12.dp)).clickable { showDone = !showDone }.padding(horizontal = 4.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("Completadas (${done.size})", style = MaterialTheme.typography.titleSmall, color = Nx.TextDim, modifier = Modifier.weight(1f))
                        val turn by animateFloatAsState(if (showDone) 180f else 0f, spring(dampingRatio = 0.7f, stiffness = 500f), label = "chev")
                        Icon(Icons.Outlined.ExpandMore, if (showDone) "Ocultar" else "Ver", tint = Nx.TextFaint, modifier = Modifier.graphicsLayer { rotationZ = turn })
                    }
                }
                if (showDone) items(done, key = { it.id }) { TaskRow(it, false, onToggle, onEdit, Fmt.due(it, true), Modifier.move(this)) }
            }
        }
    }
    BottomFade()
    if (searching) SearchSheet(state.tasks, onDismiss = { searching = false }, onToggle = onToggle, onEdit = onEdit)
    seat?.let { s ->
        yard.home = s.center
        val mine = Agenda.today(state.tasks)
        val hour = Instant.ofEpochMilli(now).atZone(ZoneId.systemDefault()).hour
        val resting = rememberRestingMood(night = hour >= 23 || hour < 7)
        An(
            Modifier.graphicsLayer { translationX = s.left; translationY = s.top }, size = AnSize,
            mood = if (resting == Mood.Idle && mine.isNotEmpty() && mine.all { it.done }) Mood.Proud else resting,
            // Cada tarea que haces la celebra.
            cheer = state.tasks.count { it.done }, yard = yard,
        )
    }
    }
    }
}

/** La hora a la que toca ese día una tarea que se repite. */
private fun at(day: LocalDate, t: Task): Long {
    val zone = ZoneId.systemDefault()
    return day.atTime(Instant.ofEpochMilli(t.dueAt!!).atZone(zone).toLocalTime()).atZone(zone).toInstant().toEpochMilli()
}

/** Cuando algo entra, sale o cambia de sitio, lo demás se recoloca con un muelle suave. */
private fun Modifier.move(scope: androidx.compose.foundation.lazy.LazyItemScope): Modifier =
    with(scope) { this@move.animateItem(placementSpec = spring<IntOffset>(dampingRatio = 0.85f, stiffness = Spring.StiffnessMediumLow)) }

private enum class Tone { NORMAL, LATE }

private fun LazyListScope.section(key: String, title: String, tone: Tone = Tone.NORMAL, action: String? = null, onAction: () -> Unit = {}) = item(key = "s-$key") {
    Row(Modifier.fillMaxWidth().animateItem().padding(top = 8.dp, start = 4.dp).height(if (action != null) 40.dp else 28.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            title, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f),
            color = if (tone == Tone.LATE) MaterialTheme.colorScheme.error else Nx.TextDim,
        )
        if (action != null) TextButton(onClick = onAction) { Text(action) }
    }
}

// ---------------------------------------------------------------- cabecera

private val AnSize = 96.dp

/** Nombre, fecha y An, que en su bocadillo te dice cómo va el día. */
@Composable
private fun Head(tasks: List<Task>, events: List<CalendarRepo.Event>, now: Long, today: LocalDate, onSearch: () -> Unit, onSeat: (Rect?) -> Unit) {
    val mine = Agenda.today(tasks)
    val left = mine.filter { !it.done }
    val late = Agenda.overdue(tasks)
    val allDone = mine.isNotEmpty() && left.isEmpty()
    val hour = Instant.ofEpochMilli(now).atZone(ZoneId.systemDefault()).hour
    val asleep = hour >= 23 || hour < 7

    // Lo siguiente con hora, sea tarea o evento.
    val next = (
        left.filter { !it.noTime && it.dueAt!! > now }.map { it.dueAt!! to it.title } +
            CalendarRepo.unclaimed(events, tasks).filter { it.date == today && !it.allDay && it.begin > now }.map { it.begin to it.title }
        ).minByOrNull { it.first }
    val title = when {
        allDone -> "¡Todo hecho por hoy!"
        left.size == 1 -> "Hoy te queda 1 cosa"
        left.isNotEmpty() -> "Hoy te quedan ${left.size} cosas"
        late.size == 1 -> "Tienes 1 cosa atrasada"
        late.isNotEmpty() -> "Tienes ${late.size} cosas atrasadas"
        next != null -> "Hoy tienes un plan"
        else -> "Día despejado"
    }
    val sub = when {
        next != null -> "Lo siguiente: ${next.second}, a las ${Fmt.time(next.first)}"
        allDone -> "Has hecho ${if (mine.size == 1) "lo que tenías" else "las ${mine.size}"}. A descansar"
        left.isNotEmpty() -> left.first().title + if (left.size > 1) " y ${left.size - 1} más" else ""
        late.isNotEmpty() -> "¿La pasamos a hoy?".takeIf { late.size == 1 } ?: "¿Las pasamos a hoy?"
        asleep -> "Buenas noches"
        else -> "Nada a la vista. Disfrútalo"
    }

    Column(Modifier.padding(top = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                AngoTitle()
                Row(Modifier.enterUp(0), verticalAlignment = Alignment.CenterVertically) {
                    Text(Fmt.longDate(today), style = MaterialTheme.typography.bodyLarge, color = Nx.TextDim, modifier = Modifier.weight(1f, fill = false))
                    Box(Modifier.padding(start = 4.dp).size(36.dp).clip(CircleShape).clickable(onClick = onSearch), contentAlignment = Alignment.Center) {
                        Icon(Icons.Outlined.Search, "Buscar tareas", tint = Nx.TextDim, modifier = Modifier.size(22.dp))
                    }
                }
            }
            Box(Modifier.size(AnSize).seat(onSeat))
        }
        // El bocadillo, con su pico hacia An.
        val density = LocalDensity.current
        val tail = with(density) { 10.dp.toPx() }
        val radius = with(density) { 22.dp.toPx() }
        val fromRight = with(density) { 46.dp.toPx() }
        val shape = remember(density) {
            GenericShape { size, _ ->
                // Unidos de verdad (si solo se solapan, queda una rayita entre el pico y el bocadillo).
                val body = Path().apply { addRoundRect(RoundRect(Rect(0f, tail, size.width, size.height), CornerRadius(radius))) }
                val x = size.width - fromRight
                val beak = Path().apply {
                    moveTo(x - tail, tail * 1.6f); quadraticTo(x - tail * 0.1f, tail * 0.7f, x + tail * 0.35f, 0f)
                    quadraticTo(x + tail * 0.45f, tail * 0.7f, x + tail, tail * 1.6f); close()
                }
                op(body, beak, PathOperation.Union)
            }
        }
        Column(
            Modifier.fillMaxWidth().enterUp(1).softShadow(shape).clip(shape).background(MaterialTheme.colorScheme.primaryContainer)
                .padding(start = 18.dp, end = 18.dp, top = 24.dp, bottom = 14.dp),
        ) {
            val on = MaterialTheme.colorScheme.onPrimaryContainer
            AnimatedContent(title to sub, transitionSpec = { fadeIn(tween(260)) togetherWith fadeOut(tween(140)) }, label = "an") { (a, b) ->
                Column {
                    Text(a, style = MaterialTheme.typography.titleLarge, color = on)
                    Text(b, style = MaterialTheme.typography.bodyMedium, color = on.copy(alpha = 0.8f), maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
            if (mine.size > 1) {
                // Al abrir se llena desde cero; luego sigue cada cambio con suavidad.
                val target = (mine.size - left.size) / mine.size.toFloat()
                val bar = remember { Animatable(0f) }
                LaunchedEffect(target) { bar.animateTo(target, tween(900, easing = CubicBezierEasing(0.2f, 0f, 0f, 1f))) }
                val fill = MaterialTheme.colorScheme.primary
                Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier.weight(1f).height(8.dp).clip(CircleShape).background(on.copy(alpha = 0.14f))
                            .drawBehind { drawRoundRect(fill, size = size.copy(width = size.width * bar.value), cornerRadius = CornerRadius(size.height / 2)) },
                    )
                    Spacer(Modifier.width(10.dp))
                    Text("${mine.size - left.size} de ${mine.size}", style = MaterialTheme.typography.labelMedium, color = on)
                }
            }
        }
    }
}

// ---------------------------------------------------------------- el día

/** Una fila de la línea del día: la hora a la izquierda y lo que toca a la derecha. */
@Composable
private fun Hour(time: String, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Row(modifier.fillMaxWidth()) {
        Text(time, style = MaterialTheme.typography.labelMedium, color = Nx.TextDim, modifier = Modifier.width(48.dp).padding(start = 4.dp, top = 15.dp))
        Box(Modifier.weight(1f)) { content() }
    }
}

/** Dónde estás ahora mismo en el día. */
@Composable
private fun NowLine(now: Long, modifier: Modifier = Modifier) {
    val c = MaterialTheme.colorScheme.error
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(Fmt.time(now), style = MaterialTheme.typography.labelMedium, color = c, fontWeight = FontWeight.SemiBold, modifier = Modifier.width(48.dp).padding(start = 4.dp))
        Box(Modifier.size(9.dp).clip(CircleShape).background(c))
        Box(Modifier.weight(1f).height(2.dp).background(c))
    }
}

/** Un evento del calendario (tocarlo lo abre en tu app de calendario). Los que ya han pasado, apagados. */
@Composable
private fun EventRow(e: CalendarRepo.Event, now: Long, modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    val press = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(20.dp)
    val running = !e.allDay && now in e.begin until e.end
    val past = !e.allDay && e.end <= now
    val color = e.color?.let { Color(it) } ?: Nx.Blue
    Row(
        modifier.fillMaxWidth().pressScale(press, 0.97f).graphicsLayer { alpha = if (past) 0.55f else 1f }
            .clip(shape).background(androidx.compose.ui.graphics.lerp(Nx.Card, color, if (running) 0.22f else 0.10f))
            .clickable(press, androidx.compose.material3.ripple(), onClickLabel = "Abrir en el calendario") { runCatching { ctx.startActivity(CalendarRepo.openIntent(e.id)) } }
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(4.dp).height(34.dp).clip(CircleShape).background(color))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(e.title, style = MaterialTheme.typography.titleSmall, color = Nx.Text, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(
                listOfNotNull(if (e.allDay) "Todo el día" else if (running) "Ahora, hasta las ${Fmt.time(e.end)}" else "Hasta las ${Fmt.time(e.end)}", e.location).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall, color = Nx.TextDim, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(8.dp))
        Icon(Icons.Outlined.Event, "Google Calendar", tint = Nx.TextFaint, modifier = Modifier.size(18.dp))
    }
}

/** La próxima vez de una tarea que se repite: solo para verla en su día (aún no se puede marcar). */
@Composable
private fun RepeatRow(t: Task, onEdit: (Task) -> Unit, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(20.dp)
    Row(
        modifier.fillMaxWidth().clip(shape).border(1.dp, Nx.RimTop, shape).clickable { onEdit(t) }.padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Outlined.Repeat, null, tint = Nx.TextFaint, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(t.title, style = MaterialTheme.typography.titleSmall, color = Nx.TextDim, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(t.repeat!!.label, style = MaterialTheme.typography.bodySmall, color = Nx.TextFaint)
        }
    }
}

/** Un día sin nada: An (si no está ya sola arriba) y un botón para apuntar algo justo en ese día. */
@Composable
private fun Empty(day: LocalDate, today: LocalDate, alone: Boolean, modifier: Modifier, onAdd: () -> Unit) {
    if (day == today && !alone) return
    Column(modifier.fillMaxWidth().padding(vertical = 14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            if (day == today) "No tienes nada para hoy" else if (day < today) "Ese día no quedó nada apuntado" else "Nada para el ${Fmt.longDate(day).replaceFirstChar { it.lowercase() }}",
            style = MaterialTheme.typography.bodyLarge, color = Nx.TextDim, textAlign = TextAlign.Center,
        )
        if (day >= today) {
            Spacer(Modifier.height(10.dp))
            GradientButton(if (day == today) "Apuntar algo" else "Apuntar en ese día", onClick = onAdd)
        }
    }
}

// ---------------------------------------------------------------- lo que viene

private class Coming(val id: String, val day: LocalDate, val time: String?, val title: String, val color: Color?)

/** Lo primero de los próximos siete días (sin contar hoy), tareas y eventos juntos. */
private fun coming(tasks: List<Task>, events: List<CalendarRepo.Event>, today: LocalDate): List<Coming> =
    (1L..7L).flatMap { n ->
        val d = today.plusDays(n)
        val t = Agenda.onDay(tasks, d).filter { !it.done && !it.countdown }.map { (if (it.noTime) Long.MAX_VALUE else it.dueAt!!) to Coming(it.id, d, if (it.noTime) null else Fmt.time(it.dueAt!!), it.title, null) }
        val e = CalendarRepo.unclaimed(events, tasks).filter { it.date == d }.map { (if (it.allDay) 0L else it.begin) to Coming("${it.id}-${it.begin}", d, if (it.allDay) null else Fmt.time(it.begin), it.title, it.color?.let(::Color)) }
        (t + e).sortedBy { it.first }.map { it.second }
        // Lo que dura varios días sale solo una vez.
    }.distinctBy { it.id }.take(6)

@Composable
private fun Coming(list: List<Coming>, modifier: Modifier, onDay: (LocalDate) -> Unit) {
    val shape = RoundedCornerShape(22.dp)
    Column(modifier.fillMaxWidth().softShadow(shape, 3.dp).clip(shape).background(Nx.Card).border(1.dp, Nx.RimTop, shape).padding(vertical = 6.dp)) {
        list.forEachIndexed { i, c ->
            // El día solo se escribe la primera vez.
            val first = i == 0 || list[i - 1].day != c.day
            Row(Modifier.fillMaxWidth().clickable { onDay(c.day) }.padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (first) Fmt.day(Fmt.endOfDay(c.day)) else "", style = MaterialTheme.typography.labelLarge, color = Nx.SoftBlue,
                    maxLines = 1, modifier = Modifier.width(84.dp),
                )
                Box(Modifier.size(7.dp).clip(CircleShape).background(c.color ?: MaterialTheme.colorScheme.primary))
                Spacer(Modifier.width(10.dp))
                Text(c.title, style = MaterialTheme.typography.bodyMedium, color = Nx.Text, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                c.time?.let { Text(it, style = MaterialTheme.typography.labelMedium, color = Nx.TextDim, modifier = Modifier.padding(start = 8.dp)) }
            }
        }
    }
}

/** Lo que esperas con ganas (o no): cuántos días faltan, en grande. Tocarlo abre la tarea. */
@Composable
private fun Countdowns(list: List<Task>, today: LocalDate, modifier: Modifier, onEdit: (Task) -> Unit) {
    val shape = RoundedCornerShape(22.dp)
    Column(modifier.fillMaxWidth().softShadow(shape, 3.dp).clip(shape).background(Nx.Card).border(1.dp, Nx.RimTop, shape).padding(vertical = 4.dp)) {
        list.forEach { t ->
            val days = ChronoUnit.DAYS.between(today, Fmt.date(t.dueAt!!))
            Row(
                Modifier.fillMaxWidth().clickable { onEdit(t) }.clearAndSetSemantics { contentDescription = "${t.title}: ${Fmt.left(t.dueAt, today)}" }
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.widthIn(min = 52.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("$days", style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
                    Text(if (days == 1L) "día" else "días", style = MaterialTheme.typography.labelMedium, color = Nx.TextDim)
                }
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(t.title, style = MaterialTheme.typography.titleSmall, color = Nx.Text, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(Fmt.longDate(Fmt.date(t.dueAt)), style = MaterialTheme.typography.bodySmall, color = Nx.TextDim)
                }
            }
        }
    }
}

// ---------------------------------------------------------------- tareas

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TaskRow(
    task: Task, isNext: Boolean, onToggle: (Task) -> Unit, onEdit: (Task) -> Unit,
    /** Lo que sale a la derecha (el día o la hora), si hace falta. */
    chip: String?,
    modifier: Modifier = Modifier,
    /** Con esto sale un botón para pasarla a otro momento sin abrirla. */
    onMove: ((Tweak) -> Unit)? = null,
) {
    val haptics = androidx.compose.ui.platform.LocalHapticFeedback.current
    val toggle = {
        haptics.performHapticFeedback(if (task.done) androidx.compose.ui.hapticfeedback.HapticFeedbackType.ToggleOff else androidx.compose.ui.hapticfeedback.HapticFeedbackType.ToggleOn)
        onToggle(task)
    }
    val shape = RoundedCornerShape(20.dp)
    val bg by animateColorAsState(
        if (isNext) Nx.AccentContainer else Nx.Card, label = "bg"
    )
    val press = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    Row(
        modifier
            .taskMotion(task.id, task.createdAt)
            .fillMaxWidth()
            .pressScale(press, 0.97f)
            .then(if (task.done) Modifier else Modifier.softShadow(shape, 3.dp))
            .clip(shape)
            .background(bg)
            .border(1.dp, if (isNext) Color.Transparent else Nx.RimTop, shape)
            .combinedClickable(interactionSource = press, indication = androidx.compose.material3.ripple(), onClick = { onEdit(task) }, onLongClick = toggle)
            .padding(start = 14.dp, end = if (onMove != null) 4.dp else 14.dp, top = if (onMove != null) 5.dp else 12.dp, bottom = if (onMove != null) 5.dp else 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CheckCircle(task.done, toggle)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                task.title,
                style = MaterialTheme.typography.titleSmall,
                color = if (task.done) Nx.TextFaint else Nx.Text,
                textDecoration = if (task.done) TextDecoration.LineThrough else null,
                maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
            val sub = listOfNotNull(
                task.location,
                task.repeat?.label,
                if (task.alarm == true) "Alarma" else null,
                if (task.calendarEventId != null) "Google Calendar" else null,
                task.sourceApp?.let { "De $it" },
                if (task.snoozedUntil != null && !task.done) "Pospuesta a las ${Fmt.time(task.snoozedUntil)}" else null,
            ).joinToString(" · ")
            if (sub.isNotEmpty()) Text(sub, style = MaterialTheme.typography.bodySmall, color = Nx.TextFaint, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        chip?.let {
            Spacer(Modifier.width(8.dp))
            Text(it, style = MaterialTheme.typography.labelMedium, color = if (onMove != null) MaterialTheme.colorScheme.error else Nx.TextDim)
        }
        if (onMove != null) MoveMenu(onMove)
    }
}

/**
 * Círculo de hecho. Al marcarlo: se rellena con un rebote, una onda sale hacia fuera y el check
 * se dibuja solo. El toque es más grande que el círculo (Compose lo amplía a 48 dp).
 */
@Composable
private fun CheckCircle(done: Boolean, onClick: () -> Unit) {
    val fill by animateFloatAsState(if (done) 1f else 0f, spring(dampingRatio = 0.5f, stiffness = 520f), label = "fill")
    val burst = remember { androidx.compose.animation.core.Animatable(1f) }
    var was by remember { mutableStateOf(done) }
    // Las que ya estaban hechas al abrir no se animan; solo las que marcas ahora.
    var toggled by remember { mutableStateOf(false) }
    androidx.compose.runtime.LaunchedEffect(done) {
        if (done != was) toggled = true
        if (done && !was) {
            burst.snapTo(0f)
            burst.animateTo(1f, androidx.compose.animation.core.tween(560, easing = androidx.compose.animation.core.FastOutSlowInEasing))
        }
        was = done
    }
    val green = Nx.Green
    val rim = Nx.TextDim.copy(alpha = 0.6f)
    Box(
        Modifier
            .size(26.dp)
            .clickable(
                interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                indication = androidx.compose.material3.ripple(bounded = false, radius = 22.dp),
                role = androidx.compose.ui.semantics.Role.Checkbox,
                onClickLabel = if (done) "Marcar como pendiente" else "Marcar como hecha",
                onClick = onClick,
            )
            .drawBehind {
                val r = size.minDimension / 2
                // Borde (se desvanece al rellenarse) y relleno verde que crece con rebote.
                drawCircle(rim.copy(alpha = rim.alpha * (1f - fill).coerceIn(0f, 1f)), r - 0.8.dp.toPx(), style = androidx.compose.ui.graphics.drawscope.Stroke(1.6.dp.toPx()))
                drawCircle(green, r * fill.coerceAtLeast(0f))
                // Onda: un aro que se expande y se apaga.
                val b = burst.value
                if (b < 1f) drawCircle(
                    green.copy(alpha = 0.55f * (1f - b)), r * (1f + 0.75f * b),
                    style = androidx.compose.ui.graphics.drawscope.Stroke(2.dp.toPx() * (1f - b) + 0.5f),
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        if (done) com.appnotis.agenda.ui.components.DrawnCheck(size = 18.dp, color = Nx.OnGreen, stroke = 2.2.dp, delayMs = 90, animate = toggled)
    }
}

/** Hoja para editar una tarea existente. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TaskEditSheet(task: Task, onDismiss: () -> Unit, onSave: (Task, Boolean) -> Unit, onDelete: (Task) -> Unit, onToggle: (Task) -> Unit) {
    var draft by remember(task.id) {
        mutableStateOf(TaskDraft(task.title, task.dueAt, task.noTime, task.remindBeforeMin, task.location, task.alarm, task.repeat, task.calendarEventId != null, task.countdown))
    }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(
            Modifier.verticalScroll(androidx.compose.foundation.rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Sparkle(size = 16.dp)
                Spacer(Modifier.width(8.dp))
                Text(task.origin.label, style = MaterialTheme.typography.labelMedium, color = Nx.TextDim)
            }
            task.sourceText?.takeIf { it.isNotBlank() && it != task.title }?.let {
                Text("“${it.take(240)}”", style = MaterialTheme.typography.bodySmall, color = Nx.TextFaint)
            }
            DraftEditor(draft, onChange = { draft = it })
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(onClick = { onDelete(task); onDismiss() }) {
                    Icon(Icons.Outlined.DeleteOutline, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Borrar")
                }
                OutlinedButton(onClick = { onToggle(task); onDismiss() }) { Text(if (task.done) "Reabrir" else "Hecha") }
                Spacer(Modifier.weight(1f))
                GradientButton("Guardar") {
                    onSave(
                        task.copy(
                            title = draft.title.ifBlank { task.title }, dueAt = draft.dueAt, noTime = draft.noTime, remindBeforeMin = draft.remindBeforeMin,
                            location = draft.location, alarm = draft.alarm, repeat = draft.repeat, countdown = draft.countdown,
                        ),
                        draft.calendar,
                    )
                    onDismiss()
                }
            }
        }
    }
}

@Composable
fun GradientButton(text: String, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) {
    Button(onClick = onClick, enabled = enabled, modifier = modifier) { Text(text, fontWeight = FontWeight.SemiBold) }
}

/** «Pasar a…»: mueve algo atrasado a otro momento con dos toques. */
@Composable
private fun MoveMenu(onMove: (Tweak) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) { Icon(Icons.Outlined.EventRepeat, "Pasar a otro momento", tint = Nx.TextDim, modifier = Modifier.size(22.dp)) }
        DropdownMenu(open, { open = false }, shape = RoundedCornerShape(18.dp)) {
            listOf(Tweak.TODAY, Tweak.LATER, Tweak.TONIGHT, Tweak.TOMORROW, Tweak.NO_DATE).forEach { w ->
                DropdownMenuItem(text = { Text(w.label) }, onClick = { open = false; onMove(w) })
            }
        }
    }
}
