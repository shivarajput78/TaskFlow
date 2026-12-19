package com.example.feature.auth

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.designsystem.*
import com.example.core.security.SecureTokenStore
import kotlinx.coroutines.delay

@Composable
fun SplashScreen(
    isAuthenticated: Boolean,
    onboardingDone: Boolean,
    onNavigateDashboard: () -> Unit,
    onNavigateOnboarding: () -> Unit,
    onNavigateLogin: () -> Unit,
) {
    LaunchedEffect(Unit) {
        delay(550)
        when {
            isAuthenticated -> onNavigateDashboard()
            !onboardingDone -> onNavigateOnboarding()
            else -> onNavigateLogin()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.linearGradient(
                    listOf(
                        MaterialTheme.colorScheme.primaryContainer,
                        MaterialTheme.colorScheme.background,
                    ),
                ),
            ),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(84.dp),
                shadowElevation = 6.dp,
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        Icons.Rounded.ViewKanban,
                        contentDescription = "TaskFlow Logo",
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(44.dp),
                    )
                }
            }
            Text("TaskFlow", style = MaterialTheme.typography.displaySmall, color = MaterialTheme.colorScheme.onBackground)
            Text(
                "Enterprise Project & Team Execution",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(12.dp))
            CircularProgressIndicator(modifier = Modifier.size(28.dp), strokeWidth = 2.5.dp)
        }
    }
}

@Composable
fun OnboardingScreen(onFinish: () -> Unit) {
    var page by remember { mutableIntStateOf(0) }
    val slides = remember {
        listOf(
            Triple(
                Icons.Rounded.Workspaces,
                "Multi-Workspace Isolation",
                "Organize departments, client teams, and product lines with role-based permissions and secure tenant boundaries.",
            ),
            Triple(
                Icons.Rounded.ViewKanban,
                "Kanban, Lists & Calendar",
                "Move tasks smoothly across columns with optimistic sync, subtasks, dependencies, and real-time updates.",
            ),
            Triple(
                Icons.Rounded.Forum,
                "Realtime Chat & Analytics",
                "Collaborate in project channels, share protected attachments, and monitor live workload & deadlines.",
            ),
        )
    }

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(24.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = onFinish, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text("Skip")
                }
            }

            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(20.dp),
            ) {
                val (icon, title, desc) = slides[page]
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.size(112.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            icon,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(56.dp),
                        )
                    }
                }
                Text(title, style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center)
                Text(
                    desc,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    slides.indices.forEach { idx ->
                        Box(
                            modifier = Modifier
                                .padding(horizontal = 4.dp)
                                .height(8.dp)
                                .width(if (idx == page) 24.dp else 8.dp)
                                .clip(CircleShape)
                                .background(
                                    if (idx == page) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.outlineVariant,
                                ),
                        )
                    }
                }
                TaskFlowPrimaryButton(
                    text = if (page < slides.lastIndex) "Continue" else "Get Started",
                    onClick = {
                        if (page < slides.lastIndex) page++ else onFinish()
                    },
                    modifier = Modifier.fillMaxWidth(),
                    testTag = "onboarding_next_button",
                )
            }
        }
    }
}

