package com.appnotis.agenda

import android.Manifest
import android.content.Intent
import android.os.Bundle
import android.view.MotionEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Today
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.appnotis.agenda.ai.VoiceInput
import com.appnotis.agenda.calendar.CalendarRepo
import com.appnotis.agenda.calendar.CalendarWriter
import com.appnotis.agenda.data.Origin
import com.appnotis.agenda.data.Task
import com.appnotis.agenda.ui.AppViewModel
import com.appnotis.agenda.ui.Permissions
import com.appnotis.agenda.ui.Tweak
import com.appnotis.agenda.ui.components.AuroraBackground
import com.appnotis.agenda.ui.components.AngoIntroOverlay
import com.appnotis.agenda.ui.components.GemiLife
import com.appnotis.agenda.ui.components.Sparkle
import com.appnotis.agenda.ui.components.pressScale
import com.appnotis.agenda.ui.components.softShadow
import com.appnotis.agenda.ui.screens.PlanesScreen
import com.appnotis.agenda.ui.screens.PlanesStart
import com.appnotis.agenda.ui.screens.SettingsScreen
import com.appnotis.agenda.ui.screens.TaskEditSheet
import com.appnotis.agenda.ui.screens.TodayScreen
import com.appnotis.agenda.ui.theme.AppNotisTheme
import com.appnotis.agenda.ui.theme.Nx
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale

class MainActivity : ComponentActivity() {

    private val vm: AppViewModel by viewModels()

