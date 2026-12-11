package com.jss.bitchat.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.DoneAll
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.jss.bitchat.core.domain.model.AlertKind
import com.jss.bitchat.core.domain.model.CampusAlertItem
import com.jss.bitchat.core.ui.components.CampusTagChip
import com.jss.bitchat.core.ui.components.EmptyPlaceholderCard
import com.jss.bitchat.core.ui.components.PeerAvatar
import com.jss.bitchat.core.ui.components.SectionCard
import com.jss.bitchat.core.ui.components.formatEpochTime
import com.jss.bitchat.core.ui.theme.AlertAmber
import com.jss.bitchat.core.ui.theme.AlertAmberContainer
import com.jss.bitchat.core.ui.theme.CampusSecondary
import com.jss.bitchat.core.ui.theme.CampusTeal
import com.jss.bitchat.core.ui.theme.CampusViolet
import com.jss.bitchat.core.ui.theme.CampusWarmAccent
import com.jss.bitchat.core.ui.theme.LiveGreen

@Composable
fun NotificationsDialog(
    alerts: List<CampusAlertItem>,
    unreadCount: Int,
    hasSystemPermission: Boolean,
    onRequestPermission: () -> Unit,
    onMarkAllRead: () -> Unit,
    onClearAll: () -> Unit,
    onOpenAlert: (CampusAlertItem) -> Unit,
    onDismiss: () -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .fillMaxHeight(0.84f),
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.background,
            tonalElevation = 6.dp
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surface)
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column {
                        Text(
                            text = "Notifications",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = if (unreadCount == 0) "All caught up" else "$unreadCount unread alert(s)",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (unreadCount > 0) {
                            IconButton(onClick = onMarkAllRead) {
                                Icon(Icons.Outlined.DoneAll, contentDescription = "Mark all read")
                            }
                        }
                        if (alerts.isNotEmpty()) {
                            IconButton(onClick = onClearAll) {
                                Icon(Icons.Outlined.DeleteSweep, contentDescription = "Clear notifications")
                            }
                        }
                        IconButton(onClick = onDismiss) {
                            Icon(Icons.Outlined.Close, contentDescription = "Close")
                        }
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outline)

                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (!hasSystemPermission) {
                        item {
                            SectionCard(containerColor = AlertAmberContainer, accentColor = AlertAmber) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(14.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Icon(Icons.Outlined.NotificationsActive, contentDescription = null, tint = AlertAmber)
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("Enable system notifications", style = MaterialTheme.typography.titleMedium)
                                        Text(
                                            "Allow Android alerts so incoming BLE messages wake the status bar when backgrounded.",
                                            style = MaterialTheme.typography.bodySmall
                                        )
                                    }
                                    Button(onClick = onRequestPermission) {
                                        Text("Allow")
                                    }
                                }
                            }
                        }
                    }

                    if (alerts.isEmpty()) {
                        item {
                            EmptyPlaceholderCard(
                                title = "No notifications yet",
                                subtitle = "New DMs, campus broadcasts, study notes, and file transfers over BLE will appear here."
                            )
                        }
                    } else {
                        items(alerts, key = { it.id }) { alert ->
                            val accent = alertAccentColor(alert.kind)
                            SectionCard(
                                modifier = Modifier.clickable { onOpenAlert(alert) },
                                accentColor = accent,
                                containerColor = if (alert.isRead) {
                                    MaterialTheme.colorScheme.surface
                                } else {
                                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.28f)
                                }
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(14.dp),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    PeerAvatar(name = alert.senderName, isOnline = !alert.isRead, size = 38.dp)
                                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            CampusTagChip(text = alert.kind.label)
                                            Text(
                                                text = formatEpochTime(alert.timestampEpochMs),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        Text(
                                            text = alert.title,
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = if (alert.isRead) FontWeight.Medium else FontWeight.Bold
                                        )
                                        Text(
                                            text = alert.body,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun alertAccentColor(kind: AlertKind) = when (kind) {
    AlertKind.DIRECT_MESSAGE -> CampusSecondary
    AlertKind.GROUP_MESSAGE -> CampusTeal
    AlertKind.BROADCAST -> CampusViolet
    AlertKind.STUDY_NOTE -> CampusWarmAccent
    AlertKind.FILE_TRANSFER -> CampusTeal
    AlertKind.VOICE_CALL -> LiveGreen
}
