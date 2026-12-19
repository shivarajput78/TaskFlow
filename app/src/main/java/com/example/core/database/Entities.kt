package com.example.core.database

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "workspaces")
data class WorkspaceEntity(
    @PrimaryKey val id: String,
    val name: String,
    val slug: String,
    val description: String?,
    val myRole: String,
    val updatedAt: String,
)

@Entity(tableName = "projects")
data class ProjectEntity(
    @PrimaryKey val id: String,
    val workspaceId: String,
    val ownerId: String,
    val name: String,
    val description: String?,
    val colorHex: String,
    val icon: String,
    val status: String,
    val priority: String,
    val totalTasks: Int,
    val completedTasks: Int,
    val progressPercent: Int,
    val updatedAt: String,
)

@Entity(tableName = "tasks")
data class TaskEntity(
    @PrimaryKey val id: String,
    val workspaceId: String,
    val projectId: String,
    val parentTaskId: String?,
    val creatorId: String,
    val title: String,
    val description: String?,
    val status: String,
    val priority: String,
    val position: Int,
    val version: Int,
    val dueDate: String?,
    val estimatedMinutes: Int?,
    val actualMinutes: Int,
    val subtaskCount: Int,
    val completedSubtaskCount: Int,
    val assigneeIdsCsv: String,
    val pendingSync: Boolean = false,
    val updatedAt: String,
)

@Entity(tableName = "conversations")
data class ConversationEntity(
    @PrimaryKey val id: String,
    val workspaceId: String,
    val projectId: String?,
    val type: String,
    val name: String?,
    val unreadCount: Int,
    val lastMessageText: String?,
    val updatedAt: String,
)

@Entity(tableName = "messages")
data class MessageEntity(
    @PrimaryKey val id: String,
    val conversationId: String,
    val senderId: String,
    val senderName: String,
    val body: String,
    val createdAt: String,
    val pendingSync: Boolean = false,
)

@Entity(tableName = "notifications")
data class NotificationEntity(
    @PrimaryKey val id: String,
    val userId: String,
    val workspaceId: String?,
    val type: String,
    val title: String,
    val body: String,
    val entityType: String?,
    val entityId: String?,
    val isRead: Boolean,
    val createdAt: String,
)

@Entity(tableName = "pending_sync_ops")
data class PendingSyncOpEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val opType: String, // UPDATE_TASK | CREATE_TASK | SEND_MESSAGE
    val targetId: String,
    val payloadJson: String,
    val retryCount: Int = 0,
    val lastError: String? = null,
    val createdAtMillis: Long = System.currentTimeMillis(),
)
