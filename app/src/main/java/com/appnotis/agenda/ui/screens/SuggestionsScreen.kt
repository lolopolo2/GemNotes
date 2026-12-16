package com.appnotis.agenda.ui.screens

import androidx.compose.animation.animateContentSize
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.appnotis.agenda.ai.TaskDraft
import com.appnotis.agenda.data.AppState
import com.appnotis.agenda.data.Fmt
import com.appnotis.agenda.data.Origin
import com.appnotis.agenda.data.Suggestion
import com.appnotis.agenda.data.SuggestionStatus
import com.appnotis.agenda.ui.components.GlassCard
import com.appnotis.agenda.ui.components.Pill
import com.appnotis.agenda.ui.components.Sparkle
import com.appnotis.agenda.ui.components.enterUp
import com.appnotis.agenda.ui.theme.Nx

@Composable
fun SuggestionsScreen(
    state: AppState,
    contentPadding: PaddingValues,
    listening: Boolean,
    onAccept: (String, TaskDraft?) -> Unit,
    onDismiss: (String) -> Unit,
    onOpenSettings: () -> Unit,
    onClearHistory: () -> Unit,
    onSetHistory: (Boolean) -> Unit,
) {
    val pending = state.suggestions.filter { it.status == SuggestionStatus.PENDING }
    val keepHistory = state.settings.planHistory
    val history = state.suggestions.filter { it.status != SuggestionStatus.PENDING }.take(30)
    var confirm by remember { mutableStateOf<Confirm?>(null) }

    LazyColumn(contentPadding = contentPadding, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Column(Modifier.padding(top = 12.dp, bottom = 4.dp).enterUp(0)) {
                Text("Planes detectados", style = MaterialTheme.typography.displaySmall, color = Nx.Text)
            }
        }
        if (!listening) item {
            GlassCard(Modifier.fillMaxWidth().enterUp(1), tint = Nx.Amber) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    // Gemi con antifaz: sin permiso no mira tus mensajes.
                    com.appnotis.agenda.ui.components.Gemi(size = 60.dp, mood = com.appnotis.agenda.ui.components.Mood.Private)
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text("El detector está apagado", style = MaterialTheme.typography.titleSmall, color = Nx.Text)
                        Text("Sin acceso a las notificaciones no leo nada. Actívalo para detectar planes en tus mensajes.", style = MaterialTheme.typography.bodySmall, color = Nx.TextDim)
                    }
                }
                TextButton(onClick = onOpenSettings, modifier = Modifier.align(Alignment.End)) { Text("Activar en Ajustes") }
            }
        }
        if (pending.isEmpty()) item {
            GlassCard(Modifier.fillMaxWidth().enterUp(1)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    // Sin planes, Gemi echa una siesta (tócala y se despierta un momento).
                    if (listening) {
                        com.appnotis.agenda.ui.components.Gemi(size = 60.dp, mood = com.appnotis.agenda.ui.components.Mood.Sleep)
                        Spacer(Modifier.width(10.dp))
                    } else {
                        Sparkle(size = 20.dp)
                        Spacer(Modifier.width(12.dp))
                    }
                    Text("Nada pendiente. Cuando alguien te proponga un plan, aparecerá aquí.", color = Nx.TextDim, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
        items(pending, key = { it.id }) { Box(Modifier.animateItem()) { SuggestionCard(it, onAccept, onDismiss) } }
        item(key = "history-head") {
            Row(Modifier.fillMaxWidth().animateItem().padding(top = 12.dp, start = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (keepHistory && history.isNotEmpty()) "HISTORIAL · ${history.size}" else "HISTORIAL",
                    style = MaterialTheme.typography.labelSmall, color = Nx.TextFaint, modifier = Modifier.weight(1f),
                )
                if (keepHistory && history.isNotEmpty()) TextButton(onClick = { confirm = Confirm.Clear }) {
                    Icon(Icons.Outlined.DeleteSweep, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Borrar")
                }
            }
        }
        if (keepHistory && history.isNotEmpty()) {
            // Todo el historial en una sola tarjeta, con separadores finos (como los grupos de Ajustes).
            item(key = "history") {
                Column(
                    Modifier
                        .animateItem()
                        .fillMaxWidth()
                        .clip(androidx.compose.foundation.shape.RoundedCornerShape(24.dp))
                        .background(Nx.Card)
                        .border(1.dp, Nx.RimTop, androidx.compose.foundation.shape.RoundedCornerShape(24.dp))
                        .padding(vertical = 6.dp),
                ) {
                    history.forEachIndexed { i, s ->
                        if (i > 0) Box(Modifier.padding(start = 66.dp, end = 16.dp).fillMaxWidth().height(1.dp).background(Nx.RimTop))
                        HistoryRow(s)
                    }
                }
            }
        }
        // Guardar o no el historial: siempre a mano, aunque esté vacío.
        item(key = "history-switch") {
            Row(
                Modifier.fillMaxWidth().animateItem()
                    .clip(androidx.compose.foundation.shape.RoundedCornerShape(24.dp))
                    .background(Nx.Card)
                    .border(1.dp, Nx.RimTop, androidx.compose.foundation.shape.RoundedCornerShape(24.dp))
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Outlined.History, null, tint = Nx.TextDim, modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f).animateContentSize()) {
                    Text("Guardar el historial", style = MaterialTheme.typography.bodyLarge, color = Nx.Text)
                    Text(
                        if (keepHistory) "Los planes que aceptas o ignoras se quedan aquí, solo en tu móvil."
                        else "Apagado: al aceptar o ignorar un plan, no se guarda nada.",
                        style = MaterialTheme.typography.bodySmall, color = Nx.TextFaint,
                    )
                }
                Spacer(Modifier.width(10.dp))
                Switch(checked = keepHistory, onCheckedChange = { on ->
                    if (!on && history.isNotEmpty()) confirm = Confirm.TurnOff else onSetHistory(on)
                })
            }
        }
    }

    confirm?.let { c ->
        AlertDialog(
            onDismissRequest = { confirm = null },
            icon = { Icon(if (c == Confirm.Clear) Icons.Outlined.DeleteSweep else Icons.Outlined.History, null) },
            title = { Text(if (c == Confirm.Clear) "¿Borrar el historial?" else "¿Apagar el historial?") },
            text = {
                Text(
                    (if (history.size == 1) "Se borra el plan ya resuelto" else "Se borran los ${history.size} planes ya resueltos") +
                        (if (c == Confirm.Clear) "." else " y, desde ahora, no se guardan los nuevos.") +
                        " Tus tareas y los planes pendientes no se tocan.",
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    if (c == Confirm.Clear) onClearHistory() else onSetHistory(false)
                    confirm = null
                }) { Text(if (c == Confirm.Clear) "Borrar" else "Apagar y borrar") }
            },
            dismissButton = { TextButton(onClick = { confirm = null }) { Text("Cancelar") } },
        )
    }
}

