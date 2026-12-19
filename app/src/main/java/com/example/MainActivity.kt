package com.example

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.example.core.designsystem.OfflineBanner
import com.example.core.designsystem.TaskFlowTheme
import com.example.core.navigation.*
import com.example.core.sync.SyncWorker
import com.example.feature.auth.*
import com.example.feature.chat.ChatConversationScreen
import com.example.feature.chat.ChatListScreen
import com.example.feature.chat.ChatViewModel
import com.example.feature.dashboard.*
import com.example.feature.notifications.NotificationPrefsScreen
import com.example.feature.notifications.NotificationsScreen
import com.example.feature.notifications.NotificationsViewModel
import com.example.feature.profile.*
import com.example.feature.project.ProjectDetailScreen
import com.example.feature.project.ProjectListScreen
import com.example.feature.project.ProjectViewModel
import com.example.feature.task.AttachmentViewerScreen
import com.example.feature.task.TaskDetailScreen
import com.example.feature.task.TaskViewModel
import com.example.feature.workspace.*

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val container = (application as TaskFlowApplication).container

        setContent {
            val darkOverride by container.tokenStore.darkThemeOverride.collectAsStateWithLifecycle()
            val isDark = darkOverride ?: isSystemInDarkTheme()

            TaskFlowTheme(darkTheme = isDark) {
                TaskFlowRootApp(container = container)
            }
        }
    }
}

private data class TopNavTab(
    val route: Any,
    val label: String,
    val icon: ImageVector,
)

