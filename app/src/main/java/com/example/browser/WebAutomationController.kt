package com.example.browser

import android.os.Handler
import android.os.Looper
import android.webkit.WebView
import com.example.model.ActionCategory
import com.example.model.ActionResult
import com.example.model.ActionStatus
import com.example.model.TaskProgressInfo
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.lang.ref.WeakReference
import java.util.UUID
import kotlin.coroutines.resume

class WebAutomationController {
    private val mainHandler = Handler(Looper.getMainLooper())
    private var webViewRef: WeakReference<WebView>? = null
    private var pendingUrlToLoad: String? = null
    private var activeLoadDeferred: CompletableDeferred<Boolean>? = null

    private val _currentUrl = MutableStateFlow("")
    val currentUrl: StateFlow<String> = _currentUrl.asStateFlow()

    private val _pageTitle = MutableStateFlow("JARVIS Web Workspace")
    val pageTitle: StateFlow<String> = _pageTitle.asStateFlow()

    private val _pageLoadProgress = MutableStateFlow(0)
    val pageLoadProgress: StateFlow<Int> = _pageLoadProgress.asStateFlow()

    private val _isLoading = MutableStateFlow(false)
    val isLoading: StateFlow<Boolean> = _isLoading.asStateFlow()

    private val _canGoBack = MutableStateFlow(false)
    val canGoBack: StateFlow<Boolean> = _canGoBack.asStateFlow()

    private val _canGoForward = MutableStateFlow(false)
    val canGoForward: StateFlow<Boolean> = _canGoForward.asStateFlow()

    private val _activeSupportedSite = MutableStateFlow<SupportedWebsite?>(null)
    val activeSupportedSite: StateFlow<SupportedWebsite?> = _activeSupportedSite.asStateFlow()

    private val _shouldOpenWorkspace = MutableStateFlow(false)
    val shouldOpenWorkspace: StateFlow<Boolean> = _shouldOpenWorkspace.asStateFlow()

    private val _taskProgress = MutableStateFlow<TaskProgressInfo?>(null)
    val taskProgress: StateFlow<TaskProgressInfo?> = _taskProgress.asStateFlow()

    fun updateTaskProgress(info: TaskProgressInfo?) {
        _taskProgress.value = info
    }

    fun requestOpenWorkspace() {
        _shouldOpenWorkspace.value = true
    }

    fun consumeWorkspaceOpenSignal() {
        _shouldOpenWorkspace.value = false
    }

    fun attachWebView(webView: WebView) {
        webViewRef = WeakReference(webView)
        val pending = pendingUrlToLoad
        if (!pending.isNullOrBlank()) {
            pendingUrlToLoad = null
            _isLoading.value = true
            _currentUrl.value = pending
            _activeSupportedSite.value = SupportedWebsiteRegistry.matchHost(pending)
            webView.loadUrl(pending)
        } else {
            updateNavCapabilities(webView)
        }
    }

    fun detachWebView(webView: WebView) {
        if (webViewRef?.get() === webView) {
            webViewRef = null
        }
    }

    fun onPageStarted(url: String?, webView: WebView?) {
        val cleanUrl = url.orEmpty()
        _currentUrl.value = cleanUrl
        _isLoading.value = true
        _pageLoadProgress.value = 10
        _activeSupportedSite.value = SupportedWebsiteRegistry.matchHost(cleanUrl)
        if (webView != null) updateNavCapabilities(webView)
    }

    fun onPageProgress(progress: Int) {
        _pageLoadProgress.value = progress.coerceIn(0, 100)
        if (progress in 1..99) {
            val existing = _taskProgress.value
            if (existing != null && !existing.isComplete && existing.taskId.startsWith("web_nav_")) {
                _taskProgress.value = existing.copy(progressFraction = progress / 100f)
            }
        }
    }

    fun onPageTitleChanged(title: String?) {
        if (!title.isNullOrBlank()) {
            _pageTitle.value = title
        }
    }

    fun onPageFinished(url: String?, webView: WebView?) {
        val cleanUrl = url.orEmpty()
        _currentUrl.value = cleanUrl
        _isLoading.value = false
        _pageLoadProgress.value = 100
        _activeSupportedSite.value = SupportedWebsiteRegistry.matchHost(cleanUrl)
        if (webView != null) updateNavCapabilities(webView)
        activeLoadDeferred?.complete(true)
        activeLoadDeferred = null
    }

