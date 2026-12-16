package com.example.actions

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.util.Log
import com.example.browser.AuthorizedFileDownloader
import com.example.browser.OfficialAiVideoClient
import com.example.browser.WebAutomationController
import com.example.data.MemoryManager
import com.example.model.ActionCategory
import com.example.model.ActionRequest
import com.example.model.ActionResult
import com.example.model.ActionStatus
import com.example.model.MemoryCategory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.URLEncoder

private const val TAG = "ActionExecutionMgr"

private val SPOKEN_APP_ALIASES = mapOf(
    "yt" to "youtube",
    "you tube" to "youtube",
    "wa" to "whatsapp",
    "whats app" to "whatsapp",
    "insta" to "instagram",
    "fb" to "facebook",
    "calc" to "calculator",
    "cam" to "camera",
    "google chrome" to "chrome",
    "google maps" to "maps",
    "phone settings" to "settings"
)

private fun isPackageInstalled(pm: PackageManager, packageName: String): Boolean {
    return try {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(0L))
        } else {
            @Suppress("DEPRECATION")
            pm.getPackageInfo(packageName, 0)
        }
        true
    } catch (_: Exception) {
        false
    }
}

class AndroidAppLauncher(private val context: Context) : AppLauncher {

    override suspend fun listInstalledApps(): List<InstalledAppInfo> = withContext(Dispatchers.IO) {
        val pm = context.packageManager
        queryLauncherActivities(pm)
            .map { info ->
                InstalledAppInfo(
                    displayName = info.loadLabel(pm).toString().trim(),
                    packageName = info.activityInfo.packageName
                )
            }
            .filter { it.displayName.isNotBlank() && it.packageName != context.packageName }
            .distinctBy { it.packageName }
            .sortedBy { it.displayName.lowercase() }
    }

    override suspend fun launchApp(appNameOrPackage: String): ActionResult = withContext(Dispatchers.IO) {
        val rawQuery = appNameOrPackage.trim()
        if (rawQuery.isEmpty()) {
            return@withContext ActionResult(
                requestId = "app_launch",
                category = ActionCategory.APP_LAUNCHER,
                status = ActionStatus.FAILED,
                message = "No application name or package was provided."
            )
        }

        val pm = context.packageManager
        val normalizedInput = rawQuery.lowercase()
        val canonicalQuery = SPOKEN_APP_ALIASES[normalizedInput] ?: normalizedInput

        // 1. Direct package lookup if input looks like a package identifier
        val directIntent = if (rawQuery.contains('.')) {
            pm.getLaunchIntentForPackage(rawQuery)
        } else {
            null
        }
        if (directIntent != null) {
            return@withContext startResolvedIntent(
                intent = directIntent,
                resolvedLabel = rawQuery,
                packageName = rawQuery
            )
        }

        // 2. Query installed launcher apps and rank best match
        val installed = queryLauncherActivities(pm)
            .filter { it.activityInfo.packageName != context.packageName }
            .map { info ->
                Triple(
                    info.loadLabel(pm).toString().trim(),
                    info.activityInfo.packageName,
                    info
                )
            }

        val matched = installed.firstOrNull { (label, _, _) ->
            label.equals(canonicalQuery, ignoreCase = true) ||
                label.equals(rawQuery, ignoreCase = true)
        } ?: installed.firstOrNull { (label, _, _) ->
            label.lowercase().startsWith(canonicalQuery)
        } ?: installed.firstOrNull { (label, _, _) ->
            label.lowercase().contains(canonicalQuery)
        } ?: installed.firstOrNull { (_, pkg, _) ->
            pkg.lowercase().contains(canonicalQuery.replace(" ", ""))
        }

        if (matched != null) {
            val (label, pkg, _) = matched
            val launchIntent = pm.getLaunchIntentForPackage(pkg)
            if (launchIntent != null) {
                return@withContext startResolvedIntent(
                    intent = launchIntent,
                    resolvedLabel = label,
                    packageName = pkg
                )
            }
        }

        // 3. System Settings fallback when requested explicitly
        if (canonicalQuery == "settings") {
            val settingsIntent = Intent(Settings.ACTION_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            return@withContext startResolvedIntent(
                intent = settingsIntent,
                resolvedLabel = "Settings",
                packageName = "com.android.settings"
            )
        }

        val sampleInstalled = installed
            .map { it.first }
            .filter { it.isNotBlank() }
            .distinct()
            .take(5)
            .joinToString(", ")

        val hint = if (sampleInstalled.isNotBlank()) {
            " Available apps include: $sampleInstalled."
        } else {
            ""
        }

        return@withContext ActionResult(
            requestId = "app_launch",
            category = ActionCategory.APP_LAUNCHER,
            status = ActionStatus.FAILED,
            message = "Could not find an installed app matching \"$rawQuery\".$hint"
        )
    }

    private fun startResolvedIntent(
        intent: Intent,
        resolvedLabel: String,
        packageName: String
    ): ActionResult {
        return try {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
            ActionResult(
                requestId = "app_launch",
                category = ActionCategory.APP_LAUNCHER,
                status = ActionStatus.SUCCESSFUL,
                message = "Opened $resolvedLabel.",
                details = mapOf(
                    "resolvedAppName" to resolvedLabel,
                    "packageName" to packageName
                )
            )
        } catch (e: Exception) {
            Log.e(TAG, "Failed to launch app $resolvedLabel ($packageName)", e)
            ActionResult(
                requestId = "app_launch",
                category = ActionCategory.APP_LAUNCHER,
                status = ActionStatus.FAILED,
                message = e.localizedMessage ?: "Unable to launch $resolvedLabel."
            )
        }
    }

    private fun queryLauncherActivities(pm: PackageManager): List<ResolveInfo> {
        val mainIntent = Intent(Intent.ACTION_MAIN, null).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
        }
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.queryIntentActivities(mainIntent, PackageManager.ResolveInfoFlags.of(0L))
        } else {
            @Suppress("DEPRECATION")
            pm.queryIntentActivities(mainIntent, 0)
        }
    }
}

