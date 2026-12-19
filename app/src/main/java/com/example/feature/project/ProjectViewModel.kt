package com.example.feature.project

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.core.common.AppResult
import com.example.core.database.ProjectEntity
import com.example.core.database.TaskEntity
import com.example.core.network.ActivityDto
import com.example.core.network.RealtimeEvent
import com.example.core.network.SocketManager
import com.example.core.security.SecureTokenStore
import com.example.data.ProjectRepository
import com.example.data.TaskRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

data class ProjectListUiState(
    val isLoading: Boolean = false,
    val error: String? = null,
    val searchQuery: String = "",
    val statusFilter: String = "ALL",
)

data class ProjectDetailUiState(
    val isLoading: Boolean = false,
    val error: String? = null,
    val infoMessage: String? = null,
    val activity: List<ActivityDto> = emptyList(),
    val taskSearch: String = "",
    val priorityFilter: String = "ALL",
)

@OptIn(ExperimentalCoroutinesApi::class)
class ProjectViewModel(
    private val projectRepository: ProjectRepository,
    private val taskRepository: TaskRepository,
    private val tokenStore: SecureTokenStore,
    private val socketManager: SocketManager,
) : ViewModel() {

    private val _listState = MutableStateFlow(ProjectListUiState())
    val listState: StateFlow<ProjectListUiState> = _listState.asStateFlow()

    private val _detailState = MutableStateFlow(ProjectDetailUiState())
    val detailState: StateFlow<ProjectDetailUiState> = _detailState.asStateFlow()

    val projects: StateFlow<List<ProjectEntity>> = tokenStore.activeWorkspaceId
        .flatMapLatest { wsId ->
            if (wsId == null) flowOf(emptyList()) else projectRepository.observeProjects(wsId)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun refreshProjects() {
        val wsId = tokenStore.activeWorkspaceId.value ?: return
        viewModelScope.launch {
            _listState.update { it.copy(isLoading = true, error = null) }
            when (val res = projectRepository.refreshProjects(wsId)) {
                is AppResult.Success -> _listState.update { it.copy(isLoading = false) }
                is AppResult.Error -> _listState.update { it.copy(isLoading = false, error = res.message) }
            }
        }
    }

    fun updateListFilter(search: String? = null, status: String? = null) {
        _listState.update {
            it.copy(
                searchQuery = search ?: it.searchQuery,
                statusFilter = status ?: it.statusFilter,
            )
        }
    }

    fun createProject(name: String, description: String?, colorHex: String, priority: String, onCreated: () -> Unit) {
        val wsId = tokenStore.activeWorkspaceId.value ?: return
        if (name.trim().length < 2) {
            _listState.update { it.copy(error = "Project name must be at least 2 characters") }
            return
        }
        viewModelScope.launch {
            _listState.update { it.copy(isLoading = true, error = null) }
            when (val res = projectRepository.createProject(wsId, name, description, colorHex, priority)) {
                is AppResult.Success -> {
                    _listState.update { it.copy(isLoading = false) }
                    onCreated()
                }
                is AppResult.Error -> _listState.update { it.copy(isLoading = false, error = res.message) }
            }
        }
    }

    fun observeProject(projectId: String): Flow<ProjectEntity?> = projectRepository.observeProject(projectId)
    fun observeProjectTasks(projectId: String): Flow<List<TaskEntity>> = taskRepository.observeProjectTasks(projectId)

    fun loadProjectDetail(projectId: String) {
        socketManager.joinProject(projectId)
        viewModelScope.launch {
            _detailState.update { it.copy(isLoading = true, error = null) }
            projectRepository.getProjectDetail(projectId)
            val tasksRes = taskRepository.refreshProjectTasks(projectId)
            val actRes = projectRepository.getProjectActivity(projectId)
            _detailState.update {
                it.copy(
                    isLoading = false,
                    activity = (actRes as? AppResult.Success)?.data ?: it.activity,
                    error = (tasksRes as? AppResult.Error)?.message,
                )
            }
        }
        viewModelScope.launch {
            socketManager.events.collect { ev ->
                if (ev is RealtimeEvent.TaskUpdated && ev.projectId == projectId) {
                    taskRepository.refreshProjectTasks(projectId)
                }
            }
        }
    }

    fun updateTaskFilter(search: String? = null, priority: String? = null) {
        _detailState.update {
            it.copy(
                taskSearch = search ?: it.taskSearch,
                priorityFilter = priority ?: it.priorityFilter,
            )
        }
    }

    fun createTask(
        projectId: String,
        title: String,
        description: String?,
        status: String,
        priority: String,
        dueDateIso: String?,
        estimatedMinutes: Int?,
        onCreated: () -> Unit,
    ) {
        if (title.trim().isEmpty()) {
            _detailState.update { it.copy(error = "Task title is required") }
            return
        }
        viewModelScope.launch {
            val myId = tokenStore.getUserId()
            val assignees = if (myId != null) listOf(myId) else emptyList()
            when (
                val res = taskRepository.createTask(
                    projectId = projectId,
                    title = title,
                    description = description,
                    status = status,
                    priority = priority,
                    dueDateIso = dueDateIso,
                    estimatedMinutes = estimatedMinutes,
                    assigneeIds = assignees,
                )
            ) {
                is AppResult.Success -> {
                    _detailState.update { it.copy(infoMessage = "Task created") }
                    onCreated()
                }
                is AppResult.Error -> _detailState.update { it.copy(error = res.message) }
            }
        }
    }

    fun moveTaskColumn(task: TaskEntity, newStatus: String) {
        viewModelScope.launch {
            when (val res = taskRepository.moveTaskStatus(task, newStatus)) {
                is AppResult.Success -> _detailState.update { it.copy(error = null) }
                is AppResult.Error -> _detailState.update { it.copy(error = res.message) }
            }
        }
    }

    fun deleteProject(projectId: String, onDeleted: () -> Unit) {
        viewModelScope.launch {
            when (val res = projectRepository.deleteProject(projectId)) {
                is AppResult.Success -> onDeleted()
                is AppResult.Error -> _detailState.update { it.copy(error = res.message) }
            }
        }
    }

    companion object {
        fun factory(
            projectRepository: ProjectRepository,
            taskRepository: TaskRepository,
            tokenStore: SecureTokenStore,
            socketManager: SocketManager,
        ) = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T =
                ProjectViewModel(projectRepository, taskRepository, tokenStore, socketManager) as T
        }
    }
}
