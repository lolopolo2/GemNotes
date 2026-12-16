package com.appnotis.agenda.ui.screens

import android.content.pm.PackageManager
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Widgets
import androidx.compose.material3.Icon
import androidx.compose.animation.animateContentSize
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.appnotis.agenda.ai.NanoEngine
import com.appnotis.agenda.data.AppState
import com.appnotis.agenda.data.Settings
import com.appnotis.agenda.ui.Permissions
import com.appnotis.agenda.ui.components.GlassCard
import com.appnotis.agenda.ui.components.Bubbles
import com.appnotis.agenda.ui.components.Sparkle
import com.appnotis.agenda.ui.theme.Nx

@Composable
fun SettingsScreen(
    state: AppState,
    perms: Permissions.Snapshot,
    nanoStatus: NanoEngine.Status,
    nanoModel: String?,
    nanoBytes: Long?,
    busy: Boolean,
    contentPadding: PaddingValues,
    onPermission: (Permissions.Kind) -> Unit,
    onDownloadNano: () -> Unit,
    onSettings: ((Settings) -> Settings) -> Unit,
    onTestLive: () -> Unit,
    onTestDetector: (String) -> Unit,
    onDeleteTasks: (Boolean?) -> Unit = {},
    onPlanHistory: (Boolean) -> Unit = {},
) {
    val s = state.settings
    val ctx = LocalContext.current
    // Solo un grupo abierto a la vez: la pantalla se lee de un vistazo y se abre lo que buscas.
    var open by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf<String?>(null) }
    val toggle: (String) -> Unit = { k -> open = if (open == k) null else k }
    LazyColumn(contentPadding = contentPadding, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Text("Ajustes", style = MaterialTheme.typography.displaySmall, color = Nx.Text, modifier = Modifier.padding(top = 12.dp, bottom = 4.dp))
        }
        // ---- Gemini Nano ----
        item {
            GlassCard(Modifier.fillMaxWidth(), highlighted = nanoStatus == NanoEngine.Status.AVAILABLE, tint = Nx.Violet) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (nanoStatus == NanoEngine.Status.DOWNLOADING || nanoStatus == NanoEngine.Status.CHECKING) com.appnotis.agenda.ui.components.AiLoader(size = 28.dp, state = com.appnotis.agenda.ui.components.AiState.SEARCHING) else Sparkle(size = 22.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Gemini Nano", style = MaterialTheme.typography.titleMedium, color = Nx.Text)
                        Text(nanoStatus.label + (nanoModel?.let { " · $it" } ?: ""), style = MaterialTheme.typography.bodySmall, color = Nx.TextDim)
                    }
                }
                if (nanoStatus == NanoEngine.Status.DOWNLOADABLE) {
                    Spacer(Modifier.height(10.dp))
                    GradientButton("Descargar modelo", onClick = onDownloadNano)
                }
                if (nanoStatus == NanoEngine.Status.DOWNLOADING) {
                    Spacer(Modifier.height(10.dp))
                    LinearProgressIndicator(Modifier.fillMaxWidth(), color = Nx.Violet)
                    nanoBytes?.let { Text("${it / 1_048_576} MB", style = MaterialTheme.typography.bodySmall, color = Nx.TextFaint) }
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    "Todo se procesa con AICore dentro del Pixel. Android solo deja usar Nano con la app abierta, así que en segundo plano se usan reglas locales y Nano repasa las propuestas al abrir la app.",
                    style = MaterialTheme.typography.bodySmall, color = Nx.TextFaint,
                )
            }
        }
        // ---- Permisos ----
        item(key = "perms") {
            val shown = listOfNotNull(perms.listener, perms.accessibility, perms.post, perms.promoted.takeIf { s.liveEnabled }, perms.exact, perms.media.takeIf { s.screenshotsEnabled }, perms.fullScreen)
            val ok = shown.count { it }
            Group(
                "perms", open, toggle, Icons.Outlined.Shield, if (ok == shown.size) Nx.Green else Nx.Amber,
                "Permisos", if (ok == shown.size) "Todo listo · ${shown.size} activados" else "$ok de ${shown.size} activados · toca para revisar",
            ) {
                item(0.dp) {
                    Text(
                        "Toca uno para abrir su ajuste de Android y activarlo o quitarlo.",
                        style = MaterialTheme.typography.bodySmall, color = Nx.TextDim,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    )
                }
                item(0.dp) { PermRow("Leer notificaciones", "Para detectar planes en tus mensajes", perms.listener) { onPermission(Permissions.Kind.LISTENER) } }
                item(0.dp) { PermRow("Píldora en pantalla", "Accesibilidad: propone el recordatorio al instante, también dentro del chat", perms.accessibility) { onPermission(Permissions.Kind.ACCESSIBILITY) } }
                item(0.dp) { PermRow("Mostrar notificaciones", "Recordatorios y propuestas", perms.post) { onPermission(Permissions.Kind.POST) } }
                if (s.liveEnabled) item(0.dp) { PermRow("Live Updates", "Barra de progreso en la pantalla de bloqueo", perms.promoted) { onPermission(Permissions.Kind.PROMOTED) } }
                item(0.dp) { PermRow("Alarmas exactas", "Para que el aviso suene a la hora justa", perms.exact) { onPermission(Permissions.Kind.EXACT) } }
                if (s.screenshotsEnabled) item(0.dp) { PermRow("Fotos (capturas)", "Para las capturas inteligentes", perms.media) { onPermission(Permissions.Kind.MEDIA) } }
                item(0.dp) { PermRow("Pantalla completa", "Para las tareas en formato alarma", perms.fullScreen) { onPermission(Permissions.Kind.FULLSCREEN) } }
            }
        }
        // ---- Detector de planes ----
        item(key = "detector") {
            val pm = ctx.packageManager
            val installed = remember(s.watchedApps) {
                (Settings.KNOWN_APPS + s.watchedApps).distinct().mapNotNull { pkg ->
                    runCatching { pkg to pm.getApplicationLabel(pm.getApplicationInfo(pkg, PackageManager.ApplicationInfoFlags.of(0))).toString() }.getOrNull()
                }.sortedBy { it.second }
            }
            val reading = installed.filter { it.first in s.watchedApps }.map { it.second }
            Group(
                "detector", open, toggle, Icons.Outlined.AutoAwesome, Nx.Violet, "Detector de planes",
                if (!s.listenEnabled) "Apagado"
                else listOf(
                    if (reading.isEmpty()) "Ninguna app" else reading.take(2).joinToString(", ") + if (reading.size > 2) " y ${reading.size - 2} más" else "",
                    if (s.planHistory) "con historial" else "sin historial",
                ).joinToString(" · "),
            ) {
                item { ToggleRow("Analizar mensajes", s.listenEnabled) { v -> onSettings { it.copy(listenEnabled = v) } } }
                item { ToggleRow("Analizar capturas nuevas", s.screenshotsEnabled) { v -> onSettings { it.copy(screenshotsEnabled = v) } } }
                item {
                    ToggleRow("Guardar el historial de planes", s.planHistory, onPlanHistory)
                    Text(
                        "Los planes que aceptas o ignoras se quedan en la pestaña Planes, solo en tu móvil. Al apagarlo se borra el que hay.",
                        color = Nx.TextFaint, style = MaterialTheme.typography.bodySmall,
                    )
                }
                item {
                    Text("Apps que se leen", style = MaterialTheme.typography.titleSmall, color = Nx.Text)
                    if (installed.isEmpty()) Text("No encuentro apps de mensajería instaladas.", color = Nx.TextDim, style = MaterialTheme.typography.bodySmall)
                    installed.forEach { (pkg, label) ->
                        ToggleRow(label, pkg in s.watchedApps) { v ->
                            onSettings { it.copy(watchedApps = if (v) it.watchedApps + pkg else it.watchedApps - pkg) }
                        }
                    }
                }
            }
        }
        // ---- Inicio y widgets ----
        item(key = "widget") {
            val extras = listOfNotNull(
                "códigos".takeIf { s.codesInWidget }, "avisos".takeIf { s.alertsInWidget },
                "calendario".takeIf { s.calendar }, "resumen nocturno".takeIf { s.nightDigest },
            )
            Group(
                "widget", open, toggle, Icons.Outlined.Widgets, Nx.SoftBlue, "Inicio y widgets",
                (if (s.widgetStyle == "expressive") "Expressive" else "Refinado") + if (extras.isEmpty()) "" else " · " + (if (extras.size > 2) extras.take(2).joinToString(", ") + " y ${extras.size - 2} más" else extras.joinToString(" y ")),
            ) {
                item {
                    Text("Estilo del widget", color = Nx.Text, style = MaterialTheme.typography.bodyLarge)
                    Text("Siempre con los colores del sistema. Cambia al momento en la pantalla de inicio.", color = Nx.TextDim, style = MaterialTheme.typography.bodySmall)
                    Spacer(Modifier.height(10.dp))
                    WidgetStyleRow(s.widgetStyle) { st -> onSettings { it.copy(widgetStyle = st) } }
                }
                item {
                    ToggleRow("Códigos de verificación", s.codesInWidget) { v -> onSettings { it.copy(codesInWidget = v) } }
                    Text(
                        "Si llega un código (Gmail, SMS, el banco…), el widget lo enseña con un botón para copiarlo. Se queda solo en memoria, caduca en unos minutos y nunca se guarda ni sale del móvil.",
                        color = Nx.TextFaint, style = MaterialTheme.typography.bodySmall,
                    )
                }
                item {
                    ToggleRow("Avisos importantes", s.alertsInWidget) { v -> onSettings { it.copy(alertsInWidget = v) } }
                    Text(
                        "Llamadas perdidas, movimientos y alertas del banco, la linterna encendida (con un botón para apagarla) y la batería casi agotada salen en el widget antes que tu día. Se detectan con reglas en el móvil, solo en memoria, y se quitan solos al quitar la notificación.",
                        color = Nx.TextFaint, style = MaterialTheme.typography.bodySmall,
                    )
                }
                item {
                    // Permiso opcional: solo se pide al activar el interruptor.
                    var calOk by remember { mutableStateOf(com.appnotis.agenda.calendar.CalendarRepo.granted(ctx)) }
                    val askCal = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestPermission()) { ok ->
                        calOk = ok
                        if (ok) onSettings { it.copy(calendar = true) }
                        else android.widget.Toast.makeText(ctx, "Sin permiso no puedo leer el calendario. Puedes darlo en Ajustes del sistema > Apps > GemNotes > Permisos.", android.widget.Toast.LENGTH_LONG).show()
                    }
                    ToggleRow("Eventos del calendario", s.calendar && calOk) { v ->
                        when {
                            !v -> onSettings { it.copy(calendar = false) }
                            com.appnotis.agenda.calendar.CalendarRepo.granted(ctx) -> { calOk = true; onSettings { it.copy(calendar = true) } }
                            else -> askCal.launch(android.Manifest.permission.READ_CALENDAR)
                        }
                    }
                    Text(
                        "Lee los eventos de hoy y mañana de tu calendario (Google Calendar y los demás del móvil) para enseñarlos en Hoy y en los widgets, ordenados con tus tareas. Pide el permiso «Calendario»: solo lectura, no cambia nada y no sale del móvil.",
                        color = Nx.TextFaint, style = MaterialTheme.typography.bodySmall,
                    )
                }
                item {
                    ToggleRow("Resumen al despertar", s.nightDigest) { v -> onSettings { it.copy(nightDigest = v) } }
                    Text(
                        "Con la pantalla apagada, guarda el texto de los avisos que llegan. Si pasas 5 horas o más sin usar el móvil, al desbloquearlo el widget te resume lo importante (con Gemini Nano al abrir la app). Todo se queda en el móvil y se borra solo en un día y medio.",
                        color = Nx.TextFaint, style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        }
        // ---- Aspecto ----
        item(key = "look") {
            Group(
                "look", open, toggle, Icons.Outlined.Palette, Nx.Pink, "Aspecto",
                "Color: " + com.appnotis.agenda.ui.theme.Palette.of(s.themeColor).label,
            ) {
                item {
                    Text("Color de la app", color = Nx.Text, style = MaterialTheme.typography.bodyLarge)
                    Text("Se aplica igual en tema claro y oscuro. «Sistema» usa los colores de Android, como los widgets.", color = Nx.TextDim, style = MaterialTheme.typography.bodySmall)
                    Spacer(Modifier.height(10.dp))
                    PaletteRow(s.themeColor) { key -> onSettings { it.copy(themeColor = key) } }
                }
            }
        }
        // ---- Avisos ----
        item(key = "alerts") {
            Group(
                "alerts", open, toggle, Icons.Outlined.NotificationsActive, Nx.Amber, "Avisos y recordatorios",
                listOf(
                    if (s.alarmByDefault) "Como alarma" else "Notificación",
                    if (s.liveEveryHours == 0) "sin recordatorios" else if (s.liveEveryHours == 1) "repaso cada hora" else "repaso cada ${s.liveEveryHours} h",
                ).joinToString(" · "),
            ) {
                item {
                    ToggleRow("Tareas nuevas como alarma", s.alarmByDefault) { v -> onSettings { it.copy(alarmByDefault = v) } }
                    Text("Alarma = pantalla completa con sonido hasta que la atiendas. Puedes cambiarlo en cada tarea al editarla.", color = Nx.TextDim, style = MaterialTheme.typography.bodySmall)
                    if (!perms.fullScreen) PermRow("Pantalla completa", "Necesario para el formato alarma", false) { onPermission(Permissions.Kind.FULLSCREEN) }
                }
                item {
                    Text("Si lo quitas sin hacerlo, vuelve a avisar en…", color = Nx.Text, style = MaterialTheme.typography.bodyLarge)
                    Text("Si quitas o abres un aviso y la tarea sigue sin marcar, te lo recuerda otra vez pasado este tiempo, hasta 3 veces o hasta que pulses «Hecho».", color = Nx.TextDim, style = MaterialTheme.typography.bodySmall)
                    ChoiceChips(listOf(0 to "Nunca", 15 to "15 min", 30 to "30 min", 60 to "1 h"), s.renotifyMin) { v ->
                        onSettings { it.copy(renotifyMin = v) }
                    }
                }
                item {
                    Text("Recordarte lo que te queda", color = Nx.Text, style = MaterialTheme.typography.bodyLarge)
                    Text("Un aviso silencioso con tus tareas pendientes de hoy, cada cierto tiempo (de 8:00 a 23:00 y solo si te queda algo).", color = Nx.TextDim, style = MaterialTheme.typography.bodySmall)
                    ChoiceChips(listOf(0 to "Nunca", 1 to "Cada hora", 2 to "Cada 2 h", 3 to "Cada 3 h", 4 to "Cada 4 h"), s.liveEveryHours) { v ->
                        onSettings { it.copy(liveEveryHours = v) }
                    }
                }
                item {
                    ToggleRow("Usar Live Update", s.liveEnabled) { v -> onSettings { it.copy(liveEnabled = v) } }
                    Text("En vez del aviso normal, una barra de progreso en la barra de estado y la pantalla de bloqueo (también al completar algo).", color = Nx.TextDim, style = MaterialTheme.typography.bodySmall)
                    if (s.liveEnabled) {
                        Spacer(Modifier.height(10.dp))
                        Text("Tiempo en pantalla", color = Nx.Text, style = MaterialTheme.typography.bodyMedium)
                        Text("Se queda hasta que la quites o hasta que pase este tiempo.", color = Nx.TextDim, style = MaterialTheme.typography.bodySmall)
                        ChoiceChips(listOf(15 to "15 s", 30 to "30 s", 60 to "1 min", 120 to "2 min", 300 to "5 min", 600 to "10 min", 900 to "15 min", 1800 to "30 min"), s.liveUpdateSeconds) { v ->
                            onSettings { it.copy(liveUpdateSeconds = v) }
                        }
                    }
                }
                item {
                    Text("Posponer: ${s.snoozeMinutes} min", color = Nx.Text, style = MaterialTheme.typography.bodyLarge)
                    Slider(
                        value = s.snoozeMinutes.toFloat(), onValueChange = { v -> onSettings { it.copy(snoozeMinutes = v.toInt().coerceAtLeast(1)) } },
                        valueRange = 1f..60f,
                        colors = SliderDefaults.colors(thumbColor = Nx.SoftBlue, activeTrackColor = Nx.Violet),
                    )
                    OutlinedButton(onClick = onTestLive) { Text(if (s.liveEnabled) "Probar Live Update" else "Probar aviso") }
                }
            }
        }
        // ---- Datos y pruebas ----
        item(key = "data") {
            var ask by remember { mutableStateOf<Int?>(null) } // 0 completadas, 1 pendientes, 2 todas
            var sample by remember { mutableStateOf("¿Quedamos mañana a las 5 en la biblioteca para repasar?") }
            val done = state.tasks.count { it.done }
            val pending = state.tasks.size - done
            Group(
                "data", open, toggle, Icons.Outlined.Inventory2, Nx.TextDim, "Datos y pruebas",
                "${state.tasks.size} ${if (state.tasks.size == 1) "tarea guardada" else "tareas guardadas"} · todo en tu móvil",
            ) {
                item {
                    Text("Limpiar agenda", color = Nx.Text, style = MaterialTheme.typography.bodyLarge)
                    Text("Borra tareas de golpe. Se cancelan también sus avisos.", style = MaterialTheme.typography.bodySmall, color = Nx.TextDim)
                    Spacer(Modifier.height(8.dp))
                    @OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
                    androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { ask = 0 }, enabled = done > 0) { Text("Completadas ($done)") }
                        OutlinedButton(onClick = { ask = 1 }, enabled = pending > 0) { Text("Pendientes ($pending)") }
                        OutlinedButton(
                            onClick = { ask = 2 }, enabled = state.tasks.isNotEmpty(),
                            colors = androidx.compose.material3.ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                        ) { Text("Todas (${state.tasks.size})") }
                    }
                }
                item {
                    Text("Probar el detector", color = Nx.Text, style = MaterialTheme.typography.bodyLarge)
                    Text("Simula un mensaje entrante y mira qué propone.", style = MaterialTheme.typography.bodySmall, color = Nx.TextDim)
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(sample, { sample = it }, Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp), colors = glassFieldColors(), minLines = 2)
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(onClick = { onTestDetector(sample) }, enabled = !busy) { Text(if (busy) "Analizando…" else "Simular mensaje de Lucía") }
                }
            }
            ask?.let { k ->
                val (what, n) = when (k) { 0 -> "las tareas completadas" to done; 1 -> "las tareas pendientes" to pending; else -> "todas las tareas" to state.tasks.size }
                androidx.compose.material3.AlertDialog(
                    onDismissRequest = { ask = null },
                    title = { Text("¿Borrar $what?") },
                    text = { Text("Se borrarán $n ${if (n == 1) "tarea" else "tareas"} y sus avisos. No se puede deshacer.") },
                    confirmButton = {
                        TextButton(onClick = { onDeleteTasks(when (k) { 0 -> true; 1 -> false; else -> null }); ask = null }) {
                            Text("Borrar", color = MaterialTheme.colorScheme.error)
                        }
                    },
                    dismissButton = { TextButton(onClick = { ask = null }) { Text("Cancelar") } },
                )
            }
        }
        item { Spacer(Modifier.height(24.dp)) }
    }
}

