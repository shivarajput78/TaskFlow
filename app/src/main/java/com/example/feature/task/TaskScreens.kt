package com.example.feature.task

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.core.designsystem.*
import com.example.core.network.AttachmentDto

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TaskDetailScreen(
    taskId: String,
    viewModel: TaskViewModel,
    onBack: () -> Unit,
    onOpenTask: (String) -> Unit,
    onOpenAttachment: (AttachmentDto) -> Unit,
) {
    val context = LocalContext.current
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val task = state.task

    var showEditDialog by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var newSubtaskTitle by remember { mutableStateOf("") }
    var newCommentBody by remember { mutableStateOf("") }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri != null && task != null) {
            viewModel.uploadUriAttachment(context, task.workspaceId, task.id, uri)
        }
    }

    val documentPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null && task != null) {
            viewModel.uploadUriAttachment(context, task.workspaceId, task.id, uri)
        }
    }

    LaunchedEffect(taskId) {
        viewModel.loadTask(taskId)
    }

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopAppBar(
                title = { Text("Task Details") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    if (task != null) {
                        IconButton(onClick = { showEditDialog = true }, modifier = Modifier.testTag("edit_task_button")) {
                            Icon(Icons.Rounded.Edit, contentDescription = "Edit task")
                        }
                        IconButton(onClick = { viewModel.duplicateTask(task.id, onOpenTask) }) {
                            Icon(Icons.Rounded.ContentCopy, contentDescription = "Duplicate task")
                        }
                        IconButton(onClick = { showDeleteConfirm = true }) {
                            Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete task", tint = MaterialTheme.colorScheme.error)
                        }
                    }
                },
            )
        },
    ) { padding ->
        when {
            state.isLoading && task == null -> {
                Box(modifier = Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            }
            state.error != null && task == null -> {
                Box(modifier = Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                    ErrorStateView(message = state.error!!, onRetry = { viewModel.loadTask(taskId) })
                }
            }
            task != null -> {
                LazyColumn(
                    modifier = Modifier.fillMaxSize().padding(padding),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    state.error?.let { err ->
                        item {
                            Surface(color = MaterialTheme.colorScheme.errorContainer, shape = MaterialTheme.shapes.small) {
                                Text(err, color = MaterialTheme.colorScheme.onErrorContainer, modifier = Modifier.padding(12.dp))
                            }
                        }
                    }
                    state.infoMessage?.let { info ->
                        item {
                            Surface(color = MaterialTheme.colorScheme.tertiaryContainer, shape = MaterialTheme.shapes.small) {
                                Text(info, color = MaterialTheme.colorScheme.onTertiaryContainer, modifier = Modifier.padding(12.dp))
                            }
                        }
                    }

                    // Header Card
                    item {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        ) {
                            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text(task.title, style = MaterialTheme.typography.headlineSmall)
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    StatusPill(task.status)
                                    PriorityPill(task.priority)
                                    Text("v${task.version}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                task.description?.let {
                                    Text(it, style = MaterialTheme.typography.bodyMedium)
                                }
                                Text(
                                    "Estimated: ${task.estimatedMinutes ?: 0}m • Logged: ${task.actualMinutes}m",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }

                    // Subtasks Section
                    item {
                        Text(
                            "Subtasks (${task.completedSubtaskCount}/${task.subtaskCount})",
                            style = MaterialTheme.typography.titleMedium,
                        )
                    }
                    items(task.subtasks.orEmpty(), key = { it.id }) { sub ->
                        Row(
                            modifier = Modifier.fillMaxWidth().clickable { viewModel.toggleSubtask(task.id, sub) },
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(
                                checked = sub.status == "DONE",
                                onCheckedChange = { viewModel.toggleSubtask(task.id, sub) },
                            )
                            Text(sub.title, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                        }
                    }
                    item {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TaskFlowTextField(
                                value = newSubtaskTitle,
                                onValueChange = { newSubtaskTitle = it },
                                label = "Add subtask",
                                modifier = Modifier.weight(1f),
                            )
                            FilledIconButton(
                                onClick = {
                                    viewModel.addSubtask(task.id, newSubtaskTitle)
                                    newSubtaskTitle = ""
                                },
                            ) {
                                Icon(Icons.Rounded.Add, contentDescription = "Add subtask")
                            }
                        }
                    }

                    // Attachments Section
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("Attachments (${task.attachments.orEmpty().size})", style = MaterialTheme.typography.titleMedium)
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                OutlinedButton(
                                    onClick = {
                                        photoPickerLauncher.launch(
                                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                                        )
                                    },
                                    modifier = Modifier.heightIn(min = 48.dp),
                                ) {
                                    Icon(Icons.Rounded.Image, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Photo")
                                }
                                OutlinedButton(
                                    onClick = { documentPickerLauncher.launch(arrayOf("*/*")) },
                                    modifier = Modifier.heightIn(min = 48.dp),
                                ) {
                                    Icon(Icons.Rounded.AttachFile, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("File")
                                }
                            }
                        }
                    }
                    items(task.attachments.orEmpty(), key = { it.id }) { att ->
                        ListItem(
                            headlineContent = { Text(att.fileName) },
                            supportingContent = { Text("${att.mimeType} • ${att.sizeBytes / 1024} KB") },
                            leadingContent = { Icon(Icons.Rounded.Description, contentDescription = null) },
                            trailingContent = { Icon(Icons.Rounded.OpenInNew, contentDescription = "View attachment") },
                            modifier = Modifier.clickable { onOpenAttachment(att) },
                        )
                    }

                    // Comments Section
                    item {
                        Text("Comments (${task.comments.orEmpty().size})", style = MaterialTheme.typography.titleMedium)
                    }
                    items(task.comments.orEmpty(), key = { it.id }) { comment ->
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)),
                        ) {
                            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text(comment.author?.fullName ?: "Member", style = MaterialTheme.typography.labelLarge)
                                    Text(comment.createdAt.take(16), style = MaterialTheme.typography.labelSmall)
                                }
                                Text(comment.body, style = MaterialTheme.typography.bodyMedium)
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    listOf("👍", "🚀", "✅").forEach { emoji ->
                                        val count = comment.reactions.count { it.emoji == emoji }
                                        FilterChip(
                                            selected = count > 0,
                                            onClick = { viewModel.toggleReaction(task.id, comment.id, emoji) },
                                            label = { Text(if (count > 0) "$emoji $count" else emoji) },
                                        )
                                    }
                                }
                            }
                        }
                    }
                    item {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TaskFlowTextField(
                                value = newCommentBody,
                                onValueChange = { newCommentBody = it },
                                label = "Write a comment...",
                                modifier = Modifier.weight(1f),
                                testTag = "task_comment_input",
                            )
                            FilledIconButton(
                                onClick = {
                                    viewModel.addComment(task.id, newCommentBody)
                                    newCommentBody = ""
                                },
                                modifier = Modifier.testTag("task_comment_send_button"),
                            ) {
                                Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = "Send comment")
                            }
                        }
                    }

                    // Activity Log
                    if (!task.activity.isNullOrEmpty()) {
                        item { Text("Activity Timeline", style = MaterialTheme.typography.titleMedium) }
                        items(task.activity, key = { it.id }) { act ->
                            Text(
                                "• ${act.actor?.fullName ?: "Member"} ${act.action} (${act.createdAt.take(16)})",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }

    if (showEditDialog && task != null) {
        var title by remember { mutableStateOf(task.title) }
        var desc by remember { mutableStateOf(task.description.orEmpty()) }
        var status by remember { mutableStateOf(task.status) }
        var priority by remember { mutableStateOf(task.priority) }
        var actualMinutes by remember { mutableStateOf(task.actualMinutes.toString()) }

        AlertDialog(
            onDismissRequest = { showEditDialog = false },
            title = { Text("Edit Task") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    TaskFlowTextField(value = title, onValueChange = { title = it }, label = "Title")
                    TaskFlowTextField(value = desc, onValueChange = { desc = it }, label = "Description", singleLine = false)
                    TaskFlowTextField(value = actualMinutes, onValueChange = { actualMinutes = it.filter(Char::isDigit) }, label = "Logged Minutes")
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(listOf("BACKLOG", "TODO", "IN_PROGRESS", "IN_REVIEW", "BLOCKED", "DONE")) { st ->
                            FilterChip(selected = status == st, onClick = { status = st }, label = { Text(statusLabel(st)) })
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("LOW", "MEDIUM", "HIGH", "URGENT").forEach { p ->
                            FilterChip(selected = priority == p, onClick = { priority = p }, label = { Text(p.take(3)) })
                        }
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    viewModel.updateTask(
                        taskId = task.id,
                        version = task.version,
                        title = title,
                        description = desc,
                        status = status,
                        priority = priority,
                        actualMinutes = actualMinutes.toIntOrNull(),
                    ) { showEditDialog = false }
                }) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { showEditDialog = false }) { Text("Cancel") }
            },
        )
    }

    if (showDeleteConfirm && task != null) {
        ConfirmDestructiveDialog(
            title = "Delete Task",
            message = "Delete \"${task.title}\" permanently?",
            confirmLabel = "Delete",
            onConfirm = {
                viewModel.deleteTask(task.id) {
                    showDeleteConfirm = false
                    onBack()
                }
            },
            onDismiss = { showDeleteConfirm = false },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AttachmentViewerScreen(
    attachmentId: String,
    fileName: String,
    mimeType: String,
    sizeBytes: Int,
    viewModel: TaskViewModel,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    LaunchedEffect(attachmentId) {
        viewModel.loadDownloadUrl(attachmentId)
    }

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopAppBar(
                title = { Text(fileName) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(padding).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(fileName, style = MaterialTheme.typography.titleMedium)
                    Text("Type: $mimeType", style = MaterialTheme.typography.bodySmall)
                    Text("Size: ${sizeBytes / 1024} KB", style = MaterialTheme.typography.labelSmall)
                }
            }

            val signedUrl = state.downloadSignedUrl
            if (state.isLoading && signedUrl == null) {
                CircularProgressIndicator()
            } else if (signedUrl != null) {
                if (mimeType.startsWith("image/")) {
                    AsyncImage(
                        model = signedUrl,
                        contentDescription = fileName,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxWidth().weight(1f),
                    )
                } else {
                    EmptyStateView(
                        title = "Secure Attachment Ready",
                        description = "Open this file using a compatible viewer via its short-lived signed download URL.",
                        icon = Icons.Rounded.LockOpen,
                    )
                }

                TaskFlowPrimaryButton(
                    text = "Open / Download File",
                    onClick = {
                        runCatching {
                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(signedUrl)))
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            state.error?.let {
                ErrorStateView(message = it, onRetry = { viewModel.loadDownloadUrl(attachmentId) })
            }
        }
    }
}
