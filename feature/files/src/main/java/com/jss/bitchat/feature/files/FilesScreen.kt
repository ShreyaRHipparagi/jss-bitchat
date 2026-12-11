package com.jss.bitchat.feature.files

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AttachFile
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Upload
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jss.bitchat.core.domain.model.CampusFileTransfer
import com.jss.bitchat.core.domain.model.TransferDirection
import com.jss.bitchat.core.domain.model.TransferStatus
import com.jss.bitchat.core.ui.components.CampusTagChip
import com.jss.bitchat.core.ui.components.EmptyPlaceholderCard
import com.jss.bitchat.core.ui.components.GradientHeroBanner
import com.jss.bitchat.core.ui.components.SectionCard
import com.jss.bitchat.core.ui.components.formatByteSize
import com.jss.bitchat.core.ui.theme.AlertAmberContainer
import com.jss.bitchat.core.ui.theme.CampusSecondary
import com.jss.bitchat.core.ui.theme.CampusSecondaryContainer
import com.jss.bitchat.core.ui.theme.CampusTeal
import com.jss.bitchat.core.ui.theme.CampusTealContainer
import com.jss.bitchat.core.ui.theme.FileShareGradient
import com.jss.bitchat.core.ui.theme.categoryColorsFor

@Composable
fun FilesScreen(
    viewModel: FilesViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    val pickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.sendPickedFile(uri)
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            GradientHeroBanner(
                brush = FileShareGradient,
                eyebrow = "1.5 KiB Chunk Streaming",
                title = "Peer-to-Peer File Share",
                subtitle = "Stream study docs, code, or PDFs up to 64 KiB directly over BLE GATT."
            )
        }

        state.statusNotice?.let { notice ->
            item {
                SectionCard(containerColor = AlertAmberContainer) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = notice,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = viewModel::dismissNotice) {
                            Text("OK")
                        }
                    }
                }
            }
        }

        item {
            SectionCard(accentColor = CampusTeal) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("Send File to Peer", style = MaterialTheme.typography.titleMedium)
                    Spacer(modifier = Modifier.height(8.dp))

                    if (state.peers.isEmpty()) {
                        Text(
                            text = "No peers discovered yet. Start the BLE mesh to see nearby devices.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(state.peers, key = { it.peerId }) { peer ->
                                FilterChip(
                                    selected = peer.peerId == state.selectedPeerId,
                                    onClick = { viewModel.selectPeer(peer.peerId) },
                                    label = {
                                        Text(
                                            if (peer.isOnline) "${peer.displayName} (Live)"
                                            else peer.displayName
                                        )
                                    }
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))
                    Button(
                        onClick = { pickerLauncher.launch(arrayOf("*/*")) },
                        enabled = state.selectedPeerId != null
                    ) {
                        Icon(Icons.Outlined.AttachFile, contentDescription = null)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Pick & Send File")
                    }
                }
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Transfer Queue (${state.transfers.size})",
                    style = MaterialTheme.typography.titleMedium
                )
                if (state.transfers.isNotEmpty()) {
                    TextButton(onClick = viewModel::clearFinished) {
                        Icon(Icons.Outlined.DeleteSweep, contentDescription = null)
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Clear Done")
                    }
                }
            }
        }

        if (state.transfers.isEmpty()) {
            item {
                EmptyPlaceholderCard(
                    title = "No file transfers yet",
                    subtitle = "Pick a small document or note above to chunk and stream over BLE mesh."
                )
            }
        } else {
            items(state.transfers, key = { it.id }) { transfer ->
                TransferCard(
                    transfer = transfer,
                    onAccept = { viewModel.acceptTransfer(transfer.id) },
                    onDecline = { viewModel.declineTransfer(transfer.id) }
                )
            }
        }
    }
}

@Composable
private fun TransferCard(
    transfer: CampusFileTransfer,
    onAccept: () -> Unit,
    onDecline: () -> Unit
) {
    val statusColors = categoryColorsFor(transfer.status.name)
    val isIncoming = transfer.direction == TransferDirection.INCOMING
    val iconBg = if (isIncoming) CampusSecondaryContainer else CampusTealContainer
    val iconFg = if (isIncoming) CampusSecondary else CampusTeal

    SectionCard(accentColor = statusColors.accent) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(iconBg),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (isIncoming) Icons.Outlined.Download else Icons.Outlined.Upload,
                            contentDescription = null,
                            tint = iconFg
                        )
                    }
                    Column {
                        Text(transfer.fileName, style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = "${if (isIncoming) "From" else "To"} ${transfer.peerName} · ${formatByteSize(transfer.sizeBytes)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                CampusTagChip(text = transfer.status.name)
            }

            if (transfer.status == TransferStatus.TRANSFERRING || transfer.status == TransferStatus.WAITING) {
                Spacer(modifier = Modifier.height(10.dp))
                LinearProgressIndicator(
                    progress = { (transfer.progressPercent / 100f).coerceIn(0f, 1f) },
                    color = statusColors.accent,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "${transfer.receivedChunks}/${transfer.totalChunks} chunks (${transfer.progressPercent}%)",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (transfer.localPath != null) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Saved: ${transfer.localPath}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }

            if (isIncoming && transfer.status == TransferStatus.WAITING) {
                Spacer(modifier = Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = onAccept) { Text("Accept") }
                    OutlinedButton(onClick = onDecline) { Text("Decline") }
                }
            }
        }
    }
}
