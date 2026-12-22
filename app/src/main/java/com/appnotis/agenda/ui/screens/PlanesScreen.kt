package com.appnotis.agenda.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.appnotis.agenda.ai.VoiceInput
import com.appnotis.agenda.data.Fmt
import com.appnotis.agenda.data.Origin
import com.appnotis.agenda.data.Task
import com.appnotis.agenda.notify.Notifier
import com.appnotis.agenda.ui.PlanTurn
import com.appnotis.agenda.ui.Tweak
import com.appnotis.agenda.ui.components.AiLoader
import com.appnotis.agenda.ui.components.DrawnCheck
import com.appnotis.agenda.ui.components.Gemi
import com.appnotis.agenda.ui.components.Mood
import com.appnotis.agenda.ui.components.enterUp
import com.appnotis.agenda.ui.components.pressScale
import com.appnotis.agenda.ui.components.softShadow
import com.appnotis.agenda.ui.theme.Nx
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Cómo se abre Planes: normal, con el teclado listo o ya escuchando (desde el widget o un acceso directo). */
enum class PlanesStart { NONE, WRITE, SPEAK }

/**
 * Planes: aquí le dices a Ango, escribiendo o hablando, lo que no quieres olvidar. Lo entiende Gemini
 * Nano en el móvil, se guarda al momento y su tarjeta deja deshacerlo o retocarlo con un toque.
 */
