package com.appnotis.agenda.ui.screens

import androidx.compose.material.icons.Icons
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.semantics.selected
import com.appnotis.agenda.R
import com.appnotis.agenda.ai.NanoEngine
import com.appnotis.agenda.data.AppState
import com.appnotis.agenda.data.Settings
import com.appnotis.agenda.ui.Permissions
import com.appnotis.agenda.ui.components.GlassCard
import com.appnotis.agenda.ui.components.Bubbles
import com.appnotis.agenda.ui.components.Sparkle
import com.appnotis.agenda.ui.theme.Nx
import androidx.compose.material.icons.outlined.Event
import com.appnotis.agenda.calendar.CalendarRepo
import com.appnotis.agenda.calendar.CalendarWriter
import com.appnotis.agenda.weather.WeatherRepo
import com.appnotis.agenda.widget.WidgetStyle
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen(
    state: AppState,
    perms: Permissions.Snapshot,
    nanoStatus: NanoEngine.Status,
    nanoModel: String?,
    nanoBytes: Long?,
    contentPadding: PaddingValues,
    onPermission: (Permissions.Kind) -> Unit,
    /** Ejecuta algo que necesita el calendario, pidiendo antes el permiso si falta. */
    withCalendar: (() -> Unit) -> Unit,
    onDownloadNano: () -> Unit,
    onSettings: ((Settings) -> Settings) -> Unit,
    onDeleteTasks: (Boolean?) -> Unit,
) {
    val s = state.settings
    val ctx = LocalContext.current
    // Solo un grupo abierto a la vez: la pantalla se lee de un vistazo y se abre lo que buscas.
    var open by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf<String?>(null) }
    val toggle: (String) -> Unit = { k -> open = if (open == k) null else k }
    // Con el teclado abierto la lista se encoge, para que no tape el campo en el que escribes.
    LazyColumn(Modifier.imePadding(), contentPadding = contentPadding, verticalArrangement = Arrangement.spacedBy(12.dp)) {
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
                    "Entiende dentro del Pixel lo que escribes o dictas en Planes. Nada sale de tu móvil.",
                    style = MaterialTheme.typography.bodySmall, color = Nx.TextFaint,
                )
            }
        }
        // ---- Avisos ----
        item(key = "alerts") {
            Group(
                "alerts", open, toggle, Icons.Outlined.NotificationsActive, Nx.Amber, "Avisos y recordatorios",
                listOf(
                    if (s.alarmByDefault) "Como alarma" else "Notificación",
                    when (s.nudgeEveryHours) { 0 -> "sin repaso"; 1 -> "repaso cada hora"; else -> "repaso cada ${s.nudgeEveryHours} h" },
                ).joinToString(" · "),
            ) {
                item {
                    Text("Si no miras Ango, recuérdame lo que me queda", color = Nx.Text, style = MaterialTheme.typography.bodyLarge)
                    Text("Si pasa este tiempo sin abrirla y tienes algo sin hacer (de hoy, atrasado o sin fecha), te avisa. Entre las 9:00 y las 22:00.", color = Nx.TextDim, style = MaterialTheme.typography.bodySmall)
                    ChoiceChips(listOf(0 to "Nunca", 1 to "1 h", 2 to "2 h", 3 to "3 h", 4 to "4 h", 6 to "6 h"), s.nudgeEveryHours) { v ->
                        onSettings { it.copy(nudgeEveryHours = v) }
                    }
                }
                item {
                    Text("Si quitas un aviso sin hacerlo, vuelve a avisar en…", color = Nx.Text, style = MaterialTheme.typography.bodyLarge)
                    Text("Hasta 3 veces o hasta que pulses «Hecho».", color = Nx.TextDim, style = MaterialTheme.typography.bodySmall)
                    ChoiceChips(listOf(0 to "Nunca", 15 to "15 min", 30 to "30 min", 60 to "1 h"), s.renotifyMin) { v ->
                        onSettings { it.copy(renotifyMin = v) }
                    }
                }
                item {
                    ToggleRow("Tareas nuevas como alarma", s.alarmByDefault) { v -> onSettings { it.copy(alarmByDefault = v) } }
                    Text("Alarma = pantalla completa con sonido hasta que la atiendas. Puedes cambiarlo en cada tarea al editarla.", color = Nx.TextDim, style = MaterialTheme.typography.bodySmall)
                }
                item {
                    Text("Posponer: ${s.snoozeMinutes} min", color = Nx.Text, style = MaterialTheme.typography.bodyLarge)
                    Slider(
                        value = s.snoozeMinutes.toFloat(), onValueChange = { v -> onSettings { it.copy(snoozeMinutes = v.toInt().coerceAtLeast(1)) } },
                        valueRange = 1f..60f,
                        colors = SliderDefaults.colors(thumbColor = Nx.SoftBlue, activeTrackColor = Nx.Violet),
                    )
                }
            }
        }
        // ---- Google Calendar ----
        item(key = "calendar") {
            val calOn = s.calendar && CalendarRepo.granted(ctx)
            Group(
                "calendar", open, toggle, Icons.Outlined.Event, Nx.SoftBlue, "Google Calendar",
                if (!calOn) "Apagado" else if (s.calendarAlways && perms.calendar) "Se ve en Ango · apunta todo lo que tenga fecha" else "Se ve en Ango · apuntas lo que tú elijas",
            ) {
                item {
                    ToggleRow("Ver mis eventos en Ango", calOn) { v ->
                        if (v) withCalendar { onSettings { it.copy(calendar = true) } } else onSettings { it.copy(calendar = false) }
                    }
                    Text("Salen en Hoy y en el widget, junto a tus tareas.", color = Nx.TextDim, style = MaterialTheme.typography.bodySmall)
                }
                item {
                    ToggleRow("Apuntar siempre también en Google Calendar", s.calendarAlways && perms.calendar) { v ->
                        if (v) withCalendar { onSettings { it.copy(calendarAlways = true) } } else onSettings { it.copy(calendarAlways = false) }
                    }
                    Text(
                        "Todo lo nuevo que tenga fecha. Apagado, lo eliges en cada tarea con el botón «Google Calendar» o diciendo «apúntalo en el calendario».",
                        color = Nx.TextDim, style = MaterialTheme.typography.bodySmall,
                    )
                }
                if (perms.calendar) item {
                    val targets = remember(perms.calendar) { CalendarWriter.targets(ctx) }
                    Text("En qué calendario", color = Nx.Text, style = MaterialTheme.typography.bodyLarge)
                    if (targets.isEmpty()) Text("No encuentro ningún calendario en el que pueda escribir.", color = Nx.TextDim, style = MaterialTheme.typography.bodySmall)
                    val chosen = targets.firstOrNull { it.id == s.calendarId } ?: targets.firstOrNull()
                    targets.forEach { t ->
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { onSettings { it.copy(calendarId = t.id) } },
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            androidx.compose.material3.RadioButton(selected = t == chosen, onClick = { onSettings { it.copy(calendarId = t.id) } })
                            Column(Modifier.weight(1f)) {
                                Text(t.name, color = Nx.Text, style = MaterialTheme.typography.bodyMedium)
                                if (t.account != t.name) Text(t.account, color = Nx.TextFaint, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            }
        }
        // ---- Widget ----
        item(key = "widget") {
            val extras = listOfNotNull("tiempo".takeIf { s.weather }, "códigos".takeIf { s.codesInWidget }, "banco".takeIf { s.alertsInWidget }, "paquetes".takeIf { s.parcels })
            Group(
                "widget", open, toggle, Icons.Outlined.Widgets, Nx.Violet, "Widget",
                WidgetStyle.of(s.widgetStyle).label + if (extras.isEmpty()) "" else " · " + extras.joinToString(", "),
            ) {
                item { WidgetStylePicker(WidgetStyle.of(s.widgetStyle)) { st -> onSettings { it.copy(widgetStyle = st.key) } } }
                item { WeatherSettings(s, onSettings) }
                item {
                    ToggleRow("Paquetes", s.parcels) { v -> onSettings { it.copy(parcels = v) } }
                    Text("«Llega hoy» o «Listo para recoger», leído de los avisos de Amazon, Correos, SEUR y otras tiendas y empresas de reparto.", color = Nx.TextDim, style = MaterialTheme.typography.bodySmall)
                }
                item {
                    ToggleRow("Cumpleaños y festivos", s.celebrations) { v -> onSettings { it.copy(celebrations = v) } }
                    Text("El mismo día y la víspera, sacados de tu calendario.", color = Nx.TextDim, style = MaterialTheme.typography.bodySmall)
                }
                item {
                    ToggleRow("Códigos de verificación", s.codesInWidget) { v -> onSettings { it.copy(codesInWidget = v) } }
                    Text("Los que llegan al correo o del banco. Se quedan solo en memoria, caducan en unos minutos y no se guardan.", color = Nx.TextDim, style = MaterialTheme.typography.bodySmall)
                    if (s.codesInWidget) {
                        Spacer(Modifier.height(8.dp))
                        ToggleRow("También los códigos por SMS", s.smsCodes) { v -> onSettings { it.copy(smsCodes = v) } }
                        Text("Para eso hay que mirar los avisos de la app de mensajes. Apagado, no se leen.", color = Nx.TextDim, style = MaterialTheme.typography.bodySmall)
                    }
                }
                item {
                    ToggleRow("Avisos importantes", s.alertsInWidget) { v -> onSettings { it.copy(alertsInWidget = v) } }
                    Text("Movimientos del banco, llamadas perdidas, la linterna encendida y la batería casi agotada.", color = Nx.TextDim, style = MaterialTheme.typography.bodySmall)
                }
                item {
                    Text("Ango solo mira los avisos del correo, del banco, del teléfono y de los paquetes. Los de WhatsApp y las demás apps de mensajes, no.", color = Nx.TextFaint, style = MaterialTheme.typography.bodySmall)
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
                    Text("Se aplica igual en tema claro y oscuro. «Sistema» usa los colores de Android.", color = Nx.TextDim, style = MaterialTheme.typography.bodySmall)
                    Spacer(Modifier.height(10.dp))
                    PaletteRow(s.themeColor) { key -> onSettings { it.copy(themeColor = key) } }
                }
            }
        }
        // ---- Permisos ----
        item(key = "perms") {
            val shown = listOf(perms.post, perms.exact, perms.fullScreen, perms.listener, perms.calendar, perms.mic)
            val ok = shown.count { it }
            Group(
                "perms", open, toggle, Icons.Outlined.Shield, if (ok == shown.size) Nx.Green else Nx.Amber,
                "Permisos", if (ok == shown.size) "Todo listo · ${shown.size} activados" else "$ok de ${shown.size} activados · toca para revisar",
            ) {
                item(0.dp) { PermRow("Mostrar notificaciones", "Tus recordatorios", perms.post) { onPermission(Permissions.Kind.POST) } }
                item(0.dp) { PermRow("Alarmas exactas", "Para que el aviso suene a la hora justa", perms.exact) { onPermission(Permissions.Kind.EXACT) } }
                item(0.dp) { PermRow("Pantalla completa", "Para las tareas en formato alarma", perms.fullScreen) { onPermission(Permissions.Kind.FULLSCREEN) } }
                item(0.dp) { PermRow("Leer notificaciones", "Códigos, banco, llamadas y paquetes, solo para el widget", perms.listener) { onPermission(Permissions.Kind.LISTENER) } }
                item(0.dp) { PermRow("Calendario", "Ver tus eventos y apuntar en él lo que elijas", perms.calendar) { onPermission(Permissions.Kind.CALENDAR) } }
                item(0.dp) { PermRow("Micrófono", "Para dictar en Planes. Se pide la primera vez que lo usas", perms.mic) { onPermission(Permissions.Kind.MIC) } }
            }
        }
        // ---- Datos ----
        item(key = "data") {
            var ask by remember { mutableStateOf<Int?>(null) } // 0 completadas, 1 pendientes, 2 todas
            val done = state.tasks.count { it.done }
            val pending = state.tasks.size - done
            Group(
                "data", open, toggle, Icons.Outlined.Inventory2, Nx.TextDim, "Datos",
                "${state.tasks.size} ${if (state.tasks.size == 1) "tarea guardada" else "tareas guardadas"} · todo en tu móvil",
            ) {
                item {
                    Text("Limpiar agenda", color = Nx.Text, style = MaterialTheme.typography.bodyLarge)
                    Text("Borra tareas de golpe, con sus avisos. Las pendientes también se quitan de Google Calendar.", style = MaterialTheme.typography.bodySmall, color = Nx.TextDim)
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


/** El tiempo: se activa eligiendo la zona (buscando la ciudad o con la ubicación aproximada). Dice qué se envía. */
@Composable
private fun WeatherSettings(s: Settings, onSettings: ((Settings) -> Settings) -> Unit) {
    val ctx = LocalContext.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    var choosing by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var found by remember { mutableStateOf<List<WeatherRepo.Place>?>(null) }
    var busy by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<String?>(null) }

    fun use(p: WeatherRepo.Place) {
        choosing = false; found = null; query = ""; problem = null
        onSettings { it.copy(weather = true, weatherPlace = p.name, weatherLat = p.lat, weatherLon = p.lon) }
    }
    fun search() {
        if (query.isBlank() || busy) return
        keyboard?.hide()
        busy = true; problem = null
        scope.launch {
            found = WeatherRepo.search(query)
            if (found.isNullOrEmpty()) problem = "No la encuentro. Revisa el nombre o la conexión."
            busy = false
        }
    }
    fun locate() {
        busy = true; problem = null
        scope.launch { WeatherRepo.locate(ctx)?.let(::use) ?: run { problem = "No he podido saber tu zona. Escribe tu ciudad." }; busy = false }
    }
    val ask = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) locate() else problem = "Sin ese permiso, escribe tu ciudad."
    }

    ToggleRow("El tiempo y avisos de lluvia", s.weather) { v ->
        if (!v) { onSettings { it.copy(weather = false) }; choosing = false }
        else if (s.weatherLat != null) onSettings { it.copy(weather = true) } else choosing = true
    }
    Text(
        "Es lo único de Ango que usa internet. Cada hora pregunta a Open-Meteo por tu zona, redondeada a unos 10 km (y, si buscas tu ciudad, envía su nombre). Nada de tus tareas.",
        color = Nx.TextDim, style = MaterialTheme.typography.bodySmall,
    )
    if (s.weather && !choosing) Row(verticalAlignment = Alignment.CenterVertically) {
        Text(s.weatherPlace ?: "Tu zona", color = Nx.Text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        TextButton(onClick = { choosing = true }) { Text("Cambiar") }
    }
    if (choosing) {
        Spacer(Modifier.height(10.dp))
        androidx.compose.material3.OutlinedTextField(
            query, { query = it; problem = null }, Modifier.fillMaxWidth(), singleLine = true, shape = RoundedCornerShape(16.dp),
            label = { Text("Tu ciudad") }, colors = glassFieldColors(),
            keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Search),
            keyboardActions = androidx.compose.foundation.text.KeyboardActions(onSearch = { search() }),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
            GradientButton(if (busy) "Buscando…" else "Buscar", enabled = !busy && query.isNotBlank(), onClick = ::search)
            OutlinedButton(enabled = !busy, onClick = { if (WeatherRepo.canLocate(ctx)) locate() else ask.launch(android.Manifest.permission.ACCESS_COARSE_LOCATION) }) { Text("Usar mi zona") }
        }
        found?.forEach { p ->
            Text(p.name, color = Nx.Text, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { use(p) }.padding(horizontal = 8.dp, vertical = 13.dp))
        }
        problem?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 6.dp)) }
    }
}

/** Los tres diseños del widget en miniatura, con sus colores de verdad. Tocar uno lo cambia al momento. */
@Composable
private fun WidgetStylePicker(selected: WidgetStyle, onSelect: (WidgetStyle) -> Unit) {
    Text("Diseño", color = Nx.Text, style = MaterialTheme.typography.bodyLarge)
    Text("Los colores salen de tu fondo de pantalla. Cambia al momento en la pantalla de inicio.", color = Nx.TextDim, style = MaterialTheme.typography.bodySmall)
    WidgetStyle.entries.forEach { st ->
        val on = st == selected
        val shape = RoundedCornerShape(22.dp)
        Column(
            Modifier.padding(top = 10.dp).fillMaxWidth().clip(shape)
                .border(if (on) 2.dp else 1.dp, if (on) MaterialTheme.colorScheme.primary else Nx.RimTop, shape)
                .semantics { this.selected = on }
                .clickable(role = androidx.compose.ui.semantics.Role.RadioButton) { onSelect(st) }.padding(12.dp),
        ) {
            WidgetMini(st)
            Row(Modifier.padding(top = 10.dp, start = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(st.label, style = MaterialTheme.typography.titleSmall, color = Nx.Text, modifier = Modifier.weight(1f))
                if (on) Icon(Icons.Outlined.Check, "Elegido", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
            }
        }
    }
}

@Composable
private fun WidgetMini(st: WidgetStyle) {
    @Composable fun c(id: Int) = androidx.compose.ui.res.colorResource(id)
    @Composable fun pic(id: Int, tint: Int, size: Int) = Icon(androidx.compose.ui.res.painterResource(id), null, tint = c(tint), modifier = Modifier.size(size.dp))
    @Composable fun Words(m: Modifier) = Column(m) {
        Text("19:00  Comprar pan", color = c(st.text), style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
        Text("En 25 min y 2 más", color = c(st.sub), style = MaterialTheme.typography.bodySmall, maxLines = 1)
    }
    Row(Modifier.fillMaxWidth().height(62.dp), verticalAlignment = Alignment.CenterVertically) {
        when (st) {
            WidgetStyle.PILL -> Row(Modifier.fillMaxWidth().height(62.dp).clip(CircleShape).background(c(R.color.w_pill)).padding(horizontal = 11.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(40.dp).clip(CircleShape).background(c(R.color.w_pill_btn)), contentAlignment = Alignment.Center) { pic(R.drawable.ic_w_circle, R.color.w_pill_glyph, 19) }
                Words(Modifier.weight(1f).padding(start = 11.dp))
                Box(Modifier.size(40.dp).clip(CircleShape).background(c(R.color.w_pill_btn)), contentAlignment = Alignment.Center) { pic(R.drawable.ic_w_plus, R.color.w_pill_on, 19) }
            }
            WidgetStyle.AN -> {
                androidx.compose.foundation.Image(androidx.compose.ui.res.painterResource(R.drawable.an_look), null, Modifier.size(58.dp))
                Row(Modifier.padding(start = 6.dp).weight(1f).height(56.dp).clip(RoundedCornerShape(18.dp)).background(c(R.color.w_bubble)).padding(start = 14.dp, end = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                    Words(Modifier.weight(1f))
                    Box(Modifier.size(36.dp).clip(RoundedCornerShape(13.dp)).background(c(R.color.w_bubble_btn)), contentAlignment = Alignment.Center) { pic(R.drawable.ic_w_plus, R.color.w_bubble_on, 18) }
                }
            }
            WidgetStyle.LEAF -> {
                Column(Modifier.size(48.dp, 58.dp).clip(RoundedCornerShape(14.dp)).background(c(R.color.w_leaf)), horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(Modifier.fillMaxWidth().height(17.dp).background(c(R.color.w_band)))
                    Text("22", color = c(R.color.w_leaf_text), style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(top = 5.dp))
                }
                Row(Modifier.padding(start = 7.dp).weight(1f).height(58.dp).clip(RoundedCornerShape(17.dp)).background(c(R.color.w_side)).padding(start = 14.dp, end = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                    Words(Modifier.weight(1f))
                    Box(Modifier.size(36.dp).clip(RoundedCornerShape(13.dp)).background(c(R.color.w_side_btn)), contentAlignment = Alignment.Center) { pic(R.drawable.ic_w_plus, R.color.w_side_on, 18) }
                }
            }
        }
    }
}
