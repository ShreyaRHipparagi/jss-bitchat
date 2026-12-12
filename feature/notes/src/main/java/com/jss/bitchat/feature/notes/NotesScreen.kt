package com.jss.bitchat.feature.notes

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.imePadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.NoteAdd
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jss.bitchat.core.domain.model.CampusSharedNote
import com.jss.bitchat.core.ui.components.CampusTagChip
import com.jss.bitchat.core.ui.components.EmptyPlaceholderCard
import com.jss.bitchat.core.ui.components.GradientHeroBanner
import com.jss.bitchat.core.ui.components.HeroActionButton
import com.jss.bitchat.core.ui.components.PeerAvatar
import com.jss.bitchat.core.ui.components.SectionCard
import com.jss.bitchat.core.ui.components.formatByteSize
import com.jss.bitchat.core.ui.components.formatEpochTime
import com.jss.bitchat.core.ui.theme.StudyNotesGradient
import com.jss.bitchat.core.ui.theme.categoryColorsFor

private val NOTE_CATEGORIES = listOf("All", "ISE / CS", "AI & ML", "Mathematics", "Electronics", "General")

@Composable
fun NotesScreen(
    viewModel: NotesViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    state.activeNote?.let { detail ->
        NoteDetailDialog(note = detail, onDismiss = { viewModel.openNote(null) })
    }

    if (state.showCreateDialog) {
        CreateNoteDialog(
            onDismiss = viewModel::closeCreateDialog,
            onPublish = viewModel::publishNote
        )
    }

    LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                GradientHeroBanner(
                    brush = StudyNotesGradient,
                    eyebrow = "Offline Room Cache",
                    title = "Shared Study Notes",
                    subtitle = "Keep useful class notes on-device and share them with nearby classmates.",
                    trailing = {
                        HeroActionButton(
                            icon = Icons.AutoMirrored.Outlined.NoteAdd,
                            contentDescription = "Create study note",
                            onClick = viewModel::openCreateDialog
                        )
                    }
                )
            }

            if (!state.isMeshRunning) {
                item {
                    SectionCard(
                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                        accentColor = MaterialTheme.colorScheme.secondary
                    ) {
                        Text(
                            text = "Mesh is off. Notes you create remain available on this phone; start Mesh before sharing them with nearby peers.",
                            modifier = Modifier.padding(14.dp),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                    }
                }
            }

            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(NOTE_CATEGORIES) { category ->
                        FilterChip(
                            selected = state.selectedCategory == category,
                            onClick = { viewModel.selectCategory(category) },
                            label = { Text(category) }
                        )
                    }
                }
            }

            if (state.notes.isEmpty()) {
                item {
                    EmptyPlaceholderCard(
                        title = "No notes in ${state.selectedCategory}",
                        subtitle = "Tap + to write and share a study note with nearby classmates over BLE mesh."
                    )
                }
            } else {
                items(state.notes, key = { it.id }) { note ->
                    NoteCard(note = note, onClick = { viewModel.openNote(note) })
                }
            }
        }
}

@Composable
private fun NoteCard(
    note: CampusSharedNote,
    onClick: () -> Unit
) {
    val palette = categoryColorsFor(note.category)
    SectionCard(
        modifier = Modifier.clickable(onClick = onClick),
        accentColor = palette.accent
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                CampusTagChip(text = note.category)
                Text(
                    text = "${formatByteSize(note.sizeBytes)} · Offline",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(modifier = Modifier.height(10.dp))
            Text(note.title, style = MaterialTheme.typography.titleMedium)
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = note.description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    PeerAvatar(name = note.authorName, size = 26.dp)
                    Text(note.authorName, style = MaterialTheme.typography.labelMedium)
                }
                Text(
                    text = formatEpochTime(note.createdAtEpochMs),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun NoteDetailDialog(
    note: CampusSharedNote,
    onDismiss: () -> Unit
) {
    val clipboard = LocalClipboardManager.current
    var copied by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(note.title) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                CampusTagChip(text = note.category)
                Text(
                    text = "By ${note.authorName} · ${formatByteSize(note.sizeBytes)}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(note.content, style = MaterialTheme.typography.bodyMedium)
            }
        },
        confirmButton = {
            Button(onClick = onDismiss) {
                Text("Close")
            }
        },
        dismissButton = {
            TextButton(
                onClick = {
                    clipboard.setText(AnnotatedString("${note.title}\n\n${note.content}"))
                    copied = true
                }
            ) {
                Icon(Icons.Outlined.ContentCopy, contentDescription = null)
                Spacer(modifier = Modifier.padding(2.dp))
                Text(if (copied) "Copied" else "Copy")
            }
        }
    )
}

@Composable
private fun CreateNoteDialog(
    onDismiss: () -> Unit,
    onPublish: (category: String, title: String, description: String, content: String) -> Unit
) {
    val categories = NOTE_CATEGORIES.drop(1)
    var category by remember { mutableStateOf("ISE / CS") }
    var title by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    var content by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Share Offline Study Note") },
        text = {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .imePadding(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(categories) { option ->
                        FilterChip(
                            selected = category == option,
                            onClick = { category = option },
                            label = { Text(option) }
                        )
                    }
                }
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Note Title") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text("Short Summary") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = content,
                    onValueChange = { content = it },
                    label = { Text("Full Note Content") },
                    minLines = 4,
                    maxLines = 6,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onPublish(category, title, description, content) },
                enabled = title.isNotBlank() && content.isNotBlank()
            ) {
                Text("Share Note")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}