/**
 * Un grupo de ajustes plegable: la cabecera (icono, título y un resumen de cómo está) siempre se ve;
 * al tocarla se despliegan sus opciones en burbujas debajo, con la flecha girando.
 */
@Composable
private fun Group(
    key: String,
    open: String?,
    onToggle: (String) -> Unit,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    tint: Color,
    title: String,
    summary: String,
    build: com.appnotis.agenda.ui.components.BubbleScope.() -> Unit,
) {
    val expanded = open == key
    val turn by androidx.compose.animation.core.animateFloatAsState(if (expanded) 180f else 0f, label = "chevron")
    Bubbles(
        Modifier.animateContentSize(
            androidx.compose.animation.core.spring(dampingRatio = 0.9f, stiffness = androidx.compose.animation.core.Spring.StiffnessMediumLow),
        ),
    ) {
        item(0.dp) {
            Row(
                Modifier.fillMaxWidth().clickable { onToggle(key) }.padding(horizontal = 16.dp, vertical = 14.dp)
                    .semantics { stateDescription = if (expanded) "Abierto" else "Cerrado" },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(42.dp).clip(CircleShape).background(tint.copy(alpha = 0.16f)), contentAlignment = Alignment.Center) {
                    Icon(icon, null, tint = tint, modifier = Modifier.size(22.dp))
                }
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(title, style = MaterialTheme.typography.titleMedium, color = Nx.Text)
                    Text(summary, style = MaterialTheme.typography.bodySmall, color = Nx.TextFaint, maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                }
                Icon(Icons.Outlined.ExpandMore, null, tint = Nx.TextDim, modifier = Modifier.rotate(turn))
            }
        }
        if (expanded) build()
    }
}

