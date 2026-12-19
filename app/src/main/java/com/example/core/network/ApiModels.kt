package com.example.core.network

data class ApiEnvelope<T>(
    val success: Boolean,
    val data: T? = null,
    val error: ApiErrorBody? = null,
    val meta: ApiPaginationMeta? = null,
)

data class ApiErrorBody(
    val code: String,
    val message: String,
    val requestId: String? = null,
)

data class ApiPaginationMeta(
    val nextCursor: String? = null,
    val total: Int? = null,
)

data class UserDto(
    val id: String,
    val email: String,
    val fullName: String,
    val jobTitle: String? = null,
    val timezone: String = "UTC",
    val avatarUrl: String? = null,
    val emailVerified: Boolean = false,
    val createdAt: String? = null,
)

data class AuthPayloadDto(
    val user: UserDto,
    val accessToken: String,
    val refreshToken: String,
    val expiresInSeconds: Int = 900,
    val verificationToken: String? = null,
)

data class SessionDto(
    val id: String,
    val deviceName: String,
    val ipAddress: String? = null,
    val createdAt: String,
    val expiresAt: String,
)

data class WorkspaceDto(
    val id: String,
    val name: String,
    val slug: String,
    val description: String? = null,
    val ownerId: String,
    val myRole: String = "MEMBER",
    val updatedAt: String = "",
)

data class WorkspaceMemberDto(
    val id: String,
    val workspaceId: String,
    val role: String,
    val joinedAt: String,
    val online: Boolean = false,
    val user: UserDto,
)

data class InvitationDto(
    val id: String,
    val workspaceId: String,
    val workspaceName: String? = null,
    val email: String,
    val role: String,
    val status: String,
    val expiresAt: String,
    val token: String? = null,
)

data class ProjectDto(
    val id: String,
    val workspaceId: String,
    val ownerId: String,
    val name: String,
    val description: String? = null,
    val colorHex: String = "#2563EB",
    val icon: String = "folder",
    val coverUrl: String? = null,
    val status: String = "ACTIVE",
    val priority: String = "MEDIUM",
    val startDate: String? = null,
    val endDate: String? = null,
    val totalTasks: Int = 0,
    val completedTasks: Int = 0,
    val progressPercent: Int = 0,
    val updatedAt: String = "",
)

data class TaskDto(
    val id: String,
    val workspaceId: String,
    val projectId: String,
    val parentTaskId: String? = null,
    val creatorId: String,
    val title: String,
    val description: String? = null,
    val status: String = "TODO",
    val priority: String = "MEDIUM",
    val position: Int = 0,
    val version: Int = 1,
    val startDate: String? = null,
    val dueDate: String? = null,
    val completedAt: String? = null,
    val estimatedMinutes: Int? = null,
    val actualMinutes: Int = 0,
    val recurrenceRule: String? = null,
    val assigneeIds: List<String> = emptyList(),
    val labelIds: List<String> = emptyList(),
    val watcherIds: List<String> = emptyList(),
    val dependsOnTaskIds: List<String> = emptyList(),
    val subtaskCount: Int = 0,
    val completedSubtaskCount: Int = 0,
    val updatedAt: String = "",
    val subtasks: List<TaskDto>? = null,
    val comments: List<CommentDto>? = null,
    val attachments: List<AttachmentDto>? = null,
    val activity: List<ActivityDto>? = null,
)

data class LabelDto(
    val id: String,
    val workspaceId: String,
    val name: String,
    val colorHex: String,
)

data class CommentReactionDto(
    val id: String,
    val commentId: String,
    val userId: String,
    val emoji: String,
)

data class CommentDto(
    val id: String,
    val taskId: String,
    val authorId: String,
    val parentCommentId: String? = null,
    val body: String,
    val mentions: List<String> = emptyList(),
    val createdAt: String = "",
    val author: UserDto? = null,
    val reactions: List<CommentReactionDto> = emptyList(),
)

data class AttachmentDto(
    val id: String,
    val workspaceId: String,
    val uploaderId: String,
    val fileName: String,
    val mimeType: String,
    val sizeBytes: Int,
    val createdAt: String = "",
)

data class DownloadUrlDto(
    val url: String,
    val expiresInSeconds: Int,
    val attachment: AttachmentDto,
)

data class ActivityDto(
    val id: String,
    val action: String,
    val createdAt: String,
    val actor: UserDto? = null,
)

data class ConversationDto(
    val id: String,
    val workspaceId: String,
    val projectId: String? = null,
    val type: String,
    val name: String? = null,
    val unreadCount: Int = 0,
    val memberIds: List<String> = emptyList(),
    val lastMessage: MessageSummaryDto? = null,
    val updatedAt: String = "",
)

data class MessageSummaryDto(
    val id: String,
    val body: String,
    val createdAt: String,
)

data class MessageDto(
    val id: String,
    val conversationId: String,
    val senderId: String,
    val body: String,
    val createdAt: String,
    val sender: UserDto? = null,
)

data class NotificationDto(
    val id: String,
    val userId: String,
    val workspaceId: String? = null,
    val type: String,
    val title: String,
    val body: String,
    val entityType: String? = null,
    val entityId: String? = null,
    val isRead: Boolean = false,
    val createdAt: String = "",
)

data class NotificationListPayloadDto(
    val items: List<NotificationDto>,
    val unreadCount: Int,
)

data class NotificationPrefDto(
    val pushEnabled: Boolean = true,
    val emailEnabled: Boolean = true,
    val taskAssigned: Boolean = true,
    val mentions: Boolean = true,
    val comments: Boolean = true,
    val dueSoon: Boolean = true,
    val chatMessages: Boolean = true,
)

data class UserProfilePayloadDto(
    val user: UserDto,
    val preferences: NotificationPrefDto,
)

data class AnalyticsSummaryDto(
    val totalTasks: Int = 0,
    val assignedToMeCount: Int = 0,
    val createdByMeCount: Int = 0,
    val upcomingDeadlinesCount: Int = 0,
    val overdueTasksCount: Int = 0,
    val completedTasksCount: Int = 0,
    val activeProjectsCount: Int = 0,
)

data class TeamWorkloadDto(
    val userId: String,
    val fullName: String,
    val role: String,
    val assignedCount: Int,
    val completedCount: Int,
)

data class ProjectProgressDto(
    val projectId: String,
    val name: String,
    val colorHex: String,
    val status: String,
    val totalTasks: Int,
    val completedTasks: Int,
    val progressPercent: Int,
)

data class AnalyticsPayloadDto(
    val summary: AnalyticsSummaryDto,
    val statusDistribution: Map<String, Int> = emptyMap(),
    val priorityDistribution: Map<String, Int> = emptyMap(),
    val teamWorkload: List<TeamWorkloadDto> = emptyList(),
    val projectProgress: List<ProjectProgressDto> = emptyList(),
    val myTasks: List<TaskDto> = emptyList(),
    val upcomingDeadlines: List<TaskDto> = emptyList(),
    val overdueTasks: List<TaskDto> = emptyList(),
    val recentActivity: List<ActivityDto> = emptyList(),
)

data class SearchResultDto(
    val projects: List<ProjectDto> = emptyList(),
    val tasks: List<TaskDto> = emptyList(),
    val members: List<SearchMemberDto> = emptyList(),
)

data class SearchMemberDto(
    val role: String,
    val user: UserDto,
)