class AndroidBrowserActions(
    private val context: Context,
    private val webController: WebAutomationController? = null
) : BrowserActions {
    override suspend fun openWebsite(url: String): ActionResult {
        val normalizedUrl = normalizeSafeHttpUrl(url)
            ?: return ActionResult(
                requestId = "open_website",
                category = ActionCategory.BROWSER,
                status = ActionStatus.FAILED,
                message = "Only valid http:// or https:// web addresses can be opened."
            )
        return try {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(normalizedUrl)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            ActionResult(
                requestId = "open_website",
                category = ActionCategory.BROWSER,
                status = ActionStatus.SUCCESSFUL,
                message = "Opened $normalizedUrl in your browser.",
                details = mapOf("url" to normalizedUrl)
            )
        } catch (e: Exception) {
            Log.e(TAG, "Failed to open URL $normalizedUrl", e)
            ActionResult(
                requestId = "open_website",
                category = ActionCategory.BROWSER,
                status = ActionStatus.FAILED,
                message = e.localizedMessage ?: "No browser available to open $normalizedUrl."
            )
        }
    }

    override suspend fun searchWeb(query: String): ActionResult {
        val encoded = URLEncoder.encode(query.trim(), "UTF-8")
        return openWebsite("https://www.google.com/search?q=$encoded")
    }

    override suspend fun navigateSupportedSite(siteOrUrl: String): ActionResult {
        val controller = webController ?: return ActionResult(
            requestId = "browser_nav",
            category = ActionCategory.BROWSER_NAVIGATE,
            status = ActionStatus.FAILED,
            message = "JARVIS Web Workspace controller is not initialized."
        )
        return controller.navigateSupportedSite(siteOrUrl)
    }

    override suspend fun fillSupportedForm(
        fieldRole: String,
        textValue: String,
        siteHint: String
    ): ActionResult {
        val controller = webController ?: return ActionResult(
            requestId = "form_fill",
            category = ActionCategory.BROWSER_FORM_FILL,
            status = ActionStatus.FAILED,
            message = "JARVIS Web Workspace controller is not initialized."
        )
        return controller.enterTextIntoSupportedForm(
            textValue = textValue,
            siteHint = siteHint,
            submitAfterFill = false
        )
    }

    override suspend fun submitSupportedForm(
        fieldRole: String,
        textValue: String,
        siteHint: String
    ): ActionResult {
        val controller = webController ?: return ActionResult(
            requestId = "form_submit",
            category = ActionCategory.BROWSER_FORM_SUBMIT,
            status = ActionStatus.FAILED,
            message = "JARVIS Web Workspace controller is not initialized."
        )
        return controller.enterTextIntoSupportedForm(
            textValue = textValue,
            siteHint = siteHint,
            submitAfterFill = true
        )
    }

    private fun normalizeSafeHttpUrl(raw: String): String? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null
        val withScheme = if (trimmed.startsWith("http://", ignoreCase = true) ||
            trimmed.startsWith("https://", ignoreCase = true)
        ) {
            trimmed
        } else if (!trimmed.contains("://") && trimmed.contains('.')) {
            "https://$trimmed"
        } else {
            return null
        }
        val uri = Uri.parse(withScheme)
        val scheme = uri.scheme?.lowercase() ?: return null
        if (scheme != "https" && scheme != "http") return null
        if (uri.host.isNullOrBlank()) return null
        return withScheme
    }
}

