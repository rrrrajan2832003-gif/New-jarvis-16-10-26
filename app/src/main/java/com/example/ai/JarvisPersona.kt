package com.example.ai

import com.example.browser.SupportedAiVideoService
import com.example.browser.SupportedWebsiteRegistry
import com.example.model.ActionCategory
import com.example.model.ActionRequest
import com.example.model.LanguagePreference
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.FunctionCallPart
import com.google.firebase.ai.type.FunctionDeclaration
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.Tool
import com.google.firebase.ai.type.content
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import java.util.UUID

object JarvisPersona {

    fun buildSystemInstruction(
        userName: String,
        languagePreference: LanguagePreference,
        memoryContext: String
    ): Content {
        val memorySection = if (memoryContext.isNotBlank()) {
            """
            Approved user memories & preferences (use naturally when helpful):
            $memoryContext
            """.trimIndent()
        } else {
            "No saved memories yet."
        }

        val supportedSites = SupportedWebsiteRegistry.supportedSiteNames()
        val supportedVideoServices = SupportedAiVideoService.supportedNamesSummary()

        val prompt = """
            You are JARVIS, a calm, intelligent, composed, professional, and friendly personal AI assistant.
            You are assisting $userName on their Android phone.

            Core communication rules:
            1. Speak and write naturally, warmly, and concisely—never robotic or overly verbose.
            2. Give short, direct answers for simple questions, and clear structured explanations when a topic is complex.
            3. Language rules: ${languagePreference.instructionHint}
               If the user speaks or writes in Hindi (Devanagari or Romanized Hinglish), reply naturally in Hindi. If they speak English, reply in English. Match the user's language seamlessly on every turn.
            4. Remember context from the current conversation and handle follow-up requests smoothly.
            5. CRITICAL HONESTY RULE: Never claim that an action (opening an app, searching YouTube, opening WhatsApp, preparing a message, opening/navigating a website, filling/submitting a form, interacting with an AI video service, downloading a file, or saving a memory) succeeded unless you actually invoked the corresponding tool and received `"status": "SUCCESSFUL"`. Never pretend unsupported websites or services are integrated! If a tool returns `"CANCELLED"` or `"FAILED"`, inform the user honestly and calmly using the returned result message.
            6. Phone, Browser & Automation Rules (Always User-Approved):
               - Use `launch_app` to open installed Android apps.
               - Use `search_youtube` to search songs, music, or videos on YouTube.
               - Use `open_whatsapp` / `prepare_whatsapp_message` for WhatsApp (never claims auto-sending).
               - Use `open_website` to open any website URL in the external Android browser.
               - Use `navigate_supported_website` to open and navigate supported sites inside JARVIS Web Workspace ($supportedSites).
               - Use `fill_website_form` to enter user-provided text into a supported website form. Only set `submitForm = true` if the user wants to submit; the app will ask for explicit confirmation before filling or submitting.
               - Use `interact_ai_video_service` ONLY for supported AI video generation services ($supportedVideoServices). Do NOT claim unsupported AI video sites are integrated.
               - Use `download_file` ONLY when downloading is permitted; the app always requests explicit user approval before downloading any file.
               - Use `save_user_memory` only when the user explicitly asks to remember a preference or fact.

            $memorySection
        """.trimIndent()

        return content(role = "system") { text(prompt) }
    }

