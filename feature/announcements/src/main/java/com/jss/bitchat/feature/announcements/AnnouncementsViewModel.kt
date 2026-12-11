package com.jss.bitchat.feature.announcements

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.jss.bitchat.core.domain.model.CampusAnnouncement
import com.jss.bitchat.core.domain.repository.CampusMeshRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class AnnouncementsUiState(
    val announcements: List<CampusAnnouncement> = emptyList(),
    val selectedTag: String = "All",
    val showCreateDialog: Boolean = false
)

@HiltViewModel
class AnnouncementsViewModel @Inject constructor(
    private val repository: CampusMeshRepository
) : ViewModel() {

    private val selectedTag = MutableStateFlow("All")
    private val showCreateDialog = MutableStateFlow(false)

    val uiState: StateFlow<AnnouncementsUiState> = combine(
        repository.announcements,
        selectedTag,
        showCreateDialog
    ) { all, tag, dialog ->
        val filtered = if (tag == "All") all else all.filter { it.tag.equals(tag, ignoreCase = true) }
        AnnouncementsUiState(
            announcements = filtered,
            selectedTag = tag,
            showCreateDialog = dialog
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = AnnouncementsUiState()
    )

    fun selectTag(tag: String) {
        selectedTag.value = tag
    }

    fun openCreateDialog() {
        showCreateDialog.value = true
    }

    fun closeCreateDialog() {
        showCreateDialog.value = false
    }

    fun publish(tag: String, title: String, body: String, featured: Boolean) {
        viewModelScope.launch {
            repository.publishAnnouncement(tag, title, body, featured)
            showCreateDialog.value = false
        }
    }
}