@Composable
private fun Header(t: String) = Text(t.uppercase(), style = MaterialTheme.typography.labelSmall, color = Nx.TextFaint, modifier = Modifier.padding(top = 10.dp, start = 4.dp))

@Composable
private fun PermRow(title: String, sub: String, ok: Boolean, onFix: () -> Unit) {
    // Toda la fila lleva al ajuste del sistema correspondiente, para activarlo o quitarlo.
    // El interruptor refleja el estado real (se relee al volver a la app).
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onFix)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = Nx.Text)
            Text(sub, style = MaterialTheme.typography.bodySmall, color = Nx.TextFaint)
        }
        Spacer(Modifier.width(8.dp))
        Switch(
            checked = ok, onCheckedChange = { onFix() },
            thumbContent = if (ok) ({ androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.Outlined.Check, null, Modifier.size(SwitchDefaults.IconSize)) }) else null,
        )
    }
}

@Composable
private fun ToggleRow(title: String, value: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = MaterialTheme.typography.bodyLarge, color = Nx.Text, modifier = Modifier.weight(1f))
        Switch(
            checked = value, onCheckedChange = onChange,
            thumbContent = if (value) ({ androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.Outlined.Check, null, Modifier.size(SwitchDefaults.IconSize)) }) else null,
        )
    }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun ChoiceChips(options: List<Pair<Int, String>>, selected: Int, onSelect: (Int) -> Unit) {
    androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        options.forEach { (v, label) ->
            androidx.compose.material3.FilterChip(
                selected = v == selected,
                onClick = { onSelect(v) },
                label = { Text(label) },
            )
        }
    }
}

