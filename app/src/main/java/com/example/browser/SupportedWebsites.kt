package com.example.browser

import java.net.URI

data class FormFieldSpec(
    val inputSelectors: List<String>,
    val submitSelectors: List<String>,
    val formLabel: String
)

data class SupportedWebsite(
    val id: String,
    val displayName: String,
    val primaryUrl: String,
    val allowedHosts: Set<String>,
    val aliases: Set<String>,
    val supportsDownloads: Boolean,
    val isAiVideoInterface: Boolean = false,
    val searchOrPromptForm: FormFieldSpec? = null
)

enum class SupportedAiVideoService(
    val id: String,
    val displayName: String,
    val officialUrl: String,
    val aliases: Set<String>,
    val supportsDirectApi: Boolean
) {
    GOOGLE_VEO_API(
        id = "google_veo_api",
        displayName = "Google Veo Official API",
        officialUrl = "https://aistudio.google.com",
        aliases = setOf("veo", "veo api", "google veo", "gemini video api"),
        supportsDirectApi = true
    ),
    GOOGLE_FLOW(
        id = "google_flow",
        displayName = "Google Flow (VideoFX)",
        officialUrl = "https://labs.google/fx/tools/flow",
        aliases = setOf("flow", "google flow", "videofx", "video fx", "labs.google"),
        supportsDirectApi = false
    ),
    GOOGLE_AI_STUDIO(
        id = "google_ai_studio",
        displayName = "Google AI Studio",
        officialUrl = "https://aistudio.google.com",
        aliases = setOf("ai studio", "google ai studio", "aistudio"),
        supportsDirectApi = false
    ),
    RUNWAY(
        id = "runway",
        displayName = "Runway",
        officialUrl = "https://app.runwayml.com",
        aliases = setOf("runway", "runwayml", "runway gen3", "runway gen-3", "runway gen-4"),
        supportsDirectApi = false
    ),
    LUMA_DREAM_MACHINE(
        id = "luma",
        displayName = "Luma Dream Machine",
        officialUrl = "https://lumalabs.ai/dream-machine",
        aliases = setOf("luma", "dream machine", "luma dream machine", "lumalabs"),
        supportsDirectApi = false
    );

    companion object {
        fun resolve(query: String): SupportedAiVideoService? {
            val q = query.trim().lowercase()
            if (q.isEmpty()) return null
            return entries.firstOrNull { svc ->
                svc.id == q ||
                    svc.displayName.lowercase() == q ||
                    svc.aliases.any { alias -> q == alias || q.contains(alias) }
            }
        }

        fun supportedNamesSummary(): String =
            entries.joinToString(", ") { it.displayName }
    }
}

object SupportedWebsiteRegistry {

