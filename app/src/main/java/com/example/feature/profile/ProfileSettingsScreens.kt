package com.example.feature.profile

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.example.core.common.AppResult
import com.example.core.common.Validators
import com.example.core.designsystem.*
import com.example.core.network.SessionDto
import com.example.core.network.UserDto
import com.example.core.security.SecureTokenStore
import com.example.data.AuthRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ProfileUiState(
    val isLoading: Boolean = false,
    val user: UserDto? = null,
    val sessions: List<SessionDto> = emptyList(),
    val error: String? = null,
    val infoMessage: String? = null,
)

class ProfileViewModel(
    private val authRepository: AuthRepository,
    private val tokenStore: SecureTokenStore,
) : ViewModel() {

    private val _uiState = MutableStateFlow(ProfileUiState())
    val uiState: StateFlow<ProfileUiState> = _uiState.asStateFlow()

    val darkThemeOverride: StateFlow<Boolean?> = tokenStore.darkThemeOverride
    val serverBaseUrl: StateFlow<String> = tokenStore.serverBaseUrl

    fun loadProfile() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, error = null) }
            val me = authRepository.getMe()
            val sessions = authRepository.listSessions()
            _uiState.update {
                it.copy(
                    isLoading = false,
                    user = (me as? AppResult.Success)?.data?.user ?: it.user,
                    sessions = (sessions as? AppResult.Success)?.data ?: it.sessions,
                    error = (me as? AppResult.Error)?.message,
                )
            }
        }
    }

    fun updateProfile(fullName: String, jobTitle: String) {
        if (fullName.trim().length < 2) {
            _uiState.update { it.copy(error = "Full name must be at least 2 characters") }
            return
        }
        viewModelScope.launch {
            when (val res = authRepository.updateMe(fullName, jobTitle.ifBlank { null })) {
                is AppResult.Success -> _uiState.update { it.copy(user = res.data, infoMessage = "Profile updated") }
                is AppResult.Error -> _uiState.update { it.copy(error = res.message) }
            }
        }
    }

    fun changePassword(currentPassword: String, newPassword: String) {
        val err = Validators.validatePassword(newPassword)
        if (err != null) {
            _uiState.update { it.copy(error = err) }
            return
        }
        viewModelScope.launch {
            when (val res = authRepository.changePassword(currentPassword, newPassword)) {
                is AppResult.Success -> _uiState.update { it.copy(infoMessage = "Password changed") }
                is AppResult.Error -> _uiState.update { it.copy(error = res.message) }
            }
        }
    }

    fun revokeSession(sessionId: String) {
        viewModelScope.launch {
            authRepository.revokeSession(sessionId)
            loadProfile()
        }
    }

    fun setTheme(dark: Boolean?) {
        tokenStore.setDarkThemeOverride(dark)
    }

    fun useLocalMode() {
        tokenStore.setServerBaseUrl(SecureTokenStore.LOCAL_SERVER_URL)
        _uiState.update { it.copy(infoMessage = "Switched to On-Device Workspace mode", error = null) }
    }

    fun setServerUrl(url: String) {
        val trimmed = url.trim()
        if (trimmed.startsWith("local://") || trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
            tokenStore.setServerBaseUrl(trimmed)
            _uiState.update { it.copy(infoMessage = "Server configuration saved", error = null) }
        } else {
            _uiState.update { it.copy(error = "URL must start with http://, https://, or local://") }
        }
    }

    fun logout(onLoggedOut: () -> Unit) {
        viewModelScope.launch {
            authRepository.logout()
            onLoggedOut()
        }
    }

    fun logoutAll(onLoggedOut: () -> Unit) {
        viewModelScope.launch {
            authRepository.logoutAll()
            onLoggedOut()
        }
    }

    fun deleteAccount(onDeleted: () -> Unit) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, error = null) }
            when (val res = authRepository.deleteAccount()) {
                is AppResult.Success -> {
                    _uiState.update { it.copy(isLoading = false) }
                    onDeleted()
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
                    ProfileViewModel(authRepository, tokenStore) as T
            }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MoreHubScreen(
    activeWorkspaceId: String?,
    onOpenWorkspaces: () -> Unit,
    onOpenMembers: (String) -> Unit,
    onOpenWorkspaceSettings: (String) -> Unit,
    onOpenNotifications: () -> Unit,
    onOpenNotificationPrefs: () -> Unit,
    onOpenProfile: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    Scaffold(topBar = { TopAppBar(title = { Text("Workspace & Account") }) }) { padding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()),
        ) {
            ListItem(
                headlineContent = { Text("Switch / Create Workspace") },
                leadingContent = { Icon(Icons.Rounded.Workspaces, contentDescription = null) },
                trailingContent = { Icon(Icons.Rounded.ChevronRight, contentDescription = null) },
                modifier = Modifier.clickable(onClick = onOpenWorkspaces).testTag("more_workspaces_item"),
            )
            if (activeWorkspaceId != null) {
                ListItem(
                    headlineContent = { Text("Workspace Members & Invites") },
                    leadingContent = { Icon(Icons.Rounded.Group, contentDescription = null) },
                    trailingContent = { Icon(Icons.Rounded.ChevronRight, contentDescription = null) },
                    modifier = Modifier.clickable { onOpenMembers(activeWorkspaceId) },
                )
                ListItem(
                    headlineContent = { Text("Workspace Settings") },
                    leadingContent = { Icon(Icons.Rounded.AdminPanelSettings, contentDescription = null) },
                    trailingContent = { Icon(Icons.Rounded.ChevronRight, contentDescription = null) },
                    modifier = Modifier.clickable { onOpenWorkspaceSettings(activeWorkspaceId) },
                )
            }
            HorizontalDivider()
            ListItem(
                headlineContent = { Text("Notifications Inbox") },
                leadingContent = { Icon(Icons.Rounded.Notifications, contentDescription = null) },
                trailingContent = { Icon(Icons.Rounded.ChevronRight, contentDescription = null) },
                modifier = Modifier.clickable(onClick = onOpenNotifications),
            )
            ListItem(
                headlineContent = { Text("Notification Preferences") },
                leadingContent = { Icon(Icons.Rounded.Tune, contentDescription = null) },
                trailingContent = { Icon(Icons.Rounded.ChevronRight, contentDescription = null) },
                modifier = Modifier.clickable(onClick = onOpenNotificationPrefs),
            )
            HorizontalDivider()
            ListItem(
                headlineContent = { Text("Profile & Active Sessions") },
                leadingContent = { Icon(Icons.Rounded.AccountCircle, contentDescription = null) },
                trailingContent = { Icon(Icons.Rounded.ChevronRight, contentDescription = null) },
                modifier = Modifier.clickable(onClick = onOpenProfile),
            )
            ListItem(
                headlineContent = { Text("App Settings & Server URL") },
                leadingContent = { Icon(Icons.Rounded.Settings, contentDescription = null) },
                trailingContent = { Icon(Icons.Rounded.ChevronRight, contentDescription = null) },
                modifier = Modifier.clickable(onClick = onOpenSettings),
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProfileScreen(
    viewModel: ProfileViewModel,
    onBack: () -> Unit,
    onLoggedOut: () -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var fullName by remember(state.user?.id) { mutableStateOf(state.user?.fullName.orEmpty()) }
    var jobTitle by remember(state.user?.id) { mutableStateOf(state.user?.jobTitle.orEmpty()) }
    var currentPw by remember { mutableStateOf("") }
    var newPw by remember { mutableStateOf("") }
    var showDeleteAccountConfirm by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        viewModel.loadProfile()
    }

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopAppBar(
                title = { Text("Profile & Security") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            state.infoMessage?.let {
                Surface(color = MaterialTheme.colorScheme.tertiaryContainer, shape = MaterialTheme.shapes.small) {
                    Text(it, modifier = Modifier.padding(12.dp))
                }
            }
            state.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }

            Text("Profile Information", style = MaterialTheme.typography.titleMedium)
            TaskFlowTextField(value = fullName, onValueChange = { fullName = it }, label = "Full Name")
            TaskFlowTextField(value = jobTitle, onValueChange = { jobTitle = it }, label = "Job Title")
            TaskFlowPrimaryButton(
                text = "Save Profile",
                onClick = { viewModel.updateProfile(fullName, jobTitle) },
                modifier = Modifier.fillMaxWidth(),
            )

            HorizontalDivider()
            Text("Change Password", style = MaterialTheme.typography.titleMedium)
            TaskFlowTextField(
                value = currentPw,
                onValueChange = { currentPw = it },
                label = "Current Password",
                visualTransformation = PasswordVisualTransformation(),
            )
            TaskFlowTextField(
                value = newPw,
                onValueChange = { newPw = it },
                label = "New Password",
                visualTransformation = PasswordVisualTransformation(),
            )
            OutlinedButton(
                onClick = { viewModel.changePassword(currentPw, newPw) },
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            ) { Text("Update Password") }

            HorizontalDivider()
            Text("Active Sessions (${state.sessions.size})", style = MaterialTheme.typography.titleMedium)
            state.sessions.forEach { sess ->
                ListItem(
                    headlineContent = { Text(sess.deviceName) },
                    supportingContent = { Text("${sess.ipAddress ?: "Unknown IP"} • ${sess.createdAt.take(10)}") },
                    trailingContent = {
                        IconButton(onClick = { viewModel.revokeSession(sess.id) }) {
                            Icon(Icons.Rounded.DeleteOutline, contentDescription = "Revoke session")
                        }
                    },
                )
            }

            OutlinedButton(
                onClick = { viewModel.logoutAll(onLoggedOut) },
                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            ) {
                Text("Log Out From All Devices")
            }

            OutlinedButton(
                onClick = { showDeleteAccountConfirm = true },
                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("delete_account_button"),
            ) {
                Text("Delete Account")
            }
        }
    }

    if (showDeleteAccountConfirm) {
        ConfirmDestructiveDialog(
            title = "Delete Account",
            message = "This permanently deletes your TaskFlow account and revokes all sessions. Owned workspaces with other members require transferring ownership first.",
            confirmLabel = "Delete Account",
            onConfirm = {
                showDeleteAccountConfirm = false
                viewModel.deleteAccount(onLoggedOut)
            },
            onDismiss = { showDeleteAccountConfirm = false },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    viewModel: ProfileViewModel,
    onBack: () -> Unit,
    onLoggedOut: () -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val darkOverride by viewModel.darkThemeOverride.collectAsStateWithLifecycle()
    val serverUrl by viewModel.serverBaseUrl.collectAsStateWithLifecycle()
    var urlInput by remember(serverUrl) { mutableStateOf(serverUrl) }
    var showLogoutConfirm by remember { mutableStateOf(false) }

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopAppBar(
                title = { Text("Settings") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            state.infoMessage?.let {
                Surface(color = MaterialTheme.colorScheme.tertiaryContainer, shape = MaterialTheme.shapes.small) {
                    Text(it, modifier = Modifier.padding(12.dp))
                }
            }
            state.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }

            Text("Appearance", style = MaterialTheme.typography.titleMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = darkOverride == null, onClick = { viewModel.setTheme(null) }, label = { Text("System") })
                FilterChip(selected = darkOverride == false, onClick = { viewModel.setTheme(false) }, label = { Text("Light") })
                FilterChip(selected = darkOverride == true, onClick = { viewModel.setTheme(true) }, label = { Text("Dark") })
            }

            HorizontalDivider()
            Text("Backend Server Mode", style = MaterialTheme.typography.titleMedium)
            Text(
                text = if (serverUrl.startsWith("local://")) "Active: On-Device Workspace (local SQLite)" else "Active Remote: $serverUrl",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            OutlinedButton(
                onClick = { viewModel.useLocalMode() },
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            ) {
                Text("Use On-Device Workspace")
            }
            TaskFlowTextField(value = urlInput, onValueChange = { urlInput = it }, label = "API Base URL")
            OutlinedButton(
                onClick = { viewModel.setServerUrl(urlInput) },
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            ) {
                Text("Save Remote Server URL")
            }

            Spacer(Modifier.height(12.dp))
            HorizontalDivider()
            Button(
                onClick = { showLogoutConfirm = true },
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("settings_logout_button"),
            ) {
                Icon(Icons.AutoMirrored.Rounded.Logout, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Sign Out")
            }
        }
    }

    if (showLogoutConfirm) {
        ConfirmDestructiveDialog(
            title = "Sign Out",
            message = "Sign out of TaskFlow on this device?",
            confirmLabel = "Sign Out",
            onConfirm = {
                showLogoutConfirm = false
                viewModel.logout(onLoggedOut)
            },
            onDismiss = { showLogoutConfirm = false },
        )
    }
}
