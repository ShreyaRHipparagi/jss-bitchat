package com.jss.bitchat.feature.mesh

import android.Manifest
import android.bluetooth.BluetoothAdapter
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Bluetooth
import androidx.compose.material.icons.outlined.BluetoothDisabled
import androidx.compose.material.icons.automirrored.outlined.Chat
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.LocationOff
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material.icons.outlined.Call
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jss.bitchat.core.domain.model.CampusPeer
import com.jss.bitchat.core.domain.service.MeshSessionState
import com.jss.bitchat.core.ui.components.CampusTagChip
import com.jss.bitchat.core.ui.components.EmptyPlaceholderCard
import com.jss.bitchat.core.ui.components.PeerAvatar
import com.jss.bitchat.core.ui.components.SectionCard
import com.jss.bitchat.core.ui.components.SignalBars
import com.jss.bitchat.core.ui.components.formatEpochTime
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import com.jss.bitchat.core.ui.theme.AlertAmber
import com.jss.bitchat.core.ui.theme.AlertAmberContainer
import com.jss.bitchat.core.ui.theme.AlertRed
import com.jss.bitchat.core.ui.theme.AlertRedContainer
import com.jss.bitchat.core.ui.theme.CampusSecondary
import com.jss.bitchat.core.ui.theme.LiveGreen
import com.jss.bitchat.core.ui.theme.MeshBrandGradient
import com.jss.bitchat.core.ui.theme.SunsetAlertGradient

