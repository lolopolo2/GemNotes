package com.appnotis.agenda.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Alarm
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.Place
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.appnotis.agenda.ai.TaskDraft
import com.appnotis.agenda.data.Fmt
import com.appnotis.agenda.ui.theme.Nx
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset

private val zone get() = ZoneId.systemDefault()

@Composable
fun glassFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = Nx.SoftBlue.copy(alpha = 0.6f),
    unfocusedBorderColor = Nx.Ink.copy(alpha = 0.10f),
    focusedContainerColor = Nx.Ink.copy(alpha = 0.04f),
    unfocusedContainerColor = Nx.Ink.copy(alpha = 0.03f),
    cursorColor = Nx.SoftBlue,
)

/** Editor de una tarea propuesta o existente: título, día, hora, aviso, lugar. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DraftEditor(draft: TaskDraft, onChange: (TaskDraft) -> Unit, onRemove: (() -> Unit)? = null) {
    var showDate by remember { mutableStateOf(false) }
    var showTime by remember { mutableStateOf(false) }

    val date: LocalDate? = draft.dueAt?.let { Fmt.date(it) }
    val time: LocalTime? = draft.dueAt?.let { Instant.ofEpochMilli(it).atZone(zone).toLocalTime() }

    fun setWhen(d: LocalDate?, t: LocalTime?) {
        val dd = d ?: LocalDate.now(zone)
        val tt = t ?: LocalTime.of(9, 0)
        onChange(draft.copy(dueAt = dd.atTime(tt).atZone(zone).toInstant().toEpochMilli()))
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = draft.title,
                onValueChange = { onChange(draft.copy(title = it)) },
                modifier = Modifier.weight(1f),
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                label = { Text("Tarea") },
                colors = glassFieldColors(),
                textStyle = MaterialTheme.typography.titleMedium,
            )
            if (onRemove != null) IconButton(onClick = onRemove) { Icon(Icons.Outlined.Close, "Quitar", tint = Nx.TextDim) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AssistChip(
                onClick = { showDate = true },
                label = { Text(draft.dueAt?.let { Fmt.day(it) } ?: "Sin fecha") },
                leadingIcon = { Icon(Icons.Outlined.CalendarMonth, null, Modifier.size(18.dp)) },
                colors = AssistChipDefaults.assistChipColors(containerColor = Nx.Ink.copy(alpha = 0.05f), labelColor = Nx.Text, leadingIconContentColor = Nx.SoftBlue),
                border = AssistChipDefaults.assistChipBorder(true, borderColor = Nx.Ink.copy(alpha = 0.1f)),
            )
            AssistChip(
                onClick = { showTime = true },
                label = { Text(draft.dueAt?.let { Fmt.time(it) } ?: "Sin hora") },
                leadingIcon = { Icon(Icons.Outlined.Schedule, null, Modifier.size(18.dp)) },
                colors = AssistChipDefaults.assistChipColors(containerColor = Nx.Ink.copy(alpha = 0.05f), labelColor = Nx.Text, leadingIconContentColor = Nx.Violet),
                border = AssistChipDefaults.assistChipBorder(true, borderColor = Nx.Ink.copy(alpha = 0.1f)),
            )
            if (draft.dueAt != null) IconButton(onClick = { onChange(draft.copy(dueAt = null)) }) {
                Icon(Icons.Outlined.Close, "Quitar hora", tint = Nx.TextFaint, modifier = Modifier.size(18.dp))
            }
        }
        if (draft.dueAt != null) {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.NotificationsActive, null, tint = Nx.Pink, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Avisarme", style = MaterialTheme.typography.labelMedium, color = Nx.TextDim)
                }
                @OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
                androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(0, 5, 15, 30, 60, 120).forEach { m ->
                        FilterChip(
                            selected = draft.remindBeforeMin == m,
                            onClick = { onChange(draft.copy(remindBeforeMin = m)) },
                            label = { Text(if (m == 0) "A la hora" else if (m < 60) "$m min antes" else "${m / 60} h antes") },
                            colors = FilterChipDefaults.filterChipColors(
                                containerColor = Nx.Ink.copy(alpha = 0.04f),
                                selectedContainerColor = Nx.SoftBlue.copy(alpha = 0.22f),
                                labelColor = Nx.TextDim, selectedLabelColor = Nx.Text,
                            ),
                        )
                    }
                }
            }
        }
        if (draft.dueAt != null) {
            val asAlarm = draft.alarm ?: com.appnotis.agenda.AppNotisApp.store.current.settings.alarmByDefault
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Formato", style = MaterialTheme.typography.labelMedium, color = Nx.TextDim, modifier = Modifier.padding(end = 4.dp))
                FilterChip(
                    selected = !asAlarm, onClick = { onChange(draft.copy(alarm = false)) },
                    label = { Text("Recordatorio") },
                    leadingIcon = { Icon(Icons.Outlined.NotificationsActive, null, Modifier.size(16.dp)) },
                )
                FilterChip(
                    selected = asAlarm, onClick = { onChange(draft.copy(alarm = true)) },
                    label = { Text("Alarma") },
                    leadingIcon = { Icon(Icons.Outlined.Alarm, null, Modifier.size(16.dp)) },
                )
            }
        }
        OutlinedTextField(
            value = draft.location.orEmpty(),
            onValueChange = { onChange(draft.copy(location = it.ifBlank { null })) },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            shape = RoundedCornerShape(16.dp),
            placeholder = { Text("Lugar (opcional)") },
            leadingIcon = { Icon(Icons.Outlined.Place, null, tint = Nx.TextFaint) },
            colors = glassFieldColors(),
        )
    }

    if (showDate) {
        val st = rememberDatePickerState(
            initialSelectedDateMillis = (date ?: LocalDate.now(zone)).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        )
        DatePickerDialog(
            onDismissRequest = { showDate = false },
            confirmButton = {
                TextButton(onClick = {
                    st.selectedDateMillis?.let { ms -> setWhen(Instant.ofEpochMilli(ms).atZone(ZoneOffset.UTC).toLocalDate(), time) }
                    showDate = false
                }) { Text("Aceptar") }
            },
            dismissButton = { TextButton(onClick = { showDate = false }) { Text("Cancelar") } },
        ) { DatePicker(st) }
    }
    if (showTime) {
        val now = LocalTime.now(zone)
        val st = rememberTimePickerState(time?.hour ?: (now.hour + 1) % 24, time?.minute ?: 0, is24Hour = true)
        AlertDialog(
            onDismissRequest = { showTime = false },
            confirmButton = {
                TextButton(onClick = { setWhen(date, LocalTime.of(st.hour, st.minute)); showTime = false }) { Text("Aceptar") }
            },
            dismissButton = { TextButton(onClick = { showTime = false }) { Text("Cancelar") } },
            text = { Column(Modifier.padding(top = 8.dp)) { TimePicker(st) } },
        )
    }
    Spacer(Modifier.height(2.dp))
}
