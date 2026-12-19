package com.example

import android.content.Context
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Workspaces
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.core.app.ApplicationProvider
import com.example.core.designsystem.EmptyStateView
import com.example.core.designsystem.OfflineBanner
import com.example.core.designsystem.TaskFlowTheme
import com.example.core.security.SecureTokenStore
import com.example.data.AuthRepository
import com.example.feature.auth.AuthViewModel
import com.example.feature.auth.LoginScreen
import com.example.feature.auth.OnboardingScreen
import io.mockk.mockk
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class TaskFlowComposeUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun onboardingScreenAdvancesThroughSlidesAndCallsOnFinish() {
        var finished = false
        composeRule.setContent {
            TaskFlowTheme {
                OnboardingScreen(onFinish = { finished = true })
            }
        }

        composeRule.onNodeWithText("Multi-Workspace Isolation").assertIsDisplayed()
        composeRule.onNodeWithTag("onboarding_next_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Kanban, Lists & Calendar").assertIsDisplayed()

        composeRule.onNodeWithTag("onboarding_next_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Realtime Chat & Analytics").assertIsDisplayed()

        composeRule.onNodeWithTag("onboarding_next_button").performClick()
        composeRule.waitForIdle()
        assertTrue(finished)
    }

    @Test
    fun loginScreenShowsValidationErrorForInvalidEmail() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val tokenStore = SecureTokenStore(context)
        val authRepo = mockk<AuthRepository>(relaxed = true)
        val vm = AuthViewModel(authRepo, tokenStore)

        composeRule.setContent {
            TaskFlowTheme {
                LoginScreen(
                    viewModel = vm,
                    onNavigateRegister = {},
                    onNavigateForgotPassword = {},
                    onLoginSuccess = {},
                )
            }
        }

        composeRule.onNodeWithTag("login_email_input").performTextInput("bad-email")
        composeRule.onNodeWithTag("login_password_input").performTextInput("Secret123")
        composeRule.onNodeWithTag("login_submit_button").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Please enter a valid email address").assertIsDisplayed()
    }

    @Test
    fun offlineBannerAndEmptyStateRenderCorrectly() {
        var actionTriggered = false
        composeRule.setContent {
            TaskFlowTheme {
                OfflineBanner(visible = true, pendingOpsCount = 3)
                EmptyStateView(
                    title = "Welcome to TaskFlow",
                    description = "Create your first workspace.",
                    icon = Icons.Rounded.Workspaces,
                    actionLabel = "Create Workspace",
                    onAction = { actionTriggered = true },
                )
            }
        }

        composeRule.onNodeWithText("Offline mode • 3 pending change(s)").assertIsDisplayed()
        composeRule.onNodeWithText("Create Workspace").performClick()
        composeRule.waitForIdle()
        assertTrue(actionTriggered)
    }
}