@Composable
fun PlanesScreen(
    tasks: List<Task>,
    turns: List<PlanTurn>,
    voice: VoiceInput.State,
    contentPadding: PaddingValues,
    /** Lo que ocupa la barra de menús de abajo (sin contar la zona de gestos). */
    navHeight: androidx.compose.ui.unit.Dp,
    start: PlanesStart,
    seed: String,
    onStarted: () -> Unit,
    onSay: (String) -> Unit,
    onMic: () -> Unit,
    onUndo: (String) -> Unit,
    onTweak: (String, Tweak) -> Unit,
    onEdit: (Task) -> Unit,
    onSaveAnyway: (PlanTurn) -> Unit,
) {
    var text by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue("")) }
    // El cursor siempre al final, para seguir escribiendo.
    fun fill(s: String) { text = TextFieldValue(s, TextRange(s.length)) }
    val focus = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    val density = LocalDensity.current
    val ime = with(density) { WindowInsets.ime.getBottom(density).toDp() }
    val gestures = with(density) { WindowInsets.navigationBars.getBottom(density).toDp() }
    val typing = ime > gestures + 40.dp
    val listening = voice != VoiceInput.State.Idle

    LaunchedEffect(start) {
        when (start) {
            PlanesStart.NONE -> return@LaunchedEffect
            PlanesStart.WRITE -> {
                if (seed.isNotEmpty()) fill(seed)
                // Cuando la pestaña ha terminado de entrar: antes, Android no saca el teclado.
                kotlinx.coroutines.delay(320)
                runCatching { focus.requestFocus() }
                keyboard?.show()
            }
            PlanesStart.SPEAK -> onMic()
        }
        onStarted()
    }

    fun send() {
        if (text.text.isBlank()) return
        onSay(text.text)
        text = TextFieldValue("")
        keyboard?.hide()
        focusManager.clearFocus()
    }

    val list = rememberLazyListState()
    // Lo último siempre a la vista: al decir algo y cuando llega su respuesta.
    LaunchedEffect(turns.lastOrNull()?.id, turns.lastOrNull()?.phase, typing) {
        if (turns.isNotEmpty()) list.animateScrollToItem(turns.size)
    }

    // Los dos sitios de Gemi: el centro (cuando no hay nada) y su asiento encima del campo.
    var stage by remember { mutableStateOf<Rect?>(null) }
    var seat by remember { mutableStateOf<Rect?>(null) }
    var home by remember { mutableStateOf<LayoutCoordinates?>(null) }
    var root by remember { mutableStateOf(IntSize.Zero) }
    val voiceNow by rememberUpdatedState(voice)
    CompositionLocalProvider(LocalHome provides { home }) {
    Box(Modifier.fillMaxSize().onSizeChanged { root = it }.onGloballyPositioned { home = it }) {
    Column(Modifier.fillMaxSize().padding(bottom = maxOf(ime + 8.dp, gestures + navHeight))) {
        LazyColumn(
            state = list,
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = contentPadding.calculateTopPadding(), bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(key = "head") {
                Text("Planes", style = MaterialTheme.typography.displaySmall, color = Nx.Text, modifier = Modifier.padding(top = 12.dp, bottom = 4.dp))
            }
            if (turns.isEmpty()) item(key = "empty") { Welcome(small = typing, onStage = { stage = it }) { fill(it); runCatching { focus.requestFocus() } } }
            items(turns, key = { it.id }) { t ->
                TurnView(t, tasks, last = t.id == turns.last().id, onUndo, onTweak, onEdit, onSaveAnyway)
            }
        }

        // El asiento de Gemi, justo encima del campo, y el micrófono en el centro.
        Box(Modifier.fillMaxWidth()) {
            Box(Modifier.align(Alignment.BottomStart).padding(start = 18.dp).size(SeatSize).seat { seat = it })
            androidx.compose.animation.AnimatedVisibility(
                !typing, Modifier.align(Alignment.BottomCenter),
                enter = fadeIn(tween(200)) + expandVertically(), exit = fadeOut(tween(120)) + shrinkVertically(),
            ) { MicDock(voice, onMic) }
        }
        AnimatedVisibility(!listening, enter = fadeIn(tween(200)) + expandVertically(), exit = fadeOut(tween(120)) + shrinkVertically()) {
            InputRow(text, { text = it }, focus, ::send)
        }
    }

    // ---- Gemi: una sola en toda la pantalla, que va de un sitio a otro ----
    val atHome = turns.isEmpty() && !typing
    val target = if (atHome) stage ?: seat else seat
    if (target != null) {
        val last = turns.lastOrNull()
        // El resultado se celebra al llegar, no cada vez que vuelves a esta pestaña.
        var reaction by remember { mutableStateOf<Mood?>(null) }
        var known by remember { mutableStateOf(last?.let { it.id to it.phase }) }
        LaunchedEffect(last?.id, last?.phase) {
            val here = last?.let { it.id to it.phase }
            if (here == known) return@LaunchedEffect
            known = here
            reaction = when (last?.phase) {
                PlanTurn.Phase.SAVED -> Mood.Found
                PlanTurn.Phase.NOTHING -> Mood.Puzzled
                else -> null
            }
            if (reaction != null) { delay(3_600); reaction = null }
        }
        val mood = when {
            voice is VoiceInput.State.Listening -> Mood.Listening
            voice is VoiceInput.State.Finishing || last?.phase == PlanTurn.Phase.THINKING -> Mood.Thinking
            text.text.isNotEmpty() -> Mood.Reading
            else -> reaction ?: Mood.Inviting
        }
        // Dónde está el cursor visto desde ella: mide el texto igual que lo hace el campo.
        val measurer = rememberTextMeasurer()
        val style = MaterialTheme.typography.bodyLarge
        val currentText by rememberUpdatedState(text)
        val currentTarget by rememberUpdatedState(target)
        Walker(target) { lean ->
            Gemi(
                size = StageSize, mood = mood,
                look = {
                    val t = currentText
                    if (t.text.isEmpty()) null else with(density) {
                        val inner = (root.width - (16 * 2 + 16 * 2 + 54).dp.toPx()).toInt().coerceAtLeast(1)
                        val caret = measurer.measure(t.text, style, constraints = Constraints(maxWidth = inner))
                            .getCursorRect(t.selection.end.coerceIn(0, t.text.length)).left
                        Offset(((32.dp.toPx() + caret - currentTarget.center.x) / 230.dp.toPx()).coerceIn(-1f, 1f), 0.95f)
                    }
                },
                level = { (voiceNow as? VoiceInput.State.Listening)?.level ?: 0f },
                modifier = Modifier.graphicsLayer { rotationZ = lean() },
            )
        }
    }
    }
    }
}