    fun onPageError(description: String?) {
        _isLoading.value = false
        activeLoadDeferred?.complete(false)
        activeLoadDeferred = null
        val existing = _taskProgress.value
        if (existing != null && !existing.isComplete) {
            _taskProgress.value = existing.copy(
                stepDescription = description ?: "Page load error",
                isComplete = true,
                isError = true
            )
        }
    }

    private fun updateNavCapabilities(webView: WebView) {
        _canGoBack.value = webView.canGoBack()
        _canGoForward.value = webView.canGoForward()
    }

    fun goBack() {
        mainHandler.post { webViewRef?.get()?.takeIf { it.canGoBack() }?.goBack() }
    }

    fun goForward() {
        mainHandler.post { webViewRef?.get()?.takeIf { it.canGoForward() }?.goForward() }
    }

    fun reload() {
        mainHandler.post { webViewRef?.get()?.reload() }
    }

    suspend fun navigateSupportedSite(siteOrUrl: String): ActionResult {
        val resolved = SupportedWebsiteRegistry.resolveSupportedTarget(siteOrUrl)
            ?: return ActionResult(
                requestId = "browser_nav",
                category = ActionCategory.BROWSER_NAVIGATE,
                status = ActionStatus.FAILED,
                message = "\"$siteOrUrl\" is not in JARVIS's supported websites list (${SupportedWebsiteRegistry.supportedSiteNames()}). Use open_website if you want to open an unsupported URL in your external browser."
            )

        val (site, targetUrl) = resolved
        val taskId = "web_nav_${UUID.randomUUID().toString().take(8)}"
        _taskProgress.value = TaskProgressInfo(
            taskId = taskId,
            title = "Navigating to ${site.displayName}",
            stepDescription = "Opening $targetUrl in JARVIS Web Workspace...",
            progressFraction = 0.15f
        )

        val loadDeferred = CompletableDeferred<Boolean>()
        activeLoadDeferred?.cancel()
        activeLoadDeferred = loadDeferred

        _currentUrl.value = targetUrl
        _activeSupportedSite.value = site
        _shouldOpenWorkspace.value = true

        withContext(Dispatchers.Main) {
            val view = webViewRef?.get()
            if (view != null) {
                pendingUrlToLoad = null
                _isLoading.value = true
                view.loadUrl(targetUrl)
            } else {
                pendingUrlToLoad = targetUrl
            }
        }

        // Wait up to 8 seconds for initial load; if workspace is still opening, report honest progress
        val loaded = withTimeoutOrNull(8_000L) { loadDeferred.await() }
        return when (loaded) {
            true -> {
                _taskProgress.value = TaskProgressInfo(
                    taskId = taskId,
                    title = site.displayName,
                    stepDescription = "Loaded $targetUrl",
                    progressFraction = 1f,
                    isComplete = true
                )
                ActionResult(
                    requestId = "browser_nav",
                    category = ActionCategory.BROWSER_NAVIGATE,
                    status = ActionStatus.SUCCESSFUL,
                    message = "Opened ${site.displayName} ($targetUrl) in JARVIS Web Workspace.",
                    details = mapOf("site" to site.displayName, "url" to targetUrl)
                )
            }
            false -> {
                _taskProgress.value = TaskProgressInfo(
                    taskId = taskId,
                    title = site.displayName,
                    stepDescription = "Failed to load $targetUrl",
                    progressFraction = 1f,
                    isComplete = true,
                    isError = true
                )
                ActionResult(
                    requestId = "browser_nav",
                    category = ActionCategory.BROWSER_NAVIGATE,
                    status = ActionStatus.FAILED,
                    message = "Failed to load ${site.displayName} ($targetUrl). Check your internet connection."
                )
            }
            null -> {
                _taskProgress.value = TaskProgressInfo(
                    taskId = taskId,
                    title = site.displayName,
                    stepDescription = "Opening $targetUrl in Web Workspace...",
                    progressFraction = (_pageLoadProgress.value / 100f).coerceIn(0.25f, 0.95f),
                    isComplete = false
                )
                ActionResult(
                    requestId = "browser_nav",
                    category = ActionCategory.BROWSER_NAVIGATE,
                    status = ActionStatus.SUCCESSFUL,
                    message = "Opening ${site.displayName} ($targetUrl) in JARVIS Web Workspace.",
                    details = mapOf("site" to site.displayName, "url" to targetUrl)
                )
            }
        }
    }

