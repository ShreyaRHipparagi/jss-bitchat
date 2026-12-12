package com.jss.bitchat.feature.chat

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.Call
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jss.bitchat.core.domain.model.CampusConversation
import com.jss.bitchat.core.domain.model.CampusMessage
import com.jss.bitchat.core.domain.model.CampusPeer
import com.jss.bitchat.core.domain.model.DeliveryStatus
import com.jss.bitchat.core.ui.components.CampusTagChip
import com.jss.bitchat.core.ui.components.EmptyPlaceholderCard
import com.jss.bitchat.core.ui.components.PeerAvatar
import com.jss.bitchat.core.ui.components.SectionCard
import com.jss.bitchat.core.ui.components.formatEpochTime
import com.jss.bitchat.core.ui.theme.AlertRed
import com.jss.bitchat.core.ui.theme.AlertRedContainer
import com.jss.bitchat.core.ui.theme.CampusSecondary
import com.jss.bitchat.core.ui.theme.LiveGreen
import com.jss.bitchat.core.ui.theme.avatarPaletteFor

@Composable
fun ChatScreen(
    externalConversationId: String? = null,
    onConsumedExternalId: () -> Unit = {},
    viewModel: ChatViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var pendingCallPeer by remember { mutableStateOf<CampusPeer?>(null) }
    val microphonePermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) pendingCallPeer?.let(viewModel::startCall)
        pendingCallPeer = null
    }

    LaunchedEffect(externalConversationId) {
        if (externalConversationId != null) {
            viewModel.selectConversation(externalConversationId)
            onConsumedExternalId()
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            viewModel.onLeaveScreen()
        }
    }

    if (state.showCreateGroupDialog) {
        CreateGroupDialog(
            onDismiss = viewModel::closeCreateGroupDialog,
            onCreate = viewModel::createGroup
        )
    }

    val activeConversation = state.selectedConversation
    if (activeConversation != null) {
        val callPeer = activeConversation.peerId?.let { peerId -> state.peers.firstOrNull { it.peerId == peerId } }
        ConversationThreadView(
            conversation = activeConversation,
            messages = state.messages,
            errorBanner = state.errorBanner,
            onDismissError = viewModel::dismissError,
            onBack = { viewModel.selectConversation(null) },
            onSend = viewModel::sendMessage,
            callPeer = if (activeConversation.isGroup) null else callPeer,
            onCallClick = {
                callPeer?.let { peer ->
                    if (!peer.isOnline) {
                        viewModel.startCall(peer)
                    } else if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                        viewModel.startCall(peer)
                    } else {
                        pendingCallPeer = peer
                        microphonePermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                    }
                }
            }
        )
    } else {
        ConversationListView(
            state = state,
            onSearchChange = viewModel::setSearchQuery,
            onFilterChange = viewModel::setFilter,
            onSelectConversation = { viewModel.selectConversation(it.id) },
            onStartDirect = viewModel::startDirectWithPeer,
            onOpenCreateGroup = viewModel::openCreateGroupDialog
        )
    }
}

