package com.appnotis.agenda.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.animateContentSize
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material3.Icon
import androidx.compose.foundation.clickable
import androidx.compose.ui.platform.LocalContext
import com.appnotis.agenda.digest.NightOpener
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.appnotis.agenda.ai.NanoEngine
import com.appnotis.agenda.data.Fmt
import com.appnotis.agenda.digest.Digest
import com.appnotis.agenda.digest.DigestBuilder
import com.appnotis.agenda.digest.DigestPoint
import com.appnotis.agenda.digest.NightDigest
import com.appnotis.agenda.digest.NightNote
import com.appnotis.agenda.ui.components.Sparkle
import com.appnotis.agenda.widget.Signals
import kotlinx.coroutines.delay

private enum class Phase { Gather, Think, Reveal }

/**
 * "Tu noche": lo que llegó mientras dormías. Si el resumen aún es el de reglas, Gemini Nano lo
 * rehace aquí (solo funciona con la app delante) mientras los avisos se van leyendo en pantalla.
 */
@Composable
fun NightScreen(onClose: () -> Unit) {
    val ctx = LocalContext.current
    remember { NightDigest.current(ctx) }
    val digest by NightDigest.digest.collectAsState()
    BackHandler(onBack = onClose)

    val d = digest
    val nanoReady = NanoEngine.status.collectAsState().value == NanoEngine.Status.AVAILABLE
    var phase by remember { mutableStateOf(if (d == null || d.byNano || d.notes.isEmpty()) Phase.Reveal else Phase.Gather) }
    var engine by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(d?.createdAt) {
        if (d == null || d.byNano || d.notes.isEmpty()) { phase = Phase.Reveal; return@LaunchedEffect }
        phase = Phase.Gather
        delay(350L + 70L * d.notes.size.coerceAtMost(8))
        phase = Phase.Think
        val start = System.currentTimeMillis()
        val better = runCatching { DigestBuilder.withNano(d) }
        val rest = 1_900 - (System.currentTimeMillis() - start)
        if (rest > 0) delay(rest)
        better.onSuccess {
            NightDigest.save(ctx, it)
            Signals.refresh(ctx)
        }.onFailure {
            engine = when ((it as? NanoEngine.NanoException)?.failure) {
                NanoEngine.Failure.Unavailable -> "Resumen con reglas · Gemini Nano no disponible"
                else -> "Resumen con reglas"
            }
        }
        phase = Phase.Reveal
    }

    val cs = MaterialTheme.colorScheme
    Box(
        Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(cs.surfaceContainerLow, cs.surface, cs.surface)))
            .clickable(enabled = false) {},
    ) {
        NightGlow(active = phase != Phase.Reveal)
        Column(
            Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()
                .verticalScroll(rememberScrollState()).padding(horizontal = 20.dp),
        ) {
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Tu noche", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, color = cs.onSurface)
                    if (d != null) Text(
                        "De ${Fmt.time(d.since)} a ${Fmt.time(d.until)} · ${hours(d.until - d.since)}",
                        style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant,
                    )
                }
                IconButton(onClick = onClose) { Icon(Icons.Outlined.Close, "Cerrar", tint = cs.onSurfaceVariant) }
            }
            Spacer(Modifier.height(20.dp))

            if (d == null) {
                Empty()
            } else {
                AnimatedContent(
                    phase == Phase.Reveal,
                    transitionSpec = {
                        (fadeIn(tween(420, delayMillis = 120)) + scaleIn(spring(dampingRatio = 0.75f, stiffness = 260f), initialScale = 0.92f))
                            .togetherWith(fadeOut(tween(260)) + scaleOut(tween(320), targetScale = 0.9f))
                    },
                    label = "night",
                ) { revealed ->
                    if (!revealed) Reading(d, phase == Phase.Think, nanoReady)
                    else Summary(d, engine, onClose)
                }
            }
            Spacer(Modifier.height(32.dp))
        }
    }
}

// ---------------------------------------------------------------- fase de lectura