@Composable
private fun PaletteRow(selected: String, onSelect: (String) -> Unit) {
    val current = com.appnotis.agenda.ui.theme.Palette.of(selected)
    androidx.compose.foundation.layout.Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
        com.appnotis.agenda.ui.theme.Palette.entries.forEach { p ->
            val sel = p == current
            val ring by androidx.compose.animation.core.animateDpAsState(if (sel) 3.dp else 0.dp, label = "ring")
            androidx.compose.foundation.layout.Column(horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally) {
                androidx.compose.foundation.layout.Box(
                    Modifier
                        .size(44.dp)
                        .border(ring, MaterialTheme.colorScheme.onSurface, androidx.compose.foundation.shape.CircleShape)
                        .padding(5.dp)
                        .clip(androidx.compose.foundation.shape.CircleShape)
                        .background(
                            if (p == com.appnotis.agenda.ui.theme.Palette.SYSTEM)
                                androidx.compose.ui.graphics.Brush.sweepGradient(listOf(MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.tertiary, MaterialTheme.colorScheme.secondary, MaterialTheme.colorScheme.primary))
                            else androidx.compose.ui.graphics.SolidColor(p.swatch)
                        )
                        .clickable { onSelect(p.key) },
                )
                Text(p.label, style = MaterialTheme.typography.labelSmall, color = if (sel) Nx.Text else Nx.TextDim)
            }
        }
    }
}

