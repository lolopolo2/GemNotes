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
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.Icon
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
import com.appnotis.agenda.ui.theme.Nx

@Composable
fun SuggestionsScreen(
    state: AppState,
    contentPadding: PaddingValues,
    listening: Boolean,
    onAccept: (String, TaskDraft?) -> Unit,
    onDismiss: (String) -> Unit,
    onOpenSettings: () -> Unit,
) {
    val pending = state.suggestions.filter { it.status == SuggestionStatus.PENDING }
    val history = state.suggestions.filter { it.status != SuggestionStatus.PENDING }.take(30)

    LazyColumn(contentPadding = contentPadding, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Column(Modifier.padding(top = 12.dp, bottom = 4.dp)) {
                Text("Planes detectados", style = MaterialTheme.typography.displaySmall, color = Nx.Text)
                Text(
                    "Nano lee tus mensajes en el móvil y te propone recordatorios. Tú decides.",
                    style = MaterialTheme.typography.bodyMedium, color = Nx.TextDim,
                )
            }
        }
        if (!listening) item {
            GlassCard(Modifier.fillMaxWidth(), tint = Nx.Amber) {
                Text("El detector está apagado", style = MaterialTheme.typography.titleSmall, color = Nx.Text)
                Text("Dale acceso a las notificaciones para que pueda leer tus mensajes (en local).", style = MaterialTheme.typography.bodySmall, color = Nx.TextDim)
                TextButton(onClick = onOpenSettings) { Text("Activar en Ajustes") }
            }
        }
        if (pending.isEmpty()) item {
            GlassCard(Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Sparkle(size = 20.dp)
                    Spacer(Modifier.width(12.dp))
                    Text("Nada pendiente. Cuando alguien te proponga un plan, aparecerá aquí.", color = Nx.TextDim, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
        items(pending, key = { it.id }) { Box(Modifier.animateItem()) { SuggestionCard(it, onAccept, onDismiss) } }
        if (history.isNotEmpty()) {
            item { Text("HISTORIAL", style = MaterialTheme.typography.labelSmall, color = Nx.TextFaint, modifier = Modifier.padding(top = 12.dp, start = 4.dp)) }
            items(history, key = { it.id }) { s ->
                Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(if (s.status == SuggestionStatus.ACCEPTED) "✓" else "–", color = if (s.status == SuggestionStatus.ACCEPTED) Nx.Green else Nx.TextFaint)
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(s.title, style = MaterialTheme.typography.bodyMedium, color = Nx.TextDim, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(listOfNotNull(s.sender, s.sourceApp, s.dueAt?.let { Fmt.dayTime(it) }).joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = Nx.TextFaint, maxLines = 1)
                    }
                }
            }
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
        Spacer(Modifier.height(6.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.Lock, null, tint = Nx.TextFaint, modifier = Modifier.size(12.dp))
            Spacer(Modifier.width(4.dp))
            Text("Analizado en tu móvil. El mensaje no sale.", style = MaterialTheme.typography.labelSmall, color = Nx.TextFaint)
        }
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