@Composable
private fun Reading(d: Digest, thinking: Boolean, nano: Boolean) {
    val cs = MaterialTheme.colorScheme
    val notes = d.notes.sortedByDescending { it.at }
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            com.appnotis.agenda.ui.components.AiLoader(size = 36.dp, state = if (thinking) com.appnotis.agenda.ui.components.AiState.THINKING else com.appnotis.agenda.ui.components.AiState.READING)
            Spacer(Modifier.width(12.dp))
            AnimatedContent(thinking, transitionSpec = { fadeIn(tween(300)).togetherWith(fadeOut(tween(200))) }, label = "msg") { t ->
                ShimmerText(
                    if (t) (if (nano) "Gemini Nano está resumiendo…" else "Buscando lo importante…") else "Leyendo ${d.total} ${if (d.total == 1) "aviso" else "avisos"}…",
                    MaterialTheme.typography.titleMedium,
                )
            }
        }
        Spacer(Modifier.height(18.dp))
        notes.take(8).forEachIndexed { k, n -> NoteCard(n, k, thinking) }
        if (notes.size > 8) Text(
            "y ${notes.size - 8} más",
            Modifier.padding(start = 4.dp, top = 6.dp).staggerIn(8, step = 70),
            style = MaterialTheme.typography.labelLarge, color = cs.onSurfaceVariant,
        )
    }
}

@Composable
private fun NoteCard(n: NightNote, index: Int, thinking: Boolean) {
    val cs = MaterialTheme.colorScheme
    val ctx = LocalContext.current
    val openable = !thinking && androidx.compose.runtime.remember(n.pkg) { NightOpener.canOpen(ctx, n.pkg) }
    val sweep = rememberInfiniteTransition(label = "sweep")
    val x by sweep.animateFloat(-1f, 2f, infiniteRepeatable(tween(1400, delayMillis = index * 90, easing = LinearEasing)), label = "x")
    val shape = RoundedCornerShape(18.dp)
    Row(
        Modifier
            .padding(vertical = 4.dp)
            .fillMaxWidth()
            .staggerIn(index)
            .clip(shape)
            .then(if (openable) Modifier.clickable { NightOpener.open(ctx, n.pkg, n.title) } else Modifier)
            .background(cs.surfaceContainerHigh)
            .drawWithContent {
                drawContent()
                if (thinking) {
                    val w = size.width
                    drawRect(
                        Brush.linearGradient(
                            listOf(Color.Transparent, cs.primary.copy(alpha = 0.16f), Color.Transparent),
                            start = Offset(x * w - w * 0.4f, 0f), end = Offset(x * w + w * 0.4f, size.height),
                        )
                    )
                }
            }
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AppDot(n.app, 30.dp, strong = n.isMessage || n.isCall)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    listOfNotNull(n.app, n.title).joinToString(" · "), maxLines = 1, overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.labelLarge, color = cs.onSurface, modifier = Modifier.weight(1f, fill = false),
                )
                Spacer(Modifier.width(6.dp))
                Text(Fmt.time(n.at), style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant)
            }
            Text(n.text, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant)
        }
        if (openable) {
            Spacer(Modifier.width(8.dp))
            Icon(Icons.AutoMirrored.Outlined.OpenInNew, "Abrir", Modifier.size(18.dp), tint = cs.onSurfaceVariant)
        }
    }
}

