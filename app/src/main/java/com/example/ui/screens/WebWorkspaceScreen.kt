package com.example.ui.screens

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.os.Build
import android.webkit.URLUtil
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.browser.SupportedWebsiteRegistry
import com.example.ui.components.ActionApprovalCard
import com.example.ui.components.TaskProgressCard
import com.example.ui.theme.JarvisAmber
import com.example.ui.theme.JarvisCyan
import com.example.ui.theme.JarvisDeepNavy
import com.example.ui.theme.JarvisEmerald
import com.example.ui.theme.JarvisHudBorder
import com.example.ui.theme.JarvisHudSurface
import com.example.ui.theme.JarvisHudSurfaceElevated
import com.example.ui.theme.JarvisTextMuted
import com.example.ui.theme.JarvisTextPrimary
import com.example.ui.theme.JarvisTextSecondary
import com.example.ui.theme.JarvisVoidBlack
import com.example.viewmodel.JarvisViewModel

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun WebWorkspaceScreen(
    viewModel: JarvisViewModel,
    onNavigateBack: () -> Unit
) {
    BackHandler(onBack = onNavigateBack)

    val currentUrl by viewModel.webCurrentUrl.collectAsStateWithLifecycle()
    val pageTitle by viewModel.webPageTitle.collectAsStateWithLifecycle()
    val pageProgress by viewModel.webPageProgress.collectAsStateWithLifecycle()
    val isLoading by viewModel.isWebLoading.collectAsStateWithLifecycle()
    val canGoBack by viewModel.webCanGoBack.collectAsStateWithLifecycle()
    val canGoForward by viewModel.webCanGoForward.collectAsStateWithLifecycle()
    val activeSite by viewModel.activeSupportedSite.collectAsStateWithLifecycle()
    val taskProgress by viewModel.taskProgress.collectAsStateWithLifecycle()
    val pendingApproval by viewModel.pendingApproval.collectAsStateWithLifecycle()
    val lastActionResult by viewModel.lastActionResult.collectAsStateWithLifecycle()

    var addressInput by rememberSaveable { mutableStateOf("") }
    var formAssistInput by rememberSaveable { mutableStateOf("") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(JarvisVoidBlack, JarvisDeepNavy, JarvisVoidBlack)
                )
            )
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
            .testTag("web_workspace_screen")
    ) {
        // Top HUD Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = onNavigateBack,
                modifier = Modifier.testTag("workspace_back_button")
            ) {
                Icon(
                    imageVector = Icons.Filled.Close,
                    contentDescription = "Return to JARVIS Voice HUD",
                    tint = JarvisCyan
                )
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = activeSite?.displayName ?: pageTitle,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = JarvisTextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Filled.VerifiedUser,
                        contentDescription = null,
                        tint = if (activeSite != null) JarvisEmerald else JarvisTextMuted,
                        modifier = Modifier.size(13.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = when {
                            activeSite != null -> "Supported Workspace • ${currentUrl.ifBlank { activeSite!!.primaryUrl }}"
                            currentUrl.isNotBlank() -> currentUrl
                            else -> "Select a supported website below"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = if (activeSite != null) JarvisEmerald else JarvisTextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            IconButton(
                onClick = { viewModel.webGoBack() },
                enabled = canGoBack,
                modifier = Modifier.testTag("web_back_button")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Web page back",
                    tint = if (canGoBack) JarvisCyan else JarvisTextMuted
                )
            }

            IconButton(
                onClick = { viewModel.webGoForward() },
                enabled = canGoForward,
                modifier = Modifier.testTag("web_forward_button")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                    contentDescription = "Web page forward",
                    tint = if (canGoForward) JarvisCyan else JarvisTextMuted
                )
            }

            IconButton(
                onClick = { viewModel.webReload() },
                enabled = currentUrl.isNotBlank(),
                modifier = Modifier.testTag("web_reload_button")
            ) {
                Icon(
                    imageVector = Icons.Filled.Refresh,
                    contentDescription = "Reload page",
                    tint = if (currentUrl.isNotBlank()) JarvisCyan else JarvisTextMuted
                )
            }
        }

        // Address Bar for Supported Sites + Quick Launcher Chips
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedTextField(
                value = addressInput,
                onValueChange = { addressInput = it },
                modifier = Modifier
                    .weight(1f)
                    .testTag("workspace_address_input"),
                placeholder = {
                    Text(
                        text = "Supported site or URL (Wikipedia, GitHub, Flow...)",
                        style = MaterialTheme.typography.bodyMedium,
                        color = JarvisTextMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                keyboardActions = KeyboardActions(
                    onGo = {
                        val query = addressInput.trim()
                        if (query.isNotEmpty()) {
                            viewModel.openSupportedWebsiteFromWorkspace(query)
                        }
                    }
                ),
                shape = MaterialTheme.shapes.medium,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = JarvisCyan,
                    unfocusedBorderColor = JarvisHudBorder,
                    focusedTextColor = JarvisTextPrimary,
                    unfocusedTextColor = JarvisTextPrimary,
                    cursorColor = JarvisCyan
                )
            )

            Button(
                onClick = {
                    val query = addressInput.trim()
                    if (query.isNotEmpty()) {
                        viewModel.openSupportedWebsiteFromWorkspace(query)
                    }
                },
                enabled = addressInput.isNotBlank(),
                modifier = Modifier
                    .height(48.dp)
                    .testTag("workspace_go_button"),
                colors = ButtonDefaults.buttonColors(
                    containerColor = JarvisCyan,
                    contentColor = JarvisVoidBlack
                )
            ) {
                Text("Open")
            }
        }

        LazyRow(
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(SupportedWebsiteRegistry.websites, key = { it.id }) { site ->
                val selected = activeSite?.id == site.id
                AssistChip(
                    onClick = {
                        addressInput = site.primaryUrl
                        viewModel.openSupportedWebsiteFromWorkspace(site.id)
                    },
                    label = {
                        Text(
                            text = site.displayName,
                            style = MaterialTheme.typography.labelMedium,
                            color = if (selected) JarvisVoidBlack else JarvisTextPrimary
                        )
                    },
                    colors = AssistChipDefaults.assistChipColors(
                        containerColor = if (selected) JarvisCyan else JarvisHudSurface
                    ),
                    border = BorderStroke(
                        1.dp,
                        if (selected) JarvisCyan else JarvisHudBorder
                    )
                )
            }
        }

        if (isLoading && pageProgress in 1..99) {
            LinearProgressIndicator(
                progress = { pageProgress / 100f },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(3.dp),
                color = JarvisCyan,
                trackColor = JarvisHudSurface
            )
        }

        // Form Assist Bar when active page is a Supported Website with form spec
        if (activeSite?.searchOrPromptForm != null && currentUrl.isNotBlank()) {
            Surface(
                color = JarvisHudSurface.copy(alpha = 0.9f),
                border = BorderStroke(1.dp, JarvisHudBorder),
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 4.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    OutlinedTextField(
                        value = formAssistInput,
                        onValueChange = { formAssistInput = it },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("workspace_form_input"),
                        placeholder = {
                            Text(
                                text = "Text for ${activeSite?.searchOrPromptForm?.formLabel}",
                                style = MaterialTheme.typography.bodySmall,
                                color = JarvisTextMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = JarvisCyan,
                            unfocusedBorderColor = JarvisHudBorder,
                            focusedTextColor = JarvisTextPrimary,
                            unfocusedTextColor = JarvisTextPrimary,
                            cursorColor = JarvisCyan
                        )
                    )

                    OutlinedButton(
                        onClick = { viewModel.requestFormAssistFromWorkspace(formAssistInput, submit = false) },
                        enabled = formAssistInput.isNotBlank(),
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("workspace_form_fill_button"),
                        border = BorderStroke(1.dp, JarvisCyan.copy(alpha = 0.7f)),
                        contentPadding = PaddingValues(horizontal = 10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.EditNote,
                            contentDescription = "Fill form without submitting",
                            tint = JarvisCyan,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Fill", color = JarvisCyan)
                    }

                    Button(
                        onClick = { viewModel.requestFormAssistFromWorkspace(formAssistInput, submit = true) },
                        enabled = formAssistInput.isNotBlank(),
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("workspace_form_submit_button"),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = JarvisAmber,
                            contentColor = JarvisVoidBlack
                        ),
                        contentPadding = PaddingValues(horizontal = 10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.Send,
                            contentDescription = "Approve and submit form",
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Submit")
                    }
                }
            }
        }

        AnimatedVisibility(visible = taskProgress != null) {
            taskProgress?.let { progress ->
                TaskProgressCard(
                    progress = progress,
                    onDismiss = { viewModel.dismissTaskProgress() },
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                )
            }
        }

        AnimatedVisibility(visible = lastActionResult != null && pendingApproval == null) {
            lastActionResult?.let { result ->
                ActionResultBanner(
                    result = result,
                    onDismiss = { viewModel.dismissActionResult() },
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                )
            }
        }

        AnimatedVisibility(visible = pendingApproval != null) {
            pendingApproval?.let { pending ->
                ActionApprovalCard(
                    pending = pending,
                    onConfirm = { viewModel.approvePendingAction() },
                    onCancel = { viewModel.rejectPendingAction() },
                    onWhatsAppMessageChange = { viewModel.onWhatsAppMessageEdited(it) },
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                )
            }
        }

        // Main Browser Viewport
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 4.dp)
        ) {
            AndroidView(
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("workspace_webview"),
                factory = { ctx ->
                    WebView(ctx).apply {
                        settings.apply {
                            javaScriptEnabled = true
                            domStorageEnabled = true
                            allowFileAccess = false
                            allowContentAccess = false
                            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                                safeBrowsingEnabled = true
                            }
                            builtInZoomControls = true
                            displayZoomControls = false
                        }

                        webViewClient = object : WebViewClient() {
                            override fun shouldOverrideUrlLoading(
                                view: WebView?,
                                request: WebResourceRequest?
                            ): Boolean {
                                val scheme = request?.url?.scheme?.lowercase()
                                return scheme != "http" && scheme != "https"
                            }

                            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                                viewModel.webController.onPageStarted(url, view)
                            }

                            override fun onPageFinished(view: WebView?, url: String?) {
                                viewModel.webController.onPageFinished(url, view)
                            }

                            override fun onReceivedError(
                                view: WebView?,
                                request: WebResourceRequest?,
                                error: WebResourceError?
                            ) {
                                if (request?.isForMainFrame == true) {
                                    viewModel.webController.onPageError(error?.description?.toString())
                                }
                            }
                        }

                        webChromeClient = object : WebChromeClient() {
                            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                viewModel.webController.onPageProgress(newProgress)
                            }

                            override fun onReceivedTitle(view: WebView?, title: String?) {
                                viewModel.webController.onPageTitleChanged(title)
                            }
                        }

                        setDownloadListener { url, _, contentDisposition, mimeType, _ ->
                            val guessedName = URLUtil.guessFileName(url, contentDisposition, mimeType)
                            viewModel.requestWorkspaceDownload(url, guessedName)
                        }

                        viewModel.webController.attachWebView(this)
                    }
                },
                onRelease = { webView ->
                    viewModel.webController.detachWebView(webView)
                    webView.destroy()
                }
            )

            if (currentUrl.isBlank()) {
                Surface(
                    color = JarvisHudSurfaceElevated,
                    border = BorderStroke(1.dp, JarvisHudBorder),
                    shape = MaterialTheme.shapes.large,
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(20.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Public,
                            contentDescription = null,
                            tint = JarvisCyan,
                            modifier = Modifier.size(36.dp)
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = "JARVIS Supported Web Workspace",
                            style = MaterialTheme.typography.titleMedium,
                            color = JarvisTextPrimary
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "Choose any supported site or AI video interface chip above, or ask JARVIS by voice to open Wikipedia, DuckDuckGo, GitHub, Internet Archive, Google Flow, Google AI Studio, Runway, or Luma Dream Machine. Downloads and form submissions always ask for your approval.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = JarvisTextSecondary
                        )
                    }
                }
            }
        }
    }
}
