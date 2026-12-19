package com.example.core.sync

import com.example.core.database.*
import com.example.core.network.*

fun WorkspaceDto.toEntity() = WorkspaceEntity(
    id = id,
    name = name,
    slug = slug,
    description = description,
    myRole = myRole,
    updatedAt = updatedAt,
)

fun ProjectDto.toEntity() = ProjectEntity(
    id = id,
    workspaceId = workspaceId,
    ownerId = ownerId,
    name = name,
    description = description,
    colorHex = colorHex,
    icon = icon,
    status = status,
    priority = priority,
    totalTasks = totalTasks,
    completedTasks = completedTasks,
    progressPercent = progressPercent,
    updatedAt = updatedAt,
)

fun TaskDto.toEntity(pendingSync: Boolean = false) = TaskEntity(
    id = id,
    workspaceId = workspaceId,
    projectId = projectId,
    parentTaskId = parentTaskId,
    creatorId = creatorId,
    title = title,
    description = description,
    status = status,
    priority = priority,
    position = position,
    version = version,
    dueDate = dueDate,
    estimatedMinutes = estimatedMinutes,
    actualMinutes = actualMinutes,
    subtaskCount = subtaskCount,
    completedSubtaskCount = completedSubtaskCount,
    assigneeIdsCsv = assigneeIds.joinToString(","),
    pendingSync = pendingSync,
    updatedAt = updatedAt,
)

fun ConversationDto.toEntity() = ConversationEntity(
    id = id,
    workspaceId = workspaceId,
    projectId = projectId,
    type = type,
    name = name,
    unreadCount = unreadCount,
    lastMessageText = lastMessage?.body,
    updatedAt = updatedAt,
)

fun MessageDto.toEntity(pendingSync: Boolean = false) = MessageEntity(
    id = id,
    conversationId = conversationId,
    senderId = senderId,
    senderName = sender?.fullName ?: "Member",
    body = body,
    createdAt = createdAt,
    pendingSync = pendingSync,
)

fun NotificationDto.toEntity() = NotificationEntity(
    id = id,
    userId = userId,
    workspaceId = workspaceId,
    type = type,
    title = title,
    body = body,
    entityType = entityType,
    entityId = entityId,
    isRead = isRead,
    createdAt = createdAt,
)
