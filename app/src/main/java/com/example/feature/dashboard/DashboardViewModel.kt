package com.example.feature.dashboard

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.core.common.AppResult
import com.example.core.database.TaskEntity
import com.example.core.database.WorkspaceEntity
import com.example.core.network.AnalyticsPayloadDto
import com.example.core.network.SearchResultDto
import com.example.core.security.SecureTokenStore
import com.example.data.AnalyticsRepository
import com.example.data.NotificationRepository
import com.example.data.TaskRepository
import com.example.data.WorkspaceRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

data class DashboardUiState(
    val isLoading: Boolean = false,
    val error: String? = null,
    val analytics: AnalyticsPayloadDto? = null,
    val selectedProjectFilterId: String? = null,
    val searchQuery: String = "",
    val searchResult: SearchResultDto? = null,
    val isSearching: Boolean = false,
)

@OptIn(ExperimentalCoroutinesApi::class)
class DashboardViewModel(
    private val workspaceRepository: WorkspaceRepository,
    private val analyticsRepository: AnalyticsRepository,
    private val taskRepository: TaskRepository,
    private val notificationRepository: NotificationRepository,
    private val tokenStore: SecureTokenStore,
) : ViewModel() {

    private val _uiState = MutableStateFlow(DashboardUiState())
    val uiState: StateFlow<DashboardUiState> = _uiState.asStateFlow()

    val workspaces: StateFlow<List<WorkspaceEntity>> = workspaceRepository.observeWorkspaces()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val activeWorkspaceId: StateFlow<String?> = tokenStore.activeWorkspaceId

    val unreadNotifications: StateFlow<Int> = notificationRepository.observeUnreadCount()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    val pendingSyncCount: StateFlow<Int> = taskRepository.observePendingCount()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    val workspaceTasks: StateFlow<List<TaskEntity>> = activeWorkspaceId
        .flatMapLatest { wsId ->
            if (wsId == null) flowOf(emptyList()) else taskRepository.observeWorkspaceTasks(wsId)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    init {
        refreshAll()
    }

    fun refreshAll() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, error = null) }
            workspaceRepository.refreshWorkspaces()
            notificationRepository.refreshNotifications()
            val wsId = tokenStore.activeWorkspaceId.value
            if (wsId != null) {
                taskRepository.refreshWorkspaceTasks(wsId)
                when (val res = analyticsRepository.fetchAnalytics(wsId, _uiState.value.selectedProjectFilterId)) {
                    is AppResult.Success -> _uiState.update { it.copy(isLoading = false, analytics = res.data) }
                    is AppResult.Error -> _uiState.update { it.copy(isLoading = false, error = res.message) }
                }
            } else {
                _uiState.update { it.copy(isLoading = false) }
            }
        }
    }

    fun filterByProject(projectId: String?) {
        _uiState.update { it.copy(selectedProjectFilterId = projectId) }
        refreshAll()
    }

    fun switchWorkspace(workspaceId: String) {
        tokenStore.setActiveWorkspaceId(workspaceId)
        _uiState.update { it.copy(selectedProjectFilterId = null) }
        refreshAll()
    }

    fun search(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
        val wsId = tokenStore.activeWorkspaceId.value ?: return
        if (query.isBlank()) {
            _uiState.update { it.copy(searchResult = null, isSearching = false) }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isSearching = true) }
            when (val res = analyticsRepository.searchWorkspace(wsId, query)) {
                is AppResult.Success -> _uiState.update { it.copy(isSearching = false, searchResult = res.data) }
                is AppResult.Error -> _uiState.update { it.copy(isSearching = false, error = res.message) }
            }
        }
    }

    companion object {
        fun factory(
            workspaceRepository: WorkspaceRepository,
            analyticsRepository: AnalyticsRepository,
            taskRepository: TaskRepository,
            notificationRepository: NotificationRepository,
            tokenStore: SecureTokenStore,
        ) = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T = DashboardViewModel(
                workspaceRepository,
                analyticsRepository,
                taskRepository,
                notificationRepository,
                tokenStore,
            ) as T
        }
    }
}
