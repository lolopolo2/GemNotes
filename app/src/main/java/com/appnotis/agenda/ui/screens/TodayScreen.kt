package com.appnotis.agenda.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Event
import androidx.compose.runtime.collectAsState
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.appnotis.agenda.ai.TaskDraft
import com.appnotis.agenda.data.AppState
import com.appnotis.agenda.data.Fmt
import com.appnotis.agenda.data.Origin
import com.appnotis.agenda.data.SuggestionStatus
import com.appnotis.agenda.data.Task
import com.appnotis.agenda.notify.LiveProgress
import com.appnotis.agenda.ui.components.sparkleBurst
import com.appnotis.agenda.ui.components.GlassCard
import com.appnotis.agenda.ui.components.Pill
import com.appnotis.agenda.ui.components.ProgressRing
import com.appnotis.agenda.ui.components.Sparkle
import com.appnotis.agenda.ui.components.geminiGlow
import com.appnotis.agenda.ui.components.softShadow
import com.appnotis.agenda.ui.components.pressScale
import com.appnotis.agenda.ui.components.enterUp
import com.appnotis.agenda.ui.components.taskMotion
import com.appnotis.agenda.ui.theme.Nx
import java.time.LocalDate
import java.time.ZoneId

@Composable
fun TodayScreen(
    state: AppState,
    contentPadding: PaddingValues,
    onToggle: (Task) -> Unit,
    onEdit: (Task) -> Unit,
    onOpenSuggestions: () -> Unit,
    setupNeeded: Boolean = false,
    onSetup: () -> Unit = {},
) {
    val zone = ZoneId.systemDefault()
    val today = LocalDate.now(zone)
    val todayTasks = LiveProgress.todayTasks(state.tasks)
    val pendingToday = todayTasks.filter { !it.done }
    val doneToday = todayTasks.count { it.done }
    val next = pendingToday.firstOrNull()
    val pendingSuggestions = state.suggestions.count { it.status == SuggestionStatus.PENDING }

    // Eventos del calendario (solo si lo activaste en Ajustes): lo que queda de hoy y lo de mañana.
    val events by com.appnotis.agenda.calendar.CalendarRepo.events.collectAsState()
    val nowMs = System.currentTimeMillis()
    val calToday = events.filter { it.date == today && (it.allDay || it.end > nowMs) }
    val calTomorrow = events.filter { it.date == today.plusDays(1) }
    val tomorrow = state.tasks.filter { !it.done && it.dueAt != null && Fmt.date(it.dueAt) == today.plusDays(1) }.sortedBy { it.dueAt }
    val later = state.tasks.filter { !it.done && it.dueAt != null && Fmt.date(it.dueAt).isAfter(today.plusDays(1)) }.sortedBy { it.dueAt }
    val overdue = state.tasks.filter { !it.done && it.dueAt != null && Fmt.date(it.dueAt).isBefore(today) }.sortedBy { it.dueAt }
    val undated = state.tasks.filter { !it.done && it.dueAt == null && it !in todayTasks }.sortedByDescending { it.createdAt }
    val doneOther = state.tasks.filter { it.done && it !in todayTasks }.sortedByDescending { it.doneAt ?: 0 }.take(20)
    var showDone by remember { mutableStateOf(false) }

    LazyColumn(
        contentPadding = contentPadding,
        verticalArrangement = Arrangement.spacedBy(10.dp),

    ) {
        item {
            // Cabecera: «GemNotes» (la G la dibuja una estrella) y debajo la hora en vivo y la fecha.
            val clock by androidx.compose.runtime.produceState(System.currentTimeMillis()) {
                while (true) {
                    value = System.currentTimeMillis()
                    kotlinx.coroutines.delay(60_000 - value % 60_000 + 50)
                }
            }
            Column(Modifier.padding(top = 14.dp, bottom = 8.dp)) {
                com.appnotis.agenda.ui.components.GemNotesTitle()
                Spacer(Modifier.height(6.dp))
                Row(Modifier.enterUp(0), verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier
                            .clip(RoundedCornerShape(50))
                            .background(Nx.Card)
                            .border(1.dp, Nx.RimTop, RoundedCornerShape(50))
                            .padding(horizontal = 12.dp, vertical = 5.dp),
                    ) {
                        androidx.compose.animation.AnimatedContent(
                            Fmt.time(clock),
                            transitionSpec = {
                                (androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(300)) +
                                    androidx.compose.animation.slideInVertically { it / 2 })
                                    .togetherWith(androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(200)) +
                                        androidx.compose.animation.slideOutVertically { -it / 2 })
                            },
                            label = "clock",
                        ) { t -> Text(t, style = MaterialTheme.typography.titleSmall, color = Nx.Text, fontWeight = FontWeight.SemiBold) }
                    }
                    Spacer(Modifier.width(10.dp))
                    Text(Fmt.longDate(), style = MaterialTheme.typography.bodyMedium, color = Nx.TextDim)
                }
            }
        }
        item {
            GlassCard(Modifier.enterUp(1), highlighted = pendingToday.isNotEmpty(), tint = Nx.Blue, corner = 26.dp) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    // Al abrir, el anillo se llena desde cero; luego sigue cada cambio con suavidad.
                    val target = if (todayTasks.isEmpty()) 0f else doneToday / todayTasks.size.toFloat()
                    val ring = remember { androidx.compose.animation.core.Animatable(0f) }
                    androidx.compose.runtime.LaunchedEffect(target) {
                        ring.animateTo(target, androidx.compose.animation.core.tween(900, easing = androidx.compose.animation.core.CubicBezierEasing(0.2f, 0f, 0f, 1f)))
                    }
                    val allDone = todayTasks.isNotEmpty() && pendingToday.isEmpty()
                    // Sin nada para hoy, en vez del anillo vacío está Gemi (y de noche, dormida).
                    if (todayTasks.isEmpty()) {
                        val h = java.time.LocalTime.now().hour
                        com.appnotis.agenda.ui.components.Gemi(
                            size = 56.dp,
                            mood = if (h >= 23 || h < 7) com.appnotis.agenda.ui.components.Mood.Sleep else com.appnotis.agenda.ui.components.Mood.Idle,
                        )
                    } else
                    // Al terminar la última tarea del día, un estallido de destellos sale del anillo.
                    ProgressRing(ring.value, Modifier.sparkleBurst(if (allDone) todayTasks.size else null), size = 56.dp) {
                        // En el centro: lo que queda (el número sube o baja al cambiar) o un check que se dibuja.
                        androidx.compose.animation.AnimatedContent(
                            if (allDone) -1 else if (todayTasks.isEmpty()) -2 else pendingToday.size,
                            transitionSpec = {
                                val up = targetState < initialState
                                (androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(220, 80)) +
                                    androidx.compose.animation.slideInVertically(spring(dampingRatio = 0.7f, stiffness = 400f)) { if (up) it / 2 else -it / 2})
                                    .togetherWith(androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(120)) +
                                        androidx.compose.animation.slideOutVertically { if (up) -it / 2 else it / 2 })
                            },
                            label = "ringCenter",
                        ) { n ->
                            when (n) {
                                -1 -> com.appnotis.agenda.ui.components.DrawnCheck(size = 26.dp, color = MaterialTheme.colorScheme.primary, stroke = 3.dp, delayMs = 500)
                                -2 -> Sparkle(size = 22.dp)
                                else -> Text("$n", style = MaterialTheme.typography.titleLarge, color = Nx.Text)
                            }
                        }
                    }
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            when {
                                todayTasks.isEmpty() -> "Día despejado"
                                pendingToday.isEmpty() -> "¡Todo hecho por hoy!"
                                pendingToday.size == 1 -> "Hoy te queda 1 tarea"
                                else -> "Hoy tienes ${pendingToday.size} tareas"
                            },
                            style = MaterialTheme.typography.titleMedium, color = Nx.Text,
                        )
                        Text(
                            when {
                                next != null -> "Siguiente: ${next.title}${next.dueAt?.let { " · ${Fmt.time(it)}" } ?: ""}"
                                todayTasks.isEmpty() && calToday.isNotEmpty() -> calToday.first().let { e -> "En tu calendario: ${e.title}" + if (e.allDay) "" else " · ${Fmt.time(e.begin)}" }
                                todayTasks.isEmpty() -> "Escribe abajo lo que necesites recordar"
                                else -> "$doneToday de ${todayTasks.size} completadas"
                            },
                            style = MaterialTheme.typography.bodySmall, color = Nx.TextDim, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                if (pendingSuggestions > 0) {
                    Spacer(Modifier.height(12.dp))
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(50))
                            .background(MaterialTheme.colorScheme.primaryContainer)
                            .clickable(onClick = onOpenSuggestions)
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Sparkle(size = 16.dp)
                        Spacer(Modifier.width(10.dp))
                        Text(
                            if (pendingSuggestions == 1) "1 plan detectado en tus mensajes" else "$pendingSuggestions planes detectados",
                            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onPrimaryContainer, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f),
                        )
                        Icon(Icons.AutoMirrored.Outlined.ArrowForward, null, tint = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.size(18.dp))
                    }
                }
            }
        }

        if (setupNeeded) item {
            GlassCard(Modifier.fillMaxWidth().enterUp(2).clickable(onClick = onSetup), tint = Nx.Amber, corner = 20.dp, padding = 14.dp) {
                Text("Termina de configurar GemNotes", style = MaterialTheme.typography.titleSmall, color = Nx.Text)
                Text("Faltan permisos para leer mensajes, avisarte o mostrar la barra en vivo. Toca para revisarlos.", style = MaterialTheme.typography.bodySmall, color = Nx.TextDim)
            }
        }
        if (calToday.isNotEmpty() || calTomorrow.isNotEmpty()) {
            item { SectionHeader("En tu calendario") }
            items(calToday + calTomorrow, key = { "cal-${it.id}-${it.begin}" }) { EventRow(it, tomorrow = it.date != today, modifier = Modifier.animateItem()) }
        }
        if (overdue.isNotEmpty()) {
            item { SectionHeader("Atrasadas", Nx.Pink) }
            items(overdue, key = { it.id }) { TaskRow(it, false, onToggle, onEdit, showDay = true, modifier = Modifier.animateItem(placementSpec = TaskPlacement)) }
        }
        if (todayTasks.isNotEmpty()) {
            item { SectionHeader("Hoy") }
            items(todayTasks, key = { it.id }) { TaskRow(it, it.id == next?.id, onToggle, onEdit, modifier = Modifier.animateItem(placementSpec = TaskPlacement)) }
        }
        if (tomorrow.isNotEmpty()) {
            item { SectionHeader("Mañana") }
            items(tomorrow, key = { it.id }) { TaskRow(it, false, onToggle, onEdit, modifier = Modifier.animateItem(placementSpec = TaskPlacement)) }
        }
        if (later.isNotEmpty()) {
            item { SectionHeader("Próximamente") }
            items(later, key = { it.id }) { TaskRow(it, false, onToggle, onEdit, showDay = true, modifier = Modifier.animateItem(placementSpec = TaskPlacement)) }
        }
        if (undated.isNotEmpty()) {
            item { SectionHeader("Sin fecha") }
            items(undated, key = { it.id }) { TaskRow(it, false, onToggle, onEdit, modifier = Modifier.animateItem(placementSpec = TaskPlacement)) }
        }
        if (doneOther.isNotEmpty()) {
            item {
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { showDone = !showDone }.padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("COMPLETADAS (${doneOther.size})", style = MaterialTheme.typography.labelSmall, color = Nx.TextFaint, modifier = Modifier.weight(1f))
                    // La flecha gira (no cambia de golpe) al abrir y cerrar.
                    val turn by animateFloatAsState(if (showDone) 180f else 0f, spring(dampingRatio = 0.7f, stiffness = 500f), label = "chev")
                    Icon(Icons.Outlined.ExpandMore, if (showDone) "Ocultar completadas" else "Ver completadas", tint = Nx.TextFaint, modifier = Modifier.graphicsLayer { rotationZ = turn })
                }
            }
            if (showDone) items(doneOther, key = { it.id }) { TaskRow(it, false, onToggle, onEdit, showDay = true, modifier = Modifier.animateItem(placementSpec = TaskPlacement)) }
        }
        if (state.tasks.isEmpty()) {
            item { EmptyHint() }
        }
    }
}