@Composable
fun MeshScreen(
    onOpenDirectChat: (String) -> Unit,
    viewModel: MeshViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var pendingCallPeer by remember { mutableStateOf<CampusPeer?>(null) }

    val microphonePermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            pendingCallPeer?.let(viewModel::startCall)
        }
        pendingCallPeer = null
    }

    fun withMicrophonePermission(onGranted: () -> Unit) {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            onGranted()
        } else {
            microphonePermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        viewModel.onPermissionsResult()
    }

    val enableBluetoothLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) {
        viewModel.onBluetoothTurnedOn()
    }

    fun requestStart() {
        val request = viewModel.missingPermissions() + viewModel.optionalPermissions()
        if (request.isEmpty()) {
            viewModel.startMesh()
        } else {
            permissionLauncher.launch(request.toTypedArray())
        }
    }

    if (state.showProfileDialog) {
        EditProfileDialog(
            currentName = state.profile.displayName,
            currentDepartment = state.profile.department,
            currentRole = state.profile.role,
            onDismiss = viewModel::closeProfileEditor,
            onSave = viewModel::saveProfile
        )
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            MeshControlCard(
                state = state,
                onRequestStart = { requestStart() },
                onStop = viewModel::stopMesh,
                onEnableBluetooth = {
                    val intent = Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE)
                    runCatching { enableBluetoothLauncher.launch(intent) }
                        .onFailure { openBluetoothSettings(context) }
                },
                onOpenBluetoothSettings = { openBluetoothSettings(context) },
                onOpenLocationSettings = { openLocationSettings(context) },
                onOpenAppSettings = { openAppSettings(context) }
            )
        }

        item {
            LocalIdentityCard(
                displayName = state.profile.displayName,
                department = state.profile.department,
                role = state.profile.role,
                campus = state.profile.campus,
                peerId = state.localPeerHex,
                onEditClick = viewModel::openProfileEditor
            )
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Nearby & Known Peers (${state.peers.size})",
                    style = MaterialTheme.typography.titleMedium
                )
                val liveCount = (state.sessionState as? MeshSessionState.Running)?.readyPeers?.size ?: 0
                CampusTagChip(text = "$liveCount BLE ready")
            }
        }

        if (state.peers.isEmpty()) {
            item {
                EmptyPlaceholderCard(
                    title = "No peers discovered yet",
                    subtitle = "Start the mesh on two nearby Android devices with Bluetooth enabled to discover peers."
                )
            }
        } else {
            items(state.peers, key = { it.peerId }) { peer ->
                PeerCard(
                    peer = peer,
                    onChatClick = { viewModel.openDirectChat(peer, onOpenDirectChat) },
                    onCallClick = {
                        if (peer.isOnline) {
                            withMicrophonePermission { viewModel.startCall(peer) }
                            if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                                pendingCallPeer = peer
                            }
                        } else {
                            viewModel.startCall(peer)
                        }
                    },
                )
            }
        }

        item {
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Mesh Engine Telemetry (${state.diagnostics.size})",
                style = MaterialTheme.typography.titleMedium
            )
        }

        if (state.diagnostics.isEmpty()) {
            item {
                EmptyPlaceholderCard(
                    title = "No engine events yet",
                    subtitle = "Start the BLE mesh to inspect scan, GATT, relay, and ACK telemetry."
                )
            }
        } else {
            items(state.diagnostics.take(20), key = { it.id }) { entry ->
                SectionCard {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        CampusTagChip(text = entry.category)
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = entry.summary,
                                style = MaterialTheme.typography.bodySmall
                            )
                            Text(
                                text = formatEpochTime(entry.timestampEpochMs),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }

}

@Composable
private fun MeshControlCard(
    state: MeshDashboardUiState,
    onRequestStart: () -> Unit,
    onStop: () -> Unit,
    onEnableBluetooth: () -> Unit,
    onOpenBluetoothSettings: () -> Unit,
    onOpenLocationSettings: () -> Unit,
    onOpenAppSettings: () -> Unit
) {
    when (val session = state.sessionState) {
        MeshSessionState.Stopped -> {
            val btOff = !state.isBluetoothEnabled
            SectionCard(
                containerColor = if (btOff) AlertAmberContainer else MaterialTheme.colorScheme.surface
            ) {
                Column(modifier = Modifier.padding(18.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = if (btOff) Icons.Outlined.BluetoothDisabled else Icons.Outlined.Bluetooth,
                            contentDescription = null,
                            tint = if (btOff) AlertAmber else MaterialTheme.colorScheme.primary
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (btOff) "Bluetooth is off" else "Offline BLE Mesh Ready",
                            style = MaterialTheme.typography.titleLarge
                        )
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = if (btOff) {
                            "Turn on Bluetooth so JSS BitChat can advertise this device and discover nearby campus peers without internet."
                        } else {
                            "Start the foreground BLE service to send 1-on-1 messages, campus broadcasts, notes, and files over multi-hop mesh."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(14.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (btOff) {
                            Button(onClick = onEnableBluetooth) {
                                Text("Turn On Bluetooth")
                            }
                            OutlinedButton(onClick = onOpenBluetoothSettings) {
                                Text("BT Settings")
                            }
                        } else {
                            Button(onClick = onRequestStart) {
                                Icon(Icons.Outlined.PlayArrow, contentDescription = null)
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Start Mesh")
                            }
                        }
                    }
                }
            }
        }

        MeshSessionState.Starting -> {
            SectionCard {
                Row(
                    modifier = Modifier.padding(18.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    CircularProgressIndicator(strokeWidth = 3.dp)
                    Column {
                        Text("Starting BLE mesh...", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Opening GATT server, scanner, and peripheral advertiser",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        is MeshSessionState.Running -> {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(MeshBrandGradient)
                    .padding(18.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "LIVE BLE MESH",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = Color.White.copy(alpha = 0.82f)
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Mesh Active (${session.readyPeers.size} connected)",
                            style = MaterialTheme.typography.titleLarge,
                            color = Color.White
                        )
                        Text(
                            text = buildString {
                                append(if (session.scanStarted) "Scanning ON" else "Scanning OFF")
                                append(" · ")
                                append(if (session.canAdvertise) "Advertising ON" else "Central-only")
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = 0.9f)
                        )
                    }
                    OutlinedButton(
                        onClick = onStop,
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.7f))
                    ) {
                        Icon(Icons.Outlined.Stop, contentDescription = null)
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Stop")
                    }
                }
            }
        }

        is MeshSessionState.BluetoothDisabled -> {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(SunsetAlertGradient)
                    .padding(18.dp)
            ) {
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.BluetoothDisabled, contentDescription = null, tint = Color.White)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Bluetooth is Turned Off",
                            style = MaterialTheme.typography.titleLarge,
                            color = Color.White
                        )
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = session.reason,
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White.copy(alpha = 0.92f)
                    )
                    Spacer(modifier = Modifier.height(14.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(
                            onClick = onEnableBluetooth,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Color.White,
                                contentColor = Color(0xFFB45309)
                            )
                        ) {
                            Text("Turn On Bluetooth", fontWeight = FontWeight.Bold)
                        }
                        OutlinedButton(
                            onClick = onOpenBluetoothSettings,
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.7f))
                        ) {
                            Text("Open BT Settings")
                        }
                    }
                }
            }
        }

        is MeshSessionState.LocationServicesDisabled -> {
            SectionCard(containerColor = AlertAmberContainer) {
                Column(modifier = Modifier.padding(18.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.LocationOff, contentDescription = null, tint = AlertAmber)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Location Services Required", style = MaterialTheme.typography.titleLarge)
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(session.reason, style = MaterialTheme.typography.bodyMedium)
                    Spacer(modifier = Modifier.height(14.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(onClick = onOpenLocationSettings) {
                            Text("Enable Location")
                        }
                        OutlinedButton(onClick = onRequestStart) {
                            Text("Retry")
                        }
                    }
                }
            }
        }

        is MeshSessionState.PermissionRequired -> {
            SectionCard(containerColor = AlertAmberContainer) {
                Column(modifier = Modifier.padding(18.dp)) {
                    Text("Bluetooth Permissions Needed", style = MaterialTheme.typography.titleLarge)
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        "Missing: ${session.missing.joinToString { it.substringAfterLast('.') }}",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(onClick = onRequestStart) {
                            Text("Grant Permissions")
                        }
                        TextButton(onClick = onOpenAppSettings) {
                            Text("App Settings")
                        }
                    }
                }
            }
        }

        is MeshSessionState.Failed -> {
            SectionCard(containerColor = AlertRedContainer) {
                Column(modifier = Modifier.padding(18.dp)) {
                    Text(
                        "Mesh Could Not Start",
                        style = MaterialTheme.typography.titleLarge,
                        color = AlertRed
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(session.reason, style = MaterialTheme.typography.bodyMedium)
                    Spacer(modifier = Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(onClick = onRequestStart) {
                            Text("Try Again")
                        }
                        TextButton(onClick = onOpenAppSettings) {
                            Text("Open App Settings")
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LocalIdentityCard(
    displayName: String,
    department: String,
    role: String,
    campus: String,
    peerId: String,
    onEditClick: () -> Unit
) {
    SectionCard(accentColor = MaterialTheme.colorScheme.primary) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            PeerAvatar(name = displayName, isOnline = true, size = 44.dp)
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = displayName,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    CampusTagChip(text = role)
                }
                Text(
                    text = "$department · $campus",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (peerId.isNotBlank()) {
                    Text(
                        text = "ID: ${peerId.take(16)}…",
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            IconButton(onClick = onEditClick) {
                Icon(Icons.Outlined.Edit, contentDescription = "Edit profile")
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PeerCard(
    peer: CampusPeer,
    onCallClick: () -> Unit,
    onChatClick: () -> Unit
) {
    SectionCard(accentColor = if (peer.isOnline) LiveGreen else CampusSecondary) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            PeerAvatar(name = peer.displayName, isOnline = peer.isOnline, size = 40.dp)
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = peer.displayName,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    CampusTagChip(text = peer.role, warm = peer.role == "Faculty")
                }
                Text(
                    text = "${peer.department} · ${if (peer.isOnline) "Connected (${peer.hopCount} hop)" else "Cached offline"}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            SignalBars(bars = if (peer.isOnline) peer.signalBars else 0)
            IconButton(onClick = onCallClick, modifier = Modifier.size(38.dp)) {
                Icon(
                    Icons.Outlined.Call,
                    contentDescription = if (peer.isOnline) "Call ${peer.displayName}" else "Call ${peer.displayName}; connect to Bluetooth mesh first",
                    tint = if (peer.isOnline) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            IconButton(onClick = onChatClick, modifier = Modifier.size(38.dp)) {
                Icon(Icons.AutoMirrored.Outlined.Chat, contentDescription = "Message ${peer.displayName}")
            }
        }
    }
}
@Composable
private fun EditProfileDialog(
    currentName: String,
    currentDepartment: String,
    currentRole: String,
    onDismiss: () -> Unit,
    onSave: (String, String, String) -> Unit
) {
    var name by remember { mutableStateOf(currentName) }
    var dept by remember { mutableStateOf(currentDepartment) }
    var role by remember { mutableStateOf(currentRole) }
    val roles = listOf("Student", "CR", "Faculty", "Admin")

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Your Campus Identity") },
        text = {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .imePadding(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Display Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = dept,
                    onValueChange = { dept = it },
                    label = { Text("Department / Year") },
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
            Button(onClick = { onSave(name, dept, role) }) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

private fun openBluetoothSettings(context: Context) {
    runCatching {
        context.startActivity(
            Intent(Settings.ACTION_BLUETOOTH_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }
}

private fun openLocationSettings(context: Context) {
    runCatching {
        context.startActivity(
            Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }
}

private fun openAppSettings(context: Context) {
    val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
        data = Uri.fromParts("package", context.packageName, null)
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    runCatching { context.startActivity(intent) }
}
