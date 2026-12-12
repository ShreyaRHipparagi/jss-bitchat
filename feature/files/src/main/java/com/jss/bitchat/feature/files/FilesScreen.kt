package com.jss.bitchat.feature.files

import android.content.Context
import android.content.Intent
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.AttachFile
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Upload
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material3.AlertDialog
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jss.bitchat.core.domain.model.CampusFileTransfer
import com.jss.bitchat.core.domain.model.TransferDirection
import com.jss.bitchat.core.domain.model.TransferStatus
import java.io.File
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
    val context = LocalContext.current
    var previewTransfer by remember { mutableStateOf<CampusFileTransfer?>(null) }

    previewTransfer?.let { target ->
        ReceivedFilePreviewDialog(
            transfer = target,
            onDismiss = { previewTransfer = null },
            onOpenExternal = { openReceivedFileExternally(context, target) }
        )
    }

    val pickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.sendPickedFile(uri)
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            GradientHeroBanner(
                brush = FileShareGradient,
                eyebrow = "1.5 KiB Chunk Streaming",
                title = "Peer-to-Peer File Share",
                subtitle = "Send study documents and PDFs directly to a nearby Bluetooth peer."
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

                    if (!state.isMeshRunning) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = "Start Mesh before choosing a file. Offline file sends are not queued.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    Spacer(modifier = Modifier.height(12.dp))
                    Button(
                        onClick = { pickerLauncher.launch(arrayOf("*/*")) },
                        enabled = state.selectedPeerId != null && state.isMeshRunning &&
                            state.peers.any { it.peerId == state.selectedPeerId && it.isOnline }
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
                    onDecline = { viewModel.declineTransfer(transfer.id) },
                    onPreview = { previewTransfer = transfer },
                    onOpenExternal = { openReceivedFileExternally(context, transfer) }
                )
            }
        }
    }
}

@Composable
private fun TransferCard(
    transfer: CampusFileTransfer,
    onAccept: () -> Unit,
    onDecline: () -> Unit,
    onPreview: () -> Unit,
    onOpenExternal: () -> Unit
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
                    text = "Saved: ${File(transfer.localPath!!).name}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary
                )
                Spacer(modifier = Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = onPreview) {
                        Icon(Icons.Outlined.Visibility, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Preview")
                    }
                    Button(onClick = onOpenExternal) {
                        Icon(Icons.AutoMirrored.Outlined.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Open")
                    }
                }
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

@Composable
private fun ReceivedFilePreviewDialog(
    transfer: CampusFileTransfer,
    onDismiss: () -> Unit,
    onOpenExternal: () -> Unit
) {
    val clipboard = LocalClipboardManager.current
    val file = transfer.localPath?.let { File(it) }
    val previewContent = remember(transfer.localPath) {
        if (file == null || !file.exists()) {
            "File is no longer present on local storage."
        } else {
            val bytes = runCatching { file.readBytes() }.getOrNull() ?: ByteArray(0)
            val looksText = bytes.isNotEmpty() && bytes.count { b ->
                val c = b.toInt() and 0xFF
                c == 9 || c == 10 || c == 13 || c in 32..126
            } >= (bytes.size * 0.85)
            if (looksText || transfer.mimeType.startsWith("text/")) {
                bytes.toString(Charsets.UTF_8)
            } else {
                "Binary file (${transfer.mimeType}, ${formatByteSize(transfer.sizeBytes)})\n\n" +
                    "Tap Open With to launch it with an external app.\n\nPath: ${file.absolutePath}"
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(transfer.fileName) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "From ${transfer.peerName} · ${formatByteSize(transfer.sizeBytes)} · ${transfer.mimeType}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = previewContent.take(8_000),
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = FontFamily.Monospace
                )
            }
        },
        confirmButton = {
            Button(onClick = onOpenExternal) {
                Text("Open With")
            }
        },
        dismissButton = {
            Row {
                TextButton(onClick = { clipboard.setText(AnnotatedString(previewContent)) }) {
                    Text("Copy")
                }
                TextButton(onClick = onDismiss) {
                    Text("Close")
                }
            }
        }
    )
}

private fun openReceivedFileExternally(context: Context, transfer: CampusFileTransfer) {
    val path = transfer.localPath ?: return
    val file = File(path)
    if (!file.exists()) return
    val uri = runCatching {
        FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    }.getOrNull() ?: return

    val viewIntent = Intent(Intent.ACTION_VIEW).apply {
        setDataAndType(uri, transfer.mimeType.ifBlank { "*/*" })
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    val launched = runCatching { context.startActivity(viewIntent) }.isSuccess
    if (!launched) {
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = transfer.mimeType.ifBlank { "*/*" }
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        runCatching {
            context.startActivity(
                Intent.createChooser(shareIntent, "Open or share ${transfer.fileName}")
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
    }
}