// ---------------------------------------------------------------- resultado

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Summary(d: Digest, engine: String?, onClose: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val ctx = LocalContext.current
    var showAll by remember { mutableStateOf(false) }
    Column {
        // Titular: se escribe solo, con un brillo que lo recorre al terminar.
        Typewriter(d.headline)
        Spacer(Modifier.height(18.dp))

        d.points.forEachIndexed { k, p -> PointRow(p, k) }

        ChatsSection(d, base = d.points.size)

        val apps = d.notes.groupBy { it.app }.mapValues { it.value.size }.entries.sortedByDescending { it.value }
        if (apps.isNotEmpty()) {
            Spacer(Modifier.height(18.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                apps.forEachIndexed { k, (app, count) ->
                    Row(
                        Modifier.staggerIn(d.points.size + k, step = 60, base = 500).clip(RoundedCornerShape(12.dp))
                            .background(cs.secondaryContainer).padding(horizontal = 12.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(app, style = MaterialTheme.typography.labelLarge, color = cs.onSecondaryContainer)
                        Spacer(Modifier.width(6.dp))
                        Text("$count", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = cs.onSecondaryContainer)
                    }
                }
            }
        }

        Spacer(Modifier.height(16.dp))
        Row(Modifier.staggerIn(d.points.size + apps.size, base = 600), verticalAlignment = Alignment.CenterVertically) {
            if (d.byNano) {
                Sparkle(size = 14.dp, colors = listOf(cs.primary, cs.tertiary))
                Spacer(Modifier.width(6.dp))
            }
            Text(
                if (d.byNano) "Resumido por Gemini Nano"
                else engine ?: "Resumen con reglas",
                style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant,
            )
        }

        Spacer(Modifier.height(20.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(onClick = { Signals.dismissMorning(ctx); onClose() }) { Text("Visto") }
            if (d.notes.isNotEmpty()) FilledTonalButton(onClick = { showAll = !showAll }) {
                Text(if (showAll) "Ocultar avisos" else "Ver los ${d.notes.size} avisos")
            }
        }
        AnimatedVisibility(showAll, enter = expandVertically(spring(stiffness = 300f)) + fadeIn(), exit = shrinkVertically() + fadeOut()) {
            Column(Modifier.padding(top = 14.dp)) {
                d.notes.sortedByDescending { it.at }.forEachIndexed { k, n -> NoteCard(n, k.coerceAtMost(10), thinking = false) }
            }
        }
    }
}

@Composable
private fun Typewriter(text: String) {
    val cs = MaterialTheme.colorScheme
    var shown by remember(text) { mutableIntStateOf(0) }
    LaunchedEffect(text) {
        delay(200)
        for (i in 1..text.length) { shown = i; delay(if (text[i - 1] == ' ') 34 else 22) }
    }
    val done = shown >= text.length
    val shine = rememberInfiniteTransition(label = "shine")
    val sx by shine.animateFloat(-600f, 1400f, infiniteRepeatable(tween(2600, easing = LinearEasing), RepeatMode.Restart), label = "sx")
    val style = MaterialTheme.typography.headlineLarge.copy(fontWeight = FontWeight.Bold, lineHeight = 40.sp)
    Box {
        // Texto completo invisible: reserva el alto final para que nada salte mientras se escribe.
        Text(text, style = style, color = Color.Transparent)
        Text(
            text.take(shown),
            style = if (done) style.copy(
                brush = Brush.linearGradient(
                    listOf(cs.onSurface, cs.primary, cs.tertiary, cs.onSurface),
                    start = Offset(sx, 0f), end = Offset(sx + 600f, 0f),
                )
            ) else style.copy(color = cs.onSurface),
        )
    }
}

/** Un punto del resumen: cuanto más importante, más grande y con más contraste. */
@Composable
private fun PointRow(p: DigestPoint, index: Int) {
    val cs = MaterialTheme.colorScheme
    val ctx = LocalContext.current
    val openable = androidx.compose.runtime.remember(p.pkg) { NightOpener.canOpen(ctx, p.pkg) }
    val strong = p.weight >= 3
    val shape = RoundedCornerShape(if (strong) 22.dp else 18.dp)
    Row(
        Modifier
            .padding(vertical = 5.dp)
            .fillMaxWidth()
            .staggerIn(index, step = 110, base = 250 + 22 * 10)
            .clip(shape)
            .background(if (strong) cs.primaryContainer else cs.surfaceContainerHigh)
            .then(if (openable) Modifier.clickable { NightOpener.open(ctx, p.pkg, p.title) } else Modifier)
            .padding(horizontal = 16.dp, vertical = if (strong) 16.dp else 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AppDot(p.app, if (strong) 36.dp else 30.dp, strong)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                p.app, style = MaterialTheme.typography.labelMedium,
                color = if (strong) cs.onPrimaryContainer.copy(alpha = 0.75f) else cs.onSurfaceVariant,
            )
            Text(
                p.text,
                style = when (p.weight) {
                    3 -> MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold)
                    2 -> MaterialTheme.typography.bodyLarge
                    else -> MaterialTheme.typography.bodyMedium
                },
                color = when (p.weight) {
                    3 -> cs.onPrimaryContainer
                    2 -> cs.onSurface
                    else -> cs.onSurfaceVariant
                },
            )
        }
        if (openable) {
            Spacer(Modifier.width(8.dp))
            Icon(Icons.AutoMirrored.Outlined.OpenInNew, "Abrir", Modifier.size(18.dp), tint = if (strong) cs.onPrimaryContainer else cs.onSurfaceVariant)
        }
    }
}

@Composable
private fun AppDot(app: String, size: Dp, strong: Boolean) {
    val cs = MaterialTheme.colorScheme
    Box(
        Modifier.size(size).clip(CircleShape).background(if (strong) cs.primary else cs.secondaryContainer),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            app.trim().take(1).uppercase(), fontWeight = FontWeight.Bold, fontSize = (size.value * 0.42f).sp,
            color = if (strong) cs.onPrimary else cs.onSecondaryContainer,
        )
    }
}