@Composable
fun TaskFlowRootApp(container: AppContainer) {
    val context = LocalContext.current
    val navController = rememberNavController()
    val isAuthenticated by container.tokenStore.isAuthenticated.collectAsStateWithLifecycle()
    val activeWorkspaceId by container.tokenStore.activeWorkspaceId.collectAsStateWithLifecycle()
    val isOnline by container.networkMonitor.isOnlineFlow.collectAsStateWithLifecycle(initialValue = true)
    val pendingOpsCount by container.taskRepository.observePendingCount().collectAsStateWithLifecycle(initialValue = 0)

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { }

    LaunchedEffect(isAuthenticated) {
        if (isAuthenticated && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    LaunchedEffect(isOnline, pendingOpsCount) {
        if (isOnline && pendingOpsCount > 0) {
            SyncWorker.enqueue(context)
        }
    }

    val topTabs = remember {
        listOf(
            TopNavTab(DashboardRoute, "Dashboard", Icons.Rounded.Dashboard),
            TopNavTab(ProjectListRoute, "Projects", Icons.Rounded.FolderCopy),
            TopNavTab(CalendarRoute, "Calendar", Icons.Rounded.CalendarMonth),
            TopNavTab(ChatListRoute, "Chat", Icons.Rounded.Forum),
            TopNavTab(MoreHubRoute, "More", Icons.Rounded.GridView),
        )
    }

    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentDest = backStackEntry?.destination
    val showTopChrome = currentDest?.let { d ->
        d.hasRoute<DashboardRoute>() ||
            d.hasRoute<ProjectListRoute>() ||
            d.hasRoute<CalendarRoute>() ||
            d.hasRoute<ChatListRoute>() ||
            d.hasRoute<MoreHubRoute>()
    } ?: false

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 600.dp

        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            bottomBar = {
                if (showTopChrome && !useRail) {
                    NavigationBar {
                        topTabs.forEach { tab ->
                            val selected = when (tab.route) {
                                is DashboardRoute -> currentDest?.hasRoute<DashboardRoute>() == true
                                is ProjectListRoute -> currentDest?.hasRoute<ProjectListRoute>() == true
                                is CalendarRoute -> currentDest?.hasRoute<CalendarRoute>() == true
                                is ChatListRoute -> currentDest?.hasRoute<ChatListRoute>() == true
                                is MoreHubRoute -> currentDest?.hasRoute<MoreHubRoute>() == true
                                else -> false
                            }
                            NavigationBarItem(
                                selected = selected,
                                onClick = {
                                    navController.navigate(tab.route) {
                                        popUpTo<DashboardRoute> { saveState = true }
                                        launchSingleTop = true
                                        restoreState = true
                                    }
                                },
                                icon = { Icon(tab.icon, contentDescription = tab.label) },
                                label = { Text(tab.label) },
                            )
                        }
                    }
                }
            },
        ) { innerPadding ->
            Row(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
                if (showTopChrome && useRail) {
                    NavigationRail {
                        Spacer(Modifier.height(12.dp))
                        topTabs.forEach { tab ->
                            val selected = when (tab.route) {
                                is DashboardRoute -> currentDest?.hasRoute<DashboardRoute>() == true
                                is ProjectListRoute -> currentDest?.hasRoute<ProjectListRoute>() == true
                                is CalendarRoute -> currentDest?.hasRoute<CalendarRoute>() == true
                                is ChatListRoute -> currentDest?.hasRoute<ChatListRoute>() == true
                                is MoreHubRoute -> currentDest?.hasRoute<MoreHubRoute>() == true
                                else -> false
                            }
                            NavigationRailItem(
                                selected = selected,
                                onClick = {
                                    navController.navigate(tab.route) {
                                        popUpTo<DashboardRoute> { saveState = true }
                                        launchSingleTop = true
                                        restoreState = true
                                    }
                                },
                                icon = { Icon(tab.icon, contentDescription = tab.label) },
                                label = { Text(tab.label) },
                            )
                        }
                    }
                }

                Column(modifier = Modifier.weight(1f).fillMaxHeight()) {
                    if (isAuthenticated) {
                        OfflineBanner(
                            visible = !isOnline,
                            pendingOpsCount = pendingOpsCount,
                            onSyncNow = { SyncWorker.enqueue(context) },
                        )
                    }

                    NavHost(
                        navController = navController,
                        startDestination = SplashRoute,
                        modifier = Modifier.weight(1f),
                    ) {
                        composable<SplashRoute> {
                            SplashScreen(
                                isAuthenticated = isAuthenticated,
                                onboardingDone = container.tokenStore.isOnboardingCompleted(),
                                onNavigateDashboard = {
                                    navController.navigate(DashboardRoute) {
                                        popUpTo<SplashRoute> { inclusive = true }
                                    }
                                },
                                onNavigateOnboarding = {
                                    navController.navigate(OnboardingRoute) {
                                        popUpTo<SplashRoute> { inclusive = true }
                                    }
                                },
                                onNavigateLogin = {
                                    navController.navigate(LoginRoute) {
                                        popUpTo<SplashRoute> { inclusive = true }
                                    }
                                },
                            )
                        }

                        composable<OnboardingRoute> {
                            OnboardingScreen(
                                onFinish = {
                                    container.tokenStore.setOnboardingCompleted()
                                    navController.navigate(LoginRoute) {
                                        popUpTo<OnboardingRoute> { inclusive = true }
                                    }
                                },
                            )
                        }

                        composable<LoginRoute> {
                            val vm: AuthViewModel = viewModel(
                                factory = AuthViewModel.factory(container.authRepository, container.tokenStore),
                            )
                            LoginScreen(
                                viewModel = vm,
                                onNavigateRegister = { navController.navigate(RegisterRoute) },
                                onNavigateForgotPassword = { navController.navigate(ForgotPasswordRoute) },
                                onLoginSuccess = {
                                    navController.navigate(DashboardRoute) {
                                        popUpTo<LoginRoute> { inclusive = true }
                                    }
                                },
                            )
                        }

                        composable<RegisterRoute> {
                            val vm: AuthViewModel = viewModel(
                                factory = AuthViewModel.factory(container.authRepository, container.tokenStore),
                            )
                            RegisterScreen(
                                viewModel = vm,
                                onBack = { navController.popBackStack() },
                                onRegistered = { token ->
                                    navController.navigate(VerifyEmailRoute(prefillToken = token)) {
                                        popUpTo<LoginRoute> { inclusive = true }
                                    }
                                },
                            )
                        }

                        composable<ForgotPasswordRoute> {
                            val vm: AuthViewModel = viewModel(
                                factory = AuthViewModel.factory(container.authRepository, container.tokenStore),
                            )
                            ForgotPasswordScreen(viewModel = vm, onBack = { navController.popBackStack() })
                        }

                        composable<VerifyEmailRoute> { entry ->
                            val args = entry.toRoute<VerifyEmailRoute>()
                            val vm: AuthViewModel = viewModel(
                                factory = AuthViewModel.factory(container.authRepository, container.tokenStore),
                            )
                            VerifyEmailScreen(
                                prefillToken = args.prefillToken,
                                viewModel = vm,
                                onDone = {
                                    navController.navigate(DashboardRoute) {
                                        popUpTo<VerifyEmailRoute> { inclusive = true }
                                    }
                                },
                            )
                        }

                        composable<DashboardRoute> {
                            val vm: DashboardViewModel = viewModel(
                                factory = DashboardViewModel.factory(
                                    container.workspaceRepository,
                                    container.analyticsRepository,
                                    container.taskRepository,
                                    container.notificationRepository,
                                    container.tokenStore,
                                ),
                            )
                            DashboardScreen(
                                viewModel = vm,
                                onOpenWorkspaces = { navController.navigate(WorkspaceListRoute) },
                                onOpenNotifications = { navController.navigate(NotificationsRoute) },
                                onOpenSearch = { navController.navigate(GlobalSearchRoute) },
                                onOpenProject = { pid -> navController.navigate(ProjectDetailRoute(pid)) },
                                onOpenTask = { tid -> navController.navigate(TaskDetailRoute(tid)) },
                            )
                        }

                        composable<ProjectListRoute> {
                            val vm: ProjectViewModel = viewModel(
                                factory = ProjectViewModel.factory(
                                    container.projectRepository,
                                    container.taskRepository,
                                    container.tokenStore,
                                    container.socketManager,
                                ),
                            )
                            ProjectListScreen(
                                viewModel = vm,
                                onOpenProject = { pid -> navController.navigate(ProjectDetailRoute(pid)) },
                            )
                        }

                        composable<CalendarRoute> {
                            val vm: DashboardViewModel = viewModel(
                                factory = DashboardViewModel.factory(
                                    container.workspaceRepository,
                                    container.analyticsRepository,
                                    container.taskRepository,
                                    container.notificationRepository,
                                    container.tokenStore,
                                ),
                            )
                            CalendarScreen(
                                viewModel = vm,
                                onOpenTask = { tid -> navController.navigate(TaskDetailRoute(tid)) },
                            )
                        }

                        composable<ChatListRoute> {
                            val vm: ChatViewModel = viewModel(
                                factory = ChatViewModel.factory(
                                    container.chatRepository,
                                    container.workspaceRepository,
                                    container.tokenStore,
                                    container.socketManager,
                                ),
                            )
                            ChatListScreen(
                                viewModel = vm,
                                onOpenConversation = { cid, title ->
                                    navController.navigate(ChatConversationRoute(cid, title))
                                },
                            )
                        }

                        composable<MoreHubRoute> {
                            MoreHubScreen(
                                activeWorkspaceId = activeWorkspaceId,
                                onOpenWorkspaces = { navController.navigate(WorkspaceListRoute) },
                                onOpenMembers = { wsId -> navController.navigate(WorkspaceMembersRoute(wsId)) },
                                onOpenWorkspaceSettings = { wsId -> navController.navigate(WorkspaceSettingsRoute(wsId)) },
                                onOpenNotifications = { navController.navigate(NotificationsRoute) },
                                onOpenNotificationPrefs = { navController.navigate(NotificationPrefsRoute) },
                                onOpenProfile = { navController.navigate(ProfileRoute) },
                                onOpenSettings = { navController.navigate(SettingsRoute) },
                            )
                        }

                        composable<WorkspaceListRoute> {
                            val vm: WorkspaceViewModel = viewModel(
                                factory = WorkspaceViewModel.factory(container.workspaceRepository, container.tokenStore),
                            )
                            WorkspaceListScreen(
                                viewModel = vm,
                                onBack = { navController.popBackStack() },
                                onOpenMembers = { wsId -> navController.navigate(WorkspaceMembersRoute(wsId)) },
                                onOpenSettings = { wsId -> navController.navigate(WorkspaceSettingsRoute(wsId)) },
                            )
                        }

                        composable<WorkspaceMembersRoute> { entry ->
                            val args = entry.toRoute<WorkspaceMembersRoute>()
                            val vm: WorkspaceViewModel = viewModel(
                                factory = WorkspaceViewModel.factory(container.workspaceRepository, container.tokenStore),
                            )
                            WorkspaceMembersScreen(
                                workspaceId = args.workspaceId,
                                viewModel = vm,
                                onBack = { navController.popBackStack() },
                            )
                        }

                        composable<WorkspaceSettingsRoute> { entry ->
                            val args = entry.toRoute<WorkspaceSettingsRoute>()
                            val vm: WorkspaceViewModel = viewModel(
                                factory = WorkspaceViewModel.factory(container.workspaceRepository, container.tokenStore),
                            )
                            WorkspaceSettingsScreen(
                                workspaceId = args.workspaceId,
                                viewModel = vm,
                                onBack = { navController.popBackStack() },
                            )
                        }

                        composable<ProjectDetailRoute> { entry ->
                            val args = entry.toRoute<ProjectDetailRoute>()
                            val vm: ProjectViewModel = viewModel(
                                factory = ProjectViewModel.factory(
                                    container.projectRepository,
                                    container.taskRepository,
                                    container.tokenStore,
                                    container.socketManager,
                                ),
                            )
                            ProjectDetailScreen(
                                projectId = args.projectId,
                                viewModel = vm,
                                onBack = { navController.popBackStack() },
                                onOpenTask = { tid -> navController.navigate(TaskDetailRoute(tid)) },
                            )
                        }

                        composable<TaskDetailRoute> { entry ->
                            val args = entry.toRoute<TaskDetailRoute>()
                            val vm: TaskViewModel = viewModel(
                                factory = TaskViewModel.factory(container.taskRepository, container.socketManager),
                            )
                            TaskDetailScreen(
                                taskId = args.taskId,
                                viewModel = vm,
                                onBack = { navController.popBackStack() },
                                onOpenTask = { tid -> navController.navigate(TaskDetailRoute(tid)) },
                                onOpenAttachment = { att ->
                                    navController.navigate(
                                        AttachmentViewerRoute(
                                            attachmentId = att.id,
                                            fileName = att.fileName,
                                            mimeType = att.mimeType,
                                            sizeBytes = att.sizeBytes,
                                        ),
                                    )
                                },
                            )
                        }

                        composable<AttachmentViewerRoute> { entry ->
                            val args = entry.toRoute<AttachmentViewerRoute>()
                            val vm: TaskViewModel = viewModel(
                                factory = TaskViewModel.factory(container.taskRepository, container.socketManager),
                            )
                            AttachmentViewerScreen(
                                attachmentId = args.attachmentId,
                                fileName = args.fileName,
                                mimeType = args.mimeType,
                                sizeBytes = args.sizeBytes,
                                viewModel = vm,
                                onBack = { navController.popBackStack() },
                            )
                        }

                        composable<ChatConversationRoute> { entry ->
                            val args = entry.toRoute<ChatConversationRoute>()
                            val vm: ChatViewModel = viewModel(
                                factory = ChatViewModel.factory(
                                    container.chatRepository,
                                    container.workspaceRepository,
                                    container.tokenStore,
                                    container.socketManager,
                                ),
                            )
                            ChatConversationScreen(
                                conversationId = args.conversationId,
                                title = args.title,
                                currentUserId = container.tokenStore.getUserId(),
                                viewModel = vm,
                                onBack = { navController.popBackStack() },
                            )
                        }

                        composable<NotificationsRoute> {
                            val vm: NotificationsViewModel = viewModel(
                                factory = NotificationsViewModel.factory(container.notificationRepository),
                            )
                            NotificationsScreen(
                                viewModel = vm,
                                onBack = { navController.popBackStack() },
                                onOpenPrefs = { navController.navigate(NotificationPrefsRoute) },
                                onOpenTask = { tid -> navController.navigate(TaskDetailRoute(tid)) },
                            )
                        }

                        composable<NotificationPrefsRoute> {
                            val vm: NotificationsViewModel = viewModel(
                                factory = NotificationsViewModel.factory(container.notificationRepository),
                            )
                            NotificationPrefsScreen(viewModel = vm, onBack = { navController.popBackStack() })
                        }

                        composable<GlobalSearchRoute> {
                            val vm: DashboardViewModel = viewModel(
                                factory = DashboardViewModel.factory(
                                    container.workspaceRepository,
                                    container.analyticsRepository,
                                    container.taskRepository,
                                    container.notificationRepository,
                                    container.tokenStore,
                                ),
                            )
                            GlobalSearchScreen(
                                viewModel = vm,
                                onBack = { navController.popBackStack() },
                                onOpenProject = { pid -> navController.navigate(ProjectDetailRoute(pid)) },
                                onOpenTask = { tid -> navController.navigate(TaskDetailRoute(tid)) },
                            )
                        }

                        composable<ProfileRoute> {
                            val vm: ProfileViewModel = viewModel(
                                factory = ProfileViewModel.factory(container.authRepository, container.tokenStore),
                            )
                            ProfileScreen(
                                viewModel = vm,
                                onBack = { navController.popBackStack() },
                                onLoggedOut = {
                                    navController.navigate(LoginRoute) {
                                        popUpTo(0) { inclusive = true }
                                    }
                                },
                            )
                        }

                        composable<SettingsRoute> {
                            val vm: ProfileViewModel = viewModel(
                                factory = ProfileViewModel.factory(container.authRepository, container.tokenStore),
                            )
                            SettingsScreen(
                                viewModel = vm,
                                onBack = { navController.popBackStack() },
                                onLoggedOut = {
                                    navController.navigate(LoginRoute) {
                                        popUpTo(0) { inclusive = true }
                                    }
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}
