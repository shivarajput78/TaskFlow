package com.example.core.network

import okhttp3.MultipartBody
import okhttp3.RequestBody
import retrofit2.Response
import retrofit2.http.*

interface TaskFlowApi {
    // Health
    @GET("health")
    suspend fun health(): Response<ApiEnvelope<Map<String, Any>>>

    // Auth
    @POST("api/v1/auth/register")
    suspend fun register(@Body body: Map<String, @JvmSuppressWildcards Any?>): Response<ApiEnvelope<AuthPayloadDto>>

    @POST("api/v1/auth/login")
    suspend fun login(@Body body: Map<String, @JvmSuppressWildcards Any?>): Response<ApiEnvelope<AuthPayloadDto>>

    @POST("api/v1/auth/refresh")
    suspend fun refresh(@Body body: Map<String, String>): Response<ApiEnvelope<AuthPayloadDto>>

    @POST("api/v1/auth/logout")
    suspend fun logout(@Body body: Map<String, String>): Response<ApiEnvelope<Map<String, Boolean>>>

    @POST("api/v1/auth/logout-all")
    suspend fun logoutAll(): Response<ApiEnvelope<Map<String, Boolean>>>

    @POST("api/v1/auth/verify-email")
    suspend fun verifyEmail(@Body body: Map<String, String>): Response<ApiEnvelope<Map<String, Any>>>

    @POST("api/v1/auth/forgot-password")
    suspend fun forgotPassword(@Body body: Map<String, String>): Response<ApiEnvelope<Map<String, Any>>>

    @POST("api/v1/auth/reset-password")
    suspend fun resetPassword(@Body body: Map<String, String>): Response<ApiEnvelope<Map<String, Any>>>

    @POST("api/v1/auth/change-password")
    suspend fun changePassword(@Body body: Map<String, String>): Response<ApiEnvelope<Map<String, Any>>>

    @GET("api/v1/auth/sessions")
    suspend fun listSessions(): Response<ApiEnvelope<List<SessionDto>>>

    @DELETE("api/v1/auth/sessions/{sessionId}")
    suspend fun revokeSession(@Path("sessionId") sessionId: String): Response<ApiEnvelope<Map<String, Boolean>>>

    // Users
    @GET("api/v1/users/me")
    suspend fun getMe(): Response<ApiEnvelope<UserProfilePayloadDto>>

    @PATCH("api/v1/users/me")
    suspend fun updateMe(@Body body: Map<String, @JvmSuppressWildcards Any?>): Response<ApiEnvelope<UserDto>>

    @DELETE("api/v1/users/me")
    suspend fun deleteMe(): Response<ApiEnvelope<Map<String, Boolean>>>

    // Workspaces
    @GET("api/v1/workspaces")
    suspend fun listWorkspaces(): Response<ApiEnvelope<List<WorkspaceDto>>>

    @POST("api/v1/workspaces")
    suspend fun createWorkspace(@Body body: Map<String, @JvmSuppressWildcards Any?>): Response<ApiEnvelope<WorkspaceDto>>

    @PATCH("api/v1/workspaces/{workspaceId}")
    suspend fun updateWorkspace(
        @Path("workspaceId") workspaceId: String,
        @Body body: Map<String, @JvmSuppressWildcards Any?>,
    ): Response<ApiEnvelope<WorkspaceDto>>

    @DELETE("api/v1/workspaces/{workspaceId}")
    suspend fun deleteWorkspace(@Path("workspaceId") workspaceId: String): Response<ApiEnvelope<Map<String, Boolean>>>

    @POST("api/v1/workspaces/{workspaceId}/leave")
    suspend fun leaveWorkspace(@Path("workspaceId") workspaceId: String): Response<ApiEnvelope<Map<String, Boolean>>>

    @GET("api/v1/workspaces/{workspaceId}/members")
    suspend fun listMembers(@Path("workspaceId") workspaceId: String): Response<ApiEnvelope<List<WorkspaceMemberDto>>>

    @PATCH("api/v1/workspaces/{workspaceId}/members/{userId}")
    suspend fun updateMemberRole(
        @Path("workspaceId") workspaceId: String,
        @Path("userId") userId: String,
        @Body body: Map<String, String>,
    ): Response<ApiEnvelope<Map<String, Any>>>

