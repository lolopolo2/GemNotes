package com.appnotis.agenda.ui.screens

import android.graphics.Bitmap
import android.net.Uri
import android.util.Size
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.appnotis.agenda.ai.HeuristicParser
import com.appnotis.agenda.data.AppState
import com.appnotis.agenda.data.Capture
import com.appnotis.agenda.data.Fmt
import com.appnotis.agenda.data.SuggestionStatus
import com.appnotis.agenda.ui.components.GlassCard
import com.appnotis.agenda.ui.components.Pill
import com.appnotis.agenda.ui.components.Sparkle
import com.appnotis.agenda.ui.theme.Nx
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun rememberThumb(uri: String, px: Int = 480): Bitmap? {
    val ctx = LocalContext.current
    val bmp by produceState<Bitmap?>(null, uri) {
        value = withContext(Dispatchers.IO) {
            runCatching { ctx.contentResolver.loadThumbnail(Uri.parse(uri), Size(px, px * 2), null) }.getOrNull()
        }
    }
    return bmp
}

@Composable
fun CapturesScreen(
    state: AppState,
    contentPadding: PaddingValues,
    hasPermission: Boolean,
    busy: Boolean,
    onRequestPermission: () -> Unit,
    onImport: () -> Unit,
    onOpen: (Capture) -> Unit,
) {
    var query by remember { mutableStateOf("") }
    val q = HeuristicParser.norm(query.trim())
    val list = state.captures.sortedByDescending { it.takenAt }.filter { c ->
        q.isEmpty() || HeuristicParser.norm(listOfNotNull(c.title, c.summary, c.category, c.ocrText).joinToString(" ")).contains(q)
    }
    val categories = state.captures.mapNotNull { it.category }.groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.take(6)

    LazyVerticalGrid(
        columns = GridCells.Fixed(2),
        contentPadding = contentPadding,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),

    ) {
        item(span = { GridItemSpan(2) }) {
            Column(Modifier.padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Capturas", style = MaterialTheme.typography.displaySmall, color = Nx.Text)
                Text("Haz una captura y Nano la lee, la resume y te propone recordatorios. Búscalas por lo que contienen.", style = MaterialTheme.typography.bodyMedium, color = Nx.TextDim)
                OutlinedTextField(
                    value = query, onValueChange = { query = it },
                    modifier = Modifier.fillMaxWidth(), singleLine = true, shape = RoundedCornerShape(50),
                    placeholder = { Text("Busca: “wifi”, “entrada”, “receta”…") },
                    leadingIcon = { Icon(Icons.Outlined.Search, null, tint = Nx.TextFaint) },
                    colors = glassFieldColors(),
                )
                if (categories.isNotEmpty()) Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    categories.forEach { (cat, n) ->
                        Box(Modifier.clip(RoundedCornerShape(50)).clickable { query = if (query == cat) "" else cat }) {
                            Pill(color = if (query == cat) Nx.Violet else Nx.SoftBlue) { Text("$cat $n", style = MaterialTheme.typography.labelMedium, color = Nx.Text) }
                        }
                    }
                }
                if (!hasPermission) {
                    GlassCard(Modifier.fillMaxWidth(), tint = Nx.Amber) {
                        Text("Permite el acceso a fotos para detectar capturas nuevas.", color = Nx.Text, style = MaterialTheme.typography.bodyMedium)
                        TextButton(onClick = onRequestPermission) { Text("Dar permiso") }
                    }
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OutlinedButton(onClick = onImport, enabled = !busy) {
                            Icon(Icons.Outlined.PhotoLibrary, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Analizar mis últimas capturas")
                        }
                        Spacer(Modifier.width(12.dp))
                        if (busy) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = Nx.Violet)
                    }
                }
            }
        }
        items(list, key = { it.id }) { c -> CaptureTile(c) { onOpen(c) } }
        if (list.isEmpty() && state.captures.isNotEmpty()) item(span = { GridItemSpan(2) }) {
            Text("Nada coincide con “$query”.", color = Nx.TextDim, modifier = Modifier.padding(8.dp))
        }
    }
}