@Composable
private fun Empty() {
    val cs = MaterialTheme.colorScheme
    Column(Modifier.staggerIn(0)) {
        // Gemi duerme hasta que haya algo que contarte.
        com.appnotis.agenda.ui.components.Gemi(Modifier.padding(bottom = 4.dp), size = 112.dp, mood = com.appnotis.agenda.ui.components.Mood.Sleep)
        Text("Aún no hay resumen", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, color = cs.onSurface)
        Spacer(Modifier.height(8.dp))
        Text(
            "Tras 5 horas sin usar el móvil, aquí verás lo que llegó.",
            style = MaterialTheme.typography.bodyLarge, color = cs.onSurfaceVariant,
        )
    }
}

/** Halo suave que respira detrás de todo mientras se analiza. */
@Composable
private fun NightGlow(active: Boolean) {
    val cs = MaterialTheme.colorScheme
    val t = rememberInfiniteTransition(label = "glow")
    val breathe by t.animateFloat(0.85f, 1.15f, infiniteRepeatable(tween(2200), RepeatMode.Reverse), label = "b")
    val strength = remember { Animatable(0f) }
    LaunchedEffect(active) { strength.animateTo(if (active) 1f else 0.35f, tween(900)) }
    Box(
        Modifier.fillMaxSize().drawWithContent {
            val r = size.width * 0.9f * breathe
            drawCircle(
                Brush.radialGradient(
                    listOf(cs.primary.copy(alpha = 0.22f * strength.value), cs.tertiary.copy(alpha = 0.10f * strength.value), Color.Transparent),
                    center = Offset(size.width * 0.8f, size.height * 0.12f), radius = r,
                ),
                radius = r, center = Offset(size.width * 0.8f, size.height * 0.12f),
            )
        }
    )
}

/** Entrada escalonada: sube, aparece y se asienta con un muelle suave. */
@Composable
private fun Modifier.staggerIn(index: Int, step: Int = 70, base: Int = 0, from: Dp = 22.dp): Modifier {
    val a = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        delay((base + index * step).toLong())
        a.animateTo(1f, spring(dampingRatio = 0.72f, stiffness = 220f))
    }
    val px = with(LocalDensity.current) { from.toPx() }
    return graphicsLayer {
        alpha = a.value.coerceIn(0f, 1f)
        translationY = (1f - a.value) * px
        val s = 0.94f + 0.06f * a.value
        scaleX = s; scaleY = s
    }
}

private fun hours(ms: Long): String {
    val h = ms / 3_600_000
    val m = (ms / 60_000) % 60
    return if (m >= 10) "$h h $m min" else "$h h"
}

// ---------------------------------------------------------------- chats

/** Un chat de la noche: todos sus mensajes, de más antiguo a más nuevo. */
private class NightChat(val app: String, val pkg: String, val name: String, val messages: List<NightNote>)

private fun chatsOf(d: Digest): List<NightChat> =
    d.notes.filter { it.isMessage && it.title != null }
        .groupBy { Triple(it.app, it.pkg, it.title!!) }
        .map { (k, v) -> NightChat(k.first, k.second, k.third, v.sortedBy { it.at }) }
        // Los chats con más mensajes primero; a igualdad, el más reciente.
        .sortedWith(compareByDescending<NightChat> { it.messages.size }.thenByDescending { it.messages.last().at })

