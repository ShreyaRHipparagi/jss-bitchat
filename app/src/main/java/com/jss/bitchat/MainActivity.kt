package com.jss.bitchat

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Chat
import androidx.compose.material.icons.outlined.Bluetooth
import androidx.compose.material.icons.outlined.BluetoothDisabled
import androidx.compose.material.icons.outlined.Call
import androidx.compose.material.icons.outlined.Campaign
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.FolderShared
import androidx.compose.material.icons.outlined.Hub
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jss.bitchat.core.domain.model.AlertKind
import com.jss.bitchat.core.domain.model.CampusAlertItem
import com.jss.bitchat.core.domain.model.ActiveCallSession
import com.jss.bitchat.core.domain.model.CallPhase
import com.jss.bitchat.core.domain.service.MeshSessionState
import com.jss.bitchat.core.ui.components.PeerAvatar
import com.jss.bitchat.core.ui.theme.AlertAmber
import com.jss.bitchat.core.ui.theme.AlertAmberContainer
import com.jss.bitchat.core.ui.theme.JSSBitChatTheme
import com.jss.bitchat.core.ui.theme.LiveGreen
import com.jss.bitchat.core.ui.theme.MeshBrandGradient
import com.jss.bitchat.feature.announcements.AnnouncementsScreen
import com.jss.bitchat.feature.chat.ChatScreen
import com.jss.bitchat.feature.files.FilesScreen
import com.jss.bitchat.feature.mesh.MeshScreen
import com.jss.bitchat.feature.notes.NotesScreen
import com.jss.bitchat.service.MeshAlertNotifier
import com.jss.bitchat.ui.BrandFeaturesAndDbDialog
import com.jss.bitchat.ui.IncomingPopupBanner
import com.jss.bitchat.ui.NotificationsDialog
import com.jss.bitchat.ui.ProfileEditorDialog
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class BitChatTab(
    val label: String,
    val icon: ImageVector
) {
    CHATS("Chats", Icons.AutoMirrored.Outlined.Chat),
    BROADCASTS("Broadcasts", Icons.Outlined.Campaign),
    NOTES("Notes", Icons.Outlined.Description),
    FILES("Files", Icons.Outlined.FolderShared),
    MESH("Mesh", Icons.Outlined.Bluetooth);

    companion object {
        fun fromDeepLink(name: String?): BitChatTab? {
            return entries.firstOrNull { it.name.equals(name, ignoreCase = true) }
        }
    }
}

