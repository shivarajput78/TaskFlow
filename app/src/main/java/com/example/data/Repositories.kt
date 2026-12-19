package com.example.data

import android.content.Context
import com.example.core.common.AppResult
import com.example.core.database.*
import com.example.core.network.*
import com.example.core.security.SecureTokenStore
import com.example.core.sync.SyncWorker
import com.example.core.sync.toEntity
import com.squareup.moshi.Moshi
import kotlinx.coroutines.flow.Flow
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import retrofit2.Response
import java.io.IOException

suspend inline fun <T> safeApiCall(
    moshi: Moshi,
    crossinline block: suspend () -> Response<ApiEnvelope<T>>,
): AppResult<T> {
    return try {
        val resp = block()
        val body = resp.body()
        if (resp.isSuccessful && body?.success == true && body.data != null) {
            AppResult.Success(body.data)
        } else {
            val errJson = resp.errorBody()?.string()
            val parsedError = errJson?.let {
                runCatching {
                    val obj = JSONObject(it).optJSONObject("error")
                    obj?.optString("message") to obj?.optString("code")
                }.getOrNull()
            }
            AppResult.Error(
                message = parsedError?.first ?: body?.error?.message ?: "Request failed (${resp.code()})",
                code = parsedError?.second ?: body?.error?.code,
                httpStatus = resp.code(),
            )
        }
    } catch (_: IOException) {
        AppResult.Error("Cannot reach TaskFlow server. Check connection or Server URL in Settings.", code = "NETWORK_ERROR")
    } catch (e: Exception) {
        AppResult.Error(e.message ?: "Unexpected error")
    }
}

class AuthRepository(
    private val api: TaskFlowApi,
    private val tokenStore: SecureTokenStore,
    private val database: TaskFlowDatabase,
    private val socketManager: SocketManager,
    private val moshi: Moshi,
) {
    val isAuthenticated = tokenStore.isAuthenticated

    suspend fun login(email: String, password: String): AppResult<AuthPayloadDto> {
        val res = safeApiCall(moshi) {
            api.login(mapOf("email" to email.trim(), "password" to password, "deviceName" to "TaskFlow Android"))
        }
        if (res is AppResult.Success) {
            persistAuth(res.data)
        }
        return res
    }

    suspend fun register(fullName: String, email: String, password: String, jobTitle: String?): AppResult<AuthPayloadDto> {
        val res = safeApiCall(moshi) {
            api.register(
                mapOf(
                    "fullName" to fullName.trim(),
                    "email" to email.trim(),
                    "password" to password,
                    "jobTitle" to jobTitle?.trim()?.ifBlank { null },
                    "deviceName" to "TaskFlow Android",
                ),
            )
        }
        if (res is AppResult.Success) {
            persistAuth(res.data)
        }
        return res
    }

    suspend fun forgotPassword(email: String): AppResult<Map<String, Any>> =
        safeApiCall(moshi) { api.forgotPassword(mapOf("email" to email.trim())) }

    suspend fun resetPassword(token: String, newPassword: String): AppResult<Map<String, Any>> =
        safeApiCall(moshi) { api.resetPassword(mapOf("token" to token.trim(), "newPassword" to newPassword)) }

    suspend fun verifyEmail(token: String): AppResult<Map<String, Any>> =
        safeApiCall(moshi) { api.verifyEmail(mapOf("token" to token.trim())) }

    suspend fun changePassword(currentPassword: String, newPassword: String): AppResult<Map<String, Any>> =
        safeApiCall(moshi) { api.changePassword(mapOf("currentPassword" to currentPassword, "newPassword" to newPassword)) }

    suspend fun getMe(): AppResult<UserProfilePayloadDto> = safeApiCall(moshi) { api.getMe() }

    suspend fun updateMe(fullName: String, jobTitle: String?): AppResult<UserDto> =
        safeApiCall(moshi) { api.updateMe(mapOf("fullName" to fullName.trim(), "jobTitle" to jobTitle?.trim())) }

    suspend fun listSessions(): AppResult<List<SessionDto>> = safeApiCall(moshi) { api.listSessions() }

    suspend fun revokeSession(sessionId: String): AppResult<Map<String, Boolean>> =
        safeApiCall(moshi) { api.revokeSession(sessionId) }

    suspend fun logout() {
        val rt = tokenStore.getRefreshToken()
        if (rt != null) {
            runCatching { api.logout(mapOf("refreshToken" to rt)) }
        }
        socketManager.disconnect()
        database.workspaceDao().clearAll()
        tokenStore.clearSession()
    }

    suspend fun logoutAll() {
        runCatching { api.logoutAll() }
        socketManager.disconnect()
        database.workspaceDao().clearAll()
        tokenStore.clearSession()
    }

    suspend fun deleteAccount(): AppResult<Map<String, Boolean>> {
        val res = safeApiCall(moshi) { api.deleteMe() }
        if (res is AppResult.Success) {
            socketManager.disconnect()
            database.workspaceDao().clearAll()
            tokenStore.clearSession()
        }
        return res
    }

    private fun persistAuth(payload: AuthPayloadDto) {
        tokenStore.saveSession(
            accessToken = payload.accessToken,
            refreshToken = payload.refreshToken,
            userId = payload.user.id,
            userEmail = payload.user.email,
            userFullName = payload.user.fullName,
        )
        socketManager.connect()
    }
}