@Composable
private fun CaptureTile(c: Capture, onClick: () -> Unit) {
    val thumb = rememberThumb(c.uri)
    val shape = RoundedCornerShape(20.dp)
    Column(Modifier.clip(shape).background(Nx.Ink.copy(alpha = 0.05f)).clickable(onClick = onClick)) {
        Box(Modifier.fillMaxWidth().aspectRatio(0.8f).background(Nx.Ink.copy(alpha = 0.04f))) {
            thumb?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxWidth().aspectRatio(0.8f), contentScale = ContentScale.Crop) }
            if (c.suggestionId != null) Box(Modifier.padding(8.dp).align(Alignment.TopEnd)) {
                Pill(color = Nx.Pink, filled = true) { Text("✦ plan", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.surface) }
            }
        }
        Column(Modifier.padding(10.dp)) {
            Text(c.title ?: "Captura", style = MaterialTheme.typography.titleSmall, color = Nx.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(listOfNotNull(c.category, Fmt.day(c.takenAt)).joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = Nx.TextFaint, maxLines = 1)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CaptureSheet(
    c: Capture,
    state: AppState,
    onDismiss: () -> Unit,
    onAccept: (String) -> Unit,
    onReanalyze: (Capture) -> Unit,
    onDelete: (Capture) -> Unit,
) {
    val img = rememberThumb(c.uri, 1080)
    val suggestion = c.suggestionId?.let { id -> state.suggestions.firstOrNull { it.id == id } }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 28.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            img?.let {
                Image(it.asImageBitmap(), null, Modifier.fillMaxWidth().heightIn(max = 380.dp).clip(RoundedCornerShape(18.dp)), contentScale = ContentScale.Fit)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Sparkle(size = 14.dp)
                Spacer(Modifier.width(6.dp))
                Text(if (c.byNano) "Analizada por Gemini Nano" else "Analizada con OCR local", style = MaterialTheme.typography.labelMedium, color = Nx.SoftBlue)
                Spacer(Modifier.weight(1f))
                c.category?.let { Pill { Text(it, style = MaterialTheme.typography.labelSmall, color = Nx.Text) } }
            }
            Text(c.title ?: "Captura", style = MaterialTheme.typography.headlineSmall, color = Nx.Text)
            c.summary?.let { Text(it, style = MaterialTheme.typography.bodyLarge, color = Nx.TextDim) }
            if (suggestion != null) {
                GlassCard(Modifier.fillMaxWidth(), highlighted = suggestion.status == SuggestionStatus.PENDING, tint = Nx.Blue) {
                    Text(suggestion.dueAt?.let { Fmt.dayTime(it) } ?: suggestion.title, style = MaterialTheme.typography.titleLarge, color = Nx.Text)
                    if (suggestion.dueAt != null) Text(suggestion.title, color = Nx.TextDim)
                    Spacer(Modifier.height(8.dp))
                    when (suggestion.status) {
                        SuggestionStatus.PENDING -> GradientButton("Crear recordatorio") { onAccept(suggestion.id) }
                        SuggestionStatus.ACCEPTED -> Text("✓ Recordatorio creado", color = Nx.Green)
                        SuggestionStatus.DISMISSED -> Text("Ignorado", color = Nx.TextFaint)
                    }
                }
            }
            if (c.ocrText.isNotBlank()) {
                Text("TEXTO RECONOCIDO", style = MaterialTheme.typography.labelSmall, color = Nx.TextFaint)
                SelectionContainer { Text(c.ocrText.take(3000), style = MaterialTheme.typography.bodySmall, color = Nx.TextDim) }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { onReanalyze(c) }) {
                    Icon(Icons.Outlined.AutoAwesome, null, Modifier.size(16.dp)); Spacer(Modifier.width(6.dp)); Text("Reanalizar")
                }
                OutlinedButton(onClick = { onDelete(c); onDismiss() }) {
                    Icon(Icons.Outlined.DeleteOutline, null, Modifier.size(16.dp)); Spacer(Modifier.width(6.dp)); Text("Quitar")
                }
            }
        }
    }
}