@Composable
private fun ConversationListView(
    state: ChatUiState,
    onSearchChange: (String) -> Unit,
    onFilterChange: (ChatFilter) -> Unit,
    onSelectConversation: (CampusConversation) -> Unit,
    onStartDirect: (com.jss.bitchat.core.domain.model.CampusPeer) -> Unit,
    onOpenCreateGroup: () -> Unit
) {
    LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Your conversations", style = MaterialTheme.typography.headlineSmall)
                        Text(
                            "Direct messages and campus groups",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.primaryContainer
                    ) {
                        IconButton(onClick = onOpenCreateGroup) {
                            Icon(
                                Icons.Outlined.Groups,
                                contentDescription = "Create group channel",
                                tint = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                    }
                }
            }

            item {
                OutlinedTextField(
                    value = state.searchQuery,
                    onValueChange = onSearchChange,
                    placeholder = { Text("Search messages or campus groups") },
                    leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                    trailingIcon = {
                        if (state.searchQuery.isNotEmpty()) {
                            IconButton(onClick = { onSearchChange("") }) {
                                Icon(Icons.Outlined.Close, contentDescription = "Clear search")
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                )
            }

            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(ChatFilter.entries) { item ->
                        FilterChip(
                            selected = state.filter == item,
                            onClick = { onFilterChange(item) },
                            label = { Text(item.label) }
                        )
                    }
                }
            }

            if (state.peers.isNotEmpty()) {
                item {
                    Text(
                        text = "Quick Direct Message",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(state.peers, key = { it.peerId }) { peer ->
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { onStartDirect(peer) }
                                    .padding(6.dp)
                            ) {
                                PeerAvatar(
                                    name = peer.displayName,
                                    isOnline = peer.isOnline,
                                    size = 44.dp
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = peer.displayName.substringBefore(' '),
                                    style = MaterialTheme.typography.labelSmall,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }

            if (state.conversations.isEmpty()) {
                item {
                    EmptyPlaceholderCard(
                        title = "No conversations match",
                        subtitle = "Start a direct chat with a nearby peer or tap + to create a department group channel."
                    )
                }
            } else {
                items(state.conversations, key = { it.id }) { conv ->
                    ConversationRow(
                        conversation = conv,
                        onClick = { onSelectConversation(conv) }
                    )
                }
            }
        }
}

@Composable
private fun ConversationRow(
    conversation: CampusConversation,
    onClick: () -> Unit
) {
    val accent = when {
        conversation.unreadCount > 0 -> LiveGreen
        conversation.isGroup -> CampusSecondary
        else -> null
    }
    SectionCard(
        modifier = Modifier.clickable(onClick = onClick),
        accentColor = accent
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            PeerAvatar(
                name = conversation.title,
                isOnline = false,
                size = 44.dp
            )
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(
                            text = conversation.title,
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (conversation.isGroup) {
                            Icon(
                                imageVector = Icons.Outlined.Groups,
                                contentDescription = "Group",
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                    Text(
                        text = formatEpochTime(conversation.lastActivityEpochMs),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(modifier = Modifier.height(3.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = conversation.lastMessagePreview,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    if (conversation.unreadCount > 0) {
                        Spacer(modifier = Modifier.width(8.dp))
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primary)
                                .padding(horizontal = 7.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = conversation.unreadCount.toString(),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ConversationThreadView(
    conversation: CampusConversation,
    messages: List<CampusMessage>,
    errorBanner: String?,
    onDismissError: () -> Unit,
    onBack: () -> Unit,
    onSend: (String) -> Unit,
    callPeer: CampusPeer?,
    onCallClick: () -> Unit
) {
    var draft by remember { mutableStateOf("") }

    val listState = rememberLazyListState()
    LaunchedEffect(conversation.id, messages.size) {
        if (messages.isNotEmpty()) {
            listState.animateScrollToItem(messages.size)
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Surface(color = MaterialTheme.colorScheme.surface) {
            Column {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
                    }
                    PeerAvatar(name = conversation.title, size = 36.dp)
                    Spacer(modifier = Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(conversation.title, style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = "${conversation.subtitle} · ${conversation.relaySummary}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (callPeer != null) {
                        IconButton(onClick = onCallClick) {
                            Icon(
                                Icons.Outlined.Call,
                                contentDescription = if (callPeer.isOnline) "Call ${callPeer.displayName}" else "Call ${callPeer.displayName}; connect to Bluetooth mesh first",
                                tint = if (callPeer.isOnline) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outline)
            }
        }

        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentPadding = PaddingValues(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 88.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                Box(
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    CampusTagChip(text = conversation.relaySummary)
                }
            }

            if (messages.isEmpty()) {
                item {
                    EmptyPlaceholderCard(
                        title = "Start the conversation",
                        subtitle = "Messages sent here travel peer-to-peer over Bluetooth Low Energy and persist locally in Room."
                    )
                }
            } else {
                items(messages, key = { it.id }) { msg ->
                    MessageBubble(message = msg)
                }
            }
        }

        Surface(color = MaterialTheme.colorScheme.surface) {
            Column {
                if (errorBanner != null) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(AlertRedContainer)
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = errorBanner,
                            style = MaterialTheme.typography.labelMedium,
                            color = AlertRed,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = onDismissError) {
                            Text("OK", color = AlertRed)
                        }
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = draft,
                        onValueChange = { draft = it },
                        placeholder = { Text("Message via BLE mesh...") },
                        maxLines = 4,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1f)
                    )
                    Button(
                        onClick = {
                            if (draft.isNotBlank()) {
                                onSend(draft)
                                draft = ""
                            }
                        },
                        enabled = draft.isNotBlank(),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.AutoMirrored.Outlined.Send, contentDescription = "Send")
                    }
                }
            }
        }
    }
}

@Composable
private fun MessageBubble(message: CampusMessage) {
    val alignment = if (message.isFromMe) Alignment.End else Alignment.Start
    val bubbleColor = if (message.isFromMe) {
        MaterialTheme.colorScheme.primaryContainer
    } else {
        MaterialTheme.colorScheme.surface
    }
    val shape = if (message.isFromMe) {
        RoundedCornerShape(14.dp, 4.dp, 14.dp, 14.dp)
    } else {
        RoundedCornerShape(4.dp, 14.dp, 14.dp, 14.dp)
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = alignment
    ) {
        if (!message.isFromMe) {
            Text(
                text = message.senderName,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = avatarPaletteFor(message.senderName).content,
                modifier = Modifier.padding(start = 4.dp, bottom = 2.dp)
            )
        }
        Surface(
            shape = shape,
            color = bubbleColor,
            border = if (message.isFromMe) null else androidx.compose.foundation.BorderStroke(
                1.dp,
                MaterialTheme.colorScheme.outline
            ),
            modifier = Modifier.widthIn(max = 300.dp)
        ) {
            Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                Text(
                    text = message.body,
                    style = MaterialTheme.typography.bodyMedium
                )
                if (message.relayNote != null) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = message.relayNote!!,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(3.dp))
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = formatEpochTime(message.sentAtEpochMs),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (message.isFromMe) {
                val (statusLabel, color) = when (message.deliveryStatus) {
                    DeliveryStatus.QUEUED -> "Queued" to MaterialTheme.colorScheme.onSurfaceVariant
                    DeliveryStatus.RELAYED -> "Relayed" to MaterialTheme.colorScheme.primary
                    DeliveryStatus.DELIVERED -> "Delivered ✓✓" to LiveGreen
                    DeliveryStatus.FAILED -> "Failed" to AlertRed
                }
                Text(
                    text = statusLabel,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = color
                )
            }
        }
    }
}

@Composable
private fun CreateGroupDialog(
    onDismiss: () -> Unit,
    onCreate: (String, String) -> Unit
) {
    var title by remember { mutableStateOf("") }
    var subtitle by remember { mutableStateOf("ISE Department · Multi-hop") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Create Mesh Channel") },
        text = {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .imePadding(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Channel Name") },
                    placeholder = { Text("e.g., ISE Project Team") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = subtitle,
                    onValueChange = { subtitle = it },
                    label = { Text("Description") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onCreate(title, subtitle) },
                enabled = title.isNotBlank()
            ) {
                Text("Create")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}
