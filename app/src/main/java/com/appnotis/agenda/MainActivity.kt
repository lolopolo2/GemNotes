package com.appnotis.agenda

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.indication
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.Today
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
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
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.foundation.layout.fillMaxHeight
import kotlinx.coroutines.launch
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.appnotis.agenda.data.Capture
import com.appnotis.agenda.data.Origin
import com.appnotis.agenda.data.SuggestionStatus
import com.appnotis.agenda.data.Task
import com.appnotis.agenda.ui.AppViewModel
import com.appnotis.agenda.ui.ComposerState
import com.appnotis.agenda.ui.Permissions
import com.appnotis.agenda.ui.accessibilitySettings
import com.appnotis.agenda.ui.fullScreenSettings
import com.appnotis.agenda.ui.components.AuroraBackground
import com.appnotis.agenda.ui.components.frostSource
import com.appnotis.agenda.ui.components.frosted
import com.appnotis.agenda.ui.components.softShadow
import com.appnotis.agenda.ui.components.pressScale
import com.appnotis.agenda.ui.components.Sparkle
import com.appnotis.agenda.ui.screens.CaptureSheet
import com.appnotis.agenda.ui.screens.CapturesScreen
import com.appnotis.agenda.ui.screens.ComposerOverlay
import com.appnotis.agenda.ui.screens.ComposerPill
import com.appnotis.agenda.ui.screens.SettingsScreen
import com.appnotis.agenda.ui.screens.SuggestionsScreen
import com.appnotis.agenda.ui.screens.TaskEditSheet
import com.appnotis.agenda.ui.screens.TodayScreen
import com.appnotis.agenda.ui.theme.AppNotisTheme
import com.appnotis.agenda.ui.theme.Nx
import kotlinx.coroutines.delay

class MainActivity : ComponentActivity() {

    private val vm: AppViewModel by viewModels()

