package com.appnotis.agenda.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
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
import com.appnotis.agenda.ui.components.GlassCard
import com.appnotis.agenda.ui.components.Pill
import com.appnotis.agenda.ui.components.ProgressRing
import com.appnotis.agenda.ui.components.Sparkle
import com.appnotis.agenda.ui.components.geminiGlow
import com.appnotis.agenda.ui.components.softShadow
import com.appnotis.agenda.ui.components.pressScale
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
            Column(Modifier.padding(top = 12.dp, bottom = 6.dp)) {
                Text(Fmt.greeting(), style = MaterialTheme.typography.labelMedium, color = Nx.TextDim)
                Text("Mi agenda", style = MaterialTheme.typography.displaySmall, color = Nx.Text)
                Text(Fmt.longDate(), style = MaterialTheme.typography.bodyMedium, color = Nx.TextFaint)
            }
        }
        item {
            GlassCard(highlighted = pendingToday.isNotEmpty(), tint = Nx.Blue, corner = 26.dp) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val progress by animateFloatAsState(
                        if (todayTasks.isEmpty()) 0f else doneToday / todayTasks.size.toFloat(), spring(), label = "p"
                    )
                    ProgressRing(progress, size = 56.dp) {
                        Text("${pendingToday.size}", style = MaterialTheme.typography.titleLarge, color = Nx.Text)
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
            GlassCard(Modifier.fillMaxWidth().clickable(onClick = onSetup), tint = Nx.Amber, corner = 20.dp, padding = 14.dp) {
                Text("Termina de configurar GemNotes", style = MaterialTheme.typography.titleSmall, color = Nx.Text)
                Text("Faltan permisos para leer mensajes, avisarte o mostrar la barra en vivo. Toca para revisarlos.", style = MaterialTheme.typography.bodySmall, color = Nx.TextDim)
            }
        }
        if (overdue.isNotEmpty()) {
            item { SectionHeader("Atrasadas", Nx.Pink) }
            items(overdue, key = { it.id }) { TaskRow(it, false, onToggle, onEdit, showDay = true, modifier = Modifier.animateItem()) }
        }
        if (todayTasks.isNotEmpty()) {
            item { SectionHeader("Hoy") }
            items(todayTasks, key = { it.id }) { TaskRow(it, it.id == next?.id, onToggle, onEdit, modifier = Modifier.animateItem()) }
        }
        if (tomorrow.isNotEmpty()) {
            item { SectionHeader("Mañana") }
            items(tomorrow, key = { it.id }) { TaskRow(it, false, onToggle, onEdit, modifier = Modifier.animateItem()) }
        }
        if (later.isNotEmpty()) {
            item { SectionHeader("Próximamente") }
            items(later, key = { it.id }) { TaskRow(it, false, onToggle, onEdit, showDay = true, modifier = Modifier.animateItem()) }
        }
        if (undated.isNotEmpty()) {
            item { SectionHeader("Sin fecha") }
            items(undated, key = { it.id }) { TaskRow(it, false, onToggle, onEdit, modifier = Modifier.animateItem()) }
        }
        if (doneOther.isNotEmpty()) {
            item {
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { showDone = !showDone }.padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("COMPLETADAS (${doneOther.size})", style = MaterialTheme.typography.labelSmall, color = Nx.TextFaint, modifier = Modifier.weight(1f))
                    Icon(if (showDone) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore, null, tint = Nx.TextFaint)
                }
            }
            if (showDone) items(doneOther, key = { it.id }) { TaskRow(it, false, onToggle, onEdit, showDay = true, modifier = Modifier.animateItem()) }
        }
        if (state.tasks.isEmpty()) {
            item { EmptyHint() }
        }
    }
}

@Composable
private fun SectionHeader(text: String, color: Color = Nx.TextFaint) {
    Text(text.uppercase(), style = MaterialTheme.typography.labelSmall, color = color, modifier = Modifier.padding(top = 10.dp, start = 4.dp))
}

@Composable
private fun EmptyHint() {
    GlassCard(Modifier.fillMaxWidth().padding(top = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Sparkle(size = 22.dp)
            Spacer(Modifier.width(12.dp))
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

@Composable
private fun CheckCircle(done: Boolean, onClick: () -> Unit) {
    val scale by animateFloatAsState(if (done) 1f else 0.6f, spring(dampingRatio = 0.45f), label = "s")
    Box(
        Modifier
            .size(26.dp)
            .clip(CircleShape)
            .background(animateColorAsState(if (done) Nx.Green else Color.Transparent, label = "c").value)
            .border(1.6.dp, if (done) Color.Transparent else Nx.TextDim.copy(alpha = 0.6f), CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        AnimatedVisibility(done) {
            Icon(Icons.Outlined.Check, "Hecha", tint = Nx.OnGreen, modifier = Modifier.size(18.dp).scale(scale))
        }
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
