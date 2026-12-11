package com.jss.bitchat

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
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
import androidx.compose.material.icons.outlined.Campaign
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.FolderShared
import androidx.compose.material.icons.outlined.Hub
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jss.bitchat.core.domain.service.MeshSessionState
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
import dagger.hilt.android.AndroidEntryPoint

enum class BitChatTab(
    val label: String,
    val icon: ImageVector
) {
    CHATS("Chats", Icons.AutoMirrored.Outlined.Chat),
    BROADCASTS("Broadcasts", Icons.Outlined.Campaign),
    NOTES("Notes", Icons.Outlined.Description),
    FILES("Files", Icons.Outlined.FolderShared),
    MESH("Mesh", Icons.Outlined.Bluetooth)
}

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            JSSBitChatTheme {
                JSSBitChatApp()
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun JSSBitChatApp(
    shellViewModel: AppShellViewModel = hiltViewModel()
) {
    val shellState by shellViewModel.uiState.collectAsStateWithLifecycle()
    var activeTab by rememberSaveable { mutableStateOf(BitChatTab.CHATS) }
    var pendingDirectChatId by rememberSaveable { mutableStateOf<String?>(null) }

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
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(MeshBrandGradient),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Hub,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            Column {
                                Text(
                                    text = "JSS BitChat",
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "JSSATE Offline BLE Mesh",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    },
                    actions = {
                        MeshStatusPill(
                            meshState = shellState.meshState,
                            isBluetoothEnabled = shellState.isBluetoothEnabled,
                            onClick = { activeTab = BitChatTab.MESH }
                        )
                        Spacer(modifier = Modifier.width(12.dp))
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
                            label = { Text(tab.label, maxLines = 1) }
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
        }
    }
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
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(dotColor)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold
            )
        }
    }
}
