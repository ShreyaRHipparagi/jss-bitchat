package com.jss.bitchat.feature.notes

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.jss.bitchat.core.domain.model.CampusSharedNote
import com.jss.bitchat.core.domain.repository.CampusMeshRepository
import com.jss.bitchat.core.domain.service.MeshSessionState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class NotesUiState(
    val notes: List<CampusSharedNote> = emptyList(),
    val selectedCategory: String = "All",
    val activeNote: CampusSharedNote? = null,
    val showCreateDialog: Boolean = false,
    val isMeshRunning: Boolean = false
)

@HiltViewModel
class NotesViewModel @Inject constructor(
    private val repository: CampusMeshRepository
) : ViewModel() {

    private val selectedCategory = MutableStateFlow("All")
    private val activeNote = MutableStateFlow<CampusSharedNote?>(null)
    private val showCreateDialog = MutableStateFlow(false)

    val uiState: StateFlow<NotesUiState> = combine(
        repository.sharedNotes,
        selectedCategory,
        activeNote,
        showCreateDialog,
        repository.meshState
    ) { all, category, detail, dialog, meshState ->
        val filtered = if (category == "All") all else all.filter { it.category.equals(category, ignoreCase = true) }
        NotesUiState(
            notes = filtered,
            selectedCategory = category,
            activeNote = detail,
            showCreateDialog = dialog,
            isMeshRunning = meshState is MeshSessionState.Running
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = NotesUiState()
    )

    fun selectCategory(category: String) {
        selectedCategory.value = category
    }

    fun openNote(note: CampusSharedNote?) {
        activeNote.value = note
    }

    fun openCreateDialog() {
        showCreateDialog.value = true
    }

    fun closeCreateDialog() {
        showCreateDialog.value = false
    }

    fun publishNote(category: String, title: String, description: String, content: String) {
        viewModelScope.launch {
            repository.publishSharedNote(category, title, description, content)
            showCreateDialog.value = false
        }
    }
}