/** Cuando una tarea entra o sale, las demás se recolocan con un muelle suave. */
private val TaskPlacement = spring<androidx.compose.ui.unit.IntOffset>(dampingRatio = 0.85f, stiffness = androidx.compose.animation.core.Spring.StiffnessMediumLow)

@Composable
private fun SectionHeader(text: String, color: Color = Nx.TextFaint) {
    Text(text.uppercase(), style = MaterialTheme.typography.labelSmall, color = color, modifier = Modifier.padding(top = 10.dp, start = 4.dp))
}

/** Un evento del calendario: solo se ve (tocarlo lo abre en tu app de calendario). */
@Composable
private fun EventRow(e: com.appnotis.agenda.calendar.CalendarRepo.Event, tomorrow: Boolean, modifier: Modifier = Modifier) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val press = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    Row(
        modifier
            .fillMaxWidth()
            .pressScale(press, 0.97f)
            .clip(RoundedCornerShape(20.dp))
            .background(Nx.Card)
            .clickable(press, androidx.compose.material3.ripple()) { runCatching { ctx.startActivity(com.appnotis.agenda.calendar.CalendarRepo.openIntent(e.id)) } }
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(4.dp).height(36.dp).clip(RoundedCornerShape(2.dp)).background(e.color?.let { Color(it) } ?: Nx.Blue))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(e.title, style = MaterialTheme.typography.bodyLarge, color = Nx.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                listOfNotNull(if (tomorrow) "Mañana" else null, if (e.allDay) "Todo el día" else "${Fmt.time(e.begin)} – ${Fmt.time(e.end)}", e.location).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall, color = Nx.TextDim, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(8.dp))
        Icon(Icons.Outlined.Event, "Abrir en el calendario", tint = Nx.TextFaint, modifier = Modifier.size(18.dp))
    }
}