    /** Intent pendiente (pestaña, acceso directo o texto compartido). */
    private var pendingIntent by mutableStateOf<Intent?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        // Al recrearse (girar, cambiar de tema) el intent ya se atendió: no se apunta dos veces.
        if (savedInstanceState == null) pendingIntent = intent
        // Presentación solo al abrir la app de cero desde su icono: si vienes a apuntar algo, sin esperas.
        val intro = savedInstanceState == null && intent?.getStringExtra(EXTRA_TAB) == null &&
            (intent?.action == null || intent?.action == Intent.ACTION_MAIN)
        setContent {
            AppNotisTheme {
                var showIntro by remember { mutableStateOf(intro) }
                Box(Modifier.fillMaxSize()) {
                    Root(vm, pendingIntent) { pendingIntent = null }
                    if (showIntro) AngoIntroOverlay { showIntro = false }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        pendingIntent = intent
    }

    /** Gemi mira adonde tocas y sabe si llevas un rato sin tocar nada. */
    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (ev.actionMasked == MotionEvent.ACTION_DOWN) GemiLife.touched(ev.x, ev.y)
        return super.dispatchTouchEvent(ev)
    }

    override fun onStop() {
        super.onStop()
        vm.onBackground()
    }

    companion object {
        const val EXTRA_TAB = "tab"
        const val TAB_TODAY = "today"
        const val TAB_PLANS = "plans"
        const val TAB_SETTINGS = "settings"
        /** Abre Planes ya escuchando. */
        const val ACTION_SPEAK = "com.appnotis.agenda.DICTAR"
        /** Abre Planes con el teclado listo. */
        const val ACTION_WRITE = "com.appnotis.agenda.APUNTAR"
    }
}

private data class NavItem(val key: String, val label: String, val icon: ImageVector)

private val navItems = listOf(
    NavItem(MainActivity.TAB_TODAY, "Hoy", Icons.Outlined.Today),
    NavItem(MainActivity.TAB_PLANS, "Planes", Icons.Outlined.AutoAwesome),
    NavItem(MainActivity.TAB_SETTINGS, "Ajustes", Icons.Outlined.Tune),
)

/** Alto de la barra de menús con su margen (sin la zona de gestos). */
private val NavHeight = 64.dp + 20.dp

private val calendarPermissions = arrayOf(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR)

@Composable
private fun Root(vm: AppViewModel, incoming: Intent?, consumeIntent: () -> Unit) {
    val ctx = LocalContext.current
    val state by vm.state.collectAsState()
    val nanoStatus by vm.nanoStatus.collectAsState()
    val nanoModel by vm.nanoModel.collectAsState()
    val nanoBytes by vm.nanoBytes.collectAsState()
    val toast by vm.toast.collectAsState()
    val turns by vm.turns.collectAsState()
    val voice by vm.voice.state.collectAsState()

    var tab by remember { mutableStateOf(MainActivity.TAB_TODAY) }
    var planesStart by remember { mutableStateOf(PlanesStart.NONE) }
    /** Con lo que empieza el texto de Planes («El viernes »), si vienes de un día de la agenda. */
    var planesSeed by remember { mutableStateOf("") }
    var editing by remember { mutableStateOf<Task?>(null) }
    var perms by remember { mutableStateOf(Permissions.snapshot(ctx)) }

    LifecycleResumeEffect(Unit) {
        perms = Permissions.snapshot(ctx)
        // Por si diste (o quitaste) el permiso del calendario desde los ajustes del sistema.
        CalendarRepo.start(ctx)
        vm.onForeground()
        onPauseOrDispose { }
    }

    // ---- Permisos: cada uno se pide la primera vez que hace falta ----
    val askPost = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { perms = Permissions.snapshot(ctx) }
    fun listen() = vm.voice.start(onText = { vm.say(it, Origin.VOICE) }, onProblem = vm::toast)
    val askMic = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        perms = Permissions.snapshot(ctx)
        if (ok) listen() else vm.toast("Sin micrófono puedes seguir escribiendo")
    }
    // Lo que se quería hacer con el calendario cuando se pidió su permiso.
    var afterCalendar by remember { mutableStateOf<(() -> Unit)?>(null) }
    val askCalendar = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        perms = Permissions.snapshot(ctx)
        if (CalendarWriter.granted(ctx)) {
            vm.updateSettings { it.copy(calendar = true) }
            afterCalendar?.invoke()
        } else vm.toast("Sin permiso no puedo usar tu calendario")
        afterCalendar = null
    }
    fun withCalendar(block: () -> Unit) {
        if (CalendarWriter.granted(ctx)) block() else { afterCalendar = block; askCalendar.launch(calendarPermissions) }
    }
    fun mic() {
        if (voice is VoiceInput.State.Listening) vm.voice.stop()
        else if (Permissions.has(ctx, Manifest.permission.RECORD_AUDIO)) listen()
        else askMic.launch(Manifest.permission.RECORD_AUDIO)
    }

    // Primera vez: pide notificaciones directamente.
    LaunchedEffect(Unit) { if (!perms.post) askPost.launch(Manifest.permission.POST_NOTIFICATIONS) }

    // Intents entrantes: pestaña, acceso directo (dictar o apuntar) o texto compartido.
    LaunchedEffect(incoming) {
        val i = incoming ?: return@LaunchedEffect
        i.getStringExtra(MainActivity.EXTRA_TAB)?.let { t -> if (navItems.any { it.key == t }) tab = t }
        when (i.action) {
            MainActivity.ACTION_SPEAK -> { tab = MainActivity.TAB_PLANS; planesStart = PlanesStart.SPEAK }
            MainActivity.ACTION_WRITE -> { tab = MainActivity.TAB_PLANS; planesStart = PlanesStart.WRITE }
            Intent.ACTION_SEND -> i.getStringExtra(Intent.EXTRA_TEXT)?.let { txt -> tab = MainActivity.TAB_PLANS; vm.say(txt, Origin.SHARE) }
        }
        consumeIntent()
    }
    // Al salir de Planes deja de escuchar.
    LaunchedEffect(tab) { if (tab != MainActivity.TAB_PLANS) vm.voice.cancel() }

    fun onPermission(k: Permissions.Kind) {
        // Si ya está concedido se abre su ajuste, para poder quitarlo.
        fun open(i: Intent) { runCatching { ctx.startActivity(i) }.onFailure { ctx.startActivity(Permissions.appSettings(ctx)) } }
        when (k) {
            Permissions.Kind.LISTENER -> open(Permissions.listenerSettings(ctx))
            Permissions.Kind.POST -> if (perms.post) open(
                Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, ctx.packageName),
            ) else askPost.launch(Manifest.permission.POST_NOTIFICATIONS)
            Permissions.Kind.EXACT -> open(Permissions.exactSettings(ctx))
            Permissions.Kind.FULLSCREEN -> open(Permissions.fullScreenSettings(ctx))
            Permissions.Kind.MIC -> open(Permissions.appSettings(ctx))
            Permissions.Kind.CALENDAR -> if (perms.calendar) open(Permissions.appSettings(ctx)) else askCalendar.launch(calendarPermissions)
        }
    }

    val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val pad = PaddingValues(start = 16.dp, end = 16.dp, top = top + 4.dp, bottom = 128.dp)

    AuroraBackground(Modifier.fillMaxSize()) {
        AnimatedContent(
            tab,
            transitionSpec = {
                val dir = if (navItems.indexOfFirst { it.key == targetState } > navItems.indexOfFirst { it.key == initialState }) 1 else -1
                (fadeIn(tween(240, delayMillis = 60)) + slideInHorizontally(spring(dampingRatio = 0.9f, stiffness = 500f)) { dir * it / 6 })
                    .togetherWith(fadeOut(tween(120)) + slideOutHorizontally(tween(180)) { -dir * it / 8 })
            },
            label = "tab",
        ) { t ->
            when (t) {
                MainActivity.TAB_TODAY -> TodayScreen(
                    state, pad,
                    onToggle = { vm.toggleDone(it) },
                    onEdit = { editing = it },
                    onTweak = { id, w -> vm.tweak(id, w) },
                    onAdd = { d -> planesSeed = dayPhrase(d); planesStart = PlanesStart.WRITE; tab = MainActivity.TAB_PLANS },
                    setupNeeded = !perms.essentials,
                    onSetup = { tab = MainActivity.TAB_SETTINGS },
                )
                MainActivity.TAB_PLANS -> PlanesScreen(
                    tasks = state.tasks, turns = turns, voice = voice, contentPadding = pad, navHeight = NavHeight,
                    start = planesStart, seed = planesSeed, onStarted = { planesStart = PlanesStart.NONE; planesSeed = "" },
                    onSay = { vm.say(it) },
                    onMic = ::mic,
                    onUndo = { vm.undo(it) },
                    onTweak = { id, w ->
                        val adding = w == Tweak.CALENDAR && state.tasks.firstOrNull { it.id == id }?.calendarEventId == null
                        if (adding) withCalendar { vm.tweak(id, w) } else vm.tweak(id, w)
                    },
                    onEdit = { editing = it },
                    onSaveAnyway = { vm.saveAnyway(it) },
                )
                else -> SettingsScreen(
                    state, perms, nanoStatus, nanoModel, nanoBytes, pad,
                    onPermission = ::onPermission,
                    withCalendar = ::withCalendar,
                    onDownloadNano = { vm.downloadNano() },
                    onSettings = { vm.updateSettings(it) },
                    onDeleteTasks = { vm.deleteTasks(it) },
                )
            }
        }

        // Velo superior: el contenido se funde bajo la barra de estado
        Box(
            Modifier.align(Alignment.TopCenter).fillMaxWidth().height(top + 28.dp)
                .background(Brush.verticalGradient(listOf(Nx.Bg.copy(alpha = 0.92f), Nx.Bg.copy(alpha = 0.6f), Color.Transparent))),
        )
        // Degradado inferior para que las listas se fundan bajo la barra (en Planes ahí está el micrófono).
        if (tab != MainActivity.TAB_PLANS) Box(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(148.dp)
                .background(Brush.verticalGradient(listOf(Color.Transparent, Nx.Bg.copy(alpha = 0.85f), Nx.Bg, Nx.Bg))),
        )
        Box(Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(horizontal = 16.dp, vertical = 10.dp)) {
            GlassNavBar(tab, navItems) { tab = it }
        }

        // Aviso dentro de la app: una píldora arriba que aparece y se va con un fundido.
        var lastToast by remember { mutableStateOf("") }
        if (toast != null) lastToast = toast.orEmpty()
        AnimatedVisibility(
            toast != null,
            modifier = Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 8.dp, start = 16.dp, end = 16.dp),
            enter = fadeIn(tween(260)), exit = fadeOut(tween(320)),
        ) {
            val cs = MaterialTheme.colorScheme
            val pill = RoundedCornerShape(24.dp)
            Row(
                Modifier.softShadow(pill).clip(pill).background(cs.inverseSurface).padding(horizontal = 16.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Sparkle(size = 14.dp, colors = listOf(cs.inversePrimary, cs.inversePrimary))
                Spacer(Modifier.width(8.dp))
                Text(lastToast, color = cs.inverseOnSurface, style = MaterialTheme.typography.labelLarge)
            }
        }
        LaunchedEffect(toast) { if (toast != null) { delay(3000); vm.consumeToast() } }
    }

    editing?.let { t ->
        TaskEditSheet(
            task = state.tasks.firstOrNull { it.id == t.id } ?: t,
            onDismiss = { editing = null },
            onSave = { task, inCalendar ->
                // Primero se guarda: si dices que no al permiso, los cambios no se pierden.
                if (inCalendar && task.calendarEventId == null) { vm.saveTask(task, false); withCalendar { vm.saveTask(task, true) } }
                else vm.saveTask(task, inCalendar)
            },
            onDelete = { vm.deleteTask(it) },
            onToggle = { vm.toggleDone(it) },
        )
    }
}