/**
 * «Tus chats»: un resumen por conversación (WhatsApp y las demás apps de mensajería) con cuántos
 * mensajes llegaron, de qué hora a qué hora y, al tocarlo, todos los mensajes enteros.
 */
@Composable
private fun ChatsSection(d: Digest, base: Int) {
    val chats = remember(d.createdAt, d.notes) { chatsOf(d) }
    if (chats.isEmpty()) return
    val cs = MaterialTheme.colorScheme
    Spacer(Modifier.height(22.dp))
    Text(
        "TUS CHATS · ${chats.size}",
        Modifier.padding(start = 4.dp, bottom = 8.dp).staggerIn(base, base = 420),
        style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant,
    )
    chats.forEachIndexed { k, c -> ChatCard(c, d.chats[c.name], base + 1 + k) }
}

@Composable
private fun ChatCard(c: NightChat, summary: String?, index: Int) {
    val cs = MaterialTheme.colorScheme
    val ctx = LocalContext.current
    var open by remember { mutableStateOf(false) }
    val turn by androidx.compose.animation.core.animateFloatAsState(if (open) 180f else 0f, label = "turn")
    val shape = RoundedCornerShape(20.dp)
    val first = c.messages.first().at
    val last = c.messages.last().at
    Column(
        Modifier
            .padding(vertical = 4.dp)
            .fillMaxWidth()
            .staggerIn(index, step = 60, base = 420)
            .clip(shape)
            .background(cs.surfaceContainerHigh)
            .animateContentSize(spring(dampingRatio = 0.9f, stiffness = 380f))
            .clickable { open = !open }
            .padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            AppDot(c.app, 34.dp, strong = true)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(c.name, style = MaterialTheme.typography.titleSmall, color = cs.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    "${c.app} · ${c.messages.size} ${if (c.messages.size == 1) "mensaje" else "mensajes"} · " +
                        (if (c.messages.size == 1) Fmt.time(first) else "${Fmt.time(first)}–${Fmt.time(last)}"),
                    style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant,
                )
            }
            Icon(androidx.compose.material.icons.Icons.Outlined.ExpandMore, if (open) "Cerrar" else "Ver mensajes",
                Modifier.graphicsLayer { rotationZ = turn }, tint = cs.onSurfaceVariant)
        }
        Spacer(Modifier.height(8.dp))
        // Resumen de la conversación: el de Gemini Nano si lo hay; si no, lo último que te dijeron.
        if (summary != null) Row(verticalAlignment = Alignment.Top) {
            Sparkle(size = 12.dp, colors = listOf(cs.primary, cs.tertiary), modifier = Modifier.padding(top = 4.dp))
            Spacer(Modifier.width(6.dp))
            Text(summary, style = MaterialTheme.typography.bodyMedium, color = cs.onSurface)
        } else Text(
            (if (c.messages.size > 1) "Último: " else "") + "«${c.messages.last().text.replace('\n', ' ').trim()}»",
            style = MaterialTheme.typography.bodyMedium, color = cs.onSurface,
            maxLines = if (open) Int.MAX_VALUE else 2, overflow = TextOverflow.Ellipsis,
        )
        if (open) {
            Spacer(Modifier.height(10.dp))
            c.messages.forEach { m ->
                Row(Modifier.padding(vertical = 4.dp)) {
                    Text(Fmt.time(m.at), style = MaterialTheme.typography.labelMedium, color = cs.primary, modifier = Modifier.width(46.dp).padding(top = 2.dp))
                    Text(
                        m.text.trim(), style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant,
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(topStart = 4.dp, topEnd = 14.dp, bottomStart = 14.dp, bottomEnd = 14.dp))
                            .background(cs.surfaceContainerHighest)
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                    )
                }
            }
            if (remember(c.pkg) { NightOpener.canOpen(ctx, c.pkg) }) {
                Spacer(Modifier.height(6.dp))
                androidx.compose.material3.TextButton(onClick = { NightOpener.open(ctx, c.pkg, c.name) }) {
                    Icon(Icons.AutoMirrored.Outlined.OpenInNew, null, Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Abrir en ${c.app}")
                }
            }
        }
    }
}