    @DELETE("api/v1/workspaces/{workspaceId}/members/{userId}")
    suspend fun removeMember(
        @Path("workspaceId") workspaceId: String,
        @Path("userId") userId: String,
    ): Response<ApiEnvelope<Map<String, Boolean>>>

    @GET("api/v1/workspaces/{workspaceId}/invitations")
    suspend fun listWorkspaceInvitations(@Path("workspaceId") workspaceId: String): Response<ApiEnvelope<List<InvitationDto>>>

    @POST("api/v1/workspaces/{workspaceId}/invitations")
    suspend fun inviteMember(
        @Path("workspaceId") workspaceId: String,
        @Body body: Map<String, String>,
    ): Response<ApiEnvelope<InvitationDto>>

    @GET("api/v1/workspaces/invitations/mine")
    suspend fun listMyInvitations(): Response<ApiEnvelope<List<InvitationDto>>>

    @POST("api/v1/workspaces/invitations/{token}/accept")
    suspend fun acceptInvitation(@Path("token") token: String): Response<ApiEnvelope<Map<String, String>>>

    @POST("api/v1/workspaces/invitations/{token}/reject")
    suspend fun rejectInvitation(@Path("token") token: String): Response<ApiEnvelope<Map<String, String>>>

    // Projects
    @GET("api/v1/workspaces/{workspaceId}/projects")
    suspend fun listProjects(@Path("workspaceId") workspaceId: String): Response<ApiEnvelope<List<ProjectDto>>>

    @POST("api/v1/workspaces/{workspaceId}/projects")
    suspend fun createProject(
        @Path("workspaceId") workspaceId: String,
        @Body body: Map<String, @JvmSuppressWildcards Any?>,
    ): Response<ApiEnvelope<ProjectDto>>

    @GET("api/v1/projects/{projectId}")
    suspend fun getProject(@Path("projectId") projectId: String): Response<ApiEnvelope<ProjectDto>>

    @PATCH("api/v1/projects/{projectId}")
    suspend fun updateProject(
        @Path("projectId") projectId: String,
        @Body body: Map<String, @JvmSuppressWildcards Any?>,
    ): Response<ApiEnvelope<ProjectDto>>

    @DELETE("api/v1/projects/{projectId}")
    suspend fun deleteProject(@Path("projectId") projectId: String): Response<ApiEnvelope<Map<String, Boolean>>>

    @GET("api/v1/projects/{projectId}/activity")
    suspend fun getProjectActivity(@Path("projectId") projectId: String): Response<ApiEnvelope<List<ActivityDto>>>

    // Tasks
    @GET("api/v1/workspaces/{workspaceId}/tasks")
    suspend fun listWorkspaceTasks(
        @Path("workspaceId") workspaceId: String,
        @Query("status") status: String? = null,
        @Query("priority") priority: String? = null,
        @Query("search") search: String? = null,
    ): Response<ApiEnvelope<List<TaskDto>>>

    @GET("api/v1/projects/{projectId}/tasks")
    suspend fun listProjectTasks(
        @Path("projectId") projectId: String,
        @Query("status") status: String? = null,
        @Query("priority") priority: String? = null,
        @Query("search") search: String? = null,
    ): Response<ApiEnvelope<List<TaskDto>>>

    @POST("api/v1/projects/{projectId}/tasks")
    suspend fun createTask(
        @Path("projectId") projectId: String,
        @Body body: Map<String, @JvmSuppressWildcards Any?>,
    ): Response<ApiEnvelope<TaskDto>>

    @GET("api/v1/tasks/{taskId}")
    suspend fun getTask(@Path("taskId") taskId: String): Response<ApiEnvelope<TaskDto>>

    @PATCH("api/v1/tasks/{taskId}")
    suspend fun updateTask(
        @Path("taskId") taskId: String,
        @Body body: Map<String, @JvmSuppressWildcards Any?>,
    ): Response<ApiEnvelope<TaskDto>>

    @DELETE("api/v1/tasks/{taskId}")
    suspend fun deleteTask(@Path("taskId") taskId: String): Response<ApiEnvelope<Map<String, Boolean>>>

