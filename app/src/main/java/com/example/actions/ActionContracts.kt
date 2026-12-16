package com.example.actions

import com.example.model.ActionResult

data class InstalledAppInfo(
    val displayName: String,
    val packageName: String
)

interface AppLauncher {
    suspend fun launchApp(appNameOrPackage: String): ActionResult
    suspend fun listInstalledApps(): List<InstalledAppInfo>
}

interface YouTubeActions {
    suspend fun searchYouTube(query: String, mediaType: String = "video"): ActionResult
    suspend fun openYouTubeUrl(url: String): ActionResult
}

interface WhatsAppActions {
    suspend fun openWhatsApp(
        contactOrPhone: String = "",
        selectContactOnly: Boolean = false
    ): ActionResult

    suspend fun prepareMessage(
        contactOrPhone: String,
        messageText: String,
        recipientName: String = ""
    ): ActionResult
}

interface BrowserActions {
    suspend fun openWebsite(url: String): ActionResult
    suspend fun searchWeb(query: String): ActionResult
    suspend fun navigateSupportedSite(siteOrUrl: String): ActionResult
    suspend fun fillSupportedForm(
        fieldRole: String,
        textValue: String,
        siteHint: String = ""
    ): ActionResult
    suspend fun submitSupportedForm(
        fieldRole: String,
        textValue: String,
        siteHint: String = ""
    ): ActionResult
}

interface AiVideoServiceActions {
    suspend fun interactWithVideoService(
        serviceName: String,
        prompt: String,
        aspectRatio: String = "16:9",
        preferApi: Boolean = false
    ): ActionResult
}

interface MediaActions {
    suspend fun handleMediaCommand(command: String): ActionResult
}

interface AuthorizedDownloadManager {
    suspend fun requestAuthorizedDownload(url: String, fileName: String): ActionResult
}
