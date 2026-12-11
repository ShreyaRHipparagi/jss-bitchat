package com.jss.bitchat.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.jss.bitchat.core.database.LocalUserProfile
import com.jss.bitchat.core.ui.components.CampusTagChip
import com.jss.bitchat.core.ui.components.PeerAvatar
import com.jss.bitchat.core.ui.components.SectionCard

@Composable
fun ProfileEditorDialog(
    profile: LocalUserProfile,
    localPeerHex: String,
    isMeshRunning: Boolean,
    onDismiss: () -> Unit,
    onSave: (displayName: String, department: String, role: String, campus: String) -> Unit
) {
    val clipboard = LocalClipboardManager.current
    var name by remember(profile.displayName) { mutableStateOf(profile.displayName) }
    var department by remember(profile.department) { mutableStateOf(profile.department) }
    var campus by remember(profile.campus) { mutableStateOf(profile.campus) }
    var role by remember(profile.role) { mutableStateOf(profile.role) }
    var copiedId by remember { mutableStateOf(false) }
    val roles = listOf("Student", "CR", "Faculty", "Admin")

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("My Campus Profile") },
        text = {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .imePadding(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                SectionCard(accentColor = MaterialTheme.colorScheme.primary) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        PeerAvatar(name = name.ifBlank { profile.displayName }, isOnline = isMeshRunning, size = 44.dp)
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = name.ifBlank { profile.displayName },
                                style = MaterialTheme.typography.titleMedium
                            )
                            CampusTagChip(text = if (isMeshRunning) "$role · Mesh Live" else "$role · Offline")
                        }
                    }
                }

                if (localPeerHex.isNotBlank()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Peer ID: ${localPeerHex.take(14)}…",
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = FontFamily.Monospace,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        OutlinedButton(onClick = {
                            clipboard.setText(AnnotatedString(localPeerHex))
                            copiedId = true
                        }) {
                            Icon(Icons.Outlined.ContentCopy, contentDescription = null, modifier = Modifier.size(14.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(if (copiedId) "Copied" else "Copy ID")
                        }
                    }
                }

                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Display Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = department,
                    onValueChange = { department = it },
                    label = { Text("Department / Year") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = campus,
                    onValueChange = { campus = it },
                    label = { Text("Campus") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Text("Campus Role", style = MaterialTheme.typography.labelMedium)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(roles) { option ->
                        FilterChip(
                            selected = role == option,
                            onClick = { role = option },
                            label = { Text(option) }
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSave(name, department, role, campus)
                    onDismiss()
                },
                enabled = name.isNotBlank()
            ) {
                Text("Save & Sync")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}
