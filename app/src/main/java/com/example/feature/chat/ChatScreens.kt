package com.example.feature.chat

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Send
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
fun ChatListScreen(
    viewModel: ChatViewModel,
    onOpenConversation: (String, String) -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val conversations by viewModel.conversations.collectAsStateWithLifecycle()
    var showNewDialog by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        viewModel.refreshConversations()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Team Chat") },
                actions = {
                    IconButton(onClick = { viewModel.refreshConversations() }) {
                        Icon(Icons.Rounded.Refresh, contentDescription = "Refresh chat")
                    }
                },
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { showNewDialog = true },
                icon = { Icon(Icons.Rounded.AddComment, contentDescription = null) },
                text = { Text("New Chat") },
                modifier = Modifier.testTag("new_chat_fab"),
            )
        },
    ) { padding ->
        if (conversations.isEmpty() && !state.isLoading) {
            Box(modifier = Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                EmptyStateView(
                    title = "No channels or DMs",
                    description = "Start a project channel or direct conversation with your team.",
                    icon = Icons.Rounded.Forum,
                    actionLabel = "Start Conversation",
                    onAction = { showNewDialog = true },
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize().padding(padding),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(conversations, key = { it.id }) { conv ->
                    val title = if (conv.type == "CHANNEL") "#${conv.name ?: "channel"}" else conv.name ?: "Direct Message"
                    Card(
                        onClick = { onOpenConversation(conv.id, title) },
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    ) {
                        ListItem(
                            headlineContent = { Text(title) },
                            supportingContent = { Text(conv.lastMessageText ?: "No messages yet", maxLines = 1) },
                            leadingContent = {
                                Icon(
                                    if (conv.type == "CHANNEL") Icons.Rounded.Tag else Icons.Rounded.Person,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                )
                            },
                            trailingContent = {
                                if (conv.unreadCount > 0) {
                                    Badge { Text(conv.unreadCount.toString()) }
                                }
                            },
                        )
                    }
                }
            }
        }
    }

    if (showNewDialog) {
        var name by remember { mutableStateOf("") }
        var type by remember { mutableStateOf("CHANNEL") }
        val selectedMembers = remember { mutableStateListOf<String>() }

        AlertDialog(
            onDismissRequest = { showNewDialog = false },
            title = { Text("New Conversation") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("CHANNEL", "GROUP", "DIRECT").forEach { t ->
                            FilterChip(selected = type == t, onClick = { type = t }, label = { Text(t) })
                        }
                    }
                    if (type != "DIRECT") {
                        TaskFlowTextField(value = name, onValueChange = { name = it }, label = "Channel / Group Name")
                    }
                    if (state.members.isNotEmpty()) {
                        Text("Participants", style = MaterialTheme.typography.labelMedium)
                        state.members.take(6).forEach { m ->
                            val checked = selectedMembers.contains(m.user.id)
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth().clickable {
                                    if (checked) selectedMembers.remove(m.user.id) else selectedMembers.add(m.user.id)
                                },
                            ) {
                                Checkbox(
                                    checked = checked,
                                    onCheckedChange = {
                                        if (it) selectedMembers.add(m.user.id) else selectedMembers.remove(m.user.id)
                                    },
                                )
                                Text(m.user.fullName, style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    val memberIds = if (selectedMembers.isEmpty()) state.members.map { it.user.id }.take(1) else selectedMembers.toList()
                    if (memberIds.isNotEmpty()) {
                        viewModel.createConversation(type, name.ifBlank { null }, memberIds) { id, title ->
                            showNewDialog = false
                            onOpenConversation(id, title)
                        }
                    }
                }) { Text("Create") }
            },
            dismissButton = {
                TextButton(onClick = { showNewDialog = false }) { Text("Cancel") }
            },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatConversationScreen(
    conversationId: String,
    title: String,
    currentUserId: String?,
    viewModel: ChatViewModel,
    onBack: () -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val messages by viewModel.observeMessages(conversationId).collectAsStateWithLifecycle(initialValue = emptyList())
    var draft by remember { mutableStateOf("") }

    LaunchedEffect(conversationId) {
        viewModel.openConversation(conversationId)
    }

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(title)
                        state.typingUserName?.let {
                            Text("$it is typing...", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                        }
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
            )
        },
        bottomBar = {
            Surface(tonalElevation = 3.dp, modifier = Modifier.navigationBarsPadding()) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    TaskFlowTextField(
                        value = draft,
                        onValueChange = {
                            draft = it
                            viewModel.notifyTyping(conversationId, it.isNotEmpty())
                        },
                        label = "Message $title",
                        modifier = Modifier.weight(1f),
                        testTag = "chat_message_input",
                    )
                    FilledIconButton(
                        onClick = {
                            viewModel.sendMessage(conversationId, draft)
                            draft = ""
                        },
                        modifier = Modifier.testTag("chat_send_button"),
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = "Send")
                    }
                }
            }
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            items(messages, key = { it.id }) { msg ->
                val isMine = msg.senderId == currentUserId
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = if (isMine) Alignment.End else Alignment.Start,
                ) {
                    Text(msg.senderName, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Surface(
                        color = if (isMine) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                        shape = MaterialTheme.shapes.medium,
                    ) {
                        Text(
                            text = msg.body,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        )
                    }
                }
            }
        }
    }
}
