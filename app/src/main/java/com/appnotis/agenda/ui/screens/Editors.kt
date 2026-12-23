package com.appnotis.agenda.ui.screens

import androidx.compose.material.icons.outlined.HourglassTop
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Alarm
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.Place
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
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
import androidx.compose.ui.unit.dp
import com.appnotis.agenda.ai.TaskDraft
import com.appnotis.agenda.data.Fmt
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material.icons.outlined.Event
import androidx.compose.material.icons.outlined.Repeat
import androidx.compose.material3.InputChip
import androidx.compose.material3.Switch
import androidx.compose.ui.graphics.vector.ImageVector
import com.appnotis.agenda.AppNotisApp
import com.appnotis.agenda.data.Repeat
import com.appnotis.agenda.notify.Notifier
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

/** Editor de una tarea: título, día, hora, aviso, formato, repetición, calendario y lugar. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun DraftEditor(draft: TaskDraft, onChange: (TaskDraft) -> Unit) {
    var showDate by remember { mutableStateOf(false) }
    var showTime by remember { mutableStateOf(false) }

    val date: LocalDate? = draft.dueAt?.let { Fmt.date(it) }
    val time: LocalTime? = draft.dueAt?.takeIf { !draft.noTime }?.let { Instant.ofEpochMilli(it).atZone(zone).toLocalTime() }

    /** Día sin hora, o día y hora (si solo eliges la hora, es hoy). */
    fun setWhen(d: LocalDate?, t: LocalTime?) {
        val day = d ?: LocalDate.now(zone)
        onChange(
            if (t == null) draft.copy(dueAt = Fmt.endOfDay(day), noTime = true, remindBeforeMin = 0)
            else draft.copy(dueAt = day.atTime(t).atZone(zone).toInstant().toEpochMilli(), noTime = false),
        )
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        OutlinedTextField(
            value = draft.title,
            onValueChange = { onChange(draft.copy(title = it)) },
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            label = { Text("Tarea") },
            maxLines = 3,
            colors = glassFieldColors(),
            textStyle = MaterialTheme.typography.titleMedium,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            InputChip(
                selected = date != null, onClick = { showDate = true },
                label = { Text(draft.dueAt?.let { Fmt.day(it) } ?: "Sin fecha") },
                leadingIcon = { Icon(Icons.Outlined.CalendarMonth, null, Modifier.size(18.dp)) },
                trailingIcon = if (date != null) ({ ClearIcon("Quitar la fecha") { onChange(draft.copy(dueAt = null, noTime = false, repeat = null, calendar = false, countdown = false)) } }) else null,
            )
            InputChip(
                selected = time != null, onClick = { showTime = true },
                label = { Text(if (time != null) Fmt.time(draft.dueAt!!) else "Sin hora") },
                leadingIcon = { Icon(Icons.Outlined.Schedule, null, Modifier.size(18.dp)) },
                trailingIcon = if (time != null) ({ ClearIcon("Quitar la hora") { setWhen(date, null) } }) else null,
            )
        }
        if (time != null) Section(Icons.Outlined.NotificationsActive, "Avisarme") {
            listOf(0, 5, 15, 30, 60, 120, 24 * 60).forEach { m ->
                FilterChip(
                    selected = draft.remindBeforeMin == m, onClick = { onChange(draft.copy(remindBeforeMin = m)) },
                    label = { Text(if (m == 0) "A la hora" else "${Notifier.lead(m)} antes") },
                )
            }
        }
        if (date != null) {
            val asAlarm = draft.alarm ?: AppNotisApp.store.current.settings.alarmByDefault
            Section(Icons.Outlined.Alarm, "Formato") {
                FilterChip(selected = !asAlarm, onClick = { onChange(draft.copy(alarm = false)) }, label = { Text("Recordatorio") })
                FilterChip(selected = asAlarm, onClick = { onChange(draft.copy(alarm = true)) }, label = { Text("Alarma") })
            }
            Section(Icons.Outlined.Repeat, "Repetir") {
                FilterChip(selected = draft.repeat == null, onClick = { onChange(draft.copy(repeat = null)) }, label = { Text("No") })
                Repeat.entries.forEach { r ->
                    FilterChip(selected = draft.repeat == r, onClick = { onChange(draft.copy(repeat = r)) }, label = { Text(r.label) })
                }
            }
            // Para lo que es hoy no hay nada que contar.
            if (date.isAfter(LocalDate.now(zone))) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.HourglassTop, null, tint = Nx.SoftBlue, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Column(Modifier.weight(1f)) {
                    Text("Cuenta atrás", style = MaterialTheme.typography.bodyLarge, color = Nx.Text)
                    Text("${Fmt.left(draft.dueAt!!)}. Sale en Hoy y en el widget", style = MaterialTheme.typography.bodySmall, color = Nx.TextDim)
                }
                Switch(checked = draft.countdown, onCheckedChange = { onChange(draft.copy(countdown = it)) })
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.Event, null, tint = Nx.SoftBlue, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Column(Modifier.weight(1f)) {
                    Text("Google Calendar", style = MaterialTheme.typography.bodyLarge, color = Nx.Text)
                    Text("Si cambias la tarea o la borras, el evento también", style = MaterialTheme.typography.bodySmall, color = Nx.TextDim)
                }
                Switch(checked = draft.calendar, onCheckedChange = { onChange(draft.copy(calendar = it)) })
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
            initialSelectedDateMillis = (date ?: LocalDate.now(zone)).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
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
            confirmButton = { TextButton(onClick = { setWhen(date, LocalTime.of(st.hour, st.minute)); showTime = false }) { Text("Aceptar") } },
            dismissButton = { TextButton(onClick = { showTime = false }) { Text("Cancelar") } },
            text = { Column(Modifier.padding(top = 8.dp)) { TimePicker(st) } },
        )
    }
}

@Composable
private fun ClearIcon(label: String, onClick: () -> Unit) =
    Icon(Icons.Outlined.Close, label, Modifier.size(18.dp).clickable(onClick = onClick))

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Section(icon: ImageVector, title: String, chips: @Composable () -> Unit) {
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, tint = Nx.SoftBlue, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(8.dp))
            Text(title, style = MaterialTheme.typography.labelMedium, color = Nx.TextDim)
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) { chips() }
    }
}