    val websites: List<SupportedWebsite> = listOf(
        SupportedWebsite(
            id = "wikipedia",
            displayName = "Wikipedia",
            primaryUrl = "https://en.wikipedia.org",
            allowedHosts = setOf("wikipedia.org", "en.wikipedia.org", "hi.wikipedia.org", "en.m.wikipedia.org", "hi.m.wikipedia.org", "upload.wikimedia.org"),
            aliases = setOf("wikipedia", "wiki", "hindi wikipedia"),
            supportsDownloads = true,
            searchOrPromptForm = FormFieldSpec(
                inputSelectors = listOf("input[name='search']", "#searchInput", "input[type='search']"),
                submitSelectors = listOf("#searchform button[type='submit']", "button.cdx-search-input__end-button", "form[action*='Search'] button"),
                formLabel = "Wikipedia Search"
            )
        ),
        SupportedWebsite(
            id = "duckduckgo",
            displayName = "DuckDuckGo",
            primaryUrl = "https://duckduckgo.com",
            allowedHosts = setOf("duckduckgo.com", "www.duckduckgo.com", "html.duckduckgo.com"),
            aliases = setOf("duckduckgo", "ddg", "duck duck go"),
            supportsDownloads = false,
            searchOrPromptForm = FormFieldSpec(
                inputSelectors = listOf("input[name='q']", "#searchbox_input", "#search_form_input_homepage"),
                submitSelectors = listOf("button[type='submit']", "#search_button_homepage"),
                formLabel = "DuckDuckGo Search"
            )
        ),
        SupportedWebsite(
            id = "github",
            displayName = "GitHub",
            primaryUrl = "https://github.com",
            allowedHosts = setOf("github.com", "www.github.com", "raw.githubusercontent.com", "objects.githubusercontent.com", "codeload.github.com"),
            aliases = setOf("github", "git hub"),
            supportsDownloads = true,
            searchOrPromptForm = FormFieldSpec(
                inputSelectors = listOf("input[name='q']", "#query-builder-test", "input.header-search-input"),
                submitSelectors = listOf("form[action='/search'] button[type='submit']"),
                formLabel = "GitHub Search"
            )
        ),
        SupportedWebsite(
            id = "archive_org",
            displayName = "Internet Archive",
            primaryUrl = "https://archive.org",
            allowedHosts = setOf("archive.org", "www.archive.org", "ia800000.us.archive.org"),
            aliases = setOf("archive", "archive.org", "internet archive"),
            supportsDownloads = true,
            searchOrPromptForm = FormFieldSpec(
                inputSelectors = listOf("input[name='search']", "input.search-input", "input[type='search']"),
                submitSelectors = listOf("form[action='/search'] button[type='submit']", "button.search-submit"),
                formLabel = "Archive.org Search"
            )
        ),
        SupportedWebsite(
            id = "google_ai_studio",
            displayName = "Google AI Studio",
            primaryUrl = "https://aistudio.google.com",
            allowedHosts = setOf("aistudio.google.com"),
            aliases = setOf("ai studio", "google ai studio", "aistudio"),
            supportsDownloads = true,
            isAiVideoInterface = true,
            searchOrPromptForm = FormFieldSpec(
                inputSelectors = listOf("textarea", "div[contenteditable='true']", "input[type='text']"),
                submitSelectors = listOf("button[aria-label*='Run']", "button[type='submit']"),
                formLabel = "Google AI Studio Prompt"
            )
        ),
        SupportedWebsite(
            id = "google_flow",
            displayName = "Google Flow (VideoFX)",
            primaryUrl = "https://labs.google/fx/tools/flow",
            allowedHosts = setOf("labs.google"),
            aliases = setOf("google flow", "flow", "videofx", "labs.google"),
            supportsDownloads = true,
            isAiVideoInterface = true,
            searchOrPromptForm = FormFieldSpec(
                inputSelectors = listOf("textarea", "div[contenteditable='true']", "input[placeholder*='prompt' i]"),
                submitSelectors = listOf("button[type='submit']", "button[aria-label*='Generate' i]"),
                formLabel = "Google Flow Video Prompt"
            )
        ),
        SupportedWebsite(
            id = "runway",
            displayName = "Runway",
            primaryUrl = "https://app.runwayml.com",
            allowedHosts = setOf("app.runwayml.com", "runwayml.com"),
            aliases = setOf("runway", "runwayml"),
            supportsDownloads = true,
            isAiVideoInterface = true,
            searchOrPromptForm = FormFieldSpec(
                inputSelectors = listOf("textarea", "div[contenteditable='true']", "input[placeholder*='prompt' i]"),
                submitSelectors = listOf("button[type='submit']", "button[aria-label*='Generate' i]"),
                formLabel = "Runway Video Prompt"
            )
        ),
        SupportedWebsite(
            id = "luma",
            displayName = "Luma Dream Machine",
            primaryUrl = "https://lumalabs.ai/dream-machine",
            allowedHosts = setOf("lumalabs.ai", "dream-machine.lumalabs.ai"),
            aliases = setOf("luma", "lumalabs", "dream machine"),
            supportsDownloads = true,
            isAiVideoInterface = true,
            searchOrPromptForm = FormFieldSpec(
                inputSelectors = listOf("textarea", "div[contenteditable='true']", "input[placeholder*='prompt' i]"),
                submitSelectors = listOf("button[type='submit']", "button[aria-label*='Generate' i]"),
                formLabel = "Luma Prompt"
            )
        )
    )

    fun supportedSiteNames(): String = websites.joinToString(", ") { it.displayName }

