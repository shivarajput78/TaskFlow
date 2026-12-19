package com.example.feature.task

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.core.common.AppResult
import com.example.core.network.RealtimeEvent
import com.example.core.network.SocketManager
import com.example.core.network.TaskDto
import com.example.data.TaskRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class TaskDetailUiState(
    val isLoading: Boolean = false,
    val task: TaskDto? = null,
    val error: String? = null,
    val infoMessage: String? = null,
    val downloadSignedUrl: String? = null,
)

class TaskViewModel(
    private val taskRepository: TaskRepository,
    private val socketManager: SocketManager,
) : ViewModel() {

    private val _uiState = MutableStateFlow(TaskDetailUiState())
    val uiState: StateFlow<TaskDetailUiState> = _uiState.asStateFlow()

    fun loadTask(taskId: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, error = null) }
            when (val res = taskRepository.getTaskDetail(taskId)) {
                is AppResult.Success -> _uiState.update { it.copy(isLoading = false, task = res.data) }
                is AppResult.Error -> _uiState.update { it.copy(isLoading = false, error = res.message) }
            }
        }
        viewModelScope.launch {
            socketManager.events.collect { ev ->
                if (ev is RealtimeEvent.CommentAdded && ev.taskId == taskId) {
                    loadTask(taskId)
                }
            }
        }
    }

    fun updateTask(
        taskId: String,
        version: Int,
        title: String,
        description: String?,
        status: String,
        priority: String,
        actualMinutes: Int?,
        onSaved: () -> Unit,
    ) {
        if (title.trim().isEmpty()) {
            _uiState.update { it.copy(error = "Title cannot be empty") }
            return
        }
        viewModelScope.launch {
            when (val res = taskRepository.updateTask(taskId, version, title, description, status, priority, actualMinutes)) {
                is AppResult.Success -> {
                    loadTask(taskId)
                    onSaved()
                }
                is AppResult.Error -> _uiState.update { it.copy(error = res.message) }
            }
        }
    }

    fun addSubtask(taskId: String, title: String) {
        if (title.trim().isEmpty()) return
        viewModelScope.launch {
            when (val res = taskRepository.addSubtask(taskId, title)) {
                is AppResult.Success -> loadTask(taskId)
                is AppResult.Error -> _uiState.update { it.copy(error = res.message) }
            }
        }
    }

    fun toggleSubtask(parentTaskId: String, subtask: TaskDto) {
        viewModelScope.launch {
            when (val res = taskRepository.toggleSubtaskDone(subtask)) {
                is AppResult.Success -> loadTask(parentTaskId)
                is AppResult.Error -> _uiState.update { it.copy(error = res.message) }
            }
        }
    }

    fun addComment(taskId: String, body: String) {
        if (body.trim().isEmpty()) return
        viewModelScope.launch {
            when (val res = taskRepository.addComment(taskId, body)) {
                is AppResult.Success -> loadTask(taskId)
                is AppResult.Error -> _uiState.update { it.copy(error = res.message) }
            }
        }
    }

    fun toggleReaction(taskId: String, commentId: String, emoji: String) {
        viewModelScope.launch {
            when (val res = taskRepository.toggleReaction(commentId, emoji)) {
                is AppResult.Success -> loadTask(taskId)
                is AppResult.Error -> _uiState.update { it.copy(error = res.message) }
            }
        }
    }

    fun duplicateTask(taskId: String, onDuplicated: (String) -> Unit) {
        viewModelScope.launch {
            when (val res = taskRepository.duplicateTask(taskId)) {
                is AppResult.Success -> onDuplicated(res.data.id)
                is AppResult.Error -> _uiState.update { it.copy(error = res.message) }
            }
        }
    }

    fun deleteTask(taskId: String, onDeleted: () -> Unit) {
        viewModelScope.launch {
            when (val res = taskRepository.deleteTask(taskId)) {
                is AppResult.Success -> onDeleted()
                is AppResult.Error -> _uiState.update { it.copy(error = res.message) }
            }
        }
    }

    fun uploadUriAttachment(context: Context, workspaceId: String, taskId: String, uri: Uri) {
        viewModelScope.launch {
            val resolver = context.contentResolver
            val mimeType = resolver.getType(uri) ?: "application/octet-stream"
            var fileName = "attachment"
            resolver.query(uri, null, null, null, null)?.use { cursor ->
                val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0 && cursor.moveToFirst()) fileName = cursor.getString(idx)
            }
            val bytes = resolver.openInputStream(uri)?.use { it.readBytes() }
            if (bytes == null) {
                _uiState.update { it.copy(error = "Could not read selected file") }
                return@launch
            }
            when (val res = taskRepository.uploadAttachment(workspaceId, taskId, fileName, mimeType, bytes)) {
                is AppResult.Success -> {
                    _uiState.update { it.copy(infoMessage = "Uploaded $fileName") }
                    loadTask(taskId)
                }
                is AppResult.Error -> _uiState.update { it.copy(error = res.message) }
            }
        }
    }

    fun loadDownloadUrl(attachmentId: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, error = null) }
            when (val res = taskRepository.getDownloadUrl(attachmentId)) {
                is AppResult.Success -> _uiState.update { it.copy(isLoading = false, downloadSignedUrl = res.data.url) }
                is AppResult.Error -> _uiState.update { it.copy(isLoading = false, error = res.message) }
            }
        }
    }

    companion object {
        fun factory(taskRepository: TaskRepository, socketManager: SocketManager) =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T =
                    TaskViewModel(taskRepository, socketManager) as T
            }
    }
}
