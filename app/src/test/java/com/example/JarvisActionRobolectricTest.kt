package com.example

import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ActivityInfo
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.ResolveInfo
import androidx.test.core.app.ApplicationProvider
import com.example.actions.ActionExecutionManager
import com.example.actions.AndroidAppLauncher
import com.example.actions.AndroidBrowserActions
import com.example.actions.AndroidWhatsAppActions
import com.example.actions.AndroidYouTubeActions
import com.example.actions.PermissionManager
import com.example.data.MemoryManager
import com.example.model.ActionCategory
import com.example.model.ActionRequest
import com.example.model.ActionStatus
import com.example.model.ConversationMessage
import com.example.model.JarvisSettings
import com.example.model.MemoryCategory
import com.example.model.MessageModality
import com.example.model.MessageRole
import com.example.model.UserMemory
import com.example.model.UserProfile
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class JarvisActionRobolectricTest {

    private class FakeMemoryManager : MemoryManager {
        val savedMemories = mutableListOf<Triple<String, String, MemoryCategory>>()

        override fun observeProfile(userId: String): Flow<UserProfile?> = flowOf(null)
        override fun observeMemories(userId: String): Flow<List<UserMemory>> = flowOf(emptyList())
        override fun observeConversationHistory(userId: String): Flow<List<ConversationMessage>> = flowOf(emptyList())

        override suspend fun ensureUserProfile(
            userId: String,
            displayName: String,
            email: String?,
            settings: JarvisSettings
        ): Result<Unit> = Result.success(Unit)

        override suspend fun syncSettingsToProfile(userId: String, settings: JarvisSettings): Result<Unit> =
            Result.success(Unit)

        override suspend fun saveApprovedMemory(
            userId: String,
            memoryKey: String,
            content: String,
            category: MemoryCategory
        ): Result<String> {
            savedMemories.add(Triple(memoryKey, content, category))
            return Result.success("mem_${savedMemories.size}")
        }

        override suspend fun deleteMemory(userId: String, memoryId: String): Result<Unit> = Result.success(Unit)
        override suspend fun clearAllMemories(userId: String): Result<Int> = Result.success(0)
        override suspend fun saveConversationMessage(
            userId: String,
            sessionId: String,
            role: MessageRole,
            text: String,
            languageCode: String,
            modality: MessageModality
        ): Result<Unit> = Result.success(Unit)

        override suspend fun clearConversationHistory(userId: String): Result<Int> = Result.success(0)
        override fun buildMemoryContextPrompt(memories: List<UserMemory>): String = ""
    }

    private fun registerFakeLauncherApp(
        context: Context,
        packageName: String,
        label: String,
        activityName: String = "$packageName.MainActivity"
    ) {
        val shadowPm = Shadows.shadowOf(context.packageManager)
        val pkgInfo = PackageInfo().apply {
            this.packageName = packageName
            this.applicationInfo = ApplicationInfo().apply {
                this.packageName = packageName
                this.nonLocalizedLabel = label
            }
        }
        shadowPm.installPackage(pkgInfo)

        val component = ComponentName(packageName, activityName)
        val activityInfo = ActivityInfo().apply {
            this.packageName = packageName
            this.name = activityName
            this.nonLocalizedLabel = label
            this.applicationInfo = pkgInfo.applicationInfo
        }
        val resolveInfo = ResolveInfo().apply {
            this.activityInfo = activityInfo
            this.nonLocalizedLabel = label
        }
        val launcherIntent = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
        }
        shadowPm.addResolveInfoForIntent(launcherIntent, resolveInfo)
        shadowPm.addActivityIfNotPresent(component)
        shadowPm.addIntentFilterForActivity(
            component,
            IntentFilter(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LAUNCHER) }
        )
    }

    @Test
    fun appLauncher_resolvesSpokenAliasAndReportsMissingAppsHonestly() = runTest {
        val context = ApplicationProvider.getApplicationContext<Application>()
        registerFakeLauncherApp(context, "com.android.calculator2", "Calculator")

        val launcher = AndroidAppLauncher(context)
        val found = launcher.launchApp("calc")
        assertEquals(ActionStatus.SUCCESSFUL, found.status)
        assertEquals("Calculator", found.details["resolvedAppName"])
        assertEquals("com.android.calculator2", found.details["packageName"])

        val startedIntent = Shadows.shadowOf(context).nextStartedActivity
        assertEquals("com.android.calculator2", startedIntent.`package` ?: startedIntent.component?.packageName)

        val missing = launcher.launchApp("DoesNotExistAppXYZ")
        assertEquals(ActionStatus.FAILED, missing.status)
        assertTrue(missing.message.contains("Could not find"))
    }

    @Test
    fun youTubeActions_opensYouTubeAppWhenInstalledAndFallsBackWhenAbsent() = runTest {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val browser = AndroidBrowserActions(context)
        val yt = AndroidYouTubeActions(context, browser)

        // 1. Without YouTube package installed, falls back to browser URL search
        val browserFallback = yt.searchYouTube("Kesariya", "song")
        assertEquals(ActionStatus.SUCCESSFUL, browserFallback.status)
        assertEquals("browser", browserFallback.details["target"])

        // 2. With YouTube app installed, targets com.google.android.youtube directly
        registerFakeLauncherApp(context, "com.google.android.youtube", "YouTube")
        val ytAppResult = yt.searchYouTube("Interstellar soundtrack", "song")
        assertEquals(ActionStatus.SUCCESSFUL, ytAppResult.status)
        assertEquals("youtube_app", ytAppResult.details["target"])
        val intent = Shadows.shadowOf(context).nextStartedActivity
        assertEquals("com.google.android.youtube", intent.`package`)
        assertTrue(intent.data.toString().contains("search_query=Interstellar+soundtrack"))
    }

    @Test
    fun whatsAppActions_reportsMissingOrOpensContactAndPreparedDraft() = runTest {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val wa = AndroidWhatsAppActions(context)

        // Not installed -> honest failure
        val missingResult = wa.prepareMessage("+919876543210", "Hello", "Priya")
        assertEquals(ActionStatus.FAILED, missingResult.status)
        assertTrue(missingResult.message.contains("not installed", ignoreCase = true))

        // Install WhatsApp
        registerFakeLauncherApp(context, "com.whatsapp", "WhatsApp")

        val openResult = wa.openWhatsApp(selectContactOnly = true)
        assertEquals(ActionStatus.SUCCESSFUL, openResult.status)
        assertEquals("com.whatsapp", openResult.details["package"])

        val draftResult = wa.prepareMessage(
            contactOrPhone = "+91 98765 43210",
            messageText = "Meeting at 5 PM",
            recipientName = "Priya"
        )
        assertEquals(ActionStatus.SUCCESSFUL, draftResult.status)
        assertEquals("Priya", draftResult.details["recipient"])
        assertEquals("Meeting at 5 PM", draftResult.details["message"])
    }

    @Test
    fun browserActionsRejectNonHttpSchemesSafely() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val browser = AndroidBrowserActions(context)
        val result = browser.openWebsite("javascript:alert(1)")
        assertEquals(ActionStatus.FAILED, result.status)
    }

    @Test
    fun actionExecutionManager_usesUpdatedApprovalDataAndEnforcesCancellation() = runTest {
        val context = ApplicationProvider.getApplicationContext<Application>()
        registerFakeLauncherApp(context, "com.whatsapp", "WhatsApp")
        val permissionManager = PermissionManager()
        val fakeMemory = FakeMemoryManager()
        val manager = ActionExecutionManager(
            context = context,
            permissionManager = permissionManager,
            memoryManager = fakeMemory
        )

        val waRequest = ActionRequest(
            id = "wa_req_1",
            category = ActionCategory.WHATSAPP,
            title = "Review WhatsApp Message",
            summary = "Review recipient and message",
            target = "Priya",
            parameters = mapOf(
                "mode" to "prepare_message",
                "recipient" to "Priya",
                "message" to "Voice draft"
            ),
            requiresConfirmation = true
        )

        // Denial cancels cleanly without starting WhatsApp
        val cancelJob = async { manager.executeWithApproval(waRequest, "user_1") }
        delay(20)
        permissionManager.resolveApproval(false)
        val cancelled = cancelJob.await()
        assertEquals(ActionStatus.CANCELLED, cancelled.status)

        // Contact picked + message edited during approval executes with updated values
        val approveJob = async { manager.executeWithApproval(waRequest, "user_1") }
        delay(20)
        permissionManager.updatePendingRequest { req ->
            req.copy(
                parameters = req.parameters + mapOf(
                    "recipient" to "Priya Sharma",
                    "recipientPhone" to "+919876543210",
                    "message" to "On my way, 10 mins"
                )
            )
        }
        permissionManager.resolveApproval(true)
        val approved = approveJob.await()
        assertEquals(ActionStatus.SUCCESSFUL, approved.status)
        assertEquals("Priya Sharma", approved.details["recipient"])
        assertEquals("On my way, 10 mins", approved.details["message"])
    }

    @Test
    fun phase3ActionExecution_enforcesApprovalGatingAndHonestErrors() = runTest {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val permissionManager = PermissionManager()
        val fakeMemory = FakeMemoryManager()
        val manager = ActionExecutionManager(
            context = context,
            permissionManager = permissionManager,
            memoryManager = fakeMemory
        )

        // 1. Form submission cancelled by user
        val formSubmitReq = ActionRequest(
            id = "form_sub_1",
            category = ActionCategory.BROWSER_FORM_SUBMIT,
            title = "Confirm Form Submission",
            summary = "Submit query on DuckDuckGo",
            target = "quantum",
            parameters = mapOf("siteHint" to "duckduckgo", "textValue" to "quantum", "submitForm" to "true"),
            requiresConfirmation = true
        )
        val cancelSubmitJob = async { manager.executeWithApproval(formSubmitReq, "user_1") }
        delay(20)
        permissionManager.resolveApproval(false)
        assertEquals(ActionStatus.CANCELLED, cancelSubmitJob.await().status)

        // 2. Unsupported website returns honest FAILED result
        val badNavReq = ActionRequest(
            id = "nav_bad_1",
            category = ActionCategory.BROWSER_NAVIGATE,
            title = "Open Unsupported Website",
            summary = "Open unsupported.example",
            target = "https://unsupported.example",
            parameters = mapOf("siteOrUrl" to "https://unsupported.example"),
            requiresConfirmation = true
        )
        val badNavJob = async { manager.executeWithApproval(badNavReq, "user_1") }
        delay(20)
        permissionManager.resolveApproval(true)
        val badNavRes = badNavJob.await()
        assertEquals(ActionStatus.FAILED, badNavRes.status)
        assertTrue(badNavRes.message.contains("not in JARVIS's supported websites", ignoreCase = true))

        // 3. Unsupported AI video service fails honestly
        val badVideoReq = ActionRequest(
            id = "vid_bad_1",
            category = ActionCategory.AI_VIDEO,
            title = "AI Video",
            summary = "Generate video",
            target = "UnsupportedVideoAI",
            parameters = mapOf("serviceName" to "UnsupportedVideoAI", "prompt" to "A sunset"),
            requiresConfirmation = true
        )
        val badVidJob = async { manager.executeWithApproval(badVideoReq, "user_1") }
        delay(20)
        permissionManager.resolveApproval(true)
        val badVidRes = badVidJob.await()
        assertEquals(ActionStatus.FAILED, badVidRes.status)
        assertTrue(badVidRes.message.contains("not an integrated AI video service", ignoreCase = true))

        // 4. Download cancellation & APK safety block
        val dlReq = ActionRequest(
            id = "dl_1",
            category = ActionCategory.DOWNLOAD,
            title = "Approve Download",
            summary = "Download installer.apk",
            target = "https://github.com/example/repo/releases/download/v1/installer.apk",
            parameters = mapOf("fileName" to "installer.apk"),
            requiresConfirmation = true
        )
        val dlCancelJob = async { manager.executeWithApproval(dlReq, "user_1") }
        delay(20)
        permissionManager.resolveApproval(false)
        assertEquals(ActionStatus.CANCELLED, dlCancelJob.await().status)

        val dlBlockedJob = async { manager.executeWithApproval(dlReq, "user_1") }
        delay(20)
        permissionManager.resolveApproval(true)
        val dlBlockedRes = dlBlockedJob.await()
        assertEquals(ActionStatus.FAILED, dlBlockedRes.status)
        assertTrue(dlBlockedRes.message.contains("blocked for security", ignoreCase = true))
    }
}
