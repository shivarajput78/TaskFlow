package com.example.core.navigation

import kotlinx.serialization.Serializable

@Serializable data object SplashRoute
@Serializable data object OnboardingRoute
@Serializable data object LoginRoute
@Serializable data object RegisterRoute
@Serializable data object ForgotPasswordRoute
@Serializable data class VerifyEmailRoute(val prefillToken: String? = null)

// Main Tabs
@Serializable data object DashboardRoute
@Serializable data object ProjectListRoute
@Serializable data object CalendarRoute
@Serializable data object ChatListRoute
@Serializable data object MoreHubRoute

// Secondary Routes
@Serializable data object WorkspaceListRoute
@Serializable data class WorkspaceMembersRoute(val workspaceId: String)
@Serializable data class WorkspaceSettingsRoute(val workspaceId: String)
@Serializable data class ProjectDetailRoute(val projectId: String)
@Serializable data class TaskDetailRoute(val taskId: String)
@Serializable data class ChatConversationRoute(val conversationId: String, val title: String)
@Serializable data object NotificationsRoute
@Serializable data object NotificationPrefsRoute
@Serializable data object GlobalSearchRoute
@Serializable data object ProfileRoute
@Serializable data object SettingsRoute
@Serializable data class AttachmentViewerRoute(
    val attachmentId: String,
    val fileName: String,
    val mimeType: String,
    val sizeBytes: Int,
)