@Composable
private fun EmptyHint() {
    GlassCard(Modifier.fillMaxWidth().padding(top = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            com.appnotis.agenda.ui.components.Gemi(size = 60.dp)
            Spacer(Modifier.width(10.dp))
            Column {
                Text("Cuéntale a Nano qué tienes que hacer", style = MaterialTheme.typography.titleSmall, color = Nx.Text)
                Text(
                    "“Recuérdame ponerme a estudiar a partir de las 2 y comprar pan a las 7”",
                    style = MaterialTheme.typography.bodySmall, color = Nx.TextDim,
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TaskRow(task: Task, isNext: Boolean, onToggle: (Task) -> Unit, onEdit: (Task) -> Unit, showDay: Boolean = false, modifier: Modifier = Modifier) {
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
            .geminiGlow(active = isNext, corner = 24.dp, glow = 6.dp, width = 1.dp, speedMs = 6000, alpha = 0.8f)
            .then(if (task.done) Modifier else Modifier.softShadow(shape, 3.dp))
            .clip(shape)
            .background(bg)
            .border(1.dp, if (isNext) Color.Transparent else Nx.RimTop, shape)
            .combinedClickable(interactionSource = press, indication = androidx.compose.material3.ripple(), onClick = { onEdit(task) }, onLongClick = toggle)
            .padding(horizontal = 14.dp, vertical = 12.dp),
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
                when (task.origin) {
                    Origin.MANUAL -> null
                    Origin.NOTIFICATION -> task.sourceApp?.let { "De $it" } ?: task.origin.label
                    else -> task.origin.label
                },
                if (task.snoozedUntil != null && !task.done) "Pospuesta a las ${Fmt.time(task.snoozedUntil)}" else null,
            ).joinToString(" · ")
            if (sub.isNotEmpty()) Text(sub, style = MaterialTheme.typography.bodySmall, color = Nx.TextFaint, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        task.dueAt?.let {
            Spacer(Modifier.width(8.dp))
            Pill(color = if (isNext) Nx.SoftBlue else Nx.Ink, filled = isNext) {
                Text(
                    if (showDay) Fmt.dayTime(it) else Fmt.time(it),
                    style = MaterialTheme.typography.labelMedium,
                    color = if (isNext) Nx.OnAccent else Nx.TextDim,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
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
fun TaskEditSheet(task: Task, onDismiss: () -> Unit, onSave: (Task) -> Unit, onDelete: (Task) -> Unit, onToggle: (Task) -> Unit) {
    var draft by remember(task.id) { mutableStateOf(TaskDraft(task.title, task.dueAt, task.remindBeforeMin, task.location, task.alarm)) }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 28.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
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
                    onSave(task.copy(title = draft.title.ifBlank { task.title }, dueAt = draft.dueAt, remindBeforeMin = draft.remindBeforeMin, location = draft.location, alarm = draft.alarm))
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
