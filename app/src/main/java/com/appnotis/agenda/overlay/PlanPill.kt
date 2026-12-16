package com.appnotis.agenda.overlay

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.rounded.AlarmAdd
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Button
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.appnotis.agenda.AppNotisApp
import com.appnotis.agenda.ai.Analyzer
import com.appnotis.agenda.data.Fmt
import com.appnotis.agenda.data.SuggestionStatus
import com.appnotis.agenda.data.TaskOps
import com.appnotis.agenda.notify.Notifier
import com.appnotis.agenda.ui.components.Sparkle
import com.appnotis.agenda.ui.components.geminiGlow
import com.appnotis.agenda.ui.screens.ShimmerText
import com.appnotis.agenda.ui.theme.Nx
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private sealed interface PillPhase {
    data object Refining : PillPhase
    data object Ready : PillPhase
    data object Nothing : PillPhase
    data class Created(val text: String) : PillPhase
}

/**
 * Píldora flotante tipo "Traducir ahora": aparece con la propuesta, se despliega en una
 * tarjeta al tocarla y se descarta deslizando hacia abajo. Mientras está en pantalla,
 * Gemini Nano revisa lo que encontraron las reglas.
 */
@Composable
fun PlanPill(id: String, onFinish: () -> Unit, onEdit: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val state by AppNotisApp.store.state.collectAsState()
    val live = state.suggestions.firstOrNull { it.id == id }
    // Con el historial apagado, la propuesta desaparece al resolverla: se recuerda la última para
    // poder acabar la animación de "creada" en vez de cortarla.
    val lastSeen = remember { arrayOfNulls<com.appnotis.agenda.data.Suggestion>(1) }
    if (live != null) lastSeen[0] = live
    val s = live ?: lastSeen[0]?.copy(status = SuggestionStatus.ACCEPTED)

    var expanded by remember { mutableStateOf(false) }
    var phase by remember { mutableStateOf<PillPhase>(PillPhase.Ready) }
    var touches by remember { mutableIntStateOf(0) }
    val visible = remember { MutableTransitionState(false).apply { targetState = true } }
    var leaveQuietly by remember { mutableStateOf(false) }

    // Cuando termina la animación de salida, cerramos la ventana.
    LaunchedEffect(visible.isIdle, visible.currentState) {
        if (visible.isIdle && !visible.currentState && !visible.targetState) onFinish()
    }
    fun close(notifyLater: Boolean = false) {
        if (!visible.targetState) return
        if (notifyLater) s?.let { if (it.status == SuggestionStatus.PENDING) Notifier.showSuggestion(ctx, it, quiet = true) }
        leaveQuietly = notifyLater
        visible.targetState = false
    }

    // La propuesta ya no está pendiente (la aceptaste desde la app, por ejemplo)
    LaunchedEffect(s?.status) { if (s == null || (s.status != SuggestionStatus.PENDING && phase !is PillPhase.Created)) close() }

    // Gemini Nano solo funciona con una actividad nuestra delante: al desplegar la píldora
    // abrimos un instante el "puente" invisible para que revise la propuesta.
    val bridge by NanoBridgeActivity.results.collectAsState()
    var nanoAsked by remember { mutableStateOf(false) }
    fun askNano() {
        if (nanoAsked || s == null || s.byNano) return
        nanoAsked = true
        phase = PillPhase.Refining
        runCatching { NanoBridgeActivity.launch(id) }.onFailure { phase = PillPhase.Ready }
    }
    LaunchedEffect(bridge[id]) {
        val r = bridge[id] as? NanoBridgeActivity.Result.Done ?: return@LaunchedEffect
        if (phase is PillPhase.Created) return@LaunchedEffect
        phase = when (r.refined) {
            is Analyzer.Refined.NothingToDo -> PillPhase.Nothing
            else -> PillPhase.Ready
        }
    }
    // Si el puente no llega a responder, seguimos con lo que encontraron las reglas
    LaunchedEffect(nanoAsked) {
        if (!nanoAsked) return@LaunchedEffect
        delay(12_000)
        if (phase == PillPhase.Refining) phase = PillPhase.Ready
    }

    // Se retira sola si no la tocas (la propuesta queda en "Planes" y como notificación silenciosa)
    LaunchedEffect(expanded, phase, touches) {
        if (phase is PillPhase.Created) return@LaunchedEffect
        delay(if (expanded) 30_000 else 9_000)
        close(notifyLater = true)
    }

    fun create() {
        if (phase is PillPhase.Created) return
        haptics.performHapticFeedback(HapticFeedbackType.Confirm)
        scope.launch {
            val t = TaskOps.acceptSuggestion(ctx, id)
            phase = PillPhase.Created(t?.remindAt?.let { "Te aviso ${Fmt.dayTime(it).replaceFirstChar { c -> c.lowercase() }}" } ?: "Añadido a tu agenda")
            delay(1700)
            close()
        }
    }

    fun ignore() {
        scope.launch { TaskOps.dismissSuggestion(ctx, id) }
        close()
    }

    // Arrastrar hacia abajo para descartar (queda guardada)
    val density = LocalDensity.current
    val drag = remember { Animatable(0f) }
    val dismissPx = with(density) { 56.dp.toPx() }
    val dragState = rememberDraggableState { d -> scope.launch { drag.snapTo((drag.value + d).coerceAtLeast(-40f)) } }

    val screenW = LocalConfiguration.current.screenWidthDp.dp
    val cs = MaterialTheme.colorScheme

    AnimatedVisibility(
        visibleState = visible,
        enter = fadeIn(tween(180)) + scaleIn(spring(dampingRatio = 0.62f, stiffness = Spring.StiffnessMediumLow), initialScale = 0.6f) +
            slideInVertically(spring(dampingRatio = 0.7f, stiffness = Spring.StiffnessMediumLow)) { it / 2 },
        exit = fadeOut(tween(180)) + scaleOut(tween(220), targetScale = 0.85f) + slideOutVertically(tween(240)) { it / 3 },
    ) {
        // Margen para que quepa el halo del borde Gemini
        Box(
            Modifier
                .padding(horizontal = 14.dp, vertical = 14.dp)
                .offset { IntOffset(0, drag.value.roundToInt()) }
                .draggable(
                    dragState, Orientation.Vertical,
                    onDragStarted = { touches++ },
                    onDragStopped = {
                        if (drag.value > dismissPx) close(notifyLater = true)
                        else scope.launch { drag.animateTo(0f, spring(dampingRatio = 0.6f)) }
                    },
                ),
        ) {
            val shape = RoundedCornerShape(if (expanded) 28.dp else 32.dp)
            val created = phase is PillPhase.Created
            Box(
                Modifier
                    .geminiGlow(active = !created, corner = if (expanded) 28.dp else 32.dp, glow = 12.dp, width = 1.5.dp, speedMs = if (phase == PillPhase.Refining) 1600 else 4200)
                    .clip(shape)
                    .background(if (created) cs.primaryContainer else if (Nx.isDark) cs.surfaceContainerHigh.copy(alpha = 0.98f) else cs.surfaceContainerLowest.copy(alpha = 0.98f))
                    .border(1.dp, androidx.compose.ui.graphics.Brush.verticalGradient(listOf(Nx.RimTop, Nx.RimBottom)), shape),
            ) {
                AnimatedContent(
                    targetState = when {
                        created -> 2
                        expanded -> 1
                        else -> 0
                    },
                    transitionSpec = {
                        (fadeIn(tween(220, delayMillis = 90)) togetherWith fadeOut(tween(90)))
                            .using(SizeTransform(clip = false) { _, _ -> spring(dampingRatio = 0.78f, stiffness = 420f) })
                    },
                    label = "pill",
                ) { mode ->
                    when (mode) {
                        2 -> CreatedPill((phase as? PillPhase.Created)?.text.orEmpty())
                        1 -> ExpandedCard(
                            width = screenW - 28.dp,
                            phase = phase,
                            suggestion = s,
                            onCreate = ::create,
                            onIgnore = ::ignore,
                            onEdit = onEdit,
                        )
                        else -> CollapsedPill(
                            phase = phase,
                            title = s?.title.orEmpty(),
                            whenText = s?.dueAt?.let { Fmt.dayTime(it) },
                            onExpand = { touches++; expanded = true; askNano() },
                            onCreate = ::create,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CollapsedPill(phase: PillPhase, title: String, whenText: String?, onExpand: () -> Unit, onCreate: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Row(
        Modifier
            .widthIn(min = 220.dp, max = 380.dp)
            .clickable(onClick = onExpand)
            .padding(start = 16.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (phase == PillPhase.Refining) com.appnotis.agenda.ui.components.AiLoader(size = 26.dp) else Sparkle(size = 20.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f, fill = false)) {
            Text(
                if (phase == PillPhase.Nothing) "Nada que apuntar" else "¿Te lo recuerdo?",
                style = MaterialTheme.typography.labelLarge, color = cs.onSurface, maxLines = 1,
            )
            Text(
                listOfNotNull(whenText, title.takeIf { it.isNotBlank() }).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall, color = cs.primary, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(12.dp))
        FilledIconButton(onClick = onCreate, modifier = Modifier.size(44.dp), enabled = phase != PillPhase.Nothing) {
            Icon(Icons.Rounded.AlarmAdd, "Crear recordatorio", Modifier.size(22.dp))
        }
    }
}

@Composable
private fun CreatedPill(text: String) {
    val cs = MaterialTheme.colorScheme
    Row(
        Modifier.widthIn(min = 220.dp).padding(horizontal = 18.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(28.dp).clip(CircleShape).background(cs.primary), contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.Check, null, tint = cs.onPrimary, modifier = Modifier.size(18.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column {
            Text("Recordatorio creado", style = MaterialTheme.typography.labelLarge, color = cs.onPrimaryContainer)
            Text(text, style = MaterialTheme.typography.bodySmall, color = cs.onPrimaryContainer.copy(alpha = 0.8f))
        }
    }
}

@Composable
private fun ExpandedCard(
    width: androidx.compose.ui.unit.Dp,
    phase: PillPhase,
    suggestion: com.appnotis.agenda.data.Suggestion?,
    onCreate: () -> Unit,
    onIgnore: () -> Unit,
    onEdit: () -> Unit,
) {
    val s = suggestion ?: return
    val cs = MaterialTheme.colorScheme
    Column(Modifier.width(width).padding(18.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (phase == PillPhase.Refining) com.appnotis.agenda.ui.components.AiLoader(size = 20.dp) else Sparkle(size = 14.dp)
            Spacer(Modifier.width(6.dp))
            Text(
                when (phase) {
                    PillPhase.Refining -> "Gemini Nano está revisando…"
                    PillPhase.Nothing -> "Nano no ve nada que apuntar"
                    else -> if (s.byNano) "Plan detectado por Gemini Nano" else "Plan detectado"
                },
                style = MaterialTheme.typography.labelMedium, color = cs.primary, modifier = Modifier.weight(1f),
            )
            IconButton(onClick = onEdit, modifier = Modifier.size(36.dp)) { Icon(Icons.Outlined.Edit, "Editar", Modifier.size(18.dp), tint = cs.onSurfaceVariant) }
        }
        Spacer(Modifier.height(6.dp))
        Text(s.dueAt?.let { Fmt.dayTime(it) } ?: s.title, style = MaterialTheme.typography.headlineSmall, color = cs.onSurface)
        val line = listOfNotNull(
            if (s.dueAt != null) s.title else null,
            s.location?.takeIf { it != s.title },
            s.dueAt?.takeIf { s.remindBeforeMin > 0 }?.let { "aviso a las ${Fmt.time(it - s.remindBeforeMin * 60_000L)}" },
        ).joinToString(" · ")
        if (phase == PillPhase.Refining) ShimmerText(line.ifEmpty { "Leyendo el mensaje…" }, MaterialTheme.typography.bodyMedium)
        else if (line.isNotEmpty()) Text(line, style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant)
        Spacer(Modifier.height(10.dp))
        Box(Modifier.clip(RoundedCornerShape(14.dp)).background(cs.surfaceContainerHighest).padding(horizontal = 12.dp, vertical = 8.dp)) {
            val from = listOfNotNull(s.sender, s.sourceApp).joinToString(" · ")
            Text(
                (if (from.isNotEmpty()) "$from: " else "") + "“${s.originalText.take(160)}”",
                style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant, maxLines = 3, overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.height(14.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End), modifier = Modifier.align(Alignment.End)) {
            OutlinedButton(onClick = onIgnore) { Text("Ignorar") }
            Button(onClick = onCreate, enabled = phase != PillPhase.Refining) {
                Icon(Icons.Rounded.AlarmAdd, null, Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(if (phase == PillPhase.Nothing) "Crear igualmente" else "Crear alarma")
            }
        }
    }
}