    suspend fun enterTextIntoSupportedForm(
        textValue: String,
        siteHint: String = "",
        submitAfterFill: Boolean = false
    ): ActionResult {
        val cleanText = textValue.trim()
        if (cleanText.isEmpty()) {
            return ActionResult(
                requestId = "form_action",
                category = if (submitAfterFill) ActionCategory.BROWSER_FORM_SUBMIT else ActionCategory.BROWSER_FORM_FILL,
                status = ActionStatus.FAILED,
                message = "Cannot enter empty text into a form."
            )
        }

        // Resolve target site either from current WebView page or explicit siteHint
        val currentSite = SupportedWebsiteRegistry.matchHost(_currentUrl.value)
        val hintedResolved = if (siteHint.isNotBlank()) {
            SupportedWebsiteRegistry.resolveSupportedTarget(siteHint)
        } else {
            null
        }

        if (siteHint.isNotBlank() && hintedResolved == null) {
            return ActionResult(
                requestId = "form_action",
                category = if (submitAfterFill) ActionCategory.BROWSER_FORM_SUBMIT else ActionCategory.BROWSER_FORM_FILL,
                status = ActionStatus.FAILED,
                message = "\"$siteHint\" is not a supported website for form automation. Supported sites: ${SupportedWebsiteRegistry.supportedSiteNames()}."
            )
        }

        val targetSite = hintedResolved?.first ?: currentSite
            ?: return ActionResult(
                requestId = "form_action",
                category = if (submitAfterFill) ActionCategory.BROWSER_FORM_SUBMIT else ActionCategory.BROWSER_FORM_FILL,
                status = ActionStatus.FAILED,
                message = "No supported website is currently open. Supported sites: ${SupportedWebsiteRegistry.supportedSiteNames()}."
            )

        val formSpec = targetSite.searchOrPromptForm
            ?: return ActionResult(
                requestId = "form_action",
                category = if (submitAfterFill) ActionCategory.BROWSER_FORM_SUBMIT else ActionCategory.BROWSER_FORM_FILL,
                status = ActionStatus.FAILED,
                message = "${targetSite.displayName} does not have a supported form registered."
            )

        val taskId = "form_${UUID.randomUUID().toString().take(8)}"
        _taskProgress.value = TaskProgressInfo(
            taskId = taskId,
            title = formSpec.formLabel,
            stepDescription = "Preparing ${targetSite.displayName}...",
            progressFraction = 0.25f
        )

        // Ensure site is loaded in Web Workspace first
        if (currentSite?.id != targetSite.id || webViewRef?.get() == null) {
            val navResult = navigateSupportedSite(hintedResolved?.second ?: targetSite.primaryUrl)
            if (navResult.status != ActionStatus.SUCCESSFUL) {
                return navResult.copy(
                    category = if (submitAfterFill) ActionCategory.BROWSER_FORM_SUBMIT else ActionCategory.BROWSER_FORM_FILL
                )
            }
        }

        val view = withContext(Dispatchers.Main) { webViewRef?.get() }
        if (view == null) {
            _taskProgress.value = TaskProgressInfo(
                taskId = taskId,
                title = formSpec.formLabel,
                stepDescription = "Web Workspace not attached yet; open Web Workspace to interact with ${targetSite.displayName}.",
                progressFraction = 1f,
                isComplete = true,
                isError = true
            )
            return ActionResult(
                requestId = "form_action",
                category = if (submitAfterFill) ActionCategory.BROWSER_FORM_SUBMIT else ActionCategory.BROWSER_FORM_FILL,
                status = ActionStatus.FAILED,
                message = "JARVIS Web Workspace is opening ${targetSite.displayName}. Once loaded, confirm again to enter text into ${formSpec.formLabel}."
            )
        }

        _taskProgress.value = TaskProgressInfo(
            taskId = taskId,
            title = formSpec.formLabel,
            stepDescription = if (submitAfterFill) "Entering text & submitting form..." else "Entering text into ${formSpec.formLabel}...",
            progressFraction = 0.65f
        )

        val jsOutcome = executeFormJs(
            webView = view,
            inputSelectors = formSpec.inputSelectors,
            submitSelectors = formSpec.submitSelectors,
            textValue = cleanText,
            submit = submitAfterFill
        )

        return when (jsOutcome) {
            "SUBMITTED" -> {
                _taskProgress.value = TaskProgressInfo(
                    taskId = taskId,
                    title = formSpec.formLabel,
                    stepDescription = "Submitted \"$cleanText\" on ${targetSite.displayName}.",
                    progressFraction = 1f,
                    isComplete = true
                )
                ActionResult(
                    requestId = "form_action",
                    category = ActionCategory.BROWSER_FORM_SUBMIT,
                    status = ActionStatus.SUCCESSFUL,
                    message = "Entered \"$cleanText\" and submitted ${formSpec.formLabel} on ${targetSite.displayName}.",
                    details = mapOf("site" to targetSite.displayName, "text" to cleanText)
                )
            }
            "FILLED" -> {
                _taskProgress.value = TaskProgressInfo(
                    taskId = taskId,
                    title = formSpec.formLabel,
                    stepDescription = "Entered \"$cleanText\" into ${formSpec.formLabel} (not submitted).",
                    progressFraction = 1f,
                    isComplete = true
                )
                ActionResult(
                    requestId = "form_action",
                    category = ActionCategory.BROWSER_FORM_FILL,
                    status = ActionStatus.SUCCESSFUL,
                    message = "Entered \"$cleanText\" into ${formSpec.formLabel} on ${targetSite.displayName}. Review it before submitting.",
                    details = mapOf("site" to targetSite.displayName, "text" to cleanText)
                )
            }
            "FILLED_NO_SUBMIT_BUTTON" -> {
                _taskProgress.value = TaskProgressInfo(
                    taskId = taskId,
                    title = formSpec.formLabel,
                    stepDescription = "Entered text, but submit button was not detected on page.",
                    progressFraction = 1f,
                    isComplete = true,
                    isError = true
                )
                ActionResult(
                    requestId = "form_action",
                    category = ActionCategory.BROWSER_FORM_SUBMIT,
                    status = ActionStatus.FAILED,
                    message = "Entered \"$cleanText\" into ${targetSite.displayName}, but could not trigger submission automatically. Please tap Submit in the Web Workspace."
                )
            }
            else -> {
                _taskProgress.value = TaskProgressInfo(
                    taskId = taskId,
                    title = formSpec.formLabel,
                    stepDescription = "Supported input field not found on current page.",
                    progressFraction = 1f,
                    isComplete = true,
                    isError = true
                )
                ActionResult(
                    requestId = "form_action",
                    category = if (submitAfterFill) ActionCategory.BROWSER_FORM_SUBMIT else ActionCategory.BROWSER_FORM_FILL,
                    status = ActionStatus.FAILED,
                    message = "Could not find the ${formSpec.formLabel} input field on the current ${targetSite.displayName} page (sign-in or page navigation may be required first)."
                )
            }
        }
    }