/** Dos tarjetas con una miniatura de cada estilo del widget. */
@Composable
private fun WidgetStyleRow(selected: String, onSelect: (String) -> Unit) {
    val cs = MaterialTheme.colorScheme
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
        listOf("refinado" to "Refinado", "expressive" to "Expressive").forEach { (key, label) ->
            val sel = key == selected
            Column(
                Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(20.dp))
                    .border(if (sel) 2.dp else 1.dp, if (sel) cs.primary else cs.outlineVariant, RoundedCornerShape(20.dp))
                    .clickable { onSelect(key) }
                    .padding(10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                // Miniatura: la forma general de cada estilo.
                Column(
                    Modifier
                        .fillMaxWidth()
                        .height(74.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(if (key == "refinado") cs.surfaceContainerHighest.copy(alpha = 0.7f) else cs.surfaceContainer)
                        .padding(8.dp),
                ) {
                    if (key == "refinado") {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(6.dp).clip(CircleShape).background(cs.primary))
                            Spacer(Modifier.width(4.dp))
                            Box(Modifier.width(30.dp).height(5.dp).clip(CircleShape).background(cs.primary.copy(alpha = 0.6f)))
                        }
                        Spacer(Modifier.height(6.dp))
                        Box(Modifier.fillMaxWidth(0.8f).height(10.dp).clip(CircleShape).background(cs.onSurface))
                        Spacer(Modifier.height(4.dp))
                        Box(Modifier.fillMaxWidth(0.5f).height(5.dp).clip(CircleShape).background(cs.onSurfaceVariant.copy(alpha = 0.6f)))
                        Spacer(Modifier.weight(1f))
                        Box(Modifier.width(44.dp).height(12.dp).clip(CircleShape).background(cs.inverseSurface))
                    } else {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(10.dp).clip(RoundedCornerShape(3.dp)).background(cs.primaryContainer))
                            Spacer(Modifier.width(4.dp))
                            Box(Modifier.width(30.dp).height(5.dp).clip(CircleShape).background(cs.onSurfaceVariant.copy(alpha = 0.6f)))
                        }
                        Spacer(Modifier.height(6.dp))
                        Row(
                            Modifier.fillMaxWidth().height(26.dp).clip(RoundedCornerShape(10.dp)).background(cs.primaryContainer).padding(horizontal = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(Modifier.weight(1f).height(7.dp).clip(CircleShape).background(cs.onPrimaryContainer))
                            Spacer(Modifier.width(6.dp))
                            Box(Modifier.size(16.dp).clip(RoundedCornerShape(6.dp)).background(cs.primary))
                        }
                        Spacer(Modifier.weight(1f))
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            Box(Modifier.weight(1f).height(10.dp).clip(RoundedCornerShape(4.dp)).background(cs.secondaryContainer))
                            Box(Modifier.weight(1f).height(10.dp).clip(RoundedCornerShape(4.dp)).background(cs.secondaryContainer))
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text(label, style = MaterialTheme.typography.labelLarge, color = if (sel) cs.primary else Nx.Text)
            }
        }
    }
}
