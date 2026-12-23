package com.appnotis.agenda.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.appnotis.agenda.data.Agenda
import com.appnotis.agenda.data.Fmt
import com.appnotis.agenda.data.Task
import com.appnotis.agenda.ui.theme.Nx

/** Busca en todas las tareas, también en las hechas. Tocar una la abre. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SearchSheet(tasks: List<Task>, onDismiss: () -> Unit, onToggle: (Task) -> Unit, onEdit: (Task) -> Unit) {
    var query by remember { mutableStateOf("") }
    val found = remember(tasks, query) { Agenda.search(tasks, query) }
    val focus = remember { FocusRequester() }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        LaunchedEffect(Unit) { focus.requestFocus() }
        Column(Modifier.fillMaxWidth().fillMaxHeight(0.92f).padding(horizontal = 16.dp)) {
            OutlinedTextField(
                value = query, onValueChange = { query = it },
                modifier = Modifier.fillMaxWidth().focusRequester(focus),
                singleLine = true, shape = RoundedCornerShape(20.dp), colors = glassFieldColors(),
                placeholder = { Text("Busca una tarea") },
                leadingIcon = { Icon(Icons.Outlined.Search, null, tint = Nx.TextFaint) },
                trailingIcon = if (query.isNotEmpty()) ({ IconButton(onClick = { query = "" }) { Icon(Icons.Outlined.Close, "Borrar lo escrito") } }) else null,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            )
            if (found.isEmpty()) Text(
                if (query.isBlank()) "Por el nombre, el lugar o cualquier palabra" else "No hay ninguna tarea con «${query.trim()}»",
                style = MaterialTheme.typography.bodyMedium, color = Nx.TextDim, modifier = Modifier.padding(horizontal = 4.dp, vertical = 16.dp),
            )
            LazyColumn(contentPadding = PaddingValues(top = 12.dp, bottom = 28.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(found, key = { it.id }) { t ->
                    TaskRow(t, false, onToggle, { onDismiss(); onEdit(it) }, Fmt.due(t, true), Modifier.animateItem())
                }
            }
        }
    }
}