data class ExternalNavRequest(
    val tab: BitChatTab,
    val conversationId: String? = null
)

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    private val externalNav = MutableStateFlow<ExternalNavRequest?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        dispatchDeepLink(intent)
        setContent {
            JSSBitChatTheme {
                val navRequest by externalNav.asStateFlow().collectAsStateWithLifecycle()
                JSSBitChatApp(
                    externalNavRequest = navRequest,
                    onConsumedExternalNav = { externalNav.value = null }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        dispatchDeepLink(intent)
    }

    private fun dispatchDeepLink(intent: Intent?) {
        val tabName = intent?.getStringExtra(MeshAlertNotifier.EXTRA_TARGET_TAB) ?: return
        val tab = BitChatTab.fromDeepLink(tabName) ?: return
        val conversationId = intent.getStringExtra(MeshAlertNotifier.EXTRA_CONVERSATION_ID)
        externalNav.value = ExternalNavRequest(tab = tab, conversationId = conversationId)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun JSSBitChatApp(
    externalNavRequest: ExternalNavRequest? = null,
    onConsumedExternalNav: () -> Unit = {},
    shellViewModel: AppShellViewModel = hiltViewModel()
) {
    val shellState by shellViewModel.uiState.collectAsStateWithLifecycle()
    val activeCall by shellViewModel.activeCall.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var activeTab by rememberSaveable { mutableStateOf(BitChatTab.CHATS) }
    var pendingDirectChatId by rememberSaveable { mutableStateOf<String?>(null) }

    var showBrandHub by rememberSaveable { mutableStateOf(false) }
    var showNotifications by rememberSaveable { mutableStateOf(false) }
    var showProfileEditor by rememberSaveable { mutableStateOf(false) }
    var answerAfterPermission by rememberSaveable { mutableStateOf(false) }

    val callMicrophonePermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted && answerAfterPermission) shellViewModel.answerCall()
        answerAfterPermission = false
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) {
        shellViewModel.refreshNotificationPermission()
    }

    LaunchedEffect(externalNavRequest) {
        if (externalNavRequest != null) {
            activeTab = externalNavRequest.tab
            pendingDirectChatId = externalNavRequest.conversationId
            onConsumedExternalNav()
        }
    }

    LaunchedEffect(shellState.activePopup?.id) {
        if (shellState.activePopup != null) {
            delay(4_500L)
            shellViewModel.dismissPopup()
        }
    }

    fun navigateForAlert(alert: CampusAlertItem) {
        shellViewModel.markAlertRead(alert.id)
        shellViewModel.dismissPopup()
        activeTab = when (alert.kind) {
            AlertKind.DIRECT_MESSAGE,
            AlertKind.GROUP_MESSAGE -> BitChatTab.CHATS
            AlertKind.BROADCAST -> BitChatTab.BROADCASTS
            AlertKind.STUDY_NOTE -> BitChatTab.NOTES
            AlertKind.FILE_TRANSFER -> BitChatTab.FILES
            AlertKind.VOICE_CALL -> BitChatTab.CHATS
        }
        if (alert.conversationId != null) {
            pendingDirectChatId = alert.conversationId
        }
    }

    if (showBrandHub) {
        BrandFeaturesAndDbDialog(
            profile = shellState.userProfile,
            snapshot = shellState.databaseSnapshot,
            meshState = shellState.meshState,
            isBluetoothEnabled = shellState.isBluetoothEnabled,
            hasNotificationPermission = shellState.hasNotificationPermission,
            onDismiss = { showBrandHub = false },
            onOpenProfile = { showProfileEditor = true }
        )
    }

    if (showNotifications) {
        NotificationsDialog(
            alerts = shellState.alerts,
            unreadCount = shellState.unreadAlertCount,
            hasSystemPermission = shellState.hasNotificationPermission,
            onRequestPermission = {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
            },
            onMarkAllRead = shellViewModel::markAllAlertsRead,
            onClearAll = shellViewModel::clearAlerts,
            onOpenAlert = { alert ->
                showNotifications = false
                navigateForAlert(alert)
            },
            onDismiss = { showNotifications = false }
        )
    }

    if (showProfileEditor) {
        ProfileEditorDialog(
            profile = shellState.userProfile,
            localPeerHex = shellState.localPeerHex,
            isMeshRunning = shellState.meshState is MeshSessionState.Running,
            onDismiss = { showProfileEditor = false },
            onSave = shellViewModel::saveProfile
        )
    }

    activeCall?.let { call ->
        AppCallDialog(
            call = call,
            onAnswer = {
                if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                    shellViewModel.answerCall()
                } else {
                    answerAfterPermission = true
                    callMicrophonePermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                }
            },
            onDecline = shellViewModel::declineCall,
            onHangUp = shellViewModel::hangUp,
            onToggleMute = shellViewModel::toggleCallMute,
            onToggleSpeaker = shellViewModel::toggleCallSpeaker
        )
    }

    Scaffold(
        topBar = {
            Column {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surface
                    ),
                    title = {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { showBrandHub = true }
                                .padding(horizontal = 4.dp, vertical = 2.dp)
                                .semantics {
                                    contentDescription = "Open JSS BitChat features and local database"
                                }
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(MeshBrandGradient),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Hub,
                                    contentDescription = "JSS BitChat Hub",
                                    tint = Color.White,
                                    modifier = Modifier.size(19.dp)
                                )
                            }
                            Column {
                                Text(
                                    text = "JSS BitChat",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "Campus mesh · offline-first",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    },
                    actions = {
                        IconButton(
                            onClick = {
                                shellViewModel.refreshNotificationPermission()
                                showNotifications = true
                            },
                            modifier = Modifier.semantics {
                                contentDescription = "Notifications"
                            }
                        ) {
                            if (shellState.unreadAlertCount > 0) {
                                BadgedBox(
                                    badge = {
                                        Badge {
                                            Text(shellState.unreadAlertCount.toString())
                                        }
                                    }
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Notifications,
                                        contentDescription = "Notifications"
                                    )
                                }
                            } else {
                                Icon(
                                    imageVector = Icons.Outlined.Notifications,
                                    contentDescription = "Notifications"
                                )
                            }
                        }
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .clickable { showProfileEditor = true }
                                .padding(4.dp)
                                .semantics {
                                    contentDescription = "My Profile"
                                }
                        ) {
                            PeerAvatar(
                                name = shellState.userProfile.displayName,
                                isOnline = shellState.meshState is MeshSessionState.Running,
                                size = 30.dp
                            )
                        }
                        Spacer(modifier = Modifier.width(4.dp))
                        MeshStatusPill(
                            meshState = shellState.meshState,
                            isBluetoothEnabled = shellState.isBluetoothEnabled,
                            onClick = { activeTab = BitChatTab.MESH }
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                    }
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outline)
            }
        },
        bottomBar = {
            Column {
                HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                    BitChatTab.entries.forEach { tab ->
                        val icon = if (tab == BitChatTab.MESH && !shellState.isBluetoothEnabled) {
                            Icons.Outlined.BluetoothDisabled
                        } else {
                            tab.icon
                        }
                        NavigationBarItem(
                            selected = activeTab == tab,
                            onClick = { activeTab = tab },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = MaterialTheme.colorScheme.primary,
                                selectedTextColor = MaterialTheme.colorScheme.primary,
                                indicatorColor = MaterialTheme.colorScheme.primaryContainer
                            ),
                            icon = {
                                if (tab == BitChatTab.CHATS && shellState.totalUnread > 0) {
                                    BadgedBox(
                                        badge = {
                                            Badge {
                                                Text(shellState.totalUnread.toString())
                                            }
                                        }
                                    ) {
                                        Icon(icon, contentDescription = tab.label)
                                    }
                                } else {
                                    Icon(icon, contentDescription = tab.label)
                                }
                            },
                            label = {
                                Text(
                                    text = tab.label,
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontSize = 10.sp,
                                        letterSpacing = (-0.2).sp
                                    ),
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        )
                    }
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            when (activeTab) {
                BitChatTab.CHATS -> ChatScreen(
                    externalConversationId = pendingDirectChatId,
                    onConsumedExternalId = { pendingDirectChatId = null }
                )
                BitChatTab.BROADCASTS -> AnnouncementsScreen()
                BitChatTab.NOTES -> NotesScreen()
                BitChatTab.FILES -> FilesScreen()
                BitChatTab.MESH -> MeshScreen(
                    onOpenDirectChat = { conversationId ->
                        pendingDirectChatId = conversationId
                        activeTab = BitChatTab.CHATS
                    }
                )
            }

            IncomingPopupBanner(
                alert = shellState.activePopup,
                onOpen = { navigateForAlert(it) },
                onDismiss = shellViewModel::dismissPopup,
                modifier = Modifier.align(Alignment.TopCenter)
            )
        }
    }
}