@Composable
private fun GlassNavBar(selected: String, items: List<NavItem>, onSelect: (String) -> Unit) {
    // Barra deslizable: las pestañas miden lo mismo y una píldora se desliza por debajo. Se puede
    // arrastrar (la píldora sigue al dedo, se levanta y se estira con la velocidad; al soltar encaja
    // con un rebote en la más cercana) o tocar un apartado (la píldora viaja hasta él).
    val cs = MaterialTheme.colorScheme
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val n = items.size.coerceAtLeast(1)
    val selIndex = items.indexOfFirst { it.key == selected }.coerceAtLeast(0)
    val thumb = remember { androidx.compose.animation.core.Animatable(selIndex.toFloat()) }
    var dragging by remember { mutableStateOf(false) }
    var dragVel by remember { androidx.compose.runtime.mutableFloatStateOf(0f) }
    var trackPx by remember { androidx.compose.runtime.mutableIntStateOf(0) }
    val currentSelected by androidx.compose.runtime.rememberUpdatedState(selected)
    val currentOnSelect by androidx.compose.runtime.rememberUpdatedState(onSelect)
    val snap = androidx.compose.animation.core.spring<Float>(dampingRatio = 0.72f, stiffness = 420f)
    // Si la pestaña cambia desde fuera (un botón de otra pantalla), la píldora viaja sola.
    androidx.compose.runtime.LaunchedEffect(selIndex) { if (!dragging) thumb.animateTo(selIndex.toFloat(), snap) }
    fun slotPx() = (trackPx / n.toFloat()).coerceAtLeast(1f)
    fun posAt(x: Float) = ((x - slotPx() / 2) / slotPx()).coerceIn(0f, (n - 1).toFloat())
    fun follow(pos: Float) {
        val key = items[kotlin.math.round(pos).toInt().coerceIn(0, n - 1)].key
        if (key != currentSelected) {
            currentOnSelect(key)
            haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
        }
    }
    val lift by androidx.compose.animation.core.animateFloatAsState(
        if (dragging) 1.06f else 1f, androidx.compose.animation.core.spring(dampingRatio = 0.55f, stiffness = 500f), label = "lift",
    )
    val density = androidx.compose.ui.platform.LocalDensity.current
    Box(
        Modifier
            .fillMaxWidth()
            .softShadow(RoundedCornerShape(32.dp))
            .clip(RoundedCornerShape(32.dp))
            .background(Nx.Card)
            .padding(6.dp)
            .onSizeChanged { trackPx = it.width }
            .pointerInput(n) {
                val tracker = androidx.compose.ui.input.pointer.util.VelocityTracker()
                detectHorizontalDragGestures(
                    onDragStart = { o ->
                        dragging = true
                        tracker.resetTracking()
                        scope.launch { thumb.animateTo(posAt(o.x), androidx.compose.animation.core.spring(stiffness = 1400f)) }
                    },
                    onDragEnd = {
                        // Un lanzamiento rápido pasa a la siguiente aunque no hayas llegado a la mitad.
                        val v = tracker.calculateVelocity().x / slotPx()
                        val pos = thumb.value
                        val target = when {
                            v < -2.5f -> kotlin.math.floor(pos + 0.02f)
                            v > 2.5f -> kotlin.math.ceil(pos - 0.02f)
                            else -> kotlin.math.round(pos)
                        }.toInt().coerceIn(0, n - 1)
                        dragging = false
                        dragVel = 0f
                        follow(target.toFloat())
                        scope.launch { thumb.animateTo(target.toFloat(), snap, initialVelocity = v) }
                    },
                    onDragCancel = {
                        dragging = false
                        dragVel = 0f
                        scope.launch { thumb.animateTo(kotlin.math.round(thumb.value), snap) }
                    },
                ) { change, _ ->
                    change.consume()
                    tracker.addPosition(change.uptimeMillis, change.position)
                    dragVel = tracker.calculateVelocity().x / slotPx()
                    val p = posAt(change.position.x)
                    scope.launch { thumb.snapTo(p) }
                    follow(p)
                }
            },
    ) {
        val slotDp = with(density) { slotPx().toDp() }
        // La píldora: se estira en la dirección del movimiento y se levanta al arrastrarla.
        Box(
            Modifier
                .graphicsLayer {
                    translationX = thumb.value * slotPx()
                    val v = if (dragging) dragVel else thumb.velocity
                    val stretch = (kotlin.math.abs(v) * 0.035f).coerceAtMost(0.22f)
                    scaleX = lift * (1f + stretch)
                    scaleY = lift * (1f - stretch * 0.3f)
                }
                .width(slotDp)
                .height(52.dp)
                .clip(RoundedCornerShape(50))
                .background(cs.secondaryContainer),
        )
        Row(Modifier.fillMaxWidth().height(52.dp)) {
            items.forEachIndexed { k, item ->
                val sel = item.key == selected
                // Lo cerca que está la píldora (1 encima, 0 lejos): el nombre aparece poco a poco.
                val near = (1f - kotlin.math.abs(thumb.value - k)).coerceIn(0f, 1f)
                val src = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
                Box(
                    Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clickable(src, indication = null, role = androidx.compose.ui.semantics.Role.Tab) {
                            if (!sel) haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                            onSelect(item.key)
                        }
                        .semantics { contentDescription = item.label; this.selected = sel },
                    contentAlignment = Alignment.Center,
                ) {
                    Row(Modifier.clearAndSetSemantics { }.pressScale(src, 0.86f), verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                                item.icon, null, modifier = Modifier.size(24.dp),
                                tint = androidx.compose.ui.graphics.lerp(cs.onSurfaceVariant, cs.onSecondaryContainer, near),
                            )
                        val gap = with(density) { 8.dp.roundToPx() }
                        Text(
                            item.label, maxLines = 1, softWrap = false, color = cs.onSecondaryContainer,
                            style = if (n > 3) MaterialTheme.typography.labelMedium else MaterialTheme.typography.labelLarge,
                            modifier = Modifier
                                .clipToBounds()
                                .layout { m, _ ->
                                    val p = m.measure(androidx.compose.ui.unit.Constraints())
                                    val w = ((p.width + gap) * near).toInt()
                                    layout(w, p.height) { p.placeRelative(gap, 0) }
                                }
                                .graphicsLayer { alpha = near * near * near },
                        )
                    }
                }
            }
        }
    }
}

/** Cómo se dice un día al apuntar algo en él: "Mañana ", "El viernes ", "El 5 de enero ". Hoy no hace falta. */
private fun dayPhrase(d: LocalDate): String {
    val today = LocalDate.now()
    val es = Locale.forLanguageTag("es-ES")
    return when {
        d <= today -> ""
        d == today.plusDays(1) -> "Mañana "
        d < today.plusDays(7) -> "El ${d.dayOfWeek.getDisplayName(TextStyle.FULL, es)} "
        else -> "El ${d.dayOfMonth} de ${d.month.getDisplayName(TextStyle.FULL, es)} "
    }
}