private val StageSize = 124.dp
private val SeatSize = 80.dp

/** Dice dónde está este hueco dentro de la pantalla de Planes. */
@Composable
private fun Modifier.seat(onPlace: (Rect) -> Unit): Modifier {
    val home = LocalHome.current
    return onGloballyPositioned { c -> home()?.takeIf { it.isAttached && c.isAttached }?.let { onPlace(it.localBoundingBoxOf(c, clipBounds = false)) } }
}

private val LocalHome = staticCompositionLocalOf<() -> LayoutCoordinates?> { { null } }

/** Lleva a Gemi hasta [target] con un muelle, cambiando de tamaño por el camino e inclinándose al correr. */
@Composable
private fun Walker(target: Rect, content: @Composable (lean: () -> Float) -> Unit) {
    val full = with(LocalDensity.current) { StageSize.toPx() }
    val pos = remember { Animatable(target.topLeft, Offset.VectorConverter) }
    val scale = remember { Animatable(target.width / full) }
    LaunchedEffect(target) {
        launch { pos.animateTo(target.topLeft, spring(dampingRatio = 0.72f, stiffness = 260f)) }
        scale.animateTo(target.width / full, spring(dampingRatio = 0.72f, stiffness = 260f))
    }
    Box(
        Modifier.size(StageSize).graphicsLayer {
            transformOrigin = TransformOrigin(0f, 0f)
            translationX = pos.value.x; translationY = pos.value.y
            scaleX = scale.value; scaleY = scale.value
        },
    ) { content { (pos.velocity.x / 160f).coerceIn(-14f, 14f) } }
}


/** Pantalla vacía: Gemi te pregunta y tres ejemplos que se pueden tocar. */
@Composable
private fun Welcome(small: Boolean, onStage: (Rect) -> Unit, onExample: (String) -> Unit) {
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        AnimatedVisibility(!small) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.size(StageSize).seat(onStage)) // aquí se pone Gemi
                Spacer(Modifier.height(6.dp))
            }
        }
        Text("¿Qué no quieres olvidar?", style = MaterialTheme.typography.headlineSmall, color = Nx.Text, textAlign = TextAlign.Center, modifier = Modifier.enterUp(1))
        Spacer(Modifier.height(16.dp))
        Column(verticalArrangement = Arrangement.spacedBy(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            listOf(
                "Mandarle un audio a Marta en un rato",
                "Mañana a las 5 dentista y comprar pan",
                "Sacar la basura cada lunes por la noche",
            ).forEachIndexed { i, ex ->
                val src = remember { MutableInteractionSource() }
                Text(
                    ex, style = MaterialTheme.typography.bodyMedium, color = Nx.TextDim, textAlign = TextAlign.Center,
                    modifier = Modifier.enterUp(i + 2).pressScale(src)
                        .clip(RoundedCornerShape(50)).background(Nx.Card)
                        .border(1.dp, Nx.RimTop, RoundedCornerShape(50))
                        .clickable(src, androidx.compose.material3.ripple()) { onExample(ex) }
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                )
            }
        }
    }
}