    /** Intent pendiente (pestaña o contenido compartido). */
    private var pendingIntent by mutableStateOf<Intent?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        pendingIntent = intent
        // Presentación solo al abrir la app de cero y directamente en Hoy (no al volver de una
        // notificación a otra pestaña ni al compartir algo).
        val intro = savedInstanceState == null && intent?.getStringExtra(EXTRA_TAB) == null && intent?.action != Intent.ACTION_SEND
        setContent {
            AppNotisTheme {
                var showIntro by remember { mutableStateOf(intro) }
                Box(Modifier.fillMaxSize()) {
                    Root(vm, pendingIntent) { pendingIntent = null }
                    if (showIntro) com.appnotis.agenda.ui.components.GemIntroOverlay { showIntro = false }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        // Abrir la app es estar despierto: si se perdió el aviso de desbloqueo, la mañana empieza ya.
        com.appnotis.agenda.widget.Signals.checkPresent(this)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        pendingIntent = intent
    }

    companion object {
        const val EXTRA_TAB = "tab"
        const val TAB_TODAY = "today"
        const val TAB_SUGGESTIONS = "suggestions"
        const val TAB_CAPTURES = "captures"
        const val TAB_SETTINGS = "settings"
        /** No es una pestaña: abre encima la pantalla "Tu noche" (resumen al despertar). */
        const val TAB_NIGHT = "night"
    }
}

private data class NavItem(val key: String, val label: String, val icon: ImageVector)

private val navItems = listOf(
    NavItem(MainActivity.TAB_TODAY, "Hoy", Icons.Outlined.Today),
    NavItem(MainActivity.TAB_SUGGESTIONS, "Planes", Icons.Outlined.AutoAwesome),
    NavItem(MainActivity.TAB_CAPTURES, "Capturas", Icons.Outlined.PhotoLibrary),
    NavItem(MainActivity.TAB_SETTINGS, "Ajustes", Icons.Outlined.Tune),
)

@Composable
private fun Root(vm: AppViewModel, incoming: Intent?, consumeIntent: () -> Unit) {
    val ctx = LocalContext.current
    val state by vm.state.collectAsState()
    val composer by vm.composer.collectAsState()
    val nanoStatus by vm.nanoStatus.collectAsState()
    val nanoModel by vm.nanoModel.collectAsState()
    val nanoBytes by vm.nanoBytes.collectAsState()
    val toast by vm.toast.collectAsState()
    val busy by vm.busy.collectAsState()

    var tab by remember { mutableStateOf(MainActivity.TAB_TODAY) }
    var composerOpen by remember { mutableStateOf(false) }
    var composerSeed by remember { mutableStateOf("" to Origin.MANUAL) }
    var editing by remember { mutableStateOf<Task?>(null) }
    var openCapture by remember { mutableStateOf<Capture?>(null) }
    var night by remember { mutableStateOf(false) }
    var perms by remember { mutableStateOf(Permissions.snapshot(ctx)) }

    LifecycleResumeEffect(Unit) {
        perms = Permissions.snapshot(ctx)
        // Por si diste (o quitaste) el permiso del calendario desde los ajustes del sistema.
        com.appnotis.agenda.calendar.CalendarRepo.start(ctx)
        vm.onForeground()
        onPauseOrDispose { }
    }

    val askPost = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { perms = Permissions.snapshot(ctx) }
    val askMedia = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { perms = Permissions.snapshot(ctx) }

    // Primera vez: pide notificaciones directamente.
    LaunchedEffect(Unit) { if (!perms.post) askPost.launch(Manifest.permission.POST_NOTIFICATIONS) }

    // Intents entrantes: pestaña desde una notificación o contenido compartido.
    LaunchedEffect(incoming) {
        val i = incoming ?: return@LaunchedEffect
        i.getStringExtra(MainActivity.EXTRA_TAB)?.let { if (it == MainActivity.TAB_NIGHT) night = true else tab = it }
        if (i.action == Intent.ACTION_SEND) {
            if (i.type?.startsWith("text/") == true) {
                i.getStringExtra(Intent.EXTRA_TEXT)?.let { txt ->
                    vm.resetComposer(); composerSeed = txt to Origin.SHARE; composerOpen = true
                }
            } else if (i.type?.startsWith("image/") == true) {
                i.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)?.let { uri ->
                    tab = MainActivity.TAB_CAPTURES
                    vm.toast("Analizando la imagen…")
                    vm.analyzeSharedImage(uri) { c -> if (c != null) openCapture = c else vm.toast("No he podido abrir la imagen") }
                }
            }
        }
        consumeIntent()
    }

    fun onPermission(k: Permissions.Kind) {
        when (k) {
            Permissions.Kind.LISTENER -> ctx.startActivity(Permissions.listenerSettings(ctx))
            // Si ya está concedido (o Android ya no vuelve a preguntar), abrimos el ajuste para poder quitarlo.
            Permissions.Kind.POST -> if (perms.post) ctx.startActivity(
                Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, ctx.packageName)
            ) else askPost.launch(Manifest.permission.POST_NOTIFICATIONS)
            Permissions.Kind.PROMOTED -> runCatching { ctx.startActivity(Permissions.promotedSettings(ctx)) }.onFailure { ctx.startActivity(Permissions.appSettings(ctx)) }
            Permissions.Kind.EXACT -> runCatching { ctx.startActivity(Permissions.exactSettings(ctx)) }
            Permissions.Kind.MEDIA -> if (perms.media) ctx.startActivity(Permissions.appSettings(ctx)) else askMedia.launch(Manifest.permission.READ_MEDIA_IMAGES)
            Permissions.Kind.FULLSCREEN -> runCatching { ctx.startActivity(Permissions.fullScreenSettings(ctx)) }
            Permissions.Kind.ACCESSIBILITY -> runCatching { ctx.startActivity(Permissions.accessibilitySettings(ctx)) }.onFailure { ctx.startActivity(Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
        }
    }

    val pendingSuggestions = state.suggestions.count { it.status == SuggestionStatus.PENDING }
    val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val bottomSpace = if (tab == MainActivity.TAB_TODAY) 198.dp else 128.dp
    val pad = PaddingValues(start = 16.dp, end = 16.dp, top = top + 4.dp, bottom = bottomSpace)

    val haze = dev.chrisbanes.haze.rememberHazeState()
    AuroraBackground(Modifier.fillMaxSize(), haze = haze) {
        AnimatedContent(
            tab,
            transitionSpec = {
                val dir = if (tabOrder.indexOf(targetState) > tabOrder.indexOf(initialState)) 1 else -1
                (fadeIn(tween(240, delayMillis = 60)) + androidx.compose.animation.slideInHorizontally(androidx.compose.animation.core.spring(dampingRatio = 0.9f, stiffness = 500f)) { dir * it / 6 })
                    .togetherWith(fadeOut(tween(120)) + androidx.compose.animation.slideOutHorizontally(tween(180)) { -dir * it / 8 })
            },
            label = "tab",
        ) { t ->
            when (t) {
                MainActivity.TAB_TODAY -> TodayScreen(
                    state, pad,
                    onToggle = { vm.toggleDone(it) },
                    onEdit = { editing = it },
                    onOpenSuggestions = { tab = MainActivity.TAB_SUGGESTIONS },
                    setupNeeded = !perms.allOk(state.settings),
                    onSetup = { tab = MainActivity.TAB_SETTINGS },
                )
                MainActivity.TAB_SUGGESTIONS -> SuggestionsScreen(
                    state, pad, listening = perms.listener && state.settings.listenEnabled,
                    onAccept = { id, d -> vm.accept(id, d) },
                    onDismiss = { vm.dismiss(it) },
                    onOpenSettings = { tab = MainActivity.TAB_SETTINGS },
                    onClearHistory = { vm.clearPlanHistory() },
                    onSetHistory = { vm.setPlanHistory(it) },
                )
                MainActivity.TAB_CAPTURES -> CapturesScreen(
                    state, pad, perms.media, busy,
                    onRequestPermission = { onPermission(Permissions.Kind.MEDIA) },
                    onImport = { vm.importRecentScreenshots() },
                    onOpen = { openCapture = it },
                )
                else -> SettingsScreen(
                    state, perms, nanoStatus, nanoModel, nanoBytes, busy, pad,
                    onPermission = ::onPermission,
                    onDownloadNano = { vm.downloadNano() },
                    onSettings = { vm.updateSettings(it) },
                    onTestLive = { vm.testLiveUpdate() },
                    onTestDetector = { vm.testDetector(it) },
                    onDeleteTasks = { vm.deleteTasks(it) },
                    onPlanHistory = { vm.setPlanHistory(it) },
                )
            }
        }

        // Velo superior: el contenido se funde bajo la barra de estado
        Box(
            Modifier.align(Alignment.TopCenter).fillMaxWidth().height(top + 28.dp)
                .background(Brush.verticalGradient(listOf(Nx.Bg.copy(alpha = 0.92f), Nx.Bg.copy(alpha = 0.6f), Color.Transparent)))
        )

        // Degradado inferior para que el contenido se funda bajo la barra
        Box(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(bottomSpace + 20.dp)
                .background(Brush.verticalGradient(listOf(Color.Transparent, Nx.Bg.copy(alpha = 0.85f), Nx.Bg, Nx.Bg)))
        )

        Column(
            Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            AnimatedVisibility(tab == MainActivity.TAB_TODAY, enter = fadeIn() + slideInVertically { it / 2 }, exit = fadeOut() + slideOutVertically { it / 2 }) {
                ComposerPill { vm.resetComposer(); composerSeed = "" to Origin.MANUAL; composerOpen = true }
            }
            // Con las capturas apagadas, su pestaña no se muestra (y si estabas en ella, vuelves a Hoy).
            val showCaptures = state.settings.screenshotsEnabled
            LaunchedEffect(showCaptures) { if (!showCaptures && tab == MainActivity.TAB_CAPTURES) tab = MainActivity.TAB_TODAY }
            GlassNavBar(tab, pendingSuggestions, navItems.filter { showCaptures || it.key != MainActivity.TAB_CAPTURES }) { tab = it }
        }

        // Aviso dentro de la app: píldora de cristal como el resto, que aparece y se va con un fundido.
        var lastToast by remember { mutableStateOf("") }
        if (toast != null) lastToast = toast.orEmpty()
        AnimatedVisibility(
            toast != null,
            modifier = Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 8.dp),
            enter = fadeIn(tween(260)), exit = fadeOut(tween(320)),
        ) {
            val cs = MaterialTheme.colorScheme
            val pill = RoundedCornerShape(50)
            Row(
                Modifier
                    .clip(pill)
                    .background(if (Nx.isDark) cs.surfaceContainerHigh.copy(alpha = 0.94f) else cs.surfaceContainerLowest.copy(alpha = 0.94f))
                    .border(1.dp, androidx.compose.ui.graphics.Brush.verticalGradient(listOf(Nx.RimTop, Nx.RimBottom)), pill)
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Sparkle(size = 14.dp, colors = listOf(cs.primary, cs.tertiary))
                Spacer(Modifier.width(8.dp))
                Text(lastToast, color = cs.onSurface, style = MaterialTheme.typography.labelLarge)
            }
        }
        LaunchedEffect(toast) { if (toast != null) { delay(2600); vm.consumeToast() } }

        AnimatedVisibility(composerOpen, enter = fadeIn(tween(250)), exit = fadeOut(tween(200))) {
            ComposerOverlay(
                state = composer,
                nanoStatus = nanoStatus,
                initialText = composerSeed.first,
                initialOrigin = composerSeed.second,
                onUnderstand = { text, origin -> vm.understand(text, origin) },
                onChangeDraft = vm::updateDraft,
                onRemoveDraft = vm::removeDraft,
                onSave = { vm.saveDrafts() },
                onClose = { composerOpen = false; if (composer !is ComposerState.Saved) vm.resetComposer() },
            )
        }

        // Resumen de la noche: se abre desde el widget, encima de todo.
        AnimatedVisibility(
            night,
            enter = fadeIn(tween(320)) + androidx.compose.animation.scaleIn(tween(420), initialScale = 0.94f),
            exit = fadeOut(tween(220)) + androidx.compose.animation.scaleOut(tween(260), targetScale = 0.97f),
        ) {
            com.appnotis.agenda.ui.screens.NightScreen(onClose = { night = false })
        }
    }

    editing?.let { t ->
        TaskEditSheet(
            task = state.tasks.firstOrNull { it.id == t.id } ?: t,
            onDismiss = { editing = null },
            onSave = { vm.saveTask(it) },
            onDelete = { vm.deleteTask(it) },
            onToggle = { vm.toggleDone(it) },
        )
    }
    openCapture?.let { c ->
        CaptureSheet(
            c = state.captures.firstOrNull { it.id == c.id } ?: c,
            state = state,
            onDismiss = { openCapture = null },
            onAccept = { vm.accept(it) },
            onReanalyze = { vm.reanalyze(it) },
            onDelete = { vm.deleteCapture(it) },
        )
    }
}

private val tabOrder = listOf(MainActivity.TAB_TODAY, MainActivity.TAB_SUGGESTIONS, MainActivity.TAB_CAPTURES, MainActivity.TAB_SETTINGS)

@Composable
private fun GlassNavBar(selected: String, badge: Int, items: List<NavItem>, onSelect: (String) -> Unit) {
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
                        BadgedBox(badge = {
                            if (item.key == MainActivity.TAB_SUGGESTIONS && badge > 0) Badge(containerColor = cs.primary, contentColor = cs.onPrimary) { Text("$badge") }
                        }) {
                            Icon(
                                item.icon, null, modifier = Modifier.size(24.dp),
                                tint = androidx.compose.ui.graphics.lerp(cs.onSurfaceVariant, cs.onSecondaryContainer, near),
                            )
                        }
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
