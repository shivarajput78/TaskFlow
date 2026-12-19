package com.example.core.network

import com.example.core.security.SecureTokenStore
import io.socket.client.IO
import io.socket.client.Socket
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject

sealed interface RealtimeEvent {
    data class TaskUpdated(val projectId: String) : RealtimeEvent
    data class CommentAdded(val taskId: String) : RealtimeEvent
    data class ChatMessageReceived(val conversationId: String, val senderName: String, val body: String) : RealtimeEvent
    data class TypingChanged(val conversationId: String, val userId: String, val fullName: String, val isTyping: Boolean) : RealtimeEvent
    data class NotificationReceived(val title: String, val body: String) : RealtimeEvent
    data class PresenceChanged(val workspaceId: String, val onlineUserIds: List<String>) : RealtimeEvent
}

class SocketManager(private val tokenStore: SecureTokenStore) {
    private var socket: Socket? = null

    private val _connected = MutableStateFlow(false)
    val connected: StateFlow<Boolean> = _connected.asStateFlow()

    private val _events = MutableSharedFlow<RealtimeEvent>(extraBufferCapacity = 64)
    val events: SharedFlow<RealtimeEvent> = _events.asSharedFlow()

    fun connect() {
        val token = tokenStore.getAccessToken() ?: return
        disconnect()
        if (tokenStore.isLocalMode()) {
            _connected.value = true
            return
        }
        val url = tokenStore.serverBaseUrl.value.trimEnd('/')
        val opts = IO.Options.builder()
            .setAuth(mapOf("token" to token))
            .setReconnection(true)
            .setReconnectionAttempts(8)
            .setReconnectionDelay(1500)
            .build()

        runCatching {
            val s = IO.socket(url, opts)
            s.on(Socket.EVENT_CONNECT) {
                _connected.value = true
                tokenStore.activeWorkspaceId.value?.let { joinWorkspace(it) }
            }
            s.on(Socket.EVENT_DISCONNECT) {
                _connected.value = false
            }
            s.on("task:created") { args -> emitTaskEvent(args) }
            s.on("task:updated") { args -> emitTaskEvent(args) }
            s.on("task:moved") { args -> emitTaskEvent(args) }
            s.on("task:deleted") { args -> emitTaskEvent(args) }
            s.on("comment:created") { args ->
                val obj = args.firstOrNull() as? JSONObject
                val taskId = obj?.optString("taskId").orEmpty()
                if (taskId.isNotEmpty()) _events.tryEmit(RealtimeEvent.CommentAdded(taskId))
            }
            s.on("chat:message") { args ->
                val obj = args.firstOrNull() as? JSONObject ?: return@on
                val convId = obj.optString("conversationId")
                val body = obj.optString("body")
                val senderName = obj.optJSONObject("sender")?.optString("fullName") ?: "Teammate"
                if (convId.isNotEmpty()) {
                    _events.tryEmit(RealtimeEvent.ChatMessageReceived(convId, senderName, body))
                }
            }
            s.on("chat:typing") { args ->
                val obj = args.firstOrNull() as? JSONObject ?: return@on
                _events.tryEmit(
                    RealtimeEvent.TypingChanged(
                        conversationId = obj.optString("conversationId"),
                        userId = obj.optString("userId"),
                        fullName = obj.optString("fullName"),
                        isTyping = obj.optBoolean("isTyping"),
                    ),
                )
            }
            s.on("notification:new") { args ->
                val obj = args.firstOrNull() as? JSONObject ?: return@on
                _events.tryEmit(
                    RealtimeEvent.NotificationReceived(
                        title = obj.optString("title"),
                        body = obj.optString("body"),
                    ),
                )
            }
            s.on("presence:update") { args ->
                val obj = args.firstOrNull() as? JSONObject ?: return@on
                val wsId = obj.optString("workspaceId")
                val arr = obj.optJSONArray("onlineUserIds")
                val ids = buildList {
                    if (arr != null) {
                        for (i in 0 until arr.length()) add(arr.optString(i))
                    }
                }
                _events.tryEmit(RealtimeEvent.PresenceChanged(wsId, ids))
            }
            s.connect()
            socket = s
        }
    }

    private fun emitTaskEvent(args: Array<Any>) {
        val obj = args.firstOrNull() as? JSONObject
        val projectId = obj?.optString("projectId").orEmpty()
        _events.tryEmit(RealtimeEvent.TaskUpdated(projectId))
    }

    fun joinWorkspace(workspaceId: String) {
        socket?.emit("join:workspace", workspaceId)
    }

    fun joinProject(projectId: String) {
        socket?.emit("join:project", projectId)
    }

    fun joinConversation(conversationId: String) {
        socket?.emit("join:conversation", conversationId)
    }

    fun emitTyping(conversationId: String, isTyping: Boolean) {
        val payload = JSONObject().apply {
            put("conversationId", conversationId)
            put("isTyping", isTyping)
        }
        socket?.emit("chat:typing", payload)
    }

    fun emitLocal(event: RealtimeEvent) {
        _events.tryEmit(event)
    }

    fun disconnect() {
        socket?.disconnect()
        socket?.off()
        socket = null
        _connected.value = false
    }
}