/** Una cosa que has dicho (a la derecha) y debajo lo que se ha apuntado. */
@Composable
private fun TurnView(
    turn: PlanTurn,
    tasks: List<Task>,
    last: Boolean,
    onUndo: (String) -> Unit,
    onTweak: (String, Tweak) -> Unit,
    onEdit: (Task) -> Unit,
    onSaveAnyway: (PlanTurn) -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth().animateContentSize(spring(dampingRatio = 0.85f, stiffness = 380f)), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            Modifier.align(Alignment.End).enterUp(0).widthIn(max = 320.dp)
                .clip(RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp, bottomStart = 22.dp, bottomEnd = 6.dp))
                .background(cs.primaryContainer).padding(horizontal = 16.dp, vertical = 11.dp),
        ) {
            if (turn.origin == Origin.VOICE) {
                Icon(Icons.Outlined.Mic, "Dictado", tint = cs.onPrimaryContainer, modifier = Modifier.padding(top = 2.dp).size(16.dp))
                Spacer(Modifier.width(8.dp))
            }
            Text(turn.text, style = MaterialTheme.typography.bodyLarge, color = cs.onPrimaryContainer, maxLines = 6, overflow = TextOverflow.Ellipsis)
        }
        AnimatedContent(turn.phase, transitionSpec = { fadeIn(tween(260)) togetherWith fadeOut(tween(140)) }, label = "turn") { phase ->
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                when (phase) {
                    // Pensar ya lo hace Gemi; aquí basta con decirlo.
                    PlanTurn.Phase.THINKING -> ShimmerText("Lo estoy entendiendo…", MaterialTheme.typography.bodyMedium)
                    PlanTurn.Phase.NOTHING -> Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("No veo nada que apuntar en este texto.", style = MaterialTheme.typography.bodyMedium, color = Nx.TextDim, modifier = Modifier.weight(1f))
                        TextButton(onClick = { onSaveAnyway(turn) }) { Text("Apuntar igualmente") }
                    }
                    PlanTurn.Phase.SAVED -> {
                        turn.tasks.forEachIndexed { i, made -> SavedCard(made, tasks.firstOrNull { it.id == made.id }, i, onUndo, onEdit) }
                        // Retoques con un toque: solo en lo último y si es una sola cosa (si no, no se sabría a cuál).
                        val only = turn.tasks.singleOrNull()?.let { m -> tasks.firstOrNull { it.id == m.id } }
                        if (last && only != null && !only.done) TweakRow(only, onTweak)
                    }
                }
            }
        }
    }
}

@Composable
private fun SavedCard(made: Task, live: Task?, index: Int, onUndo: (String) -> Unit, onEdit: (Task) -> Unit) {
    val shape = RoundedCornerShape(22.dp)
    val src = remember { MutableInteractionSource() }
    val t = live ?: made
    Row(
        Modifier.fillMaxWidth().enterUp(index + 1).pressScale(src, 0.98f)
            .then(if (live != null) Modifier.softShadow(shape, 3.dp) else Modifier)
            .clip(shape).background(if (live != null) Nx.Card else Color.Transparent).border(1.dp, Nx.RimTop, shape)
            .clickable(src, androidx.compose.material3.ripple(), enabled = live != null, onClickLabel = "Editar") { onEdit(t) }
            .padding(start = 14.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (live != null) {
            Box(Modifier.size(30.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer), contentAlignment = Alignment.Center) {
                DrawnCheck(size = 20.dp, color = MaterialTheme.colorScheme.onPrimaryContainer, delayMs = 180L + index * 120L)
            }
            Spacer(Modifier.width(12.dp))
        }
        Column(Modifier.weight(1f).padding(vertical = 4.dp)) {
            Text(
                t.title, style = MaterialTheme.typography.titleMedium, color = if (live != null) Nx.Text else Nx.TextFaint,
                textDecoration = if (live == null) TextDecoration.LineThrough else null, maxLines = 3, overflow = TextOverflow.Ellipsis,
            )
            Text(if (live != null) summary(t) else "Deshecho", style = MaterialTheme.typography.bodySmall, color = Nx.TextDim)
        }
        if (live != null) TextButton(onClick = { onUndo(t.id) }) { Text("Deshacer") }
    }
}

/** "Mañana · 17:00 · aviso 1 h antes · cada semana · Google Calendar". */
fun summary(t: Task): String = listOfNotNull(
    when {
        t.dueAt == null -> "Sin fecha"
        t.noTime -> "${Fmt.day(t.dueAt)}, sin hora"
        else -> Fmt.dayTime(t.dueAt)
    },
    t.remindBeforeMin.takeIf { it > 0 && t.dueAt != null && !t.noTime }?.let { "aviso ${Notifier.lead(it)} antes" },
    "alarma".takeIf { t.alarm == true },
    t.repeat?.label?.lowercase(),
    t.location,
    "Google Calendar".takeIf { t.calendarEventId != null },
).joinToString(" · ")

@Composable
private fun TweakRow(t: Task, onTweak: (String, Tweak) -> Unit) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        // El calendario, primero: es la opción que más se busca después de apuntar algo.
        listOf(Tweak.CALENDAR, Tweak.LATER, Tweak.TONIGHT, Tweak.TOMORROW, Tweak.NO_DATE, Tweak.ALARM, Tweak.WEEKLY).forEach { w ->
            FilterChip(
                selected = when (w) {
                    Tweak.CALENDAR -> t.calendarEventId != null
                    Tweak.NO_DATE -> t.dueAt == null
                    Tweak.ALARM -> t.alarm == true
                    Tweak.WEEKLY -> t.repeat != null
                    else -> false
                },
                onClick = { onTweak(t.id, w) },
                label = { Text(if (w == Tweak.WEEKLY) t.repeat?.label ?: w.label else w.label) },
            )
        }
    }
}