    fun normalizeHttpUrl(raw: String): String? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null
        val candidate = if (trimmed.startsWith("http://", ignoreCase = true) ||
            trimmed.startsWith("https://", ignoreCase = true)
        ) {
            trimmed
        } else if (!trimmed.contains("://") && trimmed.contains('.') && !trimmed.contains(' ')) {
            "https://$trimmed"
        } else {
            return null
        }
        return try {
            val uri = URI(candidate)
            val scheme = uri.scheme?.lowercase() ?: return null
            if (scheme != "http" && scheme != "https") return null
            if (uri.host.isNullOrBlank()) return null
            candidate
        } catch (_: Exception) {
            null
        }
    }

    fun resolveSupportedTarget(siteOrUrl: String): Pair<SupportedWebsite, String>? {
        val trimmed = siteOrUrl.trim()
        if (trimmed.isEmpty()) return null

        // Special Hindi Wikipedia alias
        if (trimmed.equals("hindi wikipedia", ignoreCase = true)) {
            val wiki = websites.first { it.id == "wikipedia" }
            return wiki to "https://hi.wikipedia.org"
        }

        val normalizedUrl = normalizeHttpUrl(trimmed)
        if (normalizedUrl != null) {
            val host = extractHost(normalizedUrl) ?: return null
            val matched = matchHost(host) ?: return null
            return matched to normalizedUrl
        }

        val lower = trimmed.lowercase()
        val byAlias = websites.firstOrNull { site ->
            site.id == lower ||
                site.displayName.lowercase() == lower ||
                site.aliases.any { alias -> lower == alias || lower.contains(alias) }
        } ?: return null

        return byAlias to byAlias.primaryUrl
    }

    fun matchHost(urlOrHost: String?): SupportedWebsite? {
        if (urlOrHost.isNullOrBlank()) return null
        val host = extractHost(urlOrHost) ?: urlOrHost.trim().lowercase()
        return websites.firstOrNull { site ->
            site.allowedHosts.any { allowed ->
                host == allowed || host.endsWith(".$allowed")
            }
        }
    }

    fun extractHost(url: String): String? {
        return try {
            val uri = URI(url.trim())
            uri.host?.lowercase()
        } catch (_: Exception) {
            null
        }
    }
}

object DownloadSafetyValidator {
    private val blockedExtensions = setOf(
        "apk", "aab", "dex", "jar", "so", "exe", "msi", "bat", "cmd", "sh", "bin", "dmg"
    )

    private val permittedDownloadHosts = setOf(
        "archive.org",
        "wikipedia.org",
        "wikimedia.org",
        "github.com",
        "githubusercontent.com",
        "googleapis.com",
        "labs.google",
        "runwayml.com",
        "lumalabs.ai",
        "w3.org",
        "ietf.org"
    )

    data class ValidationResult(
        val isValid: Boolean,
        val normalizedUrl: String = "",
        val safeFileName: String = "",
        val reason: String = ""
    )

    fun validate(rawUrl: String, requestedFileName: String, allowAnyHttpsInWorkspace: Boolean = false): ValidationResult {
        val normalized = SupportedWebsiteRegistry.normalizeHttpUrl(rawUrl)
            ?: return ValidationResult(
                isValid = false,
                reason = "Only valid http:// or https:// download URLs are allowed."
            )

        val uri = try {
            URI(normalized)
        } catch (_: Exception) {
            return ValidationResult(isValid = false, reason = "Malformed download URL.")
        }

        val scheme = uri.scheme?.lowercase()
        if (scheme != "https" && scheme != "http") {
            return ValidationResult(isValid = false, reason = "Unsupported URL scheme: $scheme")
        }

        val host = uri.host?.lowercase().orEmpty()
        val isHostPermitted = allowAnyHttpsInWorkspace || permittedDownloadHosts.any { allowed ->
            host == allowed || host.endsWith(".$allowed")
        }
        if (!isHostPermitted) {
            return ValidationResult(
                isValid = false,
                reason = "Downloading from \"$host\" is not permitted automatically. Supported download hosts include archive.org, github.com, wikimedia.org, or initiate the download inside a supported site in the JARVIS Web Workspace."
            )
        }

        val rawName = requestedFileName.trim()
            .ifBlank { uri.path?.substringAfterLast('/')?.takeIf { it.isNotBlank() } ?: "jarvis_download" }
        val sanitized = rawName
            .replace(Regex("[\\\\/:*?\"<>|\\s]+"), "_")
            .trim('.')
            .ifBlank { "jarvis_download" }
            .take(120)

        val ext = sanitized.substringAfterLast('.', "").lowercase()
        if (ext in blockedExtensions) {
            return ValidationResult(
                isValid = false,
                reason = "Downloading executable or package files (.$ext) is blocked for security."
            )
        }

        return ValidationResult(
            isValid = true,
            normalizedUrl = normalized,
            safeFileName = sanitized
        )
    }
}
