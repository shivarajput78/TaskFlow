package com.example.feature.chat

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.core.common.AppResult
import com.example.core.database.ConversationEntity
import com.example.core.database.MessageEntity
import com.example.core.network.RealtimeEvent
import com.example.core.network.SocketManager
import com.example.core.network.WorkspaceMemberDto
import com.example.core.security.SecureTokenStore
import com.example.data.ChatRepository
import com.example.data.WorkspaceRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

data class ChatUiState(
    val isLoading: Boolean = false,
    val error: String? = null,
    val members: List<WorkspaceMemberDto> = emptyList(),
    val typingUserName: String? = null,
)

@OptIn(ExperimentalCoroutinesApi::class)
class ChatViewModel(
    private val chatRepository: ChatRepository,
    private val workspaceRepository: WorkspaceRepository,
    private val tokenStore: SecureTokenStore,
    private val socketManager: SocketManager,
) : ViewModel() {

    private val _uiState = MutableStateFlow(ChatUiState())
    val uiState: StateFlow<ChatUiState> = _uiState.asStateFlow()

    val conversations: StateFlow<List<ConversationEntity>> = tokenStore.activeWorkspaceId
        .flatMapLatest { wsId ->
            if (wsId == null) flowOf(emptyList()) else chatRepository.observeConversations(wsId)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun refreshConversations() {
        val wsId = tokenStore.activeWorkspaceId.value ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, error = null) }
            val convRes = chatRepository.refreshConversations(wsId)
            val memRes = workspaceRepository.listMembers(wsId)
            _uiState.update {
                it.copy(
                    isLoading = false,
                    members = (memRes as? AppResult.Success)?.data ?: it.members,
                    error = (convRes as? AppResult.Error)?.message,
                )
            }
        }
    }

    fun createConversation(type: String, name: String?, memberIds: List<String>, onCreated: (String, String) -> Unit) {
        val wsId = tokenStore.activeWorkspaceId.value ?: return
        viewModelScope.launch {
            when (val res = chatRepository.createConversation(wsId, type, name, memberIds)) {
                is AppResult.Success -> {
                    onCreated(res.data.id, res.data.name ?: "Direct Message")
                }
                is AppResult.Error -> _uiState.update { it.copy(error = res.message) }
            }
        }
    }

    fun observeMessages(conversationId: String): Flow<List<MessageEntity>> =
        chatRepository.observeMessages(conversationId)

    fun openConversation(conversationId: String) {
        socketManager.joinConversation(conversationId)
        viewModelScope.launch {
            chatRepository.refreshMessages(conversationId)
        }
        viewModelScope.launch {
            socketManager.events.collect { ev ->
                when (ev) {
                    is RealtimeEvent.ChatMessageReceived -> {
                        if (ev.conversationId == conversationId) {
                            chatRepository.refreshMessages(conversationId)
                        }
                    }
                    is RealtimeEvent.TypingChanged -> {
                        if (ev.conversationId == conversationId && ev.userId != tokenStore.getUserId()) {
                            _uiState.update {
                                it.copy(typingUserName = if (ev.isTyping) ev.fullName else null)
                            }
                        }
                    }
                    else -> Unit
                }
            }
        }
    }

    fun sendMessage(conversationId: String, body: String) {
        if (body.trim().isEmpty()) return
        socketManager.emitTyping(conversationId, false)
        viewModelScope.launch {
            when (val res = chatRepository.sendMessage(conversationId, body)) {
                is AppResult.Success -> Unit
                is AppResult.Error -> _uiState.update { it.copy(error = res.message) }
            }
        }
    }

    fun notifyTyping(conversationId: String, isTyping: Boolean) {
        socketManager.emitTyping(conversationId, isTyping)
    }

    companion object {
        fun factory(
            chatRepository: ChatRepository,
            workspaceRepository: WorkspaceRepository,
            tokenStore: SecureTokenStore,
            socketManager: SocketManager,
        ) = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T =
                ChatViewModel(chatRepository, workspaceRepository, tokenStore, socketManager) as T
        }
    }
}
