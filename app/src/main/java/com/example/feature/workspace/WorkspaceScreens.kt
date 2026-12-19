package com.example.feature.workspace

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.designsystem.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WorkspaceListScreen(
    viewModel: WorkspaceViewModel,
    onBack: () -> Unit,
    onOpenMembers: (String) -> Unit,
    onOpenSettings: (String) -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val workspaces by viewModel.workspaces.collectAsStateWithLifecycle()
    val activeWsId by viewModel.activeWorkspaceId.collectAsStateWithLifecycle()
    var showCreateDialog by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        viewModel.refreshWorkspacesAndInvitations()
    }

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopAppBar(
                title = { Text("Workspaces") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { showCreateDialog = true },
                icon = { Icon(Icons.Rounded.Add, contentDescription = null) },
                text = { Text("New Workspace") },
                modifier = Modifier.testTag("create_workspace_fab"),
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            state.error?.let { err ->
                item {
                    Text(err, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
                }
            }

            if (state.invitations.isNotEmpty()) {
                item { Text("Pending Invitations", style = MaterialTheme.typography.titleMedium) }
                items(state.invitations, key = { it.id }) { inv ->
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f)),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(14.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(inv.workspaceName ?: "Workspace Invite", style = MaterialTheme.typography.titleSmall)
                                Text("Role: ${inv.role}", style = MaterialTheme.typography.bodySmall)
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                TextButton(onClick = { inv.token?.let { viewModel.respondInvitation(it, false) } }) {
                                    Text("Reject")
                                }
                                Button(onClick = { inv.token?.let { viewModel.respondInvitation(it, true) } }) {
                                    Text("Accept")
                                }
                            }
                        }
                    }
                }
            }

            if (workspaces.isEmpty()) {
                item {
                    EmptyStateView(
                        title = "No workspaces yet",
                        description = "Create a workspace to organize your projects, tasks, and team chat.",
                        icon = Icons.Rounded.Workspaces,
                        actionLabel = "Create Workspace",
                        onAction = { showCreateDialog = true },
                    )
                }
            } else {
                items(workspaces, key = { it.id }) { ws ->
                    val isActive = ws.id == activeWsId
                    Card(
                        onClick = {
                            viewModel.selectWorkspace(ws.id)
                            onBack()
                        },
                        colors = CardDefaults.cardColors(
                            containerColor = if (isActive) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
                            else MaterialTheme.colorScheme.surface,
                        ),
                        border = BorderStroke(
                            if (isActive) 1.5.dp else 1.dp,
                            if (isActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                        ),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(16.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text(ws.name, style = MaterialTheme.typography.titleMedium)
                                    if (isActive) {
                                        Icon(Icons.Rounded.CheckCircle, contentDescription = "Active", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                                    }
                                }
                                Text(
                                    "${ws.myRole} • /${ws.slug}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Row {
                                IconButton(onClick = { onOpenMembers(ws.id) }) {
                                    Icon(Icons.Rounded.Group, contentDescription = "Members")
                                }
                                IconButton(onClick = { onOpenSettings(ws.id) }) {
                                    Icon(Icons.Rounded.Settings, contentDescription = "Workspace settings")
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCreateDialog) {
        var name by remember { mutableStateOf("") }
        var desc by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showCreateDialog = false },
            title = { Text("Create Workspace") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    TaskFlowTextField(value = name, onValueChange = { name = it }, label = "Workspace Name", testTag = "workspace_name_input")
                    TaskFlowTextField(value = desc, onValueChange = { desc = it }, label = "Description (Optional)")
                }
            },
            confirmButton = {
                Button(onClick = {
                    viewModel.createWorkspace(name, desc) {
                        showCreateDialog = false
                    }
                }) { Text("Create") }
            },
            dismissButton = {
                TextButton(onClick = { showCreateDialog = false }) { Text("Cancel") }
            },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WorkspaceMembersScreen(
    workspaceId: String,
    viewModel: WorkspaceViewModel,
    onBack: () -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var showInviteDialog by remember { mutableStateOf(false) }
    var memberToRemove by remember { mutableStateOf<Pair<String, String>?>(null) }

    LaunchedEffect(workspaceId) {
        viewModel.loadMembers(workspaceId)
    }

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopAppBar(
                title = { Text("Workspace Members") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { showInviteDialog = true },
                icon = { Icon(Icons.Rounded.PersonAdd, contentDescription = null) },
                text = { Text("Invite Member") },
                modifier = Modifier.testTag("invite_member_fab"),
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            state.infoMessage?.let { msg ->
                item {
                    Surface(color = MaterialTheme.colorScheme.tertiaryContainer, shape = MaterialTheme.shapes.small) {
                        Text(msg, modifier = Modifier.padding(12.dp))
                    }
                }
            }
            state.error?.let { err ->
                item { Text(err, color = MaterialTheme.colorScheme.error) }
            }
            items(state.members, key = { it.id }) { member ->
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(member.user.fullName, style = MaterialTheme.typography.titleSmall)
                                if (member.online) {
                                    Text("• Online", style = MaterialTheme.typography.labelSmall, color = EmeraldTertiary)
                                }
                            }
                            Text(member.user.email, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text("Role: ${member.role}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                        }
                        if (member.role != "OWNER") {
                            IconButton(onClick = { memberToRemove = member.user.id to member.user.fullName }) {
                                Icon(Icons.Rounded.PersonRemove, contentDescription = "Remove member", tint = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                }
            }
        }
    }

    if (showInviteDialog) {
        var email by remember { mutableStateOf("") }
        var role by remember { mutableStateOf("MEMBER") }
        AlertDialog(
            onDismissRequest = { showInviteDialog = false },
            title = { Text("Invite Team Member") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    TaskFlowTextField(value = email, onValueChange = { email = it }, label = "Member Email", testTag = "invite_email_input")
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("ADMIN", "MANAGER", "MEMBER", "GUEST").forEach { r ->
                            FilterChip(
                                selected = role == r,
                                onClick = { role = r },
                                label = { Text(r.take(3)) },
                            )
                        }
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    viewModel.inviteMember(workspaceId, email, role) {
                        showInviteDialog = false
                    }
                }) { Text("Send Invite") }
            },
            dismissButton = {
                TextButton(onClick = { showInviteDialog = false }) { Text("Cancel") }
            },
        )
    }

    memberToRemove?.let { (userId, name) ->
        ConfirmDestructiveDialog(
            title = "Remove Member",
            message = "Remove $name from this workspace? They will lose access to its projects and channels.",
            confirmLabel = "Remove",
            onConfirm = {
                viewModel.removeMember(workspaceId, userId)
                memberToRemove = null
            },
            onDismiss = { memberToRemove = null },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WorkspaceSettingsScreen(
    workspaceId: String,
    viewModel: WorkspaceViewModel,
    onBack: () -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val workspaces by viewModel.workspaces.collectAsStateWithLifecycle()
    val workspace = workspaces.find { it.id == workspaceId }

    var name by remember(workspace?.id) { mutableStateOf(workspace?.name.orEmpty()) }
    var desc by remember(workspace?.id) { mutableStateOf(workspace?.description.orEmpty()) }
    var showLeaveDialog by remember { mutableStateOf(false) }

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopAppBar(
                title = { Text("Workspace Settings") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(padding).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            state.infoMessage?.let {
                Surface(color = MaterialTheme.colorScheme.tertiaryContainer, shape = MaterialTheme.shapes.small) {
                    Text(it, modifier = Modifier.padding(12.dp))
                }
            }
            state.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }

            TaskFlowTextField(value = name, onValueChange = { name = it }, label = "Workspace Name")
            TaskFlowTextField(value = desc, onValueChange = { desc = it }, label = "Description", singleLine = false)

            TaskFlowPrimaryButton(
                text = "Save Settings",
                onClick = { viewModel.updateWorkspace(workspaceId, name, desc) },
                modifier = Modifier.fillMaxWidth(),
            )

            Spacer(Modifier.height(12.dp))
            HorizontalDivider()
            OutlinedButton(
                onClick = { showLeaveDialog = true },
                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            ) {
                Text("Leave Workspace")
            }
        }
    }

    if (showLeaveDialog) {
        ConfirmDestructiveDialog(
            title = "Leave Workspace",
            message = "Are you sure you want to leave this workspace?",
            confirmLabel = "Leave",
            onConfirm = {
                viewModel.leaveWorkspace(workspaceId) {
                    showLeaveDialog = false
                    onBack()
                }
            },
            onDismiss = { showLeaveDialog = false },
        )
    }
}
