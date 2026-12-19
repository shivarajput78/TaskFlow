package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.core.common.AppResult
import com.example.core.common.Validators
import com.example.core.database.TaskEntity
import com.example.core.database.TaskFlowDatabase
import com.example.core.network.*
import com.example.core.security.SecureTokenStore
import com.example.data.AuthRepository
import com.example.data.TaskRepository
import com.example.feature.auth.AuthViewModel
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import retrofit2.Response
import java.io.IOException

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class TaskFlowValidationAndViewModelTest {

    private lateinit var context: Context
    private lateinit var database: TaskFlowDatabase
    private lateinit var tokenStore: SecureTokenStore
    private val testDispatcher = UnconfinedTestDispatcher()
    private val moshi: Moshi = Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        context = ApplicationProvider.getApplicationContext()
        database = Room.inMemoryDatabaseBuilder(context, TaskFlowDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        tokenStore = SecureTokenStore(context)
        tokenStore.clearSession()
    }

    @After
    fun tearDown() {
        database.close()
        Dispatchers.resetMain()
    }

    @Test
    fun `validators enforce email and password complexity`() {
        assertTrue(Validators.isValidEmail("alex@taskflow.io"))
        assertFalse(Validators.isValidEmail("invalid-email"))
        assertNotNull(Validators.validatePassword("short"))
        assertNotNull(Validators.validatePassword("lowercase123"))
        assertNotNull(Validators.validatePassword("NoDigitsHere"))
        assertNull(Validators.validatePassword("Enterprise9"))
    }

    @Test
    fun `secure token store persists and clears session tokens`() {
        assertFalse(tokenStore.isAuthenticated.value)
        tokenStore.saveSession(
            accessToken = "access.jwt.token",
            refreshToken = "refresh.jwt.token",
            userId = "user-1",
            userEmail = "alex@taskflow.io",
            userFullName = "Alex Rivera",
        )
        assertTrue(tokenStore.isAuthenticated.value)
        assertEquals("access.jwt.token", tokenStore.getAccessToken())
        assertEquals("refresh.jwt.token", tokenStore.getRefreshToken())
        assertEquals("user-1", tokenStore.getUserId())

        tokenStore.clearSession()
        assertFalse(tokenStore.isAuthenticated.value)
        assertNull(tokenStore.getAccessToken())
        assertNull(tokenStore.getRefreshToken())
    }

    @Test
    fun `auth view model rejects invalid email before calling repository`() {
        val repo = mockk<AuthRepository>(relaxed = true)
        val vm = AuthViewModel(repo, tokenStore)
        var succeeded = false

        vm.login("not-an-email", "Password1") { succeeded = true }

        assertFalse(succeeded)
        assertEquals("Please enter a valid email address", vm.uiState.value.error)
        coVerify(exactly = 0) { repo.login(any(), any()) }
    }

    @Test
    fun `auth view model invokes onSuccess when login succeeds`() = runTest {
        val repo = mockk<AuthRepository>()
        val payload = AuthPayloadDto(
            user = UserDto(id = "u1", email = "alex@taskflow.io", fullName = "Alex Rivera"),
            accessToken = "acc",
            refreshToken = "ref",
        )
        coEvery { repo.login("alex@taskflow.io", "Password1") } returns AppResult.Success(payload)

        val vm = AuthViewModel(repo, tokenStore)
        var navigated = false
        vm.login("alex@taskflow.io", "Password1") { navigated = true }

        assertTrue(navigated)
        assertNull(vm.uiState.value.error)
        assertFalse(vm.uiState.value.isLoading)
    }

    @Test
    fun `task repository queues offline mutation when network fails and rolls back on 409 conflict`() = runTest {
        val api = mockk<TaskFlowApi>()
        val taskRepo = TaskRepository(
            context = context,
            api = api,
            taskDao = database.taskDao(),
            pendingSyncOpDao = database.pendingSyncOpDao(),
            moshi = moshi,
        )

        val original = TaskEntity(
            id = "task-1",
            workspaceId = "ws-1",
            projectId = "proj-1",
            parentTaskId = null,
            creatorId = "u1",
            title = "Ship Android Build",
            description = "Verify tests",
            status = "TODO",
            priority = "HIGH",
            position = 0,
            version = 1,
            dueDate = null,
            estimatedMinutes = 60,
            actualMinutes = 0,
            subtaskCount = 0,
            completedSubtaskCount = 0,
            assigneeIdsCsv = "",
            pendingSync = false,
            updatedAt = "2026-12-19T00:00:00Z",
        )
        database.taskDao().upsert(original)

        // 1. Network error -> optimistic state remains & pending sync op queued
        coEvery { api.updateTask("task-1", any()) } throws IOException("Offline")
        val offlineRes = taskRepo.moveTaskStatus(original, "IN_PROGRESS")
        assertTrue(offlineRes is AppResult.Error)
        assertEquals("NETWORK_ERROR", (offlineRes as AppResult.Error).code)
        assertEquals("IN_PROGRESS", database.taskDao().getById("task-1")?.status)
        assertEquals(1, database.pendingSyncOpDao().getAllPending().size)

        // 2. Conflict error -> rolls back optimistic status to original
        val conflictBody = """{"success":false,"error":{"code":"CONFLICT","message":"Version mismatch"}}"""
            .toResponseBody("application/json".toMediaType())
        coEvery { api.updateTask("task-1", any()) } returns Response.error(409, conflictBody)
        val conflictRes = taskRepo.moveTaskStatus(original, "DONE")
        assertTrue(conflictRes is AppResult.Error)
        assertEquals(409, (conflictRes as AppResult.Error).httpStatus)
        assertEquals("TODO", database.taskDao().getById("task-1")?.status)
        assertEquals(false, database.taskDao().getById("task-1")?.pendingSync)
    }

    @Test
    fun `on-device engine registers user and executes workspace project task and analytics flows`() = runTest {
        tokenStore.setServerBaseUrl(SecureTokenStore.LOCAL_SERVER_URL)
        val socketManager = SocketManager(tokenStore)
        val localApi = NetworkFactory.createApi(context, tokenStore, socketManager)
        val authRepo = AuthRepository(localApi, tokenStore, database, socketManager, moshi)

        val regRes = authRepo.register("Shiva", "sr367395@gmail.com", "Password123", "Lead")
        assertTrue("Expected registration success but got $regRes", regRes is AppResult.Success)
        val authPayload = (regRes as AppResult.Success).data
        assertEquals("sr367395@gmail.com", authPayload.user.email)
        assertNotNull(authPayload.verificationToken)

        val verifyRes = authRepo.verifyEmail(authPayload.verificationToken!!)
        assertTrue(verifyRes is AppResult.Success)

        val wsResp = localApi.createWorkspace(mapOf("name" to "Product Engineering", "description" to "Core team"))
        assertTrue(wsResp.isSuccessful)
        val ws = wsResp.body()?.data!!

        val projResp = localApi.createProject(ws.id, mapOf("name" to "Mobile v2", "priority" to "HIGH"))
        assertTrue(projResp.isSuccessful)
        val proj = projResp.body()?.data!!

        val taskResp = localApi.createTask(proj.id, mapOf("title" to "Ship Onboarding", "status" to "DONE"))
        assertTrue(taskResp.isSuccessful)

        val analyticsResp = localApi.getAnalytics(ws.id)
        assertTrue(analyticsResp.isSuccessful)
        val summary = analyticsResp.body()?.data?.summary!!
        assertEquals(1, summary.totalTasks)
        assertEquals(1, summary.completedTasksCount)
        assertEquals(1, summary.activeProjectsCount)
    }
}