class WorkspaceRepository(
    private val api: TaskFlowApi,
    private val dao: WorkspaceDao,
    private val tokenStore: SecureTokenStore,
    private val socketManager: SocketManager,
    private val moshi: Moshi,
) {
    fun observeWorkspaces(): Flow<List<WorkspaceEntity>> = dao.observeAll()

    suspend fun refreshWorkspaces(): AppResult<List<WorkspaceDto>> {
        val res = safeApiCall(moshi) { api.listWorkspaces() }
        if (res is AppResult.Success) {
            dao.upsertAll(res.data.map { it.toEntity() })
            val current = tokenStore.activeWorkspaceId.value
            if (current == null || res.data.none { it.id == current }) {
                val nextId = res.data.firstOrNull()?.id
                tokenStore.setActiveWorkspaceId(nextId)
                if (nextId != null) socketManager.joinWorkspace(nextId)
            }
        }
        return res
    }

    suspend fun createWorkspace(name: String, description: String?): AppResult<WorkspaceDto> {
        val res = safeApiCall(moshi) {
            api.createWorkspace(mapOf("name" to name.trim(), "description" to description?.trim()?.ifBlank { null }))
        }
        if (res is AppResult.Success) {
            dao.upsertAll(listOf(res.data.toEntity()))
            tokenStore.setActiveWorkspaceId(res.data.id)
            socketManager.joinWorkspace(res.data.id)
        }
        return res
    }

    suspend fun updateWorkspace(workspaceId: String, name: String, description: String?): AppResult<WorkspaceDto> =
        safeApiCall(moshi) { api.updateWorkspace(workspaceId, mapOf("name" to name.trim(), "description" to description)) }

    suspend fun listMembers(workspaceId: String): AppResult<List<WorkspaceMemberDto>> =
        safeApiCall(moshi) { api.listMembers(workspaceId) }

    suspend fun inviteMember(workspaceId: String, email: String, role: String): AppResult<InvitationDto> =
        safeApiCall(moshi) { api.inviteMember(workspaceId, mapOf("email" to email.trim(), "role" to role)) }

    suspend fun updateMemberRole(workspaceId: String, userId: String, role: String): AppResult<Map<String, Any>> =
        safeApiCall(moshi) { api.updateMemberRole(workspaceId, userId, mapOf("role" to role)) }

    suspend fun removeMember(workspaceId: String, userId: String): AppResult<Map<String, Boolean>> =
        safeApiCall(moshi) { api.removeMember(workspaceId, userId) }

    suspend fun listMyInvitations(): AppResult<List<InvitationDto>> =
        safeApiCall(moshi) { api.listMyInvitations() }

    suspend fun respondInvitation(token: String, accept: Boolean): AppResult<Map<String, String>> =
        safeApiCall(moshi) { if (accept) api.acceptInvitation(token) else api.rejectInvitation(token) }

    suspend fun leaveWorkspace(workspaceId: String): AppResult<Map<String, Boolean>> =
        safeApiCall(moshi) { api.leaveWorkspace(workspaceId) }
}