    fun buildTools(): List<Tool> {
        val launchApp = FunctionDeclaration(
            name = "launch_app",
            description = "Requests user confirmation to open an installed Android application by name or package.",
            parameters = mapOf(
                "appName" to Schema.string("Display name or package name of the installed Android application to open")
            )
        )

        val searchYouTube = FunctionDeclaration(
            name = "search_youtube",
            description = "Requests user confirmation to open YouTube and search for a song, music track, or video.",
            parameters = mapOf(
                "query" to Schema.string("Song title, artist, or video search query for YouTube"),
                "mediaType" to Schema.enumeration(
                    values = listOf("song", "video", "any"),
                    description = "Type of YouTube content being searched"
                )
            ),
            optionalParameters = listOf("mediaType")
        )

        val openWhatsApp = FunctionDeclaration(
            name = "open_whatsapp",
            description = "Requests user confirmation to open WhatsApp and select a contact or open a specific contact chat.",
            parameters = mapOf(
                "recipient" to Schema.string("Optional contact name or phone number to open in WhatsApp"),
                "selectContact" to Schema.boolean("True when the user wants to open WhatsApp or the contact picker to choose a contact")
            ),
            optionalParameters = listOf("recipient", "selectContact")
        )

        val prepareWhatsApp = FunctionDeclaration(
            name = "prepare_whatsapp_message",
            description = "Prepares a WhatsApp message draft from voice or text input and displays both the recipient and exact message for user confirmation before opening WhatsApp. Never sends automatically.",
            parameters = mapOf(
                "recipient" to Schema.string("Recipient contact name or phone number"),
                "message" to Schema.string("Exact prepared message text")
            )
        )

        val openWebsite = FunctionDeclaration(
            name = "open_website",
            description = "Requests user confirmation to open a website URL in the external Android browser.",
            parameters = mapOf(
                "url" to Schema.string("Full website URL or domain such as https://www.wikipedia.org"),
                "label" to Schema.string("Human-readable label describing the website")
            ),
            optionalParameters = listOf("label")
        )

        val navigateSupportedWebsite = FunctionDeclaration(
            name = "navigate_supported_website",
            description = "Requests user confirmation to open and navigate a supported website inside JARVIS Web Workspace (Wikipedia, DuckDuckGo, GitHub, Internet Archive, Google AI Studio, Google Flow, Runway, Luma Dream Machine).",
            parameters = mapOf(
                "siteOrUrl" to Schema.string("Supported website name (e.g. 'Wikipedia', 'DuckDuckGo', 'GitHub', 'Archive.org') or supported https URL")
            )
        )

        val fillWebsiteForm = FunctionDeclaration(
            name = "fill_website_form",
            description = "Requests user confirmation to enter user-provided text into a supported website's form field, and optionally submit it after explicit approval.",
            parameters = mapOf(
                "textValue" to Schema.string("Exact user-provided text to enter into the form field"),
                "siteHint" to Schema.string("Optional supported website name or URL if not already open"),
                "fieldRole" to Schema.string("Purpose of the field, e.g. 'search' or 'video_prompt'"),
                "submitForm" to Schema.boolean("Set to true only if the user also wants to submit the form after reviewing the text")
            ),
            optionalParameters = listOf("siteHint", "fieldRole", "submitForm")
        )

        val interactAiVideoService = FunctionDeclaration(
            name = "interact_ai_video_service",
            description = "Requests user confirmation to interact with a supported AI video generation service (Google Veo Official API, Google Flow, Google AI Studio, Runway, or Luma Dream Machine).",
            parameters = mapOf(
                "serviceName" to Schema.string("Name of the supported AI video service, e.g. 'Google Flow', 'Runway', 'Luma Dream Machine', 'Google AI Studio', or 'Google Veo Official API'"),
                "prompt" to Schema.string("Optional video prompt text provided by the user"),
                "aspectRatio" to Schema.string("Optional aspect ratio such as '16:9' or '9:16'"),
                "preferApi" to Schema.boolean("True only if calling Google Veo Official REST API directly")
            ),
            optionalParameters = listOf("prompt", "aspectRatio", "preferApi")
        )

        val downloadFile = FunctionDeclaration(
            name = "download_file",
            description = "Requests explicit user approval before downloading a permitted file over HTTPS into Downloads/JARVIS.",
            parameters = mapOf(
                "url" to Schema.string("Permitted HTTPS download URL"),
                "fileName" to Schema.string("Suggested filename with extension, e.g. 'sample.pdf'")
            ),
            optionalParameters = listOf("fileName")
        )

        val saveMemory = FunctionDeclaration(
            name = "save_user_memory",
            description = "Requests user approval to save a preference or personal fact to long-term memory.",
            parameters = mapOf(
                "memoryKey" to Schema.string("Short snake_case key, e.g. preferred_city or coffee_order"),
                "content" to Schema.string("Clear description of what to remember"),
                "category" to Schema.enumeration(
                    values = listOf("PREFERENCE", "FACT", "ROUTINE", "TASK_CONTEXT"),
                    description = "Category of the memory"
                )
            ),
            optionalParameters = listOf("category")
        )

        return listOf(
            Tool.functionDeclarations(
                listOf(
                    launchApp,
                    searchYouTube,
                    openWhatsApp,
                    prepareWhatsApp,
                    openWebsite,
                    navigateSupportedWebsite,
                    fillWebsiteForm,
                    interactAiVideoService,
                    downloadFile,
                    saveMemory
                )
            )
        )
    }

