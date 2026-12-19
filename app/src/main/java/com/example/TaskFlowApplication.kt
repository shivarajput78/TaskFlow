package com.example

import android.app.Application
import android.content.Context
import com.example.core.common.NetworkMonitor
import com.example.core.database.TaskFlowDatabase
import com.example.core.network.NetworkFactory
import com.example.core.network.SocketManager
import com.example.core.network.TaskFlowApi
import com.example.core.security.SecureTokenStore
import com.example.data.*

class AppContainer(context: Context) {
    val tokenStore = SecureTokenStore(context)
    val networkMonitor = NetworkMonitor(context)
    val database = TaskFlowDatabase.build(context)
    val moshi = NetworkFactory.createMoshi()
    val socketManager = SocketManager(tokenStore)
    val api: TaskFlowApi = NetworkFactory.createApi(context, tokenStore, socketManager)

    val authRepository = AuthRepository(api, tokenStore, database, socketManager, moshi)
    val workspaceRepository = WorkspaceRepository(api, database.workspaceDao(), tokenStore, socketManager, moshi)
    val projectRepository = ProjectRepository(api, database.projectDao(), moshi)
    val taskRepository = TaskRepository(context, api, database.taskDao(), database.pendingSyncOpDao(), moshi)
    val chatRepository = ChatRepository(api, database.chatDao(), moshi)
    val notificationRepository = NotificationRepository(api, database.notificationDao(), moshi)
    val analyticsRepository = AnalyticsRepository(api, moshi)
}

class TaskFlowApplication : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        if (container.tokenStore.getAccessToken() != null) {
            container.socketManager.connect()
        }
    }
}
