package com.jss.bitchat.feature.announcements

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Campaign
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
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
import com.jss.bitchat.core.domain.model.CampusAnnouncement
import com.jss.bitchat.core.ui.components.CampusTagChip
import com.jss.bitchat.core.ui.components.EmptyPlaceholderCard
import com.jss.bitchat.core.ui.components.GradientHeroBanner
import com.jss.bitchat.core.ui.components.HeroActionButton
import com.jss.bitchat.core.ui.components.PeerAvatar
import com.jss.bitchat.core.ui.components.SectionCard
import com.jss.bitchat.core.ui.components.formatEpochTime
import com.jss.bitchat.core.ui.theme.BroadcastGradient
import com.jss.bitchat.core.ui.theme.categoryColorsFor

private val ANNOUNCEMENT_TAGS = listOf("All", "Department", "Academic", "Campus Update", "Emergency", "Community")

@Composable
fun AnnouncementsScreen(
    viewModel: AnnouncementsViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    if (state.showCreateDialog) {
        CreateAnnouncementDialog(
            onDismiss = viewModel::closeCreateDialog,
            onPublish = viewModel::publish
        )
    }

    Box(modifier = Modifier.fillMaxSize()) {
    LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                GradientHeroBanner(
                    brush = BroadcastGradient,
                    eyebrow = "Role-Based Multi-Hop",
                    title = "Campus Broadcasts",
                    subtitle = "Share department updates and urgent notices with nearby devices over Bluetooth.",
                    trailing = {
                        HeroActionButton(
                            icon = Icons.Outlined.Campaign,
                            contentDescription = "Create broadcast",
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
                            text = "Mesh is off. Broadcasts you create now are saved only on this phone. Start Mesh before publishing to nearby peers.",
                            modifier = Modifier.padding(14.dp),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                    }
                }
            }

            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(ANNOUNCEMENT_TAGS) { tag ->
                        FilterChip(
                            selected = state.selectedTag == tag,
                            onClick = { viewModel.selectTag(tag) },
                            label = { Text(tag) }
                        )
                    }
                }
            }

            if (state.announcements.isEmpty()) {
                item {
                    EmptyPlaceholderCard(
                        title = "No announcements in this category",
                        subtitle = "Tap either broadcast icon to publish a department or emergency announcement over BLE mesh."
                    )
                }
            } else {
                items(state.announcements, key = { it.id }) { item ->
                    AnnouncementCard(item)
                }
            }
        }
        FloatingActionButton(
            onClick = viewModel::openCreateDialog,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 20.dp, bottom = 20.dp),
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary
        ) {
            Icon(Icons.Outlined.Campaign, contentDescription = "Create broadcast")
        }
    }
}

@Composable
private fun AnnouncementCard(item: CampusAnnouncement) {
    val palette = categoryColorsFor(item.tag)
    val bg = if (item.featured) {
        palette.container.copy(alpha = 0.45f)
    } else {
        MaterialTheme.colorScheme.surface
    }
    SectionCard(
        containerColor = bg,
        accentColor = palette.accent
    ) {
        Column(modifier = Modifier.padding(18.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                CampusTagChip(text = item.tag)
                Text(
                    text = formatEpochTime(item.createdAtEpochMs),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(modifier = Modifier.height(10.dp))
            Text(text = item.title, style = MaterialTheme.typography.titleMedium)
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = item.body,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(14.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                PeerAvatar(name = item.authorName, size = 28.dp)
                Text(
                    text = "${item.authorName} · ${item.authorRole}",
                    style = MaterialTheme.typography.labelMedium
                )
            }
        }
    }
}

@Composable
private fun CreateAnnouncementDialog(
    onDismiss: () -> Unit,
    onPublish: (tag: String, title: String, body: String, featured: Boolean) -> Unit
) {
    val tags = ANNOUNCEMENT_TAGS.drop(1)
    var selectedTag by remember { mutableStateOf("Department") }
    var title by remember { mutableStateOf("") }
    var body by remember { mutableStateOf("") }
    var featured by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("New Campus Broadcast") },
        text = {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .imePadding(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(tags) { tag ->
                        FilterChip(
                            selected = selectedTag == tag,
                            onClick = { selectedTag = tag },
                            label = { Text(tag) }
                        )
                    }
                }
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Headline") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = body,
                    onValueChange = { body = it },
                    label = { Text("Announcement Message") },
                    minLines = 3,
                    maxLines = 5,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = featured, onCheckedChange = { featured = it })
                    Text("Pin as featured broadcast", style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onPublish(selectedTag, title, body, featured) },
                enabled = title.isNotBlank() && body.isNotBlank()
            ) {
                Text("Broadcast")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}