    private suspend fun executeFormJs(
        webView: WebView,
        inputSelectors: List<String>,
        submitSelectors: List<String>,
        textValue: String,
        submit: Boolean
    ): String {
        val quotedText = JSONObject.quote(textValue)
        val inputArrayJs = inputSelectors.joinToString(",", "[", "]") { JSONObject.quote(it) }
        val submitArrayJs = submitSelectors.joinToString(",", "[", "]") { JSONObject.quote(it) }
        val script = """
            (function() {
              try {
                var inputs = $inputArrayJs;
                var target = null;
                for (var i = 0; i < inputs.length; i++) {
                  var el = document.querySelector(inputs[i]);
                  if (el) { target = el; break; }
                }
                if (!target) return "FIELD_NOT_FOUND";
                target.focus();
                if (target.isContentEditable) {
                  target.innerText = $quotedText;
                } else {
                  var proto = target.tagName === 'TEXTAREA' ? window.HTMLTextAreaElement.prototype : window.HTMLInputElement.prototype;
                  var desc = Object.getOwnPropertyDescriptor(proto, 'value');
                  if (desc && desc.set) {
                    desc.set.call(target, $quotedText);
                  } else {
                    target.value = $quotedText;
                  }
                }
                target.dispatchEvent(new Event('input', { bubbles: true }));
                target.dispatchEvent(new Event('change', { bubbles: true }));
                if (!$submit) return "FILLED";
                var submits = $submitArrayJs;
                for (var j = 0; j < submits.length; j++) {
                  var btn = document.querySelector(submits[j]);
                  if (btn && !btn.disabled) {
                    btn.click();
                    return "SUBMITTED";
                  }
                }
                if (target.form) {
                  if (typeof target.form.requestSubmit === 'function') {
                    target.form.requestSubmit();
                  } else {
                    target.form.submit();
                  }
                  return "SUBMITTED";
                }
                return "FILLED_NO_SUBMIT_BUTTON";
              } catch (err) {
                return "JS_ERROR";
              }
            })();
        """.trimIndent()

        val raw = withTimeoutOrNull(6_000L) {
            withContext(Dispatchers.Main) {
                suspendCancellableCoroutine<String?> { cont ->
                    webView.evaluateJavascript(script) { value ->
                        if (cont.isActive) cont.resume(value)
                    }
                }
            }
        }
        return raw?.trim('"') ?: "TIMEOUT"
    }
}
