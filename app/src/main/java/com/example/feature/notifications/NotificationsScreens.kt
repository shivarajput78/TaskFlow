package com.example.feature.notifications

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material.icons.rounded.NotificationsNone
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.designsystem.EmptyStateView

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NotificationsScreen(
    viewModel: NotificationsViewModel,
    onBack: () -> Unit,
    onOpenPrefs: () -> Unit,
    onOpenTask: (String) -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val notifications by viewModel.notifications.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) {
        viewModel.refresh()
    }

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopAppBar(
                title = { Text("Notifications") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    IconButton(onClick = { viewModel.markAllRead() }) {
                        Icon(Icons.Rounded.DoneAll, contentDescription = "Mark all read")
                    }
                    IconButton(onClick = onOpenPrefs) {
                        Icon(Icons.Rounded.Tune, contentDescription = "Notification preferences")
                    }
                },
            )
        },
    ) { padding ->
        if (notifications.isEmpty() && !state.isLoading) {
            Box(modifier = Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                EmptyStateView(
                    title = "You're all caught up",
                    description = "Task assignments, @mentions, deadlines, and chat alerts appear here.",
                    icon = Icons.Rounded.NotificationsNone,
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize().padding(padding),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(notifications, key = { it.id }) { notif ->
                    Card(
                        onClick = {
                            viewModel.markRead(notif.id)
                            if (notif.entityType == "TASK" && notif.entityId != null) {
                                onOpenTask(notif.entityId)
                            }
                        },
                        colors = CardDefaults.cardColors(
                            containerColor = if (notif.isRead) MaterialTheme.colorScheme.surface
                            else MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.28f),
                        ),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(notif.title, style = MaterialTheme.typography.titleSmall)
                                if (!notif.isRead) {
                                    Badge()
                                }
                            }
                            Text(notif.body, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NotificationPrefsScreen(
    viewModel: NotificationsViewModel,
    onBack: () -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) {
        viewModel.loadPreferences()
    }

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopAppBar(
                title = { Text("Notification Preferences") },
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
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            state.savedBanner?.let {
                Surface(color = MaterialTheme.colorScheme.tertiaryContainer, shape = MaterialTheme.shapes.small) {
                    Text(it, modifier = Modifier.padding(12.dp))
                }
            }
            val p = state.prefs
            PrefToggleRow("Push Notifications (FCM)", p.pushEnabled) { viewModel.updatePreference(mapOf("pushEnabled" to it)) }
            PrefToggleRow("Email Alerts", p.emailEnabled) { viewModel.updatePreference(mapOf("emailEnabled" to it)) }
            HorizontalDivider()
            PrefToggleRow("Task Assigned", p.taskAssigned) { viewModel.updatePreference(mapOf("taskAssigned" to it)) }
            PrefToggleRow("@Mentions", p.mentions) { viewModel.updatePreference(mapOf("mentions" to it)) }
            PrefToggleRow("Task Comments", p.comments) { viewModel.updatePreference(mapOf("comments" to it)) }
            PrefToggleRow("Due Soon & Overdue", p.dueSoon) { viewModel.updatePreference(mapOf("dueSoon" to it)) }
            PrefToggleRow("Team Chat Messages", p.chatMessages) { viewModel.updatePreference(mapOf("chatMessages" to it)) }
        }
    }
}

@Composable
private fun PrefToggleRow(label: String, checked: Boolean, onToggle: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.bodyLarge)
        Switch(checked = checked, onCheckedChange = onToggle)
    }
}