class AndroidYouTubeActions(
    private val context: Context,
    private val browserActions: BrowserActions
) : YouTubeActions {

    override suspend fun searchYouTube(query: String, mediaType: String): ActionResult {
        val clean = query.trim()
        if (clean.isEmpty()) {
            return ActionResult(
                requestId = "youtube_search",
                category = ActionCategory.YOUTUBE,
                status = ActionStatus.FAILED,
                message = "YouTube search query cannot be empty."
            )
        }

        val encoded = URLEncoder.encode(clean, "UTF-8")
        val searchUrl = "https://www.youtube.com/results?search_query=$encoded"
        val pm = context.packageManager
        val youtubeInstalled = isPackageInstalled(pm, YOUTUBE_PACKAGE)

        if (youtubeInstalled) {
            val appIntent = Intent(Intent.ACTION_VIEW, Uri.parse(searchUrl)).apply {
                setPackage(YOUTUBE_PACKAGE)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            val openedInApp = try {
                context.startActivity(appIntent)
                true
            } catch (e: Exception) {
                Log.w(TAG, "YouTube package intent failed, falling back to browser", e)
                false
            }
            if (openedInApp) {
                return ActionResult(
                    requestId = "youtube_search",
                    category = ActionCategory.YOUTUBE,
                    status = ActionStatus.SUCCESSFUL,
                    message = "Opened YouTube and searched for \"$clean\".",
                    details = mapOf(
                        "query" to clean,
                        "mediaType" to mediaType,
                        "target" to "youtube_app"
                    )
                )
            }
        }

        val browserRes = browserActions.openWebsite(searchUrl)
        return browserRes.copy(
            category = ActionCategory.YOUTUBE,
            message = if (browserRes.status == ActionStatus.SUCCESSFUL) {
                "Opened YouTube search for \"$clean\" in your browser."
            } else {
                browserRes.message
            },
            details = browserRes.details + mapOf(
                "query" to clean,
                "mediaType" to mediaType,
                "target" to "browser"
            )
        )
    }

    override suspend fun openYouTubeUrl(url: String): ActionResult {
        val pm = context.packageManager
        if (isPackageInstalled(pm, YOUTUBE_PACKAGE)) {
            val launched = try {
                val appIntent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                    setPackage(YOUTUBE_PACKAGE)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(appIntent)
                true
            } catch (_: Exception) {
                false
            }
            if (launched) {
                return ActionResult(
                    requestId = "youtube_open",
                    category = ActionCategory.YOUTUBE,
                    status = ActionStatus.SUCCESSFUL,
                    message = "Opened YouTube.",
                    details = mapOf("url" to url)
                )
            }
        }
        val res = browserActions.openWebsite(url)
        return res.copy(category = ActionCategory.YOUTUBE)
    }

    private companion object {
        const val YOUTUBE_PACKAGE = "com.google.android.youtube"
    }
}

class AndroidWhatsAppActions(private val context: Context) : WhatsAppActions {

    private fun installedWhatsAppPackage(): String? {
        val pm = context.packageManager
        return when {
            isPackageInstalled(pm, WHATSAPP_PACKAGE) -> WHATSAPP_PACKAGE
            isPackageInstalled(pm, WHATSAPP_BUSINESS_PACKAGE) -> WHATSAPP_BUSINESS_PACKAGE
            else -> null
        }
    }

    override suspend fun openWhatsApp(
        contactOrPhone: String,
        selectContactOnly: Boolean
    ): ActionResult {
        val waPackage = installedWhatsAppPackage()
            ?: return ActionResult(
                requestId = "whatsapp_open",
                category = ActionCategory.WHATSAPP,
                status = ActionStatus.FAILED,
                message = "WhatsApp is not installed on this device."
            )

        val digitsOnly = contactOrPhone.filter { it.isDigit() }
        return try {
            if (!selectContactOnly && digitsOnly.length >= 8) {
                val chatIntent = Intent(
                    Intent.ACTION_VIEW,
                    Uri.parse("https://api.whatsapp.com/send?phone=$digitsOnly")
                ).apply {
                    setPackage(waPackage)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(chatIntent)
                ActionResult(
                    requestId = "whatsapp_open",
                    category = ActionCategory.WHATSAPP,
                    status = ActionStatus.SUCCESSFUL,
                    message = "Opened WhatsApp chat for ${contactOrPhone.ifBlank { digitsOnly }}.",
                    details = mapOf(
                        "recipient" to contactOrPhone,
                        "package" to waPackage
                    )
                )
            } else {
                val launchIntent = context.packageManager.getLaunchIntentForPackage(waPackage)
                    ?.apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
                    ?: return ActionResult(
                        requestId = "whatsapp_open",
                        category = ActionCategory.WHATSAPP,
                        status = ActionStatus.FAILED,
                        message = "Unable to launch WhatsApp."
                    )
                context.startActivity(launchIntent)
                ActionResult(
                    requestId = "whatsapp_open",
                    category = ActionCategory.WHATSAPP,
                    status = ActionStatus.SUCCESSFUL,
                    message = if (contactOrPhone.isNotBlank()) {
                        "Opened WhatsApp. Please select \"$contactOrPhone\" from your chats."
                    } else {
                        "Opened WhatsApp so you can select a contact."
                    },
                    details = mapOf("package" to waPackage)
                )
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to open WhatsApp", e)
            ActionResult(
                requestId = "whatsapp_open",
                category = ActionCategory.WHATSAPP,
                status = ActionStatus.FAILED,
                message = e.localizedMessage ?: "Unable to open WhatsApp."
            )
        }
    }

    override suspend fun prepareMessage(
        contactOrPhone: String,
        messageText: String,
        recipientName: String
    ): ActionResult {
        val cleanMessage = messageText.trim()
        if (cleanMessage.isEmpty()) {
            return ActionResult(
                requestId = "whatsapp_prepare",
                category = ActionCategory.WHATSAPP,
                status = ActionStatus.FAILED,
                message = "Message text cannot be empty."
            )
        }

        val waPackage = installedWhatsAppPackage()
            ?: return ActionResult(
                requestId = "whatsapp_prepare",
                category = ActionCategory.WHATSAPP,
                status = ActionStatus.FAILED,
                message = "WhatsApp is not installed on this device. Message was not sent."
            )

        val digitsOnly = contactOrPhone.filter { it.isDigit() }
        val encodedText = URLEncoder.encode(cleanMessage, "UTF-8")
        val displayRecipient = listOf(recipientName.trim(), contactOrPhone.trim())
            .firstOrNull { it.isNotBlank() }
            ?: "selected contact"

        return try {
            if (digitsOnly.length >= 8) {
                val directChatIntent = Intent(
                    Intent.ACTION_VIEW,
                    Uri.parse("https://api.whatsapp.com/send?phone=$digitsOnly&text=$encodedText")
                ).apply {
                    setPackage(waPackage)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(directChatIntent)
                ActionResult(
                    requestId = "whatsapp_prepare",
                    category = ActionCategory.WHATSAPP,
                    status = ActionStatus.SUCCESSFUL,
                    message = "Opened WhatsApp chat for $displayRecipient with prepared message: \"$cleanMessage\". Tap Send inside WhatsApp to send it.",
                    details = mapOf(
                        "recipient" to displayRecipient,
                        "phone" to digitsOnly,
                        "message" to cleanMessage,
                        "package" to waPackage
                    )
                )
            } else {
                val shareToWhatsApp = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, cleanMessage)
                    setPackage(waPackage)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(shareToWhatsApp)
                ActionResult(
                    requestId = "whatsapp_prepare",
                    category = ActionCategory.WHATSAPP,
                    status = ActionStatus.SUCCESSFUL,
                    message = "Opened WhatsApp contact selector with prepared message for $displayRecipient: \"$cleanMessage\". Select the contact and tap Send inside WhatsApp.",
                    details = mapOf(
                        "recipient" to displayRecipient,
                        "message" to cleanMessage,
                        "package" to waPackage
                    )
                )
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to prepare WhatsApp message", e)
            ActionResult(
                requestId = "whatsapp_prepare",
                category = ActionCategory.WHATSAPP,
                status = ActionStatus.FAILED,
                message = e.localizedMessage ?: "Unable to open WhatsApp."
            )
        }
    }

    private companion object {
        const val WHATSAPP_PACKAGE = "com.whatsapp"
        const val WHATSAPP_BUSINESS_PACKAGE = "com.whatsapp.w4b"
    }
}

class Phase1MediaActions : MediaActions {
    override suspend fun handleMediaCommand(command: String): ActionResult {
        return ActionResult(
            requestId = "media_control",
            category = ActionCategory.MEDIA,
            status = ActionStatus.FAILED,
            message = "Direct media playback controls ($command) are not enabled yet. Try searching YouTube instead."
        )
    }
}

class Phase1DownloadManager : AuthorizedDownloadManager {
    override suspend fun requestAuthorizedDownload(url: String, fileName: String): ActionResult {
        return ActionResult(
            requestId = "download",
            category = ActionCategory.DOWNLOAD,
            status = ActionStatus.FAILED,
            message = "Authorized file downloads ($fileName) are not enabled in this phase."
        )
    }
}

class ActionExecutionManager(
    private val context: Context,
    private val permissionManager: PermissionManager,
    private val memoryManager: MemoryManager,
    val webAutomationController: WebAutomationController = WebAutomationController(),
    val appLauncher: AppLauncher = AndroidAppLauncher(context),
    val browserActions: BrowserActions = AndroidBrowserActions(context, webAutomationController),
    val youTubeActions: YouTubeActions = AndroidYouTubeActions(context, browserActions),
    val whatsAppActions: WhatsAppActions = AndroidWhatsAppActions(context),
    val aiVideoActions: AiVideoServiceActions = OfficialAiVideoClient(webAutomationController),
    val mediaActions: MediaActions = Phase1MediaActions(),
    val downloadManager: AuthorizedDownloadManager = AuthorizedFileDownloader(context, webAutomationController)
) {

    suspend fun executeWithApproval(
        request: ActionRequest,
        userId: String,
        onStatusChanged: (ActionStatus) -> Unit = {}
    ): ActionResult {
        onStatusChanged(ActionStatus.PENDING)

        var approvedRequest = request
        if (request.requiresConfirmation) {
            onStatusChanged(ActionStatus.AWAITING_USER_APPROVAL)
            val decision = permissionManager.requestUserApproval(request)
            approvedRequest = decision.request
            if (!decision.approved) {
                onStatusChanged(ActionStatus.CANCELLED)
                return ActionResult(
                    requestId = approvedRequest.id,
                    category = approvedRequest.category,
                    status = ActionStatus.CANCELLED,
                    message = "Action \"${approvedRequest.title}\" was cancelled by the user."
                )
            }
        }

        onStatusChanged(ActionStatus.EXECUTING)
        val result = when (approvedRequest.category) {
            ActionCategory.APP_LAUNCHER -> {
                val targetApp = approvedRequest.parameters["appName"]?.takeIf { it.isNotBlank() }
                    ?: approvedRequest.target
                appLauncher.launchApp(targetApp)
            }
            ActionCategory.BROWSER -> {
                val query = approvedRequest.parameters["searchQuery"]
                if (!query.isNullOrBlank()) {
                    browserActions.searchWeb(query)
                } else {
                    browserActions.openWebsite(approvedRequest.target)
                }
            }
            ActionCategory.BROWSER_NAVIGATE -> {
                val targetSite = approvedRequest.parameters["siteOrUrl"] ?: approvedRequest.target
                browserActions.navigateSupportedSite(targetSite)
            }
            ActionCategory.BROWSER_FORM_FILL -> {
                val textValue = approvedRequest.parameters["textValue"].orEmpty()
                val siteHint = approvedRequest.parameters["siteHint"].orEmpty()
                val fieldRole = approvedRequest.parameters["fieldRole"] ?: "search_or_prompt"
                browserActions.fillSupportedForm(fieldRole, textValue, siteHint)
            }
            ActionCategory.BROWSER_FORM_SUBMIT -> {
                val textValue = approvedRequest.parameters["textValue"].orEmpty()
                val siteHint = approvedRequest.parameters["siteHint"].orEmpty()
                val fieldRole = approvedRequest.parameters["fieldRole"] ?: "search_or_prompt"
                browserActions.submitSupportedForm(fieldRole, textValue, siteHint)
            }
            ActionCategory.AI_VIDEO -> {
                val serviceName = approvedRequest.parameters["serviceName"] ?: approvedRequest.target
                val prompt = approvedRequest.parameters["prompt"].orEmpty()
                val aspectRatio = approvedRequest.parameters["aspectRatio"] ?: "16:9"
                val preferApi = approvedRequest.parameters["preferApi"]?.toBoolean() ?: false
                aiVideoActions.interactWithVideoService(
                    serviceName = serviceName,
                    prompt = prompt,
                    aspectRatio = aspectRatio,
                    preferApi = preferApi
                )
            }
            ActionCategory.YOUTUBE -> {
                val query = approvedRequest.parameters["query"] ?: approvedRequest.target
                val mediaType = approvedRequest.parameters["mediaType"] ?: "video"
                youTubeActions.searchYouTube(query, mediaType)
            }
            ActionCategory.WHATSAPP -> {
                val mode = approvedRequest.parameters["mode"] ?: "prepare_message"
                val recipientName = approvedRequest.parameters["recipient"].orEmpty()
                val recipientPhone = approvedRequest.parameters["recipientPhone"].orEmpty()
                val contactTarget = recipientPhone.ifBlank { recipientName.ifBlank { approvedRequest.target } }
                if (mode == "open_whatsapp") {
                    val selectOnly = approvedRequest.parameters["selectContact"]?.toBoolean() ?: false
                    whatsAppActions.openWhatsApp(
                        contactOrPhone = contactTarget,
                        selectContactOnly = selectOnly
                    )
                } else {
                    val msg = approvedRequest.parameters["message"].orEmpty()
                    whatsAppActions.prepareMessage(
                        contactOrPhone = contactTarget,
                        messageText = msg,
                        recipientName = recipientName
                    )
                }
            }
            ActionCategory.MEDIA -> {
                mediaActions.handleMediaCommand(approvedRequest.target)
            }
            ActionCategory.DOWNLOAD -> {
                val fileName = approvedRequest.parameters["fileName"] ?: ""
                val allowWorkspaceHost = approvedRequest.parameters["fromWorkspace"]?.toBoolean() ?: false
                if (downloadManager is AuthorizedFileDownloader) {
                    downloadManager.downloadFile(
                        url = approvedRequest.target,
                        fileName = fileName,
                        allowWorkspaceHost = allowWorkspaceHost
                    )
                } else {
                    downloadManager.requestAuthorizedDownload(approvedRequest.target, fileName)
                }
            }
            ActionCategory.MEMORY -> {
                val key = approvedRequest.parameters["memoryKey"] ?: approvedRequest.target
                val content = approvedRequest.parameters["content"] ?: approvedRequest.summary
                val catRaw = approvedRequest.parameters["category"] ?: MemoryCategory.PREFERENCE.name
                val cat = MemoryCategory.safeValueOf(catRaw)
                val saveRes = memoryManager.saveApprovedMemory(userId, key, content, cat)
                if (saveRes.isSuccess) {
                    ActionResult(
                        requestId = approvedRequest.id,
                        category = ActionCategory.MEMORY,
                        status = ActionStatus.SUCCESSFUL,
                        message = "Saved memory \"$key\"."
                    )
                } else {
                    ActionResult(
                        requestId = approvedRequest.id,
                        category = ActionCategory.MEMORY,
                        status = ActionStatus.FAILED,
                        message = saveRes.exceptionOrNull()?.localizedMessage ?: "Could not save memory."
                    )
                }
            }
            ActionCategory.SYSTEM -> {
                ActionResult(
                    requestId = approvedRequest.id,
                    category = ActionCategory.SYSTEM,
                    status = ActionStatus.FAILED,
                    message = "System action \"${approvedRequest.title}\" is not enabled."
                )
            }
        }.copy(requestId = approvedRequest.id)

        onStatusChanged(result.status)
        return result
    }
}
