package com.example

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ApplicationProvider
import com.example.actions.PendingApprovalUi
import com.example.model.ActionCategory
import com.example.model.ActionRequest
import com.example.model.ActionResult
import com.example.model.ActionStatus
import com.example.model.AssistantState
import com.example.model.ConnectionStatus
import com.example.model.MessageModality
import com.example.model.MessageRole
import com.example.model.TaskProgressInfo
import com.example.model.UiChatMessage
import com.example.ui.components.ActionApprovalCard
import com.example.ui.components.ConversationHistoryList
import com.example.ui.components.JarvisCoreVisual
import com.example.ui.components.JarvisTopBar
import com.example.ui.components.TaskProgressCard
import com.example.ui.screens.ActionResultBanner
import com.example.ui.theme.JarvisTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun appNameMatchesJarvisAi() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertEquals("JARVIS AI", context.getString(R.string.app_name))
    }

    @Test
    fun jarvisTopBar_displaysStatusAndInvokesSettingsAndWorkspace() {
        var settingsClicked = false
        var workspaceClicked = false
        composeTestRule.setContent {
            JarvisTheme {
                JarvisTopBar(
                    connectionStatus = ConnectionStatus.CONNECTED,
                    assistantState = AssistantState.LISTENING,
                    onSettingsClick = { settingsClicked = true },
                    onOpenWebWorkspace = { workspaceClicked = true }
                )
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("connection_status_badge").assertIsDisplayed()
        composeTestRule.onNodeWithText("LIVE").assertIsDisplayed()
        composeTestRule.onNodeWithTag("open_web_workspace_button").performClick()
        assertTrue(workspaceClicked)
        composeTestRule.onNodeWithTag("settings_button").performClick()
        assertTrue(settingsClicked)
    }

    @Test
    fun jarvisCoreVisual_rendersAllAssistantStates() {
        composeTestRule.mainClock.autoAdvance = false
        var currentState by mutableStateOf(AssistantState.IDLE)
        composeTestRule.setContent {
            JarvisTheme {
                JarvisCoreVisual(
                    assistantState = currentState,
                    audioLevel = 0.4f
                )
            }
        }
        composeTestRule.mainClock.advanceTimeBy(100)

        AssistantState.entries.forEach { state ->
            currentState = state
            composeTestRule.mainClock.advanceTimeBy(400)
            composeTestRule.onNodeWithTag("jarvis_ai_core").assertIsDisplayed()
            composeTestRule.onNodeWithTag("assistant_state_label")
                .assertTextContains(state.label.uppercase())
        }
    }

    @Test
    fun actionApprovalCard_whatsAppReviewSupportsPickContactEditMessageAndConfirmCancel() {
        var confirmed = false
        var cancelled = false
        var pickContactClicked = false
        var messageText by mutableStateOf("On my way")

        composeTestRule.setContent {
            val pending = PendingApprovalUi(
                request = ActionRequest(
                    id = "wa_1",
                    category = ActionCategory.WHATSAPP,
                    title = "Review WhatsApp Message",
                    summary = "Review recipient and message before opening WhatsApp.",
                    target = "Priya",
                    parameters = mapOf(
                        "mode" to "prepare_message",
                        "recipient" to "Priya",
                        "recipientPhone" to "+91 98765 43210",
                        "message" to messageText
                    ),
                    safetyNote = "Draft only — you tap Send."
                )
            )
            JarvisTheme {
                ActionApprovalCard(
                    pending = pending,
                    onConfirm = { confirmed = true },
                    onCancel = { cancelled = true },
                    onPickContact = { pickContactClicked = true },
                    onWhatsAppMessageChange = { messageText = it }
                )
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("action_approval_card").assertIsDisplayed()
        composeTestRule.onNodeWithText("Priya").assertIsDisplayed()
        composeTestRule.onNodeWithText("+91 98765 43210").assertIsDisplayed()
        composeTestRule.onNodeWithTag("whatsapp_pick_contact_button").performClick()
        assertTrue(pickContactClicked)

        composeTestRule.onNodeWithTag("whatsapp_message_editor").performTextReplacement("Arriving in 5 mins")
        composeTestRule.waitForIdle()
        assertEquals("Arriving in 5 mins", messageText)

        composeTestRule.onNodeWithTag("action_confirm_button").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("action_cancel_button").performScrollTo().performClick()
        assertTrue(confirmed)
        assertTrue(cancelled)
    }

    @Test
    fun actionResultBanner_displaysActualOutcomeAndDismisses() {
        var dismissed = false
        val result = ActionResult(
            requestId = "r1",
            category = ActionCategory.YOUTUBE,
            status = ActionStatus.SUCCESSFUL,
            message = "Opened YouTube and searched for \"Kesariya\"."
        )
        composeTestRule.setContent {
            JarvisTheme {
                ActionResultBanner(
                    result = result,
                    onDismiss = { dismissed = true }
                )
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("action_result_banner").assertIsDisplayed()
        composeTestRule.onNodeWithText("YOUTUBE • SUCCESSFUL").assertIsDisplayed()
        composeTestRule.onNodeWithText("Opened YouTube and searched for \"Kesariya\".").assertIsDisplayed()
        composeTestRule.onNodeWithText("Opened YouTube and searched for \"Kesariya\".").assertIsDisplayed()
        composeTestRule.onNodeWithTag("action_result_banner").assertIsDisplayed()
        composeTestRule.onNodeWithContentDescription("Dismiss action result").performClick()
        assertTrue(dismissed)
    }

    @Test
    fun conversationHistoryList_showsEmptyStateAndMessages() {
        var clickedPrompt = ""
        var messages by mutableStateOf<List<UiChatMessage>>(emptyList())

        composeTestRule.setContent {
            JarvisTheme {
                ConversationHistoryList(
                    messages = messages,
                    liveUserTranscript = "",
                    liveAssistantTranscript = "",
                    onQuickPromptClick = { clickedPrompt = it }
                )
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("conversation_empty_state").assertIsDisplayed()
        composeTestRule.onNodeWithText("Open Calculator app").performClick()
        assertEquals("Open Calculator app", clickedPrompt)

        messages = listOf(
            UiChatMessage(
                id = "m1",
                role = MessageRole.USER,
                text = "नमस्ते जार्विस",
                languageCode = "hi",
                modality = MessageModality.VOICE
            ),
            UiChatMessage(
                id = "m2",
                role = MessageRole.ASSISTANT,
                text = "नमस्ते! बताइए मैं आपकी क्या सहायता कर सकता हूँ?",
                languageCode = "hi",
                modality = MessageModality.VOICE
            )
        )
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("conversation_history_list").assertIsDisplayed()
        composeTestRule.onNodeWithText("नमस्ते जार्विस").assertIsDisplayed()
    }

    @Test
    fun taskProgressCard_displaysDeterminateProgressAndDismissesWhenComplete() {
        var dismissed = false
        var progress by mutableStateOf(
            TaskProgressInfo(
                taskId = "dl_1",
                title = "Downloading guide.pdf",
                stepDescription = "Downloading 45%...",
                progressFraction = 0.45f,
                isComplete = false
            )
        )
        composeTestRule.setContent {
            JarvisTheme {
                TaskProgressCard(
                    progress = progress,
                    onDismiss = { dismissed = true }
                )
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("task_progress_card").assertIsDisplayed()
        composeTestRule.onNodeWithText("Downloading guide.pdf").assertIsDisplayed()
        composeTestRule.onNodeWithText("45%").assertIsDisplayed()

        progress = progress.copy(
            stepDescription = "Saved to Downloads/JARVIS/guide.pdf",
            progressFraction = 1f,
            isComplete = true
        )
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("100%").assertIsDisplayed()
        composeTestRule.onNodeWithTag("task_progress_dismiss_button").performClick()
        assertTrue(dismissed)
    }

    @Test
    fun actionApprovalCard_rendersPhase3SubmitAndDownloadApproveButtons() {
        var approvedSubmit = false
        var approvedDownload = false
        var mode by mutableStateOf("submit")

        composeTestRule.setContent {
            val req = if (mode == "submit") {
                ActionRequest(
                    id = "sub_1",
                    category = ActionCategory.BROWSER_FORM_SUBMIT,
                    title = "Confirm Form Submission",
                    summary = "Submit search on Wikipedia?",
                    target = "Solar System",
                    parameters = mapOf("siteHint" to "wikipedia", "textValue" to "Solar System")
                )
            } else {
                ActionRequest(
                    id = "dl_2",
                    category = ActionCategory.DOWNLOAD,
                    title = "Approve File Download",
                    summary = "Download manual.pdf?",
                    target = "https://archive.org/download/demo/manual.pdf",
                    parameters = mapOf("fileName" to "manual.pdf")
                )
            }
            JarvisTheme {
                ActionApprovalCard(
                    pending = PendingApprovalUi(req),
                    onConfirm = {
                        if (mode == "submit") approvedSubmit = true else approvedDownload = true
                    },
                    onCancel = {}
                )
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Approve Submit").performScrollTo().performClick()
        assertTrue(approvedSubmit)

        mode = "download"
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Approve Download").performScrollTo().performClick()
        assertTrue(approvedDownload)
    }
}