class ProjectRepository(
    private val api: TaskFlowApi,
    private val dao: ProjectDao,
    private val moshi: Moshi,
) {
    fun observeProjects(workspaceId: String): Flow<List<ProjectEntity>> = dao.observeByWorkspace(workspaceId)
    fun observeProject(projectId: String): Flow<ProjectEntity?> = dao.observeById(projectId)

    suspend fun refreshProjects(workspaceId: String): AppResult<List<ProjectDto>> {
        val res = safeApiCall(moshi) { api.listProjects(workspaceId) }
        if (res is AppResult.Success) {
            dao.upsertAll(res.data.map { it.toEntity() })
        }
        return res
    }

    suspend fun createProject(
        workspaceId: String,
        name: String,
        description: String?,
        colorHex: String,
        priority: String,
    ): AppResult<ProjectDto> {
        val res = safeApiCall(moshi) {
            api.createProject(
                workspaceId,
                mapOf(
                    "name" to name.trim(),
                    "description" to description?.trim()?.ifBlank { null },
                    "colorHex" to colorHex,
                    "priority" to priority,
                ),
            )
        }
        if (res is AppResult.Success) {
            dao.upsert(res.data.toEntity())
        }
        return res
    }

    suspend fun getProjectDetail(projectId: String): AppResult<ProjectDto> =
        safeApiCall(moshi) { api.getProject(projectId) }

    suspend fun updateProjectStatus(projectId: String, status: String): AppResult<ProjectDto> {
        val res = safeApiCall(moshi) { api.updateProject(projectId, mapOf("status" to status)) }
        if (res is AppResult.Success) dao.upsert(res.data.toEntity())
        return res
    }

    suspend fun deleteProject(projectId: String): AppResult<Map<String, Boolean>> {
        val res = safeApiCall(moshi) { api.deleteProject(projectId) }
        if (res is AppResult.Success) dao.deleteById(projectId)
        return res
    }

    suspend fun getProjectActivity(projectId: String): AppResult<List<ActivityDto>> =
        safeApiCall(moshi) { api.getProjectActivity(projectId) }
}

