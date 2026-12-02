package com.appnotis.agenda

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.appnotis.agenda.ai.Analyzer
import com.appnotis.agenda.ai.TaskDraft
import com.appnotis.agenda.data.Fmt
import com.appnotis.agenda.data.Origin
import com.appnotis.agenda.data.Suggestion
import com.appnotis.agenda.data.SuggestionStatus
import com.appnotis.agenda.data.TaskOps
import com.appnotis.agenda.notify.Notifier
import com.appnotis.agenda.ui.components.GlassCard
import com.appnotis.agenda.ui.components.Sparkle
import com.appnotis.agenda.ui.screens.DraftEditor
import com.appnotis.agenda.ui.screens.GradientButton
import com.appnotis.agenda.ui.screens.ShimmerText
import com.appnotis.agenda.ui.theme.AppNotisTheme
import com.appnotis.agenda.ui.theme.Nx
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Tarjeta flotante sobre lo que estés haciendo. Al estar visible, Gemini Nano sí puede
 * ejecutarse: revisa la propuesta que las reglas locales crearon en segundo plano.
 */
class QuickConfirmActivity : ComponentActivity() {

    private var suggestionId by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        suggestionId = intent.getStringExtra(EXTRA_ID)
        setContent {
            AppNotisTheme {
                suggestionId?.let { id -> QuickCard(id) { finish() } } ?: LaunchedEffect(Unit) { finish() }
            }
        }
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        suggestionId = intent.getStringExtra(EXTRA_ID)
    }

    companion object {
        const val EXTRA_ID = "suggestion_id"
    }
}

private sealed interface Phase {
    data object Refining : Phase
    data object Ready : Phase
    data object NothingFound : Phase
    data class Created(val text: String) : Phase
}