@Composable
fun LoginScreen(
    viewModel: AuthViewModel,
    onNavigateRegister: () -> Unit,
    onNavigateForgotPassword: () -> Unit,
    onLoginSuccess: () -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }
    var showServerDialog by remember { mutableStateOf(false) }

    Scaffold(contentWindowInsets = WindowInsets.safeDrawing) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 480.dp)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(40.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(Icons.Rounded.ViewKanban, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimary)
                            }
                        }
                        Text("TaskFlow", style = MaterialTheme.typography.headlineSmall)
                    }
                    IconButton(onClick = { showServerDialog = true }) {
                        Icon(Icons.Rounded.Dns, contentDescription = "Configure Server URL")
                    }
                }

                Spacer(Modifier.height(4.dp))
                Text("Sign in to your workspace", style = MaterialTheme.typography.headlineMedium)
                Text(
                    "Manage projects, Kanban boards, and team chat in real time.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                state.error?.let {
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        shape = MaterialTheme.shapes.small,
                    ) {
                        Text(
                            it,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(12.dp),
                        )
                    }
                }

                TaskFlowTextField(
                    value = email,
                    onValueChange = { email = it; viewModel.clearMessages() },
                    label = "Work Email",
                    leadingIcon = Icons.Rounded.Email,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Next),
                    testTag = "login_email_input",
                )

                TaskFlowTextField(
                    value = password,
                    onValueChange = { password = it; viewModel.clearMessages() },
                    label = "Password",
                    leadingIcon = Icons.Rounded.Lock,
                    visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { showPassword = !showPassword }) {
                            Icon(
                                if (showPassword) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                contentDescription = "Toggle password visibility",
                            )
                        }
                    },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                    testTag = "login_password_input",
                )

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onNavigateForgotPassword, modifier = Modifier.heightIn(min = 48.dp)) {
                        Text("Forgot password?")
                    }
                }

                TaskFlowPrimaryButton(
                    text = "Sign In",
                    loading = state.isLoading,
                    onClick = { viewModel.login(email, password, onLoginSuccess) },
                    modifier = Modifier.fillMaxWidth(),
                    testTag = "login_submit_button",
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("New to TaskFlow?", style = MaterialTheme.typography.bodyMedium)
                    TextButton(
                        onClick = onNavigateRegister,
                        modifier = Modifier.heightIn(min = 48.dp).testTag("go_to_register_button"),
                    ) {
                        Text("Create account")
                    }
                }

                val modeLabel = if (state.serverUrl.startsWith("local://")) {
                    "Mode: On-Device Workspace (tap server icon to switch)"
                } else {
                    "API: ${state.serverUrl}"
                }
                Text(
                    text = modeLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.align(Alignment.CenterHorizontally),
                )
            }
        }
    }

    if (showServerDialog) {
        ServerConfigDialog(
            currentUrl = state.serverUrl,
            onUseLocal = {
                viewModel.useLocalMode()
                showServerDialog = false
            },
            onSaveRemote = { url ->
                viewModel.updateServerUrl(url)
                showServerDialog = false
            },
            onDismiss = { showServerDialog = false },
        )
    }
}

