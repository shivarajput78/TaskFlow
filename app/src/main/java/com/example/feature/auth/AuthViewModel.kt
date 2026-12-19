package com.example.feature.auth

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.core.common.AppResult
import com.example.core.common.Validators
import com.example.core.security.SecureTokenStore
import com.example.data.AuthRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class AuthUiState(
    val isLoading: Boolean = false,
    val error: String? = null,
    val infoMessage: String? = null,
    val devTokenHint: String? = null,
    val serverUrl: String = SecureTokenStore.DEFAULT_SERVER_URL,
)

class AuthViewModel(
    private val authRepository: AuthRepository,
    private val tokenStore: SecureTokenStore,
) : ViewModel() {

    private val _uiState = MutableStateFlow(AuthUiState(serverUrl = tokenStore.serverBaseUrl.value))
    val uiState: StateFlow<AuthUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            tokenStore.serverBaseUrl.collect { url ->
                _uiState.update { it.copy(serverUrl = url) }
            }
        }
    }

    fun clearMessages() {
        _uiState.update { it.copy(error = null, infoMessage = null) }
    }

    fun useLocalMode() {
        tokenStore.setServerBaseUrl(SecureTokenStore.LOCAL_SERVER_URL)
        _uiState.update {
            it.copy(
                serverUrl = SecureTokenStore.LOCAL_SERVER_URL,
                error = null,
                infoMessage = "Switched to On-Device Workspace mode",
            )
        }
    }

    fun updateServerUrl(url: String) {
        val trimmed = url.trim()
        if (trimmed.startsWith("local://") || trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
            tokenStore.setServerBaseUrl(trimmed)
            _uiState.update { it.copy(serverUrl = tokenStore.serverBaseUrl.value, error = null, infoMessage = "Server configuration saved") }
        } else {
            _uiState.update { it.copy(error = "URL must start with http://, https://, or local://") }
        }
    }

    fun login(email: String, password: String, onSuccess: () -> Unit) {
        if (!Validators.isValidEmail(email)) {
            _uiState.update { it.copy(error = "Please enter a valid email address") }
            return
        }
        if (password.isBlank()) {
            _uiState.update { it.copy(error = "Password is required") }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, error = null) }
            when (val res = authRepository.login(email, password)) {
                is AppResult.Success -> {
                    _uiState.update { it.copy(isLoading = false) }
                    onSuccess()
                }
                is AppResult.Error -> _uiState.update { it.copy(isLoading = false, error = res.message) }
            }
        }
    }

    fun register(fullName: String, email: String, password: String, jobTitle: String, onSuccess: (String?) -> Unit) {
        if (fullName.trim().length < 2) {
            _uiState.update { it.copy(error = "Full name must be at least 2 characters") }
            return
        }
        if (!Validators.isValidEmail(email)) {
            _uiState.update { it.copy(error = "Please enter a valid email address") }
            return
        }
        val pwErr = Validators.validatePassword(password)
        if (pwErr != null) {
            _uiState.update { it.copy(error = pwErr) }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, error = null) }
            when (val res = authRepository.register(fullName, email, password, jobTitle)) {
                is AppResult.Success -> {
                    _uiState.update { it.copy(isLoading = false, devTokenHint = res.data.verificationToken) }
                    onSuccess(res.data.verificationToken)
                }
                is AppResult.Error -> _uiState.update { it.copy(isLoading = false, error = res.message) }
            }
        }
    }

    fun forgotPassword(email: String) {
        if (!Validators.isValidEmail(email)) {
            _uiState.update { it.copy(error = "Please enter a valid email address") }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, error = null) }
            when (val res = authRepository.forgotPassword(email)) {
                is AppResult.Success -> {
                    val token = res.data["resetToken"]?.toString()
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            infoMessage = "If an account exists, reset instructions were sent.",
                            devTokenHint = token,
                        )
                    }
                }
                is AppResult.Error -> _uiState.update { it.copy(isLoading = false, error = res.message) }
            }
        }
    }

    fun resetPassword(token: String, newPassword: String, onSuccess: () -> Unit) {
        val pwErr = Validators.validatePassword(newPassword)
        if (token.isBlank() || pwErr != null) {
            _uiState.update { it.copy(error = pwErr ?: "Reset token is required") }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, error = null) }
            when (val res = authRepository.resetPassword(token, newPassword)) {
                is AppResult.Success -> {
                    _uiState.update { it.copy(isLoading = false, infoMessage = "Password reset successfully") }
                    onSuccess()
                }
                is AppResult.Error -> _uiState.update { it.copy(isLoading = false, error = res.message) }
            }
        }
    }

    fun verifyEmail(token: String, onSuccess: () -> Unit) {
        if (token.isBlank()) {
            _uiState.update { it.copy(error = "Verification token is required") }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, error = null) }
            when (val res = authRepository.verifyEmail(token)) {
                is AppResult.Success -> {
                    _uiState.update { it.copy(isLoading = false, infoMessage = "Email verified") }
                    onSuccess()
                }
                is AppResult.Error -> _uiState.update { it.copy(isLoading = false, error = res.message) }
            }
        }
    }

    companion object {
        fun factory(authRepository: AuthRepository, tokenStore: SecureTokenStore) =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T =
                    AuthViewModel(authRepository, tokenStore) as T
            }
    }
}