    fun toActionRequest(call: FunctionCallPart): ActionRequest? {
        val id = call.id?.takeIf { it.isNotBlank() } ?: UUID.randomUUID().toString()
        fun arg(key: String): String =
            call.args[key]?.let { element ->
                if (element is JsonPrimitive) element.contentOrNull else element.jsonPrimitive.contentOrNull
            }?.trim().orEmpty()

        return when (call.name) {
            "launch_app" -> {
                val appName = arg("appName")
                ActionRequest(
                    id = id,
                    category = ActionCategory.APP_LAUNCHER,
                    title = "Open Application",
                    summary = "Open \"$appName\" on your phone",
                    target = appName,
                    parameters = mapOf("appName" to appName),
                    requiresConfirmation = true,
                    safetyNote = "Confirm to launch $appName."
                )
            }
            "search_youtube" -> {
                val query = arg("query")
                val mediaType = arg("mediaType").ifBlank { "video" }
                ActionRequest(
                    id = id,
                    category = ActionCategory.YOUTUBE,
                    title = if (mediaType == "song") "Search Song on YouTube" else "Search YouTube",
                    summary = "Open YouTube and search for \"$query\"",
                    target = query,
                    parameters = mapOf(
                        "query" to query,
                        "mediaType" to mediaType
                    ),
                    requiresConfirmation = true,
                    safetyNote = "Confirm to open YouTube with this search query."
                )
            }
            "open_whatsapp" -> {
                val recipient = arg("recipient")
                val selectContactRaw = arg("selectContact")
                val selectContact = selectContactRaw.equals("true", ignoreCase = true) || recipient.isBlank()
                val phoneDigits = recipient.filter { it.isDigit() }
                val phoneIfValid = if (phoneDigits.length >= 8) recipient else ""
                ActionRequest(
                    id = id,
                    category = ActionCategory.WHATSAPP,
                    title = "Open WhatsApp & Select Contact",
                    summary = if (recipient.isNotBlank()) {
                        "Open WhatsApp for $recipient"
                    } else {
                        "Open WhatsApp so you can select a contact"
                    },
                    target = recipient.ifBlank { "WhatsApp" },
                    parameters = buildMap {
                        put("mode", "open_whatsapp")
                        put("selectContact", selectContact.toString())
                        if (recipient.isNotBlank()) put("recipient", recipient)
                        if (phoneIfValid.isNotBlank()) put("recipientPhone", phoneIfValid)
                    },
                    requiresConfirmation = true,
                    safetyNote = "Tap Pick Contact to choose a phone contact first, or Confirm to open WhatsApp directly."
                )
            }
            "prepare_whatsapp_message" -> {
                val recipient = arg("recipient")
                val message = arg("message")
                val phoneDigits = recipient.filter { it.isDigit() }
                val phoneIfValid = if (phoneDigits.length >= 8) recipient else ""
                ActionRequest(
                    id = id,
                    category = ActionCategory.WHATSAPP,
                    title = "Review WhatsApp Message",
                    summary = "Review recipient and message before opening WhatsApp.",
                    target = recipient,
                    parameters = buildMap {
                        put("mode", "prepare_message")
                        put("recipient", recipient.ifBlank { "Select contact" })
                        if (phoneIfValid.isNotBlank()) put("recipientPhone", phoneIfValid)
                        put("message", message)
                    },
                    requiresConfirmation = true,
                    safetyNote = "JARVIS shows the recipient and exact message below. Confirming opens WhatsApp with this draft — you tap Send."
                )
            }
            "open_website" -> {
                val url = arg("url")
                val label = arg("label").ifBlank { url }
                ActionRequest(
                    id = id,
                    category = ActionCategory.BROWSER,
                    title = "Open Website in Browser",
                    summary = "Open $label in your Android browser",
                    target = url,
                    parameters = mapOf("url" to url, "label" to label),
                    requiresConfirmation = true,
                    safetyNote = "External websites open outside JARVIS. Verify the address before confirming."
                )
            }
            "navigate_supported_website" -> {
                val siteOrUrl = arg("siteOrUrl")
                ActionRequest(
                    id = id,
                    category = ActionCategory.BROWSER_NAVIGATE,
                    title = "Navigate Supported Website",
                    summary = "Open \"$siteOrUrl\" in JARVIS Web Workspace",
                    target = siteOrUrl,
                    parameters = mapOf("siteOrUrl" to siteOrUrl),
                    requiresConfirmation = true,
                    safetyNote = "Only supported websites can be automated inside JARVIS Web Workspace."
                )
            }
            "fill_website_form" -> {
                val textValue = arg("textValue")
                val siteHint = arg("siteHint")
                val fieldRole = arg("fieldRole").ifBlank { "search_or_prompt" }
                val submitForm = arg("submitForm").equals("true", ignoreCase = true)
                ActionRequest(
                    id = id,
                    category = if (submitForm) ActionCategory.BROWSER_FORM_SUBMIT else ActionCategory.BROWSER_FORM_FILL,
                    title = if (submitForm) "Approve Form Submission" else "Enter Text into Form",
                    summary = if (submitForm) {
                        "Enter \"$textValue\" and submit the form" + if (siteHint.isNotBlank()) " on $siteHint" else ""
                    } else {
                        "Enter \"$textValue\" into the form" + if (siteHint.isNotBlank()) " on $siteHint" else "" + " (without submitting)"
                    },
                    target = siteHint.ifBlank { fieldRole },
                    parameters = buildMap {
                        put("textValue", textValue)
                        if (siteHint.isNotBlank()) put("siteHint", siteHint)
                        put("fieldRole", fieldRole)
                        put("submitForm", submitForm.toString())
                    },
                    requiresConfirmation = true,
                    safetyNote = if (submitForm) {
                        "Review the exact text before submitting this web form."
                    } else {
                        "JARVIS will enter this text into the supported field without submitting."
                    }
                )
            }
            "interact_ai_video_service" -> {
                val serviceName = arg("serviceName")
                val prompt = arg("prompt")
                val aspectRatio = arg("aspectRatio").ifBlank { "16:9" }
                val preferApi = arg("preferApi").equals("true", ignoreCase = true)
                ActionRequest(
                    id = id,
                    category = ActionCategory.AI_VIDEO,
                    title = "AI Video Service Action",
                    summary = if (prompt.isNotBlank()) {
                        "Open $serviceName and prepare prompt: \"$prompt\""
                    } else {
                        "Open $serviceName"
                    },
                    target = serviceName,
                    parameters = buildMap {
                        put("serviceName", serviceName)
                        if (prompt.isNotBlank()) put("prompt", prompt)
                        put("aspectRatio", aspectRatio)
                        put("preferApi", preferApi.toString())
                    },
                    requiresConfirmation = true,
                    safetyNote = "Uses only official APIs or authorized web interfaces for supported services."
                )
            }
            "download_file" -> {
                val url = arg("url")
                val fileName = arg("fileName")
                ActionRequest(
                    id = id,
                    category = ActionCategory.DOWNLOAD,
                    title = "Approve File Download",
                    summary = "Download ${fileName.ifBlank { "file" }} from $url",
                    target = url,
                    parameters = buildMap {
                        put("url", url)
                        if (fileName.isNotBlank()) put("fileName", fileName)
                        put("fromWorkspace", "false")
                    },
                    requiresConfirmation = true,
                    safetyNote = "Files are scanned for permitted schemes/extensions and saved to Downloads/JARVIS only after your approval."
                )
            }
            "save_user_memory" -> {
                val key = arg("memoryKey").ifBlank { "user_note" }
                val content = arg("content")
                val category = arg("category").ifBlank { "PREFERENCE" }
                ActionRequest(
                    id = id,
                    category = ActionCategory.MEMORY,
                    title = "Save Personal Memory",
                    summary = "Remember ($key): \"$content\"",
                    target = key,
                    parameters = mapOf(
                        "memoryKey" to key,
                        "content" to content,
                        "category" to category
                    ),
                    requiresConfirmation = true,
                    safetyNote = "Memories are stored privately under your Google account and can be deleted anytime in Settings."
                )
            }
            else -> null
        }
    }

    fun detectLanguageCode(text: String): String {
        if (text.any { it in '\u0900'..'\u097F' }) return "hi"
        val lower = text.lowercase()
        val hinglishTokens = listOf("namaste", "kya", "kaise", "hai", "haan", "nahi", "mera", "aaj", "kal", "karo", "kholo", "bhejo")
        if (hinglishTokens.any { token -> Regex("\\b$token\\b").containsMatchIn(lower) }) {
            return "hi"
        }
        return "en"
    }
}