@Composable
private fun ServerConfigDialog(
    currentUrl: String,
    onUseLocal: () -> Unit,
    onSaveRemote: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var urlInput by remember(currentUrl) {
        mutableStateOf(
            if (currentUrl.startsWith("local://")) SecureTokenStore.DEFAULT_SERVER_URL else currentUrl,
        )
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Server & Workspace Mode") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    "Use On-Device Workspace when running standalone on this device, or connect to your deployed TaskFlow server.",
                    style = MaterialTheme.typography.bodySmall,
                )
                OutlinedButton(
                    onClick = onUseLocal,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                ) {
                    Icon(Icons.Rounded.PhoneAndroid, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Use On-Device Workspace")
                }
                HorizontalDivider()
                TaskFlowTextField(value = urlInput, onValueChange = { urlInput = it }, label = "Remote Server URL")
            }
        },
        confirmButton = {
            Button(onClick = { onSaveRemote(urlInput) }, modifier = Modifier.heightIn(min = 48.dp)) {
                Text("Connect Remote")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) {
                Text("Cancel")
            }
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RegisterScreen(
    viewModel: AuthViewModel,
    onBack: () -> Unit,
    onRegistered: (String?) -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var fullName by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var jobTitle by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var showServerDialog by remember { mutableStateOf(false) }

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopAppBar(
                title = { Text("Create Account") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    IconButton(onClick = { showServerDialog = true }) {
                        Icon(Icons.Rounded.Dns, contentDescription = "Configure Server Mode")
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
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            state.infoMessage?.let {
                Surface(color = MaterialTheme.colorScheme.tertiaryContainer, shape = MaterialTheme.shapes.small) {
                    Text(it, color = MaterialTheme.colorScheme.onTertiaryContainer, modifier = Modifier.padding(12.dp))
                }
            }
            state.error?.let {
                Surface(color = MaterialTheme.colorScheme.errorContainer, shape = MaterialTheme.shapes.small) {
                    Text(it, color = MaterialTheme.colorScheme.onErrorContainer, modifier = Modifier.padding(12.dp))
                }
            }
            TaskFlowTextField(
                value = fullName,
                onValueChange = { fullName = it; viewModel.clearMessages() },
                label = "Full Name",
                leadingIcon = Icons.Rounded.Person,
                testTag = "register_name_input",
            )
            TaskFlowTextField(
                value = email,
                onValueChange = { email = it; viewModel.clearMessages() },
                label = "Work Email",
                leadingIcon = Icons.Rounded.Email,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                testTag = "register_email_input",
            )
            TaskFlowTextField(
                value = jobTitle,
                onValueChange = { jobTitle = it },
                label = "Job Title (Optional)",
                leadingIcon = Icons.Rounded.Badge,
            )
            TaskFlowTextField(
                value = password,
                onValueChange = { password = it; viewModel.clearMessages() },
                label = "Password (8+ chars, uppercase & number)",
                leadingIcon = Icons.Rounded.Lock,
                visualTransformation = PasswordVisualTransformation(),
                testTag = "register_password_input",
            )
            TaskFlowPrimaryButton(
                text = "Create TaskFlow Account",
                loading = state.isLoading,
                onClick = { viewModel.register(fullName, email, password, jobTitle, onRegistered) },
                modifier = Modifier.fillMaxWidth(),
                testTag = "register_submit_button",
            )
            val modeText = if (state.serverUrl.startsWith("local://")) {
                "Mode: On-Device Workspace"
            } else {
                "Server: ${state.serverUrl} (auto-switches to On-Device if unreachable)"
            }
            Text(
                text = modeText,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.align(Alignment.CenterHorizontally),
            )
        }
    }

    if (showServerDialog) {
        ServerConfigDialog(
            currentUrl = state.serverUrl,
            onUseLocal = {
                viewModel.useLocalMode()
                showServerDialog = false
            },
            onSaveRemote = { url ->
                viewModel.updateServerUrl(url)
                showServerDialog = false
            },
            onDismiss = { showServerDialog = false },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ForgotPasswordScreen(
    viewModel: AuthViewModel,
    onBack: () -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var email by remember { mutableStateOf("") }
    var resetToken by remember { mutableStateOf("") }
    var newPassword by remember { mutableStateOf("") }

    LaunchedEffect(state.devTokenHint) {
        if (!state.devTokenHint.isNullOrBlank() && resetToken.isBlank()) {
            resetToken = state.devTokenHint!!
        }
    }

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopAppBar(
                title = { Text("Reset Password") },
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
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            state.error?.let {
                Surface(color = MaterialTheme.colorScheme.errorContainer, shape = MaterialTheme.shapes.small) {
                    Text(it, color = MaterialTheme.colorScheme.onErrorContainer, modifier = Modifier.padding(12.dp))
                }
            }
            state.infoMessage?.let {
                Surface(color = MaterialTheme.colorScheme.tertiaryContainer, shape = MaterialTheme.shapes.small) {
                    Text(it, color = MaterialTheme.colorScheme.onTertiaryContainer, modifier = Modifier.padding(12.dp))
                }
            }
            Text("1. Request a password reset token", style = MaterialTheme.typography.titleMedium)
            TaskFlowTextField(
                value = email,
                onValueChange = { email = it },
                label = "Account Email",
                leadingIcon = Icons.Rounded.Email,
            )
            OutlinedButton(
                onClick = { viewModel.forgotPassword(email) },
                enabled = !state.isLoading,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            ) {
                Text("Send Reset Instructions")
            }

            HorizontalDivider()
            Text("2. Enter token & new password", style = MaterialTheme.typography.titleMedium)
            TaskFlowTextField(value = resetToken, onValueChange = { resetToken = it }, label = "Reset Token")
            TaskFlowTextField(
                value = newPassword,
                onValueChange = { newPassword = it },
                label = "New Password",
                visualTransformation = PasswordVisualTransformation(),
            )
            TaskFlowPrimaryButton(
                text = "Update Password",
                loading = state.isLoading,
                onClick = { viewModel.resetPassword(resetToken, newPassword, onBack) },
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VerifyEmailScreen(
    prefillToken: String?,
    viewModel: AuthViewModel,
    onDone: () -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var token by remember { mutableStateOf(prefillToken.orEmpty()) }

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = { TopAppBar(title = { Text("Verify Email") }) },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(
                "Enter the verification token sent to your email address to activate full security features.",
                style = MaterialTheme.typography.bodyMedium,
            )
            state.error?.let {
                Text(it, color = MaterialTheme.colorScheme.error)
            }
            TaskFlowTextField(value = token, onValueChange = { token = it }, label = "Verification Token")
            TaskFlowPrimaryButton(
                text = "Verify Email",
                loading = state.isLoading,
                onClick = { viewModel.verifyEmail(token, onDone) },
                modifier = Modifier.fillMaxWidth(),
            )
            TextButton(onClick = onDone, modifier = Modifier.align(Alignment.CenterHorizontally).heightIn(min = 48.dp)) {
                Text("Continue to Dashboard")
            }
        }
    }
}
