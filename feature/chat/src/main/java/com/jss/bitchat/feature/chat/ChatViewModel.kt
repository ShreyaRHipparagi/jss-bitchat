package com.jss.bitchat.feature.chat

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.jss.bitchat.core.domain.model.CampusConversation
import com.jss.bitchat.core.domain.model.CampusMessage
import com.jss.bitchat.core.domain.model.CampusPeer
import com.jss.bitchat.core.domain.repository.CampusMeshRepository
import com.jss.bitchat.core.domain.voice.VoiceCallManager
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

enum class ChatFilter(val label: String) {
    ALL("All"),
    UNREAD("Unread"),
    GROUPS("Groups"),
    DIRECT("Direct")
}

data class ChatUiState(
    val conversations: List<CampusConversation> = emptyList(),
    val peers: List<CampusPeer> = emptyList(),
    val selectedConversation: CampusConversation? = null,
    val messages: List<CampusMessage> = emptyList(),
    val filter: ChatFilter = ChatFilter.ALL,
    val searchQuery: String = "",
    val showCreateGroupDialog: Boolean = false,
    val errorBanner: String? = null
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class ChatViewModel @Inject constructor(
    private val repository: CampusMeshRepository,
    private val voiceCallManager: VoiceCallManager
) : ViewModel() {

    private val selectedConversationId = MutableStateFlow<String?>(null)
    private val filter = MutableStateFlow(ChatFilter.ALL)
    private val searchQuery = MutableStateFlow("")
    private val showCreateGroup = MutableStateFlow(false)
    private val errorBanner = MutableStateFlow<String?>(null)

    private val selectedMessages = selectedConversationId.flatMapLatest { id ->
        if (id == null) flowOf(emptyList()) else repository.observeMessages(id)
    }

    val uiState: StateFlow<ChatUiState> = combine(
        repository.conversations,
        repository.peers,
        selectedConversationId,
        selectedMessages,
        filter,
        searchQuery,
        showCreateGroup,
        errorBanner
    ) { values ->
        @Suppress("UNCHECKED_CAST")
        val allConversations = values[0] as List<CampusConversation>
        @Suppress("UNCHECKED_CAST")
        val allPeers = values[1] as List<CampusPeer>
        val selectedId = values[2] as String?
        @Suppress("UNCHECKED_CAST")
        val threadMessages = values[3] as List<CampusMessage>
        val currentFilter = values[4] as ChatFilter
        val query = values[5] as String
        val createDialog = values[6] as Boolean
        val banner = values[7] as String?

        val filtered = allConversations.filter { conv ->
            val matchesFilter = when (currentFilter) {
                ChatFilter.ALL -> true
                ChatFilter.UNREAD -> conv.unreadCount > 0
                ChatFilter.GROUPS -> conv.isGroup
                ChatFilter.DIRECT -> !conv.isGroup
            }
            val matchesQuery = query.isBlank() ||
                conv.title.contains(query, ignoreCase = true) ||
                conv.lastMessagePreview.contains(query, ignoreCase = true)
            matchesFilter && matchesQuery
        }

        ChatUiState(
            conversations = filtered,
            peers = allPeers,
            selectedConversation = allConversations.firstOrNull { it.id == selectedId },
            messages = threadMessages,
            filter = currentFilter,
            searchQuery = query,
            showCreateGroupDialog = createDialog,
            errorBanner = banner
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = ChatUiState()
    )

    fun selectConversation(conversationId: String?) {
        selectedConversationId.value = conversationId
        repository.setActiveConversation(conversationId)
    }

    fun onLeaveScreen() {
        repository.setActiveConversation(null)
    }

    fun setFilter(newFilter: ChatFilter) {
        filter.value = newFilter
    }

    fun setSearchQuery(query: String) {
        searchQuery.value = query
    }

    fun openCreateGroupDialog() {
        showCreateGroup.value = true
    }

    fun closeCreateGroupDialog() {
        showCreateGroup.value = false
    }

    fun createGroup(title: String, subtitle: String) {
        viewModelScope.launch {
            val id = repository.createGroupConversation(title, subtitle)
            showCreateGroup.value = false
            selectConversation(id)
        }
    }

    fun startDirectWithPeer(peer: CampusPeer) {
        viewModelScope.launch {
            val id = repository.startDirectConversation(peer)
            selectConversation(id)
        }
    }

    fun startCall(peer: CampusPeer) {
        viewModelScope.launch { voiceCallManager.startCall(peer) }
    }

    fun dismissError() {
        errorBanner.value = null
    }

    fun sendMessage(body: String) {
        val id = selectedConversationId.value ?: return
        viewModelScope.launch {
            repository.sendMessage(id, body).onFailure { err ->
                errorBanner.value = err.message ?: "Could not send message"
            }
        }
    }
}
