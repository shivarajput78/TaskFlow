package com.example.feature.notifications

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.core.common.AppResult
import com.example.core.database.NotificationEntity
import com.example.core.network.NotificationPrefDto
import com.example.data.NotificationRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class NotificationsUiState(
    val isLoading: Boolean = false,
    val error: String? = null,
    val prefs: NotificationPrefDto = NotificationPrefDto(),
    val savedBanner: String? = null,
)

class NotificationsViewModel(
    private val repository: NotificationRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(NotificationsUiState())
    val uiState: StateFlow<NotificationsUiState> = _uiState.asStateFlow()

    val notifications: StateFlow<List<NotificationEntity>> = repository.observeNotifications()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun refresh() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, error = null) }
            when (val res = repository.refreshNotifications()) {
                is AppResult.Success -> _uiState.update { it.copy(isLoading = false) }
                is AppResult.Error -> _uiState.update { it.copy(isLoading = false, error = res.message) }
            }
        }
    }

    fun markRead(id: String) {
        viewModelScope.launch { repository.markRead(id) }
    }

    fun markAllRead() {
        viewModelScope.launch { repository.markAllRead() }
    }

    fun loadPreferences() {
        viewModelScope.launch {
            when (val res = repository.getPreferences()) {
                is AppResult.Success -> _uiState.update { it.copy(prefs = res.data) }
                is AppResult.Error -> _uiState.update { it.copy(error = res.message) }
            }
        }
    }

    fun updatePreference(patch: Map<String, Boolean>) {
        viewModelScope.launch {
            when (val res = repository.updatePreferences(patch)) {
                is AppResult.Success -> _uiState.update { it.copy(prefs = res.data, savedBanner = "Preferences updated") }
                is AppResult.Error -> _uiState.update { it.copy(error = res.message) }
            }
        }
    }

    companion object {
        fun factory(repository: NotificationRepository) = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T = NotificationsViewModel(repository) as T
        }
    }
}
