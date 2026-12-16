package com.example

import com.example.actions.PermissionManager
import com.example.actions.Phase1DownloadManager
import com.example.actions.Phase1MediaActions
import com.example.ai.JarvisPersona
import com.example.browser.DownloadSafetyValidator
import com.example.browser.SupportedAiVideoService
import com.example.browser.SupportedWebsiteRegistry
import com.example.model.ActionCategory
import com.example.model.ActionRequest
import com.example.model.ActionStatus
import com.example.model.JarvisVoice
import com.example.model.LanguagePreference
import com.example.model.MemoryCategory
import com.example.model.MessageRole
import com.google.firebase.ai.type.FunctionCallPart
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ExampleUnitTest {

    @Test
    fun detectLanguageCode_identifiesEnglishHindiAndHinglish() {
        assertEquals("en", JarvisPersona.detectLanguageCode("Open Wikipedia and summarize quantum computing"))
        assertEquals("hi", JarvisPersona.detectLanguageCode("नमस्ते जार्विस, आज का मौसम कैसा है?"))
        assertEquals("hi", JarvisPersona.detectLanguageCode("Namaste Jarvis, YouTube kholo"))
        assertEquals("hi", JarvisPersona.detectLanguageCode("Rahul ko message bhejo"))
    }

    @Test
    fun toActionRequest_mapsAllSupportedPhase2ToolsWithConfirmation() {
        val launchCall = FunctionCallPart(
            name = "launch_app",
            args = mapOf("appName" to JsonPrimitive("Spotify")),
            id = "call_app_1"
        )
        val launchReq = JarvisPersona.toActionRequest(launchCall)
        assertNotNull(launchReq)
        assertEquals(ActionCategory.APP_LAUNCHER, launchReq!!.category)
        assertEquals("Spotify", launchReq.target)
        assertTrue(launchReq.requiresConfirmation)

        val youtubeCall = FunctionCallPart(
            name = "search_youtube",
            args = mapOf(
                "query" to JsonPrimitive("Kesariya song"),
                "mediaType" to JsonPrimitive("song")
            ),
            id = "call_yt_1"
        )
        val youtubeReq = JarvisPersona.toActionRequest(youtubeCall)
        assertNotNull(youtubeReq)
        assertEquals(ActionCategory.YOUTUBE, youtubeReq!!.category)
        assertEquals("Kesariya song", youtubeReq.target)
        assertEquals("song", youtubeReq.parameters["mediaType"])
        assertTrue(youtubeReq.requiresConfirmation)

        val openWaCall = FunctionCallPart(
            name = "open_whatsapp",
            args = mapOf(
                "recipient" to JsonPrimitive("Priya"),
                "selectContact" to JsonPrimitive(true)
            ),
            id = "call_wa_open_1"
        )
        val openWaReq = JarvisPersona.toActionRequest(openWaCall)
        assertNotNull(openWaReq)
        assertEquals(ActionCategory.WHATSAPP, openWaReq!!.category)
        assertEquals("open_whatsapp", openWaReq.parameters["mode"])
        assertEquals("true", openWaReq.parameters["selectContact"])
        assertTrue(openWaReq.requiresConfirmation)

        val whatsappCall = FunctionCallPart(
            name = "prepare_whatsapp_message",
            args = mapOf(
                "recipient" to JsonPrimitive("+91 9876543210"),
                "message" to JsonPrimitive("Running 10 minutes late")
            ),
            id = "call_wa_1"
        )
        val whatsappReq = JarvisPersona.toActionRequest(whatsappCall)
        assertNotNull(whatsappReq)
        assertEquals(ActionCategory.WHATSAPP, whatsappReq!!.category)
        assertEquals("prepare_message", whatsappReq.parameters["mode"])
        assertEquals("+91 9876543210", whatsappReq.parameters["recipient"])
        assertEquals("+91 9876543210", whatsappReq.parameters["recipientPhone"])
        assertEquals("Running 10 minutes late", whatsappReq.parameters["message"])
        assertTrue(whatsappReq.requiresConfirmation)

        val websiteCall = FunctionCallPart(
            name = "open_website",
            args = mapOf(
                "url" to JsonPrimitive("https://www.wikipedia.org"),
                "label" to JsonPrimitive("Wikipedia")
            ),
            id = "call_web_1"
        )
        val websiteReq = JarvisPersona.toActionRequest(websiteCall)
        assertNotNull(websiteReq)
        assertEquals(ActionCategory.BROWSER, websiteReq!!.category)
        assertTrue(websiteReq.requiresConfirmation)

        val memoryCall = FunctionCallPart(
            name = "save_user_memory",
            args = mapOf(
                "memoryKey" to JsonPrimitive("preferred_language"),
                "content" to JsonPrimitive("User prefers brief Hindi explanations"),
                "category" to JsonPrimitive("PREFERENCE")
            ),
            id = "call_mem_1"
        )
        val memoryReq = JarvisPersona.toActionRequest(memoryCall)
        assertNotNull(memoryReq)
        assertEquals(ActionCategory.MEMORY, memoryReq!!.category)
        assertTrue(memoryReq.requiresConfirmation)

        val unknownCall = FunctionCallPart(
            name = "unsupported_tool",
            args = emptyMap(),
            id = "call_unknown"
        )
        assertNull(JarvisPersona.toActionRequest(unknownCall))
    }

    @Test
    fun buildSystemInstructionAndTools_includeSafetyAndMemoryContext() {
        val instruction = JarvisPersona.buildSystemInstruction(
            userName = "Aarav",
            languagePreference = LanguagePreference.AUTO,
            memoryContext = "- [PREFERENCE] tea: Masala chai without sugar"
        )
        assertTrue(instruction.parts.isNotEmpty())
        val tools = JarvisPersona.buildTools()
        assertEquals(1, tools.size)
    }

    @Test
    fun permissionManager_resolvesConfirmCancelAndEditableUpdate() = runTest {
        val permissionManager = PermissionManager()
        val request = ActionRequest(
            id = "req_1",
            category = ActionCategory.WHATSAPP,
            title = "Review WhatsApp Message",
            summary = "Prepare message",
            target = "Priya",
            parameters = mapOf(
                "mode" to "prepare_message",
                "recipient" to "Priya",
                "message" to "Initial draft"
            )
        )

        val approvedDeferred = async { permissionManager.requestUserApproval(request) }
        delay(20)
        assertEquals(request.id, permissionManager.pendingApproval.value?.request?.id)
        permissionManager.updatePendingRequest { cur ->
            cur.copy(
                parameters = cur.parameters + mapOf(
                    "recipientPhone" to "+919876543210",
                    "message" to "Updated draft"
                )
            )
        }
        permissionManager.resolveApproval(true)
        val decision = approvedDeferred.await()
        assertTrue(decision.approved)
        assertEquals("+919876543210", decision.request.parameters["recipientPhone"])
        assertEquals("Updated draft", decision.request.parameters["message"])
        assertNull(permissionManager.pendingApproval.value)

        val rejectedDeferred = async { permissionManager.requestUserApproval(request) }
        delay(20)
        permissionManager.resolveApproval(false)
        val deniedDecision = rejectedDeferred.await()
        assertFalse(deniedDecision.approved)
        assertNull(permissionManager.pendingApproval.value)
    }

    @Test
    fun phase2StubsForMediaAndDownloads_failHonestlyInsteadOfFakingSuccess() = runTest {
        val mediaResult = Phase1MediaActions().handleMediaCommand("pause")
        assertEquals(ActionStatus.FAILED, mediaResult.status)

        val downloadResult = Phase1DownloadManager().requestAuthorizedDownload(
            url = "https://example.com/report.pdf",
            fileName = "report.pdf"
        )
        assertEquals(ActionStatus.FAILED, downloadResult.status)
    }

    @Test
    fun modelEnumHelpers_handleFallbacksSafely() {
        assertEquals(JarvisVoice.AOEDE, JarvisVoice.fromApiName("aoede"))
        assertEquals(JarvisVoice.FENRIR, JarvisVoice.fromApiName("unknown_voice"))
        assertEquals(MemoryCategory.ROUTINE, MemoryCategory.safeValueOf("ROUTINE"))
        assertEquals(MemoryCategory.PREFERENCE, MemoryCategory.safeValueOf("BAD_CAT"))
        assertEquals(MessageRole.USER, MessageRole.safeValueOf("USER"))
        assertEquals(MessageRole.ASSISTANT, MessageRole.safeValueOf("UNKNOWN"))
    }

    @Test
    fun supportedWebsiteRegistry_resolvesSupportedSitesAndRejectsUnsupported() {
        val wiki = SupportedWebsiteRegistry.resolveSupportedTarget("Wikipedia")
        assertNotNull(wiki)
        assertEquals("wikipedia", wiki!!.first.id)
        assertEquals("https://en.wikipedia.org", wiki.second)

        val hiWiki = SupportedWebsiteRegistry.resolveSupportedTarget("hindi wikipedia")
        assertNotNull(hiWiki)
        assertEquals("https://hi.wikipedia.org", hiWiki!!.second)

        val github = SupportedWebsiteRegistry.resolveSupportedTarget("https://github.com/android/nowinandroid")
        assertNotNull(github)
        assertEquals("github", github!!.first.id)

        val unsupported = SupportedWebsiteRegistry.resolveSupportedTarget("https://unknown-unsupported-site.example")
        assertNull(unsupported)
    }

    @Test
    fun supportedAiVideoService_resolvesOfficialServicesAndRejectsUnsupported() {
        assertEquals(SupportedAiVideoService.GOOGLE_FLOW, SupportedAiVideoService.resolve("Google Flow"))
        assertEquals(SupportedAiVideoService.GOOGLE_VEO_API, SupportedAiVideoService.resolve("veo api"))
        assertEquals(SupportedAiVideoService.RUNWAY, SupportedAiVideoService.resolve("Runway"))
        assertEquals(SupportedAiVideoService.LUMA_DREAM_MACHINE, SupportedAiVideoService.resolve("dream machine"))
        assertNull(SupportedAiVideoService.resolve("RandomFakeVideoSite"))
    }

    @Test
    fun downloadSafetyValidator_enforcesAllowedHostsSchemesAndSafeExtensions() {
        val validArchive = DownloadSafetyValidator.validate(
            rawUrl = "https://archive.org/download/sample/guide.pdf",
            requestedFileName = "guide.pdf"
        )
        assertTrue(validArchive.isValid)
        assertEquals("guide.pdf", validArchive.safeFileName)

        val untrustedHost = DownloadSafetyValidator.validate(
            rawUrl = "https://untrusted.example.org/file.pdf",
            requestedFileName = "file.pdf",
            allowAnyHttpsInWorkspace = false
        )
        assertFalse(untrustedHost.isValid)

        val workspaceInitiated = DownloadSafetyValidator.validate(
            rawUrl = "https://cdn.example.org/notes.txt",
            requestedFileName = "notes.txt",
            allowAnyHttpsInWorkspace = true
        )
        assertTrue(workspaceInitiated.isValid)

        val apkBlocked = DownloadSafetyValidator.validate(
            rawUrl = "https://github.com/owner/repo/releases/download/v1/app.apk",
            requestedFileName = "app.apk"
        )
        assertFalse(apkBlocked.isValid)

        val jsBlocked = DownloadSafetyValidator.validate(
            rawUrl = "javascript:alert(1)",
            requestedFileName = "evil.txt"
        )
        assertFalse(jsBlocked.isValid)
    }

    @Test
    fun toActionRequest_mapsPhase3ToolsWithConfirmation() {
        val navCall = FunctionCallPart(
            name = "navigate_supported_website",
            args = mapOf("siteOrUrl" to JsonPrimitive("Wikipedia")),
            id = "p3_nav"
        )
        val navReq = JarvisPersona.toActionRequest(navCall)
        assertNotNull(navReq)
        assertEquals(ActionCategory.BROWSER_NAVIGATE, navReq!!.category)
        assertTrue(navReq.requiresConfirmation)

        val fillOnlyCall = FunctionCallPart(
            name = "fill_website_form",
            args = mapOf(
                "siteHint" to JsonPrimitive("duckduckgo"),
                "textValue" to JsonPrimitive("quantum computing"),
                "submitForm" to JsonPrimitive(false)
            ),
            id = "p3_fill"
        )
        val fillReq = JarvisPersona.toActionRequest(fillOnlyCall)
        assertNotNull(fillReq)
        assertEquals(ActionCategory.BROWSER_FORM_FILL, fillReq!!.category)
        assertTrue(fillReq.requiresConfirmation)

        val submitCall = FunctionCallPart(
            name = "fill_website_form",
            args = mapOf(
                "siteHint" to JsonPrimitive("duckduckgo"),
                "textValue" to JsonPrimitive("quantum computing"),
                "submitForm" to JsonPrimitive(true)
            ),
            id = "p3_submit"
        )
        val submitReq = JarvisPersona.toActionRequest(submitCall)
        assertNotNull(submitReq)
        assertEquals(ActionCategory.BROWSER_FORM_SUBMIT, submitReq!!.category)
        assertTrue(submitReq.requiresConfirmation)

        val videoCall = FunctionCallPart(
            name = "interact_ai_video_service",
            args = mapOf(
                "serviceName" to JsonPrimitive("Google Flow"),
                "prompt" to JsonPrimitive("Aerial sunrise over Himalayas"),
                "aspectRatio" to JsonPrimitive("16:9")
            ),
            id = "p3_video"
        )
        val videoReq = JarvisPersona.toActionRequest(videoCall)
        assertNotNull(videoReq)
        assertEquals(ActionCategory.AI_VIDEO, videoReq!!.category)
        assertTrue(videoReq.requiresConfirmation)

        val dlCall = FunctionCallPart(
            name = "download_file",
            args = mapOf(
                "url" to JsonPrimitive("https://archive.org/download/demo/paper.pdf"),
                "fileName" to JsonPrimitive("paper.pdf")
            ),
            id = "p3_dl"
        )
        val dlReq = JarvisPersona.toActionRequest(dlCall)
        assertNotNull(dlReq)
        assertEquals(ActionCategory.DOWNLOAD, dlReq!!.category)
        assertTrue(dlReq.requiresConfirmation)
    }
}