    @POST("api/v1/tasks/{taskId}/duplicate")
    suspend fun duplicateTask(@Path("taskId") taskId: String): Response<ApiEnvelope<TaskDto>>

    @POST("api/v1/tasks/{taskId}/subtasks")
    suspend fun createSubtask(
        @Path("taskId") taskId: String,
        @Body body: Map<String, @JvmSuppressWildcards Any?>,
    ): Response<ApiEnvelope<TaskDto>>

    @POST("api/v1/tasks/{taskId}/comments")
    suspend fun createComment(
        @Path("taskId") taskId: String,
        @Body body: Map<String, @JvmSuppressWildcards Any?>,
    ): Response<ApiEnvelope<CommentDto>>

    @POST("api/v1/comments/{commentId}/reactions")
    suspend fun toggleReaction(
        @Path("commentId") commentId: String,
        @Body body: Map<String, String>,
    ): Response<ApiEnvelope<Map<String, Boolean>>>

    // Attachments
    @Multipart
    @POST("api/v1/attachments/upload")
    suspend fun uploadAttachment(
        @Part("workspaceId") workspaceId: RequestBody,
        @Part("taskId") taskId: RequestBody?,
        @Part file: MultipartBody.Part,
    ): Response<ApiEnvelope<AttachmentDto>>

    @GET("api/v1/attachments/{attachmentId}/download-url")
    suspend fun getAttachmentDownloadUrl(@Path("attachmentId") attachmentId: String): Response<ApiEnvelope<DownloadUrlDto>>

    // Chat
    @GET("api/v1/workspaces/{workspaceId}/conversations")
    suspend fun listConversations(@Path("workspaceId") workspaceId: String): Response<ApiEnvelope<List<ConversationDto>>>

    @POST("api/v1/workspaces/{workspaceId}/conversations")
    suspend fun createConversation(
        @Path("workspaceId") workspaceId: String,
        @Body body: Map<String, @JvmSuppressWildcards Any?>,
    ): Response<ApiEnvelope<ConversationDto>>

    @GET("api/v1/conversations/{conversationId}/messages")
    suspend fun listMessages(@Path("conversationId") conversationId: String): Response<ApiEnvelope<List<MessageDto>>>

    @POST("api/v1/conversations/{conversationId}/messages")
    suspend fun sendMessage(
        @Path("conversationId") conversationId: String,
        @Body body: Map<String, String>,
    ): Response<ApiEnvelope<MessageDto>>

    @POST("api/v1/conversations/{conversationId}/read")
    suspend fun markConversationRead(@Path("conversationId") conversationId: String): Response<ApiEnvelope<Map<String, Boolean>>>

    // Notifications
    @GET("api/v1/notifications")
    suspend fun listNotifications(): Response<ApiEnvelope<NotificationListPayloadDto>>

    @PATCH("api/v1/notifications/{notificationId}/read")
    suspend fun markNotificationRead(@Path("notificationId") notificationId: String): Response<ApiEnvelope<NotificationDto>>

    @POST("api/v1/notifications/read-all")
    suspend fun markAllNotificationsRead(): Response<ApiEnvelope<Map<String, Boolean>>>

    @GET("api/v1/notifications/preferences")
    suspend fun getNotificationPreferences(): Response<ApiEnvelope<NotificationPrefDto>>

    @PATCH("api/v1/notifications/preferences")
    suspend fun updateNotificationPreferences(@Body body: Map<String, Boolean>): Response<ApiEnvelope<NotificationPrefDto>>

    @POST("api/v1/notifications/devices")
    suspend fun registerDeviceToken(@Body body: Map<String, String>): Response<ApiEnvelope<Map<String, Any>>>

    // Analytics & Search
    @GET("api/v1/workspaces/{workspaceId}/analytics")
    suspend fun getAnalytics(
        @Path("workspaceId") workspaceId: String,
        @Query("projectId") projectId: String? = null,
    ): Response<ApiEnvelope<AnalyticsPayloadDto>>

    @GET("api/v1/workspaces/{workspaceId}/search")
    suspend fun searchWorkspace(
        @Path("workspaceId") workspaceId: String,
        @Query("q") query: String,
    ): Response<ApiEnvelope<SearchResultDto>>
}