class TaskRepository(
    private val context: Context,
    private val api: TaskFlowApi,
    private val taskDao: TaskDao,
    private val pendingSyncOpDao: PendingSyncOpDao,
    private val moshi: Moshi,
) {
    fun observeProjectTasks(projectId: String): Flow<List<TaskEntity>> = taskDao.observeByProject(projectId)
    fun observeWorkspaceTasks(workspaceId: String): Flow<List<TaskEntity>> = taskDao.observeByWorkspace(workspaceId)
    fun observePendingCount(): Flow<Int> = pendingSyncOpDao.observePendingCount()

    suspend fun refreshProjectTasks(projectId: String): AppResult<List<TaskDto>> {
        val res = safeApiCall(moshi) { api.listProjectTasks(projectId) }
        if (res is AppResult.Success) {
            taskDao.upsertAll(res.data.map { it.toEntity() })
        }
        return res
    }

    suspend fun refreshWorkspaceTasks(workspaceId: String): AppResult<List<TaskDto>> {
        val res = safeApiCall(moshi) { api.listWorkspaceTasks(workspaceId) }
        if (res is AppResult.Success) {
            taskDao.upsertAll(res.data.map { it.toEntity() })
        }
        return res
    }

    suspend fun createTask(
        projectId: String,
        title: String,
        description: String?,
        status: String,
        priority: String,
        dueDateIso: String?,
        estimatedMinutes: Int?,
        assigneeIds: List<String>,
    ): AppResult<TaskDto> {
        val res = safeApiCall(moshi) {
            api.createTask(
                projectId,
                mapOf(
                    "title" to title.trim(),
                    "description" to description?.trim()?.ifBlank { null },
                    "status" to status,
                    "priority" to priority,
                    "dueDate" to dueDateIso,
                    "estimatedMinutes" to estimatedMinutes,
                    "assigneeIds" to assigneeIds,
                ),
            )
        }
        if (res is AppResult.Success) {
            taskDao.upsert(res.data.toEntity())
        }
        return res
    }

    suspend fun getTaskDetail(taskId: String): AppResult<TaskDto> {
        val res = safeApiCall(moshi) { api.getTask(taskId) }
        if (res is AppResult.Success) {
            taskDao.upsert(res.data.toEntity())
        }
        return res
    }

    suspend fun moveTaskStatus(task: TaskEntity, newStatus: String): AppResult<TaskDto> {
        // Optimistic local update
        val optimistic = task.copy(status = newStatus, pendingSync = true)
        taskDao.upsert(optimistic)

        val res = safeApiCall(moshi) {
            api.updateTask(task.id, mapOf("status" to newStatus, "version" to task.version))
        }
        return when (res) {
            is AppResult.Success -> {
                taskDao.upsert(res.data.toEntity(pendingSync = false))
                res
            }
            is AppResult.Error -> {
                if (res.code == "NETWORK_ERROR") {
                    // Queue offline change for WorkManager sync
                    val payload = JSONObject().apply {
                        put("status", newStatus)
                        put("version", task.version)
                    }
                    pendingSyncOpDao.insert(
                        PendingSyncOpEntity(
                            opType = "UPDATE_TASK",
                            targetId = task.id,
                            payloadJson = payload.toString(),
                        ),
                    )
                    SyncWorker.enqueue(context)
                    res
                } else {
                    // Rollback on conflict or authorization error
                    taskDao.upsert(task.copy(pendingSync = false))
                    res
                }
            }
        }
    }

    suspend fun updateTask(
        taskId: String,
        version: Int,
        title: String,
        description: String?,
        status: String,
        priority: String,
        actualMinutes: Int?,
    ): AppResult<TaskDto> {
        val body = buildMap<String, Any?> {
            put("version", version)
            put("title", title.trim())
            put("description", description?.trim()?.ifBlank { null })
            put("status", status)
            put("priority", priority)
            if (actualMinutes != null) put("actualMinutes", actualMinutes)
        }
        val res = safeApiCall(moshi) { api.updateTask(taskId, body) }
        if (res is AppResult.Success) {
            taskDao.upsert(res.data.toEntity(pendingSync = false))
        }
        return res
    }

    suspend fun deleteTask(taskId: String): AppResult<Map<String, Boolean>> {
        val res = safeApiCall(moshi) { api.deleteTask(taskId) }
        if (res is AppResult.Success) taskDao.deleteById(taskId)
        return res
    }

    suspend fun duplicateTask(taskId: String): AppResult<TaskDto> {
        val res = safeApiCall(moshi) { api.duplicateTask(taskId) }
        if (res is AppResult.Success) taskDao.upsert(res.data.toEntity())
        return res
    }

    suspend fun addSubtask(parentTaskId: String, title: String): AppResult<TaskDto> =
        safeApiCall(moshi) { api.createSubtask(parentTaskId, mapOf("title" to title.trim())) }

    suspend fun toggleSubtaskDone(subtask: TaskDto): AppResult<TaskDto> {
        val next = if (subtask.status == "DONE") "TODO" else "DONE"
        return safeApiCall(moshi) {
            api.updateTask(subtask.id, mapOf("status" to next, "version" to subtask.version))
        }
    }

    suspend fun addComment(taskId: String, body: String): AppResult<CommentDto> =
        safeApiCall(moshi) { api.createComment(taskId, mapOf("body" to body.trim())) }

    suspend fun toggleReaction(commentId: String, emoji: String): AppResult<Map<String, Boolean>> =
        safeApiCall(moshi) { api.toggleReaction(commentId, mapOf("emoji" to emoji)) }

    suspend fun uploadAttachment(
        workspaceId: String,
        taskId: String,
        fileName: String,
        mimeType: String,
        bytes: ByteArray,
    ): AppResult<AttachmentDto> {
        val wsPart = workspaceId.toRequestBody("text/plain".toMediaTypeOrNull())
        val taskPart = taskId.toRequestBody("text/plain".toMediaTypeOrNull())
        val fileBody = bytes.toRequestBody(mimeType.toMediaTypeOrNull())
        val filePart = MultipartBody.Part.createFormData("file", fileName, fileBody)
        return safeApiCall(moshi) { api.uploadAttachment(wsPart, taskPart, filePart) }
    }

    suspend fun getDownloadUrl(attachmentId: String): AppResult<DownloadUrlDto> =
        safeApiCall(moshi) { api.getAttachmentDownloadUrl(attachmentId) }
}