@Composable
private fun QuickCard(id: String, close: () -> Unit) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    var suggestion by remember(id) { mutableStateOf<Suggestion?>(AppNotisApp.store.suggestion(id)) }
    var phase by remember(id) { mutableStateOf<Phase>(Phase.Refining) }
    var editing by remember(id) { mutableStateOf(false) }
    var draft by remember(id) { mutableStateOf<TaskDraft?>(null) }
    var visible by remember { mutableStateOf(false) }

    LaunchedEffect(id) {
        visible = true
        val s = suggestion ?: return@LaunchedEffect close()
        Notifier.cancel(ctx, Notifier.suggestionNotifId(id))
        if (s.status != SuggestionStatus.PENDING) { phase = Phase.Ready; return@LaunchedEffect }
        if (s.byNano) { phase = Phase.Ready; return@LaunchedEffect }
        phase = when (val r = Analyzer.refine(ctx, id)) {
            is Analyzer.Refined.Updated -> { suggestion = r.suggestion; Phase.Ready }
            is Analyzer.Refined.NothingToDo -> Phase.NothingFound
            is Analyzer.Refined.Failed -> Phase.Ready // nos quedamos con lo de las reglas
        }
    }

    fun create() {
        val s = suggestion ?: return
        scope.launch {
            val t = TaskOps.acceptSuggestion(ctx, s.id, edited = if (editing) draft else null)
            phase = Phase.Created(t?.remindAt?.let { "Alarma programada para ${Fmt.dayTime(it)}" } ?: "Añadido a tu agenda")
            delay(1100)
            close()
        }
    }

    fun ignore() {
        scope.launch { TaskOps.dismissSuggestion(ctx, id); close() }
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.55f), Color.Black.copy(alpha = 0.25f), Color.Transparent)))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = close),
    ) {
        AnimatedVisibility(
            visible,
            enter = fadeIn(tween(250)) + slideInVertically(tween(350)) { -it / 3 },
            modifier = Modifier.statusBarsPadding().imePadding().padding(horizontal = 14.dp, vertical = 12.dp),
        ) {
            val s = suggestion ?: return@AnimatedVisibility
            GlassCard(
                Modifier.fillMaxWidth().clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {},
                highlighted = phase !is Phase.Created, tint = Nx.Blue, corner = 28.dp, padding = 18.dp,
                base = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.97f),
            ) {
                // Fondo más opaco para que se lea sobre cualquier pantalla
                Column(Modifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Sparkle(size = 14.dp, spinning = phase == Phase.Refining)
                        Spacer(Modifier.width(6.dp))
                        Text(
                            when (phase) {
                                Phase.Refining -> "Agenda · revisando con Gemini Nano"
                                Phase.NothingFound -> "Agenda · Nano no ve nada que apuntar"
                                else -> if (s.byNano) "Agenda · plan detectado por Nano" else "Agenda · plan detectado"
                            },
                            style = MaterialTheme.typography.labelMedium, color = Nx.SoftBlue,
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    AnimatedContent(phase, transitionSpec = { fadeIn(tween(250)) togetherWith fadeOut(tween(150)) }, contentKey = { it::class }, label = "q") { ph ->
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            when (ph) {
                                is Phase.Created -> {
                                    Text("✓ Creada", style = MaterialTheme.typography.headlineSmall, color = Nx.Green)
                                    Text(ph.text, style = MaterialTheme.typography.bodyMedium, color = Nx.TextDim)
                                }
                                Phase.Refining -> {
                                    Text(s.dueAt?.let { Fmt.dayTime(it) } ?: s.title, style = MaterialTheme.typography.headlineSmall, color = Nx.Text.copy(alpha = 0.5f))
                                    ShimmerText("Nano está leyendo el mensaje…", MaterialTheme.typography.bodyMedium)
                                }
                                else -> {
                                    if (editing) {
                                        DraftEditor(draft ?: TaskDraft(s.title, s.dueAt, s.remindBeforeMin, s.location), onChange = { draft = it })
                                    } else {
                                        Text(s.dueAt?.let { Fmt.dayTime(it) } ?: s.title, style = MaterialTheme.typography.headlineSmall, color = Nx.Text)
                                        val line = listOfNotNull(
                                            if (s.dueAt != null) s.title else null,
                                            s.location?.takeIf { it != s.title },
                                            s.dueAt?.takeIf { s.remindBeforeMin > 0 }?.let { "aviso a las ${Fmt.time(it - s.remindBeforeMin * 60_000L)}" },
                                        ).joinToString(" · ")
                                        if (line.isNotEmpty()) Text(line, style = MaterialTheme.typography.bodyMedium, color = Nx.TextDim)
                                    }
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    val from = if (s.origin == Origin.SCREENSHOT) "Captura" else listOfNotNull(s.sender, s.sourceApp).joinToString(" · ")
                    Text("$from: “${s.originalText.take(160)}”", style = MaterialTheme.typography.bodySmall, color = Nx.TextFaint, maxLines = 3, overflow = TextOverflow.Ellipsis)
                    Spacer(Modifier.height(6.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.Lock, null, tint = Nx.TextFaint, modifier = Modifier.size(12.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Analizado en tu móvil. El mensaje no sale.", style = MaterialTheme.typography.labelSmall, color = Nx.TextFaint)
                    }
                    if (phase !is Phase.Created) {
                        Spacer(Modifier.height(14.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            GradientButton(if (phase == Phase.NothingFound) "Crear igualmente" else "Crear alarma", enabled = phase != Phase.Refining) { create() }
                            OutlinedButton(onClick = { ignore() }) { Text("Ignorar") }
                            Spacer(Modifier.weight(1f))
                            if (!editing && phase != Phase.Refining) TextButton(onClick = {
                                draft = TaskDraft(s.title, s.dueAt, s.remindBeforeMin, s.location); editing = true
                            }) { Icon(Icons.Outlined.Edit, "Editar", Modifier.size(18.dp)) }
                        }
                    }
                }
            }
        }
    }
}