/** El micrófono: un botón que, al escuchar, se convierte en una gota que se mueve con tu voz. */
@Composable
private fun MicDock(voice: VoiceInput.State, onMic: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val haptic = LocalHapticFeedback.current
    val listening = voice is VoiceInput.State.Listening
    val busy = voice is VoiceInput.State.Finishing
    val level by animateFloatAsState((voice as? VoiceInput.State.Listening)?.level ?: 0f, spring(dampingRatio = 0.6f, stiffness = 260f), label = "level")
    val grow by animateFloatAsState(if (listening) 1f else 0f, spring(dampingRatio = 0.55f, stiffness = 220f), label = "grow")
    val said = when (voice) {
        is VoiceInput.State.Listening -> voice.text
        is VoiceInput.State.Finishing -> voice.text
        VoiceInput.State.Idle -> ""
    }
    Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        AnimatedVisibility(listening || busy, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
            Text(
                said.ifBlank { "Te escucho…" }, textAlign = TextAlign.Center, maxLines = 5, overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.headlineSmall, color = if (said.isBlank()) Nx.TextFaint else Nx.Text,
                modifier = Modifier.padding(vertical = 12.dp),
            )
        }
        // La onda solo existe mientras escucha: quieta no gasta fotogramas.
        val phase = if (listening) rememberInfiniteTransition(label = "wave")
            .animateFloat(0f, 1f, infiniteRepeatable(tween(4200, easing = LinearEasing)), label = "p") else null
        val src = remember { MutableInteractionSource() }
        Box(
            Modifier.size(if (listening) 132.dp else 104.dp).animateContentSize()
                .drawBehind {
                    if (grow > 0.01f) {
                        val r = 38.dp.toPx()
                        val p = (phase?.value ?: 0f) * 2 * PI.toFloat()
                        drawPath(blob(center, r * (1f + grow * (0.42f + 0.42f * level)), p, 0.05f + 0.10f * level, 3), cs.tertiary.copy(alpha = 0.16f * grow))
                        drawPath(blob(center, r * (1f + grow * (0.22f + 0.26f * level)), -p * 2, 0.04f + 0.08f * level, 4), cs.primary.copy(alpha = 0.24f * grow))
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            Box(
                Modifier.size(76.dp).pressScale(src, 0.88f)
                    .softShadow(CircleShape).clip(CircleShape)
                    .background(Brush.linearGradient(listOf(cs.primary, androidx.compose.ui.graphics.lerp(cs.primary, cs.tertiary, 0.6f))))
                    .clickable(src, androidx.compose.material3.ripple(), enabled = !busy, role = Role.Button) {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        onMic()
                    }
                    .semantics { contentDescription = if (listening) "Terminar de hablar" else "Hablar con Ango" },
                contentAlignment = Alignment.Center,
            ) {
                if (busy) AiLoader(size = 40.dp)
                else Icon(if (listening) Icons.Outlined.Stop else Icons.Outlined.Mic, null, tint = cs.onPrimary, modifier = Modifier.size(32.dp))
            }
        }
    }
}

/** Círculo ondulado cerrado y suave: [waves] crestas de tamaño [amp] que giran con [phase]. */
private fun blob(c: Offset, r: Float, phase: Float, amp: Float, waves: Int) = Path().apply {
    val n = 72
    for (k in 0..n) {
        val a = k * 2 * PI.toFloat() / n
        val rr = r * (1f + amp * sin(a * waves + phase) + amp * 0.5f * sin(a * (waves + 1) - phase))
        val x = c.x + rr * cos(a); val y = c.y + rr * sin(a)
        if (k == 0) moveTo(x, y) else lineTo(x, y)
    }
    close()
}

@Composable
private fun InputRow(text: TextFieldValue, onText: (TextFieldValue) -> Unit, focus: FocusRequester, onSend: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(28.dp)
    val ready = text.text.isNotBlank()
    // El botón se enciende cuando hay algo que enviar.
    val bg by animateColorAsState(if (ready) cs.primary else cs.surfaceContainerHigh, spring(stiffness = 500f), label = "sendBg")
    val fg by animateColorAsState(if (ready) cs.onPrimary else Nx.TextFaint, label = "sendFg")
    val scale by animateFloatAsState(if (ready) 1f else 0.88f, spring(dampingRatio = 0.45f, stiffness = 500f), label = "sendScale")
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp).softShadow(shape).clip(shape).background(Nx.Card).border(1.dp, Nx.RimTop, shape),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TextField(
            value = text,
            onValueChange = onText,
            // Intro de un teclado físico también envía (con Mayús, salta de línea).
            modifier = Modifier.weight(1f).focusRequester(focus).onPreviewKeyEvent { e ->
                if (e.key == Key.Enter && !e.isShiftPressed) { if (e.type == KeyEventType.KeyDown) onSend(); true } else false
            },
            placeholder = { Text("Escribe lo que necesites…") },
            maxLines = 4,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Send),
            keyboardActions = KeyboardActions(onSend = { onSend() }),
            colors = TextFieldDefaults.colors(
                focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent,
                focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent, cursorColor = Nx.SoftBlue,
            ),
        )
        Box(
            Modifier.padding(end = 6.dp).size(48.dp).graphicsLayer { scaleX = scale; scaleY = scale }
                .clip(CircleShape).background(bg).clickable(enabled = ready, role = Role.Button, onClick = onSend),
            contentAlignment = Alignment.Center,
        ) { Icon(Icons.AutoMirrored.Outlined.Send, "Apuntar", tint = fg, modifier = Modifier.size(20.dp)) }
    }
}

/** Texto con brillo que recorre las letras (como «pensando» en Gemini). */
@Composable
private fun ShimmerText(text: String, style: TextStyle) {
    val x by rememberInfiniteTransition(label = "sh").animateFloat(-400f, 1200f, infiniteRepeatable(tween(1600, easing = LinearEasing)), label = "x")
    Text(
        text,
        style = style.copy(
            brush = Brush.linearGradient(listOf(Nx.TextDim, Nx.SoftBlue, Nx.Pink, Nx.TextDim), start = Offset(x, 0f), end = Offset(x + 400f, 0f)),
        ),
    )
}