@Composable
private fun AppCallDialog(
    call: ActiveCallSession,
    onAnswer: () -> Unit,
    onDecline: () -> Unit,
    onHangUp: () -> Unit,
    onToggleMute: () -> Unit,
    onToggleSpeaker: () -> Unit
) {
    val unavailable = call.phase == CallPhase.ENDED &&
        (call.statusNote.contains("offline", ignoreCase = true) || call.statusNote.contains("range", ignoreCase = true))
    val title = when {
        unavailable -> "Peer unavailable"
        call.phase == CallPhase.INCOMING_RINGING -> "Incoming call"
        call.phase == CallPhase.OUTGOING_RINGING -> "Calling"
        call.phase == CallPhase.CONNECTING_AUDIO -> "Connecting call"
        call.phase == CallPhase.ACTIVE -> "Call connected"
        else -> "Call ended"
    }
    val statusIcon = if (unavailable) Icons.Outlined.BluetoothDisabled else Icons.Outlined.Call
    val statusTint = when {
        unavailable -> AlertAmber
        call.phase == CallPhase.ACTIVE -> LiveGreen
        else -> MaterialTheme.colorScheme.primary
    }
    val statusContainer = when {
        unavailable -> AlertAmberContainer
        call.phase == CallPhase.ACTIVE -> MaterialTheme.colorScheme.primaryContainer
        else -> MaterialTheme.colorScheme.secondaryContainer
    }

    AlertDialog(
        onDismissRequest = if (call.phase == CallPhase.INCOMING_RINGING) onDecline else onHangUp,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Surface(shape = CircleShape, color = statusContainer) {
                    Box(
                        modifier = Modifier.size(44.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(statusIcon, contentDescription = null, tint = statusTint)
                    }
                }
                Column {
                    Text(title, style = MaterialTheme.typography.titleLarge)
                    Text(call.peerName, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = statusContainer
                ) {
                    Text(
                        text = call.statusNote.ifBlank { call.phase.name.replace('_', ' ').lowercase() },
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                if (call.phase == CallPhase.ACTIVE) {
                    Text("${call.transportMode.label} · ${call.txPackets} sent · ${call.rxPackets} received")
                }
            }
        },
        confirmButton = {
            when (call.phase) {
                CallPhase.INCOMING_RINGING -> TextButton(onClick = onAnswer) { Text("Answer") }
                CallPhase.OUTGOING_RINGING, CallPhase.CONNECTING_AUDIO, CallPhase.ACTIVE -> TextButton(onClick = onHangUp) { Text("End call") }
                CallPhase.ENDED -> TextButton(onClick = onHangUp) { Text("Close") }
            }
        },
        dismissButton = {
            when {
                call.phase == CallPhase.INCOMING_RINGING -> TextButton(onClick = onDecline) { Text("Decline") }
                call.phase == CallPhase.ACTIVE -> Row {
                    TextButton(onClick = onToggleMute) { Text(if (call.isMuted) "Unmute" else "Mute") }
                    TextButton(onClick = onToggleSpeaker) { Text(if (call.isSpeakerphoneOn) "Earpiece" else "Speaker") }
                }
                call.phase == CallPhase.ENDED -> Unit
                else -> TextButton(onClick = onHangUp) { Text("Cancel") }
            }
        }
    )
}

@Composable
private fun MeshStatusPill(
    meshState: MeshSessionState,
    isBluetoothEnabled: Boolean,
    onClick: () -> Unit
) {
    val (label, dotColor, bgColor) = when {
        !isBluetoothEnabled || meshState is MeshSessionState.BluetoothDisabled ->
            Triple("BT Off", AlertAmber, AlertAmberContainer)
        meshState is MeshSessionState.Running ->
            Triple("Mesh · ${meshState.readyPeers.size}", LiveGreen, MaterialTheme.colorScheme.primaryContainer)
        meshState is MeshSessionState.Starting ->
            Triple("Starting", AlertAmber, AlertAmberContainer)
        else ->
            Triple("Mesh Off", MaterialTheme.colorScheme.onSurfaceVariant, MaterialTheme.colorScheme.surfaceVariant)
    }

    Surface(
        shape = RoundedCornerShape(50),
        color = bgColor,
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(dotColor)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                maxLines = 1
            )
        }
    }
}
