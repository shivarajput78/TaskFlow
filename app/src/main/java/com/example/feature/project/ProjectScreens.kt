package com.example.feature.project

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.database.TaskEntity
import com.example.core.designsystem.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProjectListScreen(
    viewModel: ProjectViewModel,
    onOpenProject: (String) -> Unit,
) {
    val state by viewModel.listState.collectAsStateWithLifecycle()
    val projects by viewModel.projects.collectAsStateWithLifecycle()
    var showCreateDialog by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        viewModel.refreshProjects()
    }

    val filtered = remember(projects, state.searchQuery, state.statusFilter) {
        projects.filter { p ->
            val matchesQ = state.searchQuery.isBlank() || p.name.contains(state.searchQuery, ignoreCase = true)
            val matchesStatus = state.statusFilter == "ALL" || p.status == state.statusFilter
            matchesQ && matchesStatus
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Projects") },
                actions = {
                    IconButton(onClick = { viewModel.refreshProjects() }) {
                        Icon(Icons.Rounded.Refresh, contentDescription = "Refresh projects")
                    }
                },
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { showCreateDialog = true },
                icon = { Icon(Icons.Rounded.Add, contentDescription = null) },
                text = { Text("New Project") },
                modifier = Modifier.testTag("create_project_fab"),
            )
        },
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            Column(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                TaskFlowTextField(
                    value = state.searchQuery,
                    onValueChange = { viewModel.updateListFilter(search = it) },
                    label = "Filter projects",
                    leadingIcon = Icons.Rounded.Search,
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(listOf("ALL", "ACTIVE", "PLANNING", "ON_HOLD", "COMPLETED")) { st ->
                        FilterChip(
                            selected = state.statusFilter == st,
                            onClick = { viewModel.updateListFilter(status = st) },
                            label = { Text(st.replace('_', ' ')) },
                        )
                    }
                }
            }

            state.error?.let {
                Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(horizontal = 16.dp))
            }

            if (filtered.isEmpty() && !state.isLoading) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    EmptyStateView(
                        title = "No projects found",
                        description = "Create a project to organize Kanban boards, tasks, deadlines, and team discussions.",
                        icon = Icons.Rounded.FolderOpen,
                        actionLabel = "Create Project",
                        onAction = { showCreateDialog = true },
                    )
                }
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(filtered, key = { it.id }) { proj ->
                        val accentColor = runCatching { Color(android.graphics.Color.parseColor(proj.colorHex)) }
                            .getOrElse { MaterialTheme.colorScheme.primary }
                        Card(
                            onClick = { onOpenProject(proj.id) },
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        ) {
                            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                        Box(modifier = Modifier.size(12.dp).clip(CircleShape).background(accentColor))
                                        Text(proj.name, style = MaterialTheme.typography.titleMedium)
                                    }
                                    PriorityPill(proj.priority)
                                }
                                proj.description?.let {
                                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text(proj.status, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                                    Text("${proj.completedTasks}/${proj.totalTasks} tasks • ${proj.progressPercent}%", style = MaterialTheme.typography.labelSmall)
                                }
                                LinearProgressIndicator(
                                    progress = { proj.progressPercent / 100f },
                                    modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(999.dp)),
                                )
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
        var priority by remember { mutableStateOf("MEDIUM") }
        var colorHex by remember { mutableStateOf("#2563EB") }

        AlertDialog(
            onDismissRequest = { showCreateDialog = false },
            title = { Text("Create Project") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    TaskFlowTextField(value = name, onValueChange = { name = it }, label = "Project Name", testTag = "project_name_input")
                    TaskFlowTextField(value = desc, onValueChange = { desc = it }, label = "Description", singleLine = false)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("LOW", "MEDIUM", "HIGH", "URGENT").forEach { p ->
                            FilterChip(selected = priority == p, onClick = { priority = p }, label = { Text(p.take(3)) })
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        listOf("#2563EB", "#059669", "#7C3AED", "#EA580C", "#DC2626").forEach { hex ->
                            val col = Color(android.graphics.Color.parseColor(hex))
                            Box(
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .size(32.dp)
                                    .clip(CircleShape)
                                    .background(col)
                                    .clickable { colorHex = hex },
                                contentAlignment = Alignment.Center,
                            ) {
                                if (colorHex == hex) Icon(Icons.Rounded.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    viewModel.createProject(name, desc, colorHex, priority) { showCreateDialog = false }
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
fun ProjectDetailScreen(
    projectId: String,
    viewModel: ProjectViewModel,
    onBack: () -> Unit,
    onOpenTask: (String) -> Unit,
) {
    val state by viewModel.detailState.collectAsStateWithLifecycle()
    val project by viewModel.observeProject(projectId).collectAsStateWithLifecycle(initialValue = null)
    val tasks by viewModel.observeProjectTasks(projectId).collectAsStateWithLifecycle(initialValue = emptyList())

    var selectedTab by remember { mutableIntStateOf(0) } // 0: Kanban, 1: List, 2: Calendar, 3: Overview
    var showCreateTask by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }

    LaunchedEffect(projectId) {
        viewModel.loadProjectDetail(projectId)
    }

    val filteredTasks = remember(tasks, state.taskSearch, state.priorityFilter) {
        tasks.filter { t ->
            val qOk = state.taskSearch.isBlank() || t.title.contains(state.taskSearch, ignoreCase = true)
            val pOk = state.priorityFilter == "ALL" || t.priority == state.priorityFilter
            qOk && pOk
        }
    }

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopAppBar(
                title = { Text(project?.name ?: "Project", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    IconButton(onClick = { viewModel.loadProjectDetail(projectId) }) {
                        Icon(Icons.Rounded.Refresh, contentDescription = "Refresh project")
                    }
                    IconButton(onClick = { showDeleteConfirm = true }) {
                        Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete project", tint = MaterialTheme.colorScheme.error)
                    }
                },
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { showCreateTask = true },
                icon = { Icon(Icons.Rounded.AddTask, contentDescription = null) },
                text = { Text("Add Task") },
                modifier = Modifier.testTag("create_task_fab"),
            )
        },
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            PrimaryTabRow(selectedTabIndex = selectedTab) {
                listOf("Kanban", "List", "Calendar", "Overview").forEachIndexed { idx, label ->
                    Tab(selected = selectedTab == idx, onClick = { selectedTab = idx }, text = { Text(label) })
                }
            }

            state.error?.let {
                Surface(color = MaterialTheme.colorScheme.errorContainer, modifier = Modifier.fillMaxWidth()) {
                    Text(it, color = MaterialTheme.colorScheme.onErrorContainer, modifier = Modifier.padding(10.dp), style = MaterialTheme.typography.bodySmall)
                }
            }

            when (selectedTab) {
                0 -> KanbanBoardTab(
                    tasks = filteredTasks,
                    onOpenTask = onOpenTask,
                    onMoveStatus = { task, status -> viewModel.moveTaskColumn(task, status) },
                )
                1 -> TaskListTab(
                    tasks = filteredTasks,
                    search = state.taskSearch,
                    priorityFilter = state.priorityFilter,
                    onSearchChange = { viewModel.updateTaskFilter(search = it) },
                    onPriorityChange = { viewModel.updateTaskFilter(priority = it) },
                    onOpenTask = onOpenTask,
                )
                2 -> ProjectCalendarTab(tasks = filteredTasks, onOpenTask = onOpenTask)
                3 -> ProjectOverviewTab(project = project, activity = state.activity)
            }
        }
    }

    if (showCreateTask) {
        var title by remember { mutableStateOf("") }
        var desc by remember { mutableStateOf("") }
        var status by remember { mutableStateOf("TODO") }
        var priority by remember { mutableStateOf("MEDIUM") }
        var estMinutes by remember { mutableStateOf("") }

        AlertDialog(
            onDismissRequest = { showCreateTask = false },
            title = { Text("Create Task") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    TaskFlowTextField(value = title, onValueChange = { title = it }, label = "Task Title", testTag = "task_title_input")
                    TaskFlowTextField(value = desc, onValueChange = { desc = it }, label = "Description", singleLine = false)
                    TaskFlowTextField(value = estMinutes, onValueChange = { estMinutes = it.filter(Char::isDigit) }, label = "Estimated Minutes (Optional)")
                    Text("Status", style = MaterialTheme.typography.labelMedium)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(listOf("BACKLOG", "TODO", "IN_PROGRESS", "IN_REVIEW", "BLOCKED", "DONE")) { st ->
                            FilterChip(selected = status == st, onClick = { status = st }, label = { Text(statusLabel(st)) })
                        }
                    }
                    Text("Priority", style = MaterialTheme.typography.labelMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("LOW", "MEDIUM", "HIGH", "URGENT").forEach { p ->
                            FilterChip(selected = priority == p, onClick = { priority = p }, label = { Text(p.take(3)) })
                        }
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    viewModel.createTask(
                        projectId = projectId,
                        title = title,
                        description = desc,
                        status = status,
                        priority = priority,
                        dueDateIso = null,
                        estimatedMinutes = estMinutes.toIntOrNull(),
                    ) { showCreateTask = false }
                }) { Text("Create") }
            },
            dismissButton = {
                TextButton(onClick = { showCreateTask = false }) { Text("Cancel") }
            },
        )
    }

    if (showDeleteConfirm) {
        ConfirmDestructiveDialog(
            title = "Delete Project",
            message = "Delete this project and all its tasks permanently?",
            confirmLabel = "Delete",
            onConfirm = {
                viewModel.deleteProject(projectId) {
                    showDeleteConfirm = false
                    onBack()
                }
            },
            onDismiss = { showDeleteConfirm = false },
        )
    }
}

@Composable
private fun KanbanBoardTab(
    tasks: List<TaskEntity>,
    onOpenTask: (String) -> Unit,
    onMoveStatus: (TaskEntity, String) -> Unit,
) {
    val columns = listOf("BACKLOG", "TODO", "IN_PROGRESS", "IN_REVIEW", "BLOCKED", "DONE")

    LazyRow(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        items(columns, key = { it }) { colStatus ->
            val colTasks = tasks.filter { it.status == colStatus }
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                modifier = Modifier.width(290.dp).fillMaxHeight(),
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        StatusPill(colStatus)
                        Text("${colTasks.size}", style = MaterialTheme.typography.labelMedium)
                    }
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(colTasks, key = { it.id }) { task ->
                            KanbanTaskCard(
                                task = task,
                                columns = columns,
                                onOpenTask = { onOpenTask(task.id) },
                                onMoveStatus = { nextStatus -> onMoveStatus(task, nextStatus) },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun KanbanTaskCard(
    task: TaskEntity,
    columns: List<String>,
    onOpenTask: () -> Unit,
    onMoveStatus: (String) -> Unit,
) {
    var moveMenuExpanded by remember { mutableStateOf(false) }

    Card(
        onClick = onOpenTask,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top,
            ) {
                Text(
                    text = task.title,
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.weight(1f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Box {
                    IconButton(onClick = { moveMenuExpanded = true }) {
                        Icon(Icons.Rounded.DriveFileMove, contentDescription = "Move column", modifier = Modifier.size(18.dp))
                    }
                    DropdownMenu(expanded = moveMenuExpanded, onDismissRequest = { moveMenuExpanded = false }) {
                        columns.filter { it != task.status }.forEach { targetStatus ->
                            DropdownMenuItem(
                                text = { Text("Move to ${statusLabel(targetStatus)}") },
                                onClick = {
                                    moveMenuExpanded = false
                                    onMoveStatus(targetStatus)
                                },
                            )
                        }
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                PriorityPill(task.priority)
                if (task.subtaskCount > 0) {
                    Text(
                        "☑ ${task.completedSubtaskCount}/${task.subtaskCount}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (task.pendingSync) {
                    Text("• Unsynced", style = MaterialTheme.typography.labelSmall, color = StatusInProgressColor)
                }
            }
        }
    }
}

@Composable
private fun TaskListTab(
    tasks: List<TaskEntity>,
    search: String,
    priorityFilter: String,
    onSearchChange: (String) -> Unit,
    onPriorityChange: (String) -> Unit,
    onOpenTask: (String) -> Unit,
) {
    Column(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            TaskFlowTextField(
                value = search,
                onValueChange = onSearchChange,
                label = "Search project tasks",
                leadingIcon = Icons.Rounded.Search,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("ALL", "LOW", "MEDIUM", "HIGH", "URGENT").forEach { p ->
                    FilterChip(selected = priorityFilter == p, onClick = { onPriorityChange(p) }, label = { Text(p) })
                }
            }
        }
        if (tasks.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                EmptyStateView(
                    title = "No tasks match",
                    description = "Tap Add Task to create work items in this project.",
                )
            }
        } else {
            LazyColumn(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(tasks, key = { it.id }) { task ->
                    Card(
                        onClick = { onOpenTask(task.id) },
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(14.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(task.title, style = MaterialTheme.typography.titleSmall)
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    StatusPill(task.status)
                                    PriorityPill(task.priority)
                                }
                            }
                            Icon(Icons.Rounded.ChevronRight, contentDescription = null)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ProjectCalendarTab(tasks: List<TaskEntity>, onOpenTask: (String) -> Unit) {
    val sorted = remember(tasks) { tasks.sortedBy { it.dueDate ?: "9999-12-31" } }
    if (sorted.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            EmptyStateView(title = "No tasks scheduled", description = "Create tasks with deadlines to view them chronologically.", icon = Icons.Rounded.CalendarToday)
        }
    } else {
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(sorted, key = { it.id }) { t ->
                ListItem(
                    headlineContent = { Text(t.title) },
                    supportingContent = { Text("Due: ${t.dueDate?.take(10) ?: "Unscheduled"} • ${statusLabel(t.status)}") },
                    trailingContent = { PriorityPill(t.priority) },
                    modifier = Modifier.clickable { onOpenTask(t.id) },
                )
                HorizontalDivider()
            }
        }
    }
}

@Composable
private fun ProjectOverviewTab(
    project: com.example.core.database.ProjectEntity?,
    activity: List<com.example.core.network.ActivityDto>,
) {
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        project?.let { p ->
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(p.name, style = MaterialTheme.typography.titleLarge)
                        p.description?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
                        Text("Status: ${p.status} • Priority: ${p.priority}", style = MaterialTheme.typography.labelMedium)
                        Text("Completion: ${p.completedTasks}/${p.totalTasks} (${p.progressPercent}%)", style = MaterialTheme.typography.labelSmall)
                        LinearProgressIndicator(progress = { p.progressPercent / 100f }, modifier = Modifier.fillMaxWidth())
                    }
                }
            }
        }
        item { Text("Project Activity History", style = MaterialTheme.typography.titleMedium) }
        if (activity.isEmpty()) {
            item { Text("No recent activity recorded yet.", style = MaterialTheme.typography.bodySmall) }
        } else {
            items(activity, key = { it.id }) { act ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.History, contentDescription = null, modifier = Modifier.size(16.dp))
                    Text("${act.actor?.fullName ?: "Member"} • ${act.action} • ${act.createdAt.take(16)}", style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}