private enum class Confirm { Clear, TurnOff }

/** Una línea del historial: inicial de la app en un círculo y, si se guardó, un check verde encima. */
@Composable
private fun HistoryRow(s: Suggestion) {
    val saved = s.status == SuggestionStatus.ACCEPTED
    // La inicial de quien escribió (si no, la de la app): así no salen todas con la "W" de WhatsApp.
    val who = (if (s.origin == Origin.SCREENSHOT) "Captura" else s.sender ?: s.sourceApp ?: "?")
        .trim().firstOrNull { it.isLetterOrDigit() }?.uppercase() ?: "·"
    val cs = MaterialTheme.colorScheme
    val tone = listOf(cs.surfaceContainerHighest, cs.secondaryContainer, cs.tertiaryContainer)[(who.hashCode() and 0x7fffffff) % 3]
    val onTone = listOf(Nx.TextDim, cs.onSecondaryContainer, cs.onTertiaryContainer)[(who.hashCode() and 0x7fffffff) % 3]
    Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(38.dp)) {
            Box(
                Modifier.size(38.dp).clip(androidx.compose.foundation.shape.CircleShape)
                    .background(if (saved) cs.primaryContainer else tone),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    who, style = MaterialTheme.typography.titleSmall,
                    color = if (saved) cs.onPrimaryContainer else onTone,
                )
            }
            if (saved) Box(
                Modifier.align(Alignment.BottomEnd).size(16.dp).clip(androidx.compose.foundation.shape.CircleShape)
                    .background(Nx.Card).padding(2.dp).clip(androidx.compose.foundation.shape.CircleShape).background(Nx.Green),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Outlined.Check, "Guardado", tint = Nx.OnGreen, modifier = Modifier.size(10.dp))
            }
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                s.title, style = MaterialTheme.typography.bodyLarge, color = if (saved) Nx.Text else Nx.TextDim,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            Text(
                listOfNotNull(s.sender, s.sourceApp, s.dueAt?.let { Fmt.dayTime(it) }).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall, color = Nx.TextFaint, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
fun SuggestionCard(s: Suggestion, onAccept: (String, TaskDraft?) -> Unit, onDismiss: (String) -> Unit) {
    var editing by remember(s.id) { mutableStateOf(false) }
    var draft by remember(s.id, s.title, s.dueAt) { mutableStateOf(TaskDraft(s.title, s.dueAt, s.remindBeforeMin, s.location)) }

    GlassCard(Modifier.fillMaxWidth().animateContentSize(), highlighted = true, tint = Nx.Blue, corner = 26.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Sparkle(size = 14.dp)
            Spacer(Modifier.width(6.dp))
            Text("Agenda · plan detectado", style = MaterialTheme.typography.labelMedium, color = Nx.SoftBlue, modifier = Modifier.weight(1f))
            if (!s.byNano) Pill(color = Nx.Amber) { Text("reglas", style = MaterialTheme.typography.labelSmall, color = Nx.Amber) }
        }
        Spacer(Modifier.height(8.dp))
        if (editing) {
            DraftEditor(draft, onChange = { draft = it })
        } else {
            Text(
                s.dueAt?.let { Fmt.dayTime(it) } ?: s.title,
                style = MaterialTheme.typography.headlineSmall, color = Nx.Text,
            )
            val line = listOfNotNull(
                if (s.dueAt != null) s.title else null,
                s.location?.takeIf { it != s.title },
                s.dueAt?.takeIf { s.remindBeforeMin > 0 }?.let { "aviso a las ${Fmt.time(it - s.remindBeforeMin * 60_000L)}" },
            ).joinToString(" · ")
            if (line.isNotEmpty()) Text(line, style = MaterialTheme.typography.bodyMedium, color = Nx.TextDim)
        }
        Spacer(Modifier.height(10.dp))
        val from = if (s.origin == Origin.SCREENSHOT) "Captura de pantalla" else listOfNotNull(s.sender, s.sourceApp).joinToString(" · ")
        Text(
            "$from: “${s.originalText.take(180)}”",
            style = MaterialTheme.typography.bodySmall, color = Nx.TextFaint, maxLines = 3, overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            GradientButton("Crear alarma") { onAccept(s.id, if (editing) draft else null) }
            OutlinedButton(onClick = { onDismiss(s.id) }) { Text("Ignorar") }
            Spacer(Modifier.weight(1f))
            if (!editing) TextButton(onClick = { editing = true }) {
                Icon(Icons.Outlined.Edit, "Editar", Modifier.size(18.dp))
            }
        }
    }
}
