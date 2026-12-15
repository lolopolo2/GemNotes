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
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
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
        setContent { AppNotisTheme { Root(vm, pendingIntent) { pendingIntent = null } } }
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
    // Deslizar a izquierda o derecha sobre el contenido cambia de apartado (mismo orden que la barra).
    val visibleTabs = tabOrder.filter { state.settings.screenshotsEnabled || it != MainActivity.TAB_CAPTURES }
    val swipeTabs = Modifier.pointerInput(visibleTabs) {
        val threshold = 56.dp.toPx()
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false)
            var dx = 0f
            var dy = 0f
            var mine = false      // el gesto es nuestro: horizontal y nadie lo ha usado
            var childTook = false // un hijo (p. ej. una fila con scroll lateral) ya lo usó
            do {
                val ev = awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Final)
                val c = ev.changes.firstOrNull() ?: break
                val d = c.position - c.previousPosition
                dx += d.x; dy += d.y
                val horizontal = kotlin.math.abs(dx) > kotlin.math.abs(dy) * 1.6f
                if (!mine && c.isConsumed && kotlin.math.abs(dx) > kotlin.math.abs(dy)) childTook = true
                if (!mine && !childTook && horizontal && kotlin.math.abs(dx) > viewConfiguration.touchSlop) mine = true
                // Al quedárnoslo, la tarjeta que había debajo no cuenta el gesto como toque.
                if (mine) c.consume()
            } while (ev.changes.any { it.pressed })
            if (mine && kotlin.math.abs(dx) > threshold) {
                val i = visibleTabs.indexOf(tab)
                if (dx < 0 && i in 0 until visibleTabs.lastIndex) tab = visibleTabs[i + 1]
                if (dx > 0 && i > 0) tab = visibleTabs[i - 1]
            }
        }
    }
    AuroraBackground(Modifier.fillMaxSize(), haze = haze) {
        AnimatedContent(
            tab,
            modifier = swipeTabs,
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
    // Barra plana (Material 3 Expressive): la pestaña activa se abre en una píldora con su nombre.
    val cs = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().softShadow(RoundedCornerShape(32.dp)).clip(RoundedCornerShape(32.dp)).background(Nx.Card),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        items.forEach { item ->
            val sel = item.key == selected
            val pill by androidx.compose.animation.animateColorAsState(if (sel) cs.secondaryContainer else Color.Transparent, androidx.compose.animation.core.spring(stiffness = 600f), label = "nav")
            val src = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
            // La activa ocupa más sitio para su nombre; las demás se reparten el resto a partes iguales.
            val w by androidx.compose.animation.core.animateFloatAsState(if (sel) 2f else 1f, androidx.compose.animation.core.spring(dampingRatio = 0.8f, stiffness = 500f), label = "w")
            // Toda la franja de la pestaña (de borde a borde y de arriba abajo) responde al toque;
            // la onda y el hundido se quedan dentro de la píldora.
            Box(
                Modifier
                    .weight(w)
                    .clickable(src, indication = null, role = androidx.compose.ui.semantics.Role.Tab) { onSelect(item.key) }
                    .padding(vertical = 8.dp),
                contentAlignment = Alignment.Center,
            ) {
                Row(
                    Modifier
                        .pressScale(src, 0.9f)
                        .clip(RoundedCornerShape(50))
                        .background(pill)
                        .indication(src, androidx.compose.material3.ripple())
                        .animateContentSize(androidx.compose.animation.core.spring(dampingRatio = 0.8f, stiffness = 500f))
                        .padding(horizontal = if (sel) 20.dp else 18.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    BadgedBox(badge = {
                        if (item.key == MainActivity.TAB_SUGGESTIONS && badge > 0) Badge(containerColor = cs.primary, contentColor = cs.onPrimary) { Text("$badge") }
                    }) {
                        Icon(item.icon, if (sel) null else item.label, tint = if (sel) cs.onSecondaryContainer else cs.onSurfaceVariant, modifier = Modifier.size(24.dp))
                    }
                    if (sel) {
                        Spacer(Modifier.width(8.dp))
                        Text(item.label, style = MaterialTheme.typography.labelLarge, color = cs.onSecondaryContainer, maxLines = 1, softWrap = false)
                    }
                }
            }
        }
    }
}
