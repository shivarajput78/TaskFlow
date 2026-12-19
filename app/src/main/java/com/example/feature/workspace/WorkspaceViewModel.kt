package com.example.feature.workspace

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.core.common.AppResult
import com.example.core.common.Validators
import com.example.core.database.WorkspaceEntity
import com.example.core.network.InvitationDto
import com.example.core.network.WorkspaceMemberDto
import com.example.core.security.SecureTokenStore
import com.example.data.WorkspaceRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class WorkspaceUiState(
    val isLoading: Boolean = false,
    val error: String? = null,
    val infoMessage: String? = null,
    val members: List<WorkspaceMemberDto> = emptyList(),
    val invitations: List<InvitationDto> = emptyList(),
)

class WorkspaceViewModel(
    private val workspaceRepository: WorkspaceRepository,
    private val tokenStore: SecureTokenStore,
) : ViewModel() {

    private val _uiState = MutableStateFlow(WorkspaceUiState())
    val uiState: StateFlow<WorkspaceUiState> = _uiState.asStateFlow()

    val workspaces: StateFlow<List<WorkspaceEntity>> = workspaceRepository.observeWorkspaces()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val activeWorkspaceId: StateFlow<String?> = tokenStore.activeWorkspaceId

    fun refreshWorkspacesAndInvitations() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, error = null) }
            workspaceRepository.refreshWorkspaces()
            val invRes = workspaceRepository.listMyInvitations()
            _uiState.update {
                it.copy(
                    isLoading = false,
                    invitations = (invRes as? AppResult.Success)?.data ?: it.invitations,
                    error = (invRes as? AppResult.Error)?.message,
                )
            }
        }
    }

    fun selectWorkspace(workspaceId: String) {
        tokenStore.setActiveWorkspaceId(workspaceId)
    }

    fun createWorkspace(name: String, description: String?, onCreated: () -> Unit) {
        if (name.trim().length < 2) {
            _uiState.update { it.copy(error = "Workspace name must be at least 2 characters") }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, error = null) }
            when (val res = workspaceRepository.createWorkspace(name, description)) {
                is AppResult.Success -> {
                    _uiState.update { it.copy(isLoading = false, infoMessage = "Workspace created") }
                    onCreated()
                }
                is AppResult.Error -> _uiState.update { it.copy(isLoading = false, error = res.message) }
            }
        }
    }

    fun loadMembers(workspaceId: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, error = null) }
            when (val res = workspaceRepository.listMembers(workspaceId)) {
                is AppResult.Success -> _uiState.update { it.copy(isLoading = false, members = res.data) }
                is AppResult.Error -> _uiState.update { it.copy(isLoading = false, error = res.message) }
            }
        }
    }

    fun inviteMember(workspaceId: String, email: String, role: String, onDone: () -> Unit) {
        if (!Validators.isValidEmail(email)) {
            _uiState.update { it.copy(error = "Enter a valid email address") }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, error = null) }
            when (val res = workspaceRepository.inviteMember(workspaceId, email, role)) {
                is AppResult.Success -> {
                    _uiState.update { it.copy(isLoading = false, infoMessage = "Invitation sent to $email") }
                    onDone()
                }
                is AppResult.Error -> _uiState.update { it.copy(isLoading = false, error = res.message) }
            }
        }
    }

    fun updateMemberRole(workspaceId: String, userId: String, role: String) {
        viewModelScope.launch {
            when (val res = workspaceRepository.updateMemberRole(workspaceId, userId, role)) {
                is AppResult.Success -> loadMembers(workspaceId)
                is AppResult.Error -> _uiState.update { it.copy(error = res.message) }
            }
        }
    }

    fun removeMember(workspaceId: String, userId: String) {
        viewModelScope.launch {
            when (val res = workspaceRepository.removeMember(workspaceId, userId)) {
                is AppResult.Success -> loadMembers(workspaceId)
                is AppResult.Error -> _uiState.update { it.copy(error = res.message) }
            }
        }
    }

    fun respondInvitation(token: String, accept: Boolean) {
        viewModelScope.launch {
            when (val res = workspaceRepository.respondInvitation(token, accept)) {
                is AppResult.Success -> refreshWorkspacesAndInvitations()
                is AppResult.Error -> _uiState.update { it.copy(error = res.message) }
            }
        }
    }

    fun updateWorkspace(workspaceId: String, name: String, description: String?) {
        if (name.trim().length < 2) {
            _uiState.update { it.copy(error = "Name must be at least 2 characters") }
            return
        }
        viewModelScope.launch {
            when (val res = workspaceRepository.updateWorkspace(workspaceId, name, description)) {
                is AppResult.Success -> {
                    workspaceRepository.refreshWorkspaces()
                    _uiState.update { it.copy(infoMessage = "Workspace settings saved") }
                }
                is AppResult.Error -> _uiState.update { it.copy(error = res.message) }
            }
        }
    }

    fun leaveWorkspace(workspaceId: String, onDone: () -> Unit) {
        viewModelScope.launch {
            when (val res = workspaceRepository.leaveWorkspace(workspaceId)) {
                is AppResult.Success -> {
                    workspaceRepository.refreshWorkspaces()
                    onDone()
                }
                is AppResult.Error -> _uiState.update { it.copy(error = res.message) }
            }
        }
    }

    companion object {
        fun factory(workspaceRepository: WorkspaceRepository, tokenStore: SecureTokenStore) =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T =
                    WorkspaceViewModel(workspaceRepository, tokenStore) as T
            }
    }
}
