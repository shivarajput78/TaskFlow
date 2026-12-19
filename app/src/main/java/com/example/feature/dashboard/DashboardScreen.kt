package com.example.feature.dashboard

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.designsystem.*
import com.example.core.network.TaskDto

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DashboardScreen(
    viewModel: DashboardViewModel,
    onOpenWorkspaces: () -> Unit,
    onOpenNotifications: () -> Unit,
    onOpenSearch: () -> Unit,
    onOpenProject: (String) -> Unit,
    onOpenTask: (String) -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val workspaces by viewModel.workspaces.collectAsStateWithLifecycle()
    val activeWsId by viewModel.activeWorkspaceId.collectAsStateWithLifecycle()
    val unreadNotifications by viewModel.unreadNotifications.collectAsStateWithLifecycle()
    val activeWs = workspaces.find { it.id == activeWsId }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable(onClick = onOpenWorkspaces)
                            .padding(vertical = 4.dp, horizontal = 4.dp),
                    ) {
                        Column {
                            Text(
                                text = activeWs?.name ?: "Select Workspace",
                                style = MaterialTheme.typography.titleLarge,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = activeWs?.myRole ?: "Tap to create or switch",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Icon(Icons.Rounded.ArrowDropDown, contentDescription = "Switch workspace")
                    }
                },
                actions = {
                    IconButton(onClick = onOpenSearch, modifier = Modifier.testTag("dashboard_search_button")) {
                        Icon(Icons.Rounded.Search, contentDescription = "Global search")
                    }
                    IconButton(onClick = onOpenNotifications, modifier = Modifier.testTag("dashboard_notifications_button")) {
                        BadgedBox(
                            badge = {
                                if (unreadNotifications > 0) {
                                    Badge { Text(unreadNotifications.toString()) }
                                }
                            },
                        ) {
                            Icon(Icons.Rounded.Notifications, contentDescription = "Notifications")
                        }
                    }
                    IconButton(onClick = { viewModel.refreshAll() }) {
                        Icon(Icons.Rounded.Refresh, contentDescription = "Refresh dashboard")
                    }
                },
            )
        },
    ) { padding ->
        when {
            workspaces.isEmpty() && !state.isLoading -> {
                Box(modifier = Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                    EmptyStateView(
                        title = "Welcome to TaskFlow",
                        description = "Create your first workspace or accept a team invitation to start managing projects and tasks.",
                        icon = Icons.Rounded.Workspaces,
                        actionLabel = "Create Workspace",
                        onAction = onOpenWorkspaces,
                    )
                }
            }
            state.isLoading && state.analytics == null -> {
                Box(modifier = Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            }
            state.error != null && state.analytics == null -> {
                Box(modifier = Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                    ErrorStateView(message = state.error!!, onRetry = { viewModel.refreshAll() })
                }
            }
            else -> {
                val analytics = state.analytics
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(padding),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    if (analytics != null) {
                        // Project Filter Chips
                        if (analytics.projectProgress.isNotEmpty()) {
                            item {
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    item {
                                        FilterChip(
                                            selected = state.selectedProjectFilterId == null,
                                            onClick = { viewModel.filterByProject(null) },
                                            label = { Text("All Projects") },
                                        )
                                    }
                                    items(analytics.projectProgress, key = { it.projectId }) { proj ->
                                        FilterChip(
                                            selected = state.selectedProjectFilterId == proj.projectId,
                                            onClick = { viewModel.filterByProject(proj.projectId) },
                                            label = { Text(proj.name) },
                                        )
                                    }
                                }
                            }
                        }

                        // KPI Grid
                        item {
                            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    MetricKpiCard(
                                        title = "My Tasks",
                                        value = analytics.summary.assignedToMeCount.toString(),
                                        icon = Icons.Rounded.AssignmentInd,
                                        accent = MaterialTheme.colorScheme.primary,
                                        subtitle = "${analytics.summary.totalTasks} workspace total",
                                        modifier = Modifier.weight(1f),
                                    )
                                    MetricKpiCard(
                                        title = "Active Projects",
                                        value = analytics.summary.activeProjectsCount.toString(),
                                        icon = Icons.Rounded.FolderOpen,
                                        accent = MaterialTheme.colorScheme.secondary,
                                        subtitle = "${analytics.summary.completedTasksCount} tasks done",
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    MetricKpiCard(
                                        title = "Due Soon",
                                        value = analytics.summary.upcomingDeadlinesCount.toString(),
                                        icon = Icons.Rounded.Schedule,
                                        accent = StatusInProgressColor,
                                        subtitle = "Next 48 hours",
                                        modifier = Modifier.weight(1f),
                                    )
                                    MetricKpiCard(
                                        title = "Overdue",
                                        value = analytics.summary.overdueTasksCount.toString(),
                                        icon = Icons.Rounded.WarningAmber,
                                        accent = MaterialTheme.colorScheme.error,
                                        subtitle = "Needs attention",
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                            }
                        }

                        // Task Distribution by Status Chart (real backend data)
                        item {
                            DistributionCard(
                                title = "Task Distribution by Status",
                                entries = analytics.statusDistribution.entries.map { (k, v) ->
                                    Triple(statusLabel(k), v, statusColor(k))
                                },
                                total = analytics.summary.totalTasks.coerceAtLeast(1),
                            )
                        }

                        // Task Distribution by Priority Chart
                        item {
                            DistributionCard(
                                title = "Task Distribution by Priority",
                                entries = analytics.priorityDistribution.entries.map { (k, v) ->
                                    Triple(k.lowercase().replaceFirstChar { it.uppercase() }, v, priorityColor(k))
                                },
                                total = analytics.summary.totalTasks.coerceAtLeast(1),
                            )
                        }

                        // Active Project Progress
                        if (analytics.projectProgress.isNotEmpty()) {
                            item {
                                Text("Project Progress", style = MaterialTheme.typography.titleMedium)
                            }
                            items(analytics.projectProgress, key = { it.projectId }) { proj ->
                                Card(
                                    onClick = { onOpenProject(proj.projectId) },
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                ) {
                                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                        ) {
                                            Text(proj.name, style = MaterialTheme.typography.titleSmall)
                                            Text(
                                                "${proj.completedTasks}/${proj.totalTasks} (${proj.progressPercent}%)",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.primary,
                                            )
                                        }
                                        LinearProgressIndicator(
                                            progress = { proj.progressPercent / 100f },
                                            modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(999.dp)),
                                        )
                                    }
                                }
                            }
                        }

                        // Team Workload
                        if (analytics.teamWorkload.isNotEmpty()) {
                            item {
                                Card(
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                ) {
                                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                        Text("Team Workload", style = MaterialTheme.typography.titleMedium)
                                        analytics.teamWorkload.forEach { member ->
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(member.fullName, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                                                    Text(member.role, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                                }
                                                Text(
                                                    "${member.completedCount}/${member.assignedCount} done",
                                                    style = MaterialTheme.typography.labelMedium,
                                                    color = MaterialTheme.colorScheme.primary,
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        // My Assigned Tasks
                        item {
                            Text("My Tasks", style = MaterialTheme.typography.titleMedium)
                        }
                        if (analytics.myTasks.isEmpty()) {
                            item {
                                Text(
                                    "No tasks assigned to you yet.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        } else {
                            items(analytics.myTasks, key = { it.id }) { task ->
                                DashboardTaskRow(task = task, onClick = { onOpenTask(task.id) })
                            }
                        }

                        // Recent Activity
                        if (analytics.recentActivity.isNotEmpty()) {
                            item {
                                Text("Recent Activity", style = MaterialTheme.typography.titleMedium)
                            }
                            items(analytics.recentActivity.take(8), key = { it.id }) { act ->
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Icon(Icons.Rounded.History, contentDescription = null, modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
                                    Text(
                                        "${act.actor?.fullName ?: "Member"} • ${act.action.replace('.', ' ')}",
                                        style = MaterialTheme.typography.bodySmall,
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DistributionCard(
    title: String,
    entries: List<Triple<String, Int, androidx.compose.ui.graphics.Color>>,
    total: Int,
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            entries.forEach { (label, count, color) ->
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(label, style = MaterialTheme.typography.bodySmall)
                        Text(count.toString(), style = MaterialTheme.typography.labelSmall)
                    }
                    LinearProgressIndicator(
                        progress = { (count.toFloat() / total.toFloat()).coerceIn(0f, 1f) },
                        color = color,
                        trackColor = color.copy(alpha = 0.14f),
                        modifier = Modifier.fillMaxWidth().height(7.dp).clip(RoundedCornerShape(999.dp)),
                    )
                }
            }
        }
    }
}

@Composable
private fun DashboardTaskRow(task: TaskDto, onClick: () -> Unit) {
    Card(
        onClick = onClick,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(task.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StatusPill(task.status)
                    PriorityPill(task.priority)
                }
            }
            Icon(Icons.Rounded.ChevronRight, contentDescription = null)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CalendarScreen(
    viewModel: DashboardViewModel,
    onOpenTask: (String) -> Unit,
) {
    val tasks by viewModel.workspaceTasks.collectAsStateWithLifecycle()
    val scheduled = remember(tasks) {
        tasks.sortedBy { it.dueDate ?: "9999-12-31" }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Schedule & Deadlines") },
                actions = {
                    IconButton(onClick = { viewModel.refreshAll() }) {
                        Icon(Icons.Rounded.Refresh, contentDescription = "Refresh calendar")
                    }
                },
            )
        },
    ) { padding ->
        if (scheduled.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                EmptyStateView(
                    title = "No scheduled tasks",
                    description = "Tasks with due dates across your active workspace appear here chronologically.",
                    icon = Icons.Rounded.CalendarMonth,
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize().padding(padding),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(scheduled, key = { it.id }) { task ->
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
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(task.title, style = MaterialTheme.typography.titleSmall)
                                Text(
                                    text = "Due: ${task.dueDate?.take(10) ?: "Unscheduled"}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            StatusPill(task.status)
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GlobalSearchScreen(
    viewModel: DashboardViewModel,
    onBack: () -> Unit,
    onOpenProject: (String) -> Unit,
    onOpenTask: (String) -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopAppBar(
                title = { Text("Global Search") },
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
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            TaskFlowTextField(
                value = state.searchQuery,
                onValueChange = { viewModel.search(it) },
                label = "Search tasks, projects, or teammates",
                leadingIcon = Icons.Rounded.Search,
                testTag = "global_search_input",
            )

            if (state.isSearching) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }

            val result = state.searchResult
            if (result != null) {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (result.projects.isNotEmpty()) {
                        item { Text("Projects", style = MaterialTheme.typography.titleSmall) }
                        items(result.projects, key = { it.id }) { proj ->
                            ListItem(
                                headlineContent = { Text(proj.name) },
                                supportingContent = { Text(proj.status) },
                                leadingContent = { Icon(Icons.Rounded.Folder, contentDescription = null) },
                                modifier = Modifier.clickable { onOpenProject(proj.id) },
                            )
                        }
                    }
                    if (result.tasks.isNotEmpty()) {
                        item { Text("Tasks", style = MaterialTheme.typography.titleSmall) }
                        items(result.tasks, key = { it.id }) { task ->
                            ListItem(
                                headlineContent = { Text(task.title) },
                                supportingContent = { Text("${task.status} • ${task.priority}") },
                                leadingContent = { Icon(Icons.Rounded.TaskAlt, contentDescription = null) },
                                modifier = Modifier.clickable { onOpenTask(task.id) },
                            )
                        }
                    }
                    if (result.members.isNotEmpty()) {
                        item { Text("Members", style = MaterialTheme.typography.titleSmall) }
                        items(result.members, key = { it.user.id }) { m ->
                            ListItem(
                                headlineContent = { Text(m.user.fullName) },
                                supportingContent = { Text("${m.user.email} • ${m.role}") },
                                leadingContent = { Icon(Icons.Rounded.Person, contentDescription = null) },
                            )
                        }
                    }
                }
            }
        }
    }
}
