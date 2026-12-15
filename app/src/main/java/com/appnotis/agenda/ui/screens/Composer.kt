package com.appnotis.agenda.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.appnotis.agenda.ai.NanoEngine
import com.appnotis.agenda.data.Origin
import com.appnotis.agenda.ui.ComposerState
import com.appnotis.agenda.ui.components.AuroraBackground
import com.appnotis.agenda.ui.components.GlassCard
import com.appnotis.agenda.ui.components.Pill
import com.appnotis.agenda.ui.components.Sparkle
import com.appnotis.agenda.ui.components.geminiGlow
import com.appnotis.agenda.ui.components.softShadow
import com.appnotis.agenda.ui.components.AiLoader
import com.appnotis.agenda.ui.components.frosted
import com.appnotis.agenda.ui.theme.Nx

/** Barra inferior "Escribe lo que necesitas…" que abre el compositor. */
@Composable
fun ComposerPill(modifier: Modifier = Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(50)
    Row(
        modifier
            .fillMaxWidth()
            .geminiGlow(corner = 28.dp, glow = 8.dp, width = 1.2.dp, speedMs = 5000, alpha = 0.9f)
            .softShadow(shape)
            .clip(shape)
            .frosted(shape)
            .border(1.dp, Nx.RimTop, shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        com.appnotis.agenda.ui.components.AiLoader(size = 28.dp, state = com.appnotis.agenda.ui.components.AiState.IDLE)
        Spacer(Modifier.width(12.dp))
        Text("¿Qué quieres que te recuerde?", style = MaterialTheme.typography.bodyLarge, color = Nx.TextDim, modifier = Modifier.weight(1f))
    }
}

/** Texto con brillo que recorre las letras (como "pensando" en Gemini). */
@Composable
fun ShimmerText(text: String, style: TextStyle = MaterialTheme.typography.titleMedium) {
    val t = rememberInfiniteTransition(label = "sh")
    val x by t.animateFloat(-400f, 1200f, infiniteRepeatable(tween(1600, easing = LinearEasing)), label = "x")
    Text(
        text,
        style = style.copy(
            brush = Brush.linearGradient(
                listOf(Nx.TextDim, Nx.SoftBlue, Nx.Pink, Nx.TextDim),
                start = Offset(x, 0f), end = Offset(x + 400f, 0f),
            )
        ),
    )
}

@Composable
private fun SkeletonLine(widthFraction: Float) {
    val t = rememberInfiniteTransition(label = "sk")
    val a by t.animateFloat(0.04f, 0.12f, infiniteRepeatable(tween(700), RepeatMode.Reverse), label = "a")
    Box(Modifier.fillMaxWidth(widthFraction).height(14.dp).clip(RoundedCornerShape(7.dp)).background(Nx.Ink.copy(alpha = a)))
}

@Composable
fun ComposerOverlay(
    state: ComposerState,
    nanoStatus: NanoEngine.Status,
    initialText: String,
    initialOrigin: Origin,
    onUnderstand: (String, Origin) -> Unit,
    onChangeDraft: (Int, com.appnotis.agenda.ai.TaskDraft) -> Unit,
    onRemoveDraft: (Int) -> Unit,
    onSave: () -> Unit,
    onClose: () -> Unit,
) {
    var text by remember { mutableStateOf(initialText) }
    androidx.activity.compose.BackHandler(onBack = onClose)
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        if (initialText.isNotBlank()) onUnderstand(initialText, initialOrigin) else runCatching { focus.requestFocus() }
    }
    val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
    LaunchedEffect(state) {
        if (state is ComposerState.Saved) onClose()
        if (state is ComposerState.Thinking) { keyboard?.hide(); focusManager.clearFocus() }
    }

    AuroraBackground(Modifier.fillMaxSize(), intensity = 1.4f) {
        Column(
            Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = 18.dp),
        ) {
            Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Pill(color = Nx.SoftBlue) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Sparkle(size = 12.dp, spinning = state is ComposerState.Thinking)
                        Spacer(Modifier.width(6.dp))
                        Text(
                            when {
                                state is ComposerState.Understood && state.byNano -> "Tarea entendida · Gemini Nano"
                                state is ComposerState.Understood -> "Entendido con reglas"
                                else -> "Gemini Nano"
                            },
                            style = MaterialTheme.typography.labelMedium, color = Nx.Text,
                        )
                    }
                }
                Spacer(Modifier.weight(1f))
                IconButton(onClick = onClose) { Icon(Icons.Outlined.Close, "Cerrar", tint = Nx.TextDim) }
            }

            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(top = 18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                AnimatedContent(state, transitionSpec = { fadeIn(tween(300)) togetherWith fadeOut(tween(200)) }, contentKey = { it::class }, label = "c") { st ->
                    when (st) {
                        is ComposerState.Idle, is ComposerState.Saved -> Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text("Dime qué tienes que hacer", style = MaterialTheme.typography.headlineMedium, color = Nx.Text)
                            Spacer(Modifier.height(6.dp))
                            listOf(
                                "Recuérdame ponerme a estudiar a partir de las 2",
                                "Mañana llamar al dentista a las 17:30 y comprar pan a las 7",
                                "El viernes entregar el trabajo de historia",
                            ).forEach { ex ->
                                Row(
                                    Modifier.clip(RoundedCornerShape(20.dp)).background(Nx.Card)
                                        .border(1.dp, Nx.RimTop, RoundedCornerShape(20.dp))
                                        .clickable { text = ex; onUnderstand(ex, Origin.MANUAL) }
                                        .padding(horizontal = 14.dp, vertical = 10.dp),
                                ) { Text(ex, style = MaterialTheme.typography.bodyMedium, color = Nx.TextDim) }
                            }
                        }
                        is ComposerState.Thinking -> Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                            Text("“${st.text}”", style = MaterialTheme.typography.titleLarge, color = Nx.Text)
                            GlassCard(Modifier.fillMaxWidth(), highlighted = true, tint = Nx.Violet) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    AiLoader(size = 52.dp)
                                    Spacer(Modifier.width(12.dp))
                                    ShimmerText("Nano lo está entendiendo…")
                                }
                                Spacer(Modifier.height(14.dp))
                                SkeletonLine(0.7f); Spacer(Modifier.height(10.dp)); SkeletonLine(0.45f); Spacer(Modifier.height(10.dp)); SkeletonLine(0.55f)
                            }
                        }
                        is ComposerState.Understood -> Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                            Text("“${st.text}”", style = MaterialTheme.typography.titleMedium, color = Nx.TextDim)
                            if (st.drafts.isEmpty()) {
                                GlassCard(Modifier.fillMaxWidth()) {
                                    Text(
                                        if (st.origin == Origin.MANUAL) "No he encontrado ninguna tarea. Prueba a decirlo de otra forma."
                                        else "No veo nada que haga falta apuntar en este texto.",
                                        color = Nx.TextDim,
                                    )
                                }
                            }
                            st.drafts.forEachIndexed { i, d ->
                                GlassCard(Modifier.fillMaxWidth(), highlighted = i == 0, tint = Nx.Blue) {
                                    Text("LO QUE HA ENTENDIDO", style = MaterialTheme.typography.labelSmall, color = Nx.TextFaint)
                                    Spacer(Modifier.height(10.dp))
                                    DraftEditor(d, onChange = { onChangeDraft(i, it) }, onRemove = if (st.drafts.size > 1) ({ onRemoveDraft(i) }) else null)
                                }
                            }
                            st.note?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = Nx.Amber) }
                            if (st.drafts.isNotEmpty()) Row {
                                TextButton(onClick = { onUnderstand(st.text, st.origin) }) { Text("Volver a entender") }
                                Spacer(Modifier.weight(1f))
                                GradientButton(if (st.drafts.size == 1) "Guardar y programar" else "Guardar ${st.drafts.size} tareas", onClick = onSave)
                            }
                        }
                    }
                }
            }

            if (nanoStatus == NanoEngine.Status.UNAVAILABLE || nanoStatus == NanoEngine.Status.DOWNLOADABLE) {
                Text(
                    if (nanoStatus == NanoEngine.Status.DOWNLOADABLE) "El modelo de Gemini Nano aún no está descargado (Ajustes)." else "Gemini Nano no disponible: se usarán reglas.",
                    style = MaterialTheme.typography.bodySmall, color = Nx.Amber, modifier = Modifier.padding(bottom = 6.dp),
                )
            }
            val shape = RoundedCornerShape(28.dp)
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(bottom = 12.dp)
                    .geminiGlow(corner = 28.dp, glow = 10.dp, speedMs = if (state is ComposerState.Thinking) 1500 else 5000)
                    .softShadow(shape)
                    .clip(shape)
                    .background(Nx.Card)
                    .border(1.dp, Nx.RimTop, shape),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val ready = text.isNotBlank() && state !is ComposerState.Thinking
                // El botón cambia de color según haya algo que enviar (gris tenue -> color de acento).
                val sendBg by androidx.compose.animation.animateColorAsState(if (ready) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh, androidx.compose.animation.core.spring(stiffness = 500f), label = "sendBg")
                val sendFg by androidx.compose.animation.animateColorAsState(if (ready) MaterialTheme.colorScheme.onPrimary else Nx.TextFaint, label = "sendFg")
                val sendScale by androidx.compose.animation.core.animateFloatAsState(if (ready) 1f else 0.88f, androidx.compose.animation.core.spring(dampingRatio = 0.45f, stiffness = 500f), label = "sendScale")
                TextField(
                    value = text,
                    onValueChange = { v ->
                        // Intro envía (el campo es multilínea para textos largos pegados)
                        if (v.endsWith("\n")) { text = v.trimEnd(); onUnderstand(text, Origin.MANUAL) } else text = v
                    },
                    modifier = Modifier.weight(1f).focusRequester(focus),
                    placeholder = { Text("Escribe lo que necesitas…") },
                    maxLines = 5,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(onSend = { onUnderstand(text, Origin.MANUAL) }),
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent,
                        focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent, cursorColor = Nx.SoftBlue,
                    ),
                )
                Box(
                    Modifier
                        .padding(end = 8.dp)
                        .size(44.dp)
                        .graphicsLayer { scaleX = sendScale; scaleY = sendScale }
                        .clip(CircleShape)
                        .background(sendBg)
                        .clickable(enabled = ready) { onUnderstand(text, Origin.MANUAL) },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.AutoMirrored.Outlined.Send, "Entender", tint = sendFg, modifier = Modifier.size(20.dp))
                }
            }
        }
    }
}