class ChatRepository(
    private val api: TaskFlowApi,
    private val chatDao: ChatDao,
    private val moshi: Moshi,
) {
    fun observeConversations(workspaceId: String): Flow<List<ConversationEntity>> =
        chatDao.observeConversations(workspaceId)

    fun observeMessages(conversationId: String): Flow<List<MessageEntity>> =
        chatDao.observeMessages(conversationId)

    suspend fun refreshConversations(workspaceId: String): AppResult<List<ConversationDto>> {
        val res = safeApiCall(moshi) { api.listConversations(workspaceId) }
        if (res is AppResult.Success) {
            chatDao.upsertConversations(res.data.map { it.toEntity() })
        }
        return res
    }

    suspend fun createConversation(
        workspaceId: String,
        type: String,
        name: String?,
        memberIds: List<String>,
    ): AppResult<ConversationDto> {
        val res = safeApiCall(moshi) {
            api.createConversation(
                workspaceId,
                mapOf("type" to type, "name" to name?.trim()?.ifBlank { null }, "memberIds" to memberIds),
            )
        }
        if (res is AppResult.Success) chatDao.upsertConversations(listOf(res.data.toEntity()))
        return res
    }

    suspend fun refreshMessages(conversationId: String): AppResult<List<MessageDto>> {
        val res = safeApiCall(moshi) { api.listMessages(conversationId) }
        if (res is AppResult.Success) {
            chatDao.upsertMessages(res.data.reversed().map { it.toEntity() })
            runCatching { api.markConversationRead(conversationId) }
        }
        return res
    }

    suspend fun sendMessage(conversationId: String, body: String): AppResult<MessageDto> {
        val res = safeApiCall(moshi) { api.sendMessage(conversationId, mapOf("body" to body.trim())) }
        if (res is AppResult.Success) {
            chatDao.upsertMessage(res.data.toEntity())
        }
        return res
    }
}

class NotificationRepository(
    private val api: TaskFlowApi,
    private val dao: NotificationDao,
    private val moshi: Moshi,
) {
    fun observeNotifications(): Flow<List<NotificationEntity>> = dao.observeAll()
    fun observeUnreadCount(): Flow<Int> = dao.observeUnreadCount()

    suspend fun refreshNotifications(): AppResult<NotificationListPayloadDto> {
        val res = safeApiCall(moshi) { api.listNotifications() }
        if (res is AppResult.Success) {
            dao.upsertAll(res.data.items.map { it.toEntity() })
        }
        return res
    }

    suspend fun markRead(notificationId: String): AppResult<NotificationDto> {
        dao.markRead(notificationId)
        return safeApiCall(moshi) { api.markNotificationRead(notificationId) }
    }

    suspend fun markAllRead(): AppResult<Map<String, Boolean>> {
        dao.markAllRead()
        return safeApiCall(moshi) { api.markAllNotificationsRead() }
    }

    suspend fun getPreferences(): AppResult<NotificationPrefDto> =
        safeApiCall(moshi) { api.getNotificationPreferences() }

    suspend fun updatePreferences(prefs: Map<String, Boolean>): AppResult<NotificationPrefDto> =
        safeApiCall(moshi) { api.updateNotificationPreferences(prefs) }
}

class AnalyticsRepository(
    private val api: TaskFlowApi,
    private val moshi: Moshi,
) {
    suspend fun fetchAnalytics(workspaceId: String, projectId: String? = null): AppResult<AnalyticsPayloadDto> =
        safeApiCall(moshi) { api.getAnalytics(workspaceId, projectId) }

    suspend fun searchWorkspace(workspaceId: String, query: String): AppResult<SearchResultDto> =
        safeApiCall(moshi) { api.searchWorkspace(workspaceId, query) }
}
