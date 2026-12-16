package com.example.ui.screens

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.ContactsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.actions.PendingApprovalUi
import com.example.model.ActionResult
import com.example.model.ActionStatus
import com.example.model.AssistantState
import com.example.model.ConnectionStatus
import com.example.model.UiChatMessage
import com.example.ui.components.ActionApprovalCard
import com.example.ui.components.ConversationHistoryList
import com.example.ui.components.JarvisCoreVisual
import com.example.ui.components.JarvisTopBar
import com.example.ui.components.TaskProgressCard
import com.example.ui.theme.JarvisAmber
import com.example.ui.theme.JarvisCrimson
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

@Composable
fun JarvisHomeScreen(
    viewModel: JarvisViewModel,
    onOpenSettings: () -> Unit,
    onOpenWebWorkspace: () -> Unit = {}
) {
    val context = LocalContext.current
    val assistantState by viewModel.assistantState.collectAsStateWithLifecycle()
    val connectionStatus by viewModel.connectionStatus.collectAsStateWithLifecycle()
    val audioLevel by viewModel.audioLevel.collectAsStateWithLifecycle()
    val messages by viewModel.messages.collectAsStateWithLifecycle()
    val liveUserTranscript by viewModel.liveUserTranscript.collectAsStateWithLifecycle()
    val liveAssistantTranscript by viewModel.liveAssistantTranscript.collectAsStateWithLifecycle()
    val pendingApproval by viewModel.pendingApproval.collectAsStateWithLifecycle()
    val lastActionResult by viewModel.lastActionResult.collectAsStateWithLifecycle()
    val taskProgress by viewModel.taskProgress.collectAsStateWithLifecycle()
    val errorMessage by viewModel.errorMessage.collectAsStateWithLifecycle()
    val showMicRationale by viewModel.showMicRationale.collectAsStateWithLifecycle()

    var textInput by rememberSaveable { mutableStateOf("") }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            viewModel.onMicPermissionGranted()
        } else {
            viewModel.onMicPermissionDenied()
        }
    }

    val pickContactLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { activityResult ->
        if (activityResult.resultCode == Activity.RESULT_OK) {
            val contactUri = activityResult.data?.data ?: return@rememberLauncherForActivityResult
            val projection = arrayOf(
                ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                ContactsContract.CommonDataKinds.Phone.NUMBER
            )
            context.contentResolver.query(contactUri, projection, null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME)
                    val numIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
                    val name = if (nameIdx >= 0) cursor.getString(nameIdx).orEmpty() else ""
                    val number = if (numIdx >= 0) cursor.getString(numIdx).orEmpty() else ""
                    if (name.isNotBlank() || number.isNotBlank()) {
                        viewModel.onWhatsAppContactPicked(name, number)
                    }
                }
            }
        }
    }

    fun launchPhoneContactPicker() {
        val intent = Intent(Intent.ACTION_PICK).apply {
            type = ContactsContract.CommonDataKinds.Phone.CONTENT_TYPE
        }
        try {
            pickContactLauncher.launch(intent)
        } catch (_: Exception) {
            viewModel.dismissActionResult()
        }
    }

    val isVoiceSessionActive = connectionStatus == ConnectionStatus.CONNECTED ||
        connectionStatus == ConnectionStatus.CONNECTING ||
        connectionStatus == ConnectionStatus.RECONNECTING

    val canStopOrInterrupt = isVoiceSessionActive ||
        assistantState == AssistantState.SPEAKING ||
        assistantState == AssistantState.PROCESSING

    fun triggerMicAction() {
        val hasPerm = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        viewModel.onMicClicked(hasPerm)
    }

    fun submitText() {
        val clean = textInput.trim()
        if (clean.isNotEmpty()) {
            viewModel.sendTextMessage(clean)
            textInput = ""
        }
    }

    if (showMicRationale) {
        AlertDialog(
            onDismissRequest = { viewModel.dismissMicRationale() },
            containerColor = JarvisHudSurfaceElevated,
            title = {
                Text(
                    text = "Microphone Access Required",
                    color = JarvisTextPrimary
                )
            },
            text = {
                Text(
                    text = viewModel.microphoneExplanation(),
                    color = JarvisTextSecondary
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.dismissMicRationale()
                        micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = JarvisCyan,
                        contentColor = JarvisVoidBlack
                    )
                ) {
                    Text("Allow Microphone")
                }
            },
            dismissButton = {
                TextButton(onClick = { viewModel.dismissMicRationale() }) {
                    Text("Not Now", color = JarvisTextSecondary)
                }
            }
        )
    }

    Box(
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
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            JarvisTopBar(
                connectionStatus = connectionStatus,
                assistantState = assistantState,
                onSettingsClick = onOpenSettings,
                onOpenWebWorkspace = onOpenWebWorkspace
            )

            AnimatedVisibility(visible = !errorMessage.isNullOrBlank()) {
                errorMessage?.let { err ->
                    Surface(
                        color = JarvisCrimson.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, JarvisCrimson.copy(alpha = 0.6f)),
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 4.dp)
                            .testTag("error_banner")
                    ) {
                        Row(
                            modifier = Modifier.padding(start = 12.dp, top = 6.dp, bottom = 6.dp, end = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = err,
                                style = MaterialTheme.typography.bodyMedium,
                                color = JarvisCrimson,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(onClick = { viewModel.dismissError() }) {
                                Icon(
                                    imageVector = Icons.Filled.Close,
                                    contentDescription = "Dismiss error",
                                    tint = JarvisCrimson,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }

            AnimatedVisibility(visible = taskProgress != null) {
                taskProgress?.let { progress ->
                    TaskProgressCard(
                        progress = progress,
                        onDismiss = { viewModel.dismissTaskProgress() },
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                    )
                }
            }

            AnimatedVisibility(visible = lastActionResult != null && pendingApproval == null) {
                lastActionResult?.let { result ->
                    ActionResultBanner(
                        result = result,
                        onDismiss = { viewModel.dismissActionResult() },
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                    )
                }
            }

            BoxWithConstraints(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                val isWideLayout = maxWidth >= 720.dp
                val boxMaxHeight = maxHeight

                if (isWideLayout) {
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        // Left HUD Pane: Core + Pending Approval + Voice Controls
                        Column(
                            modifier = Modifier
                                .weight(0.45f)
                                .fillMaxHeight(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            JarvisCoreVisual(
                                assistantState = assistantState,
                                audioLevel = audioLevel,
                                coreDiameter = 230.dp
                            )
                            Spacer(modifier = Modifier.height(16.dp))
                            pendingApproval?.let { pending ->
                                ActionApprovalCard(
                                    pending = pending,
                                    onConfirm = { viewModel.approvePendingAction() },
                                    onCancel = { viewModel.rejectPendingAction() },
                                    onPickContact = { launchPhoneContactPicker() },
                                    onWhatsAppMessageChange = { viewModel.onWhatsAppMessageEdited(it) },
                                    modifier = Modifier.padding(horizontal = 8.dp)
                                )
                            }
                        }

                        // Right Pane: Conversation History + Input Dock
                        Column(
                            modifier = Modifier
                                .weight(0.55f)
                                .fillMaxHeight()
                        ) {
                            ConversationHistoryList(
                                messages = messages,
                                liveUserTranscript = liveUserTranscript,
                                liveAssistantTranscript = liveAssistantTranscript,
                                onQuickPromptClick = { viewModel.sendTextMessage(it) },
                                modifier = Modifier.weight(1f)
                            )
                            ControlDock(
                                textInput = textInput,
                                onTextInputChange = { textInput = it },
                                onSendText = { submitText() },
                                isVoiceSessionActive = isVoiceSessionActive,
                                canStopOrInterrupt = canStopOrInterrupt,
                                assistantState = assistantState,
                                onMicClick = { triggerMicAction() },
                                onStopInterruptClick = { viewModel.onStopOrInterruptClicked() }
                            )
                        }
                    }
                } else {
                    // Compact Portrait Phone Layout
                    Column(modifier = Modifier.fillMaxSize()) {
                        val compactDiameter = if (boxMaxHeight < 620.dp) 156.dp else 196.dp
                        JarvisCoreVisual(
                            assistantState = assistantState,
                            audioLevel = audioLevel,
                            coreDiameter = compactDiameter,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 4.dp, bottom = 6.dp)
                        )

                        AnimatedVisibility(visible = pendingApproval != null) {
                            pendingApproval?.let { pending ->
                                ActionApprovalCard(
                                    pending = pending,
                                    onConfirm = { viewModel.approvePendingAction() },
                                    onCancel = { viewModel.rejectPendingAction() },
                                    onPickContact = { launchPhoneContactPicker() },
                                    onWhatsAppMessageChange = { viewModel.onWhatsAppMessageEdited(it) },
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                                )
                            }
                        }

                        ConversationHistoryList(
                            messages = messages,
                            liveUserTranscript = liveUserTranscript,
                            liveAssistantTranscript = liveAssistantTranscript,
                            onQuickPromptClick = { viewModel.sendTextMessage(it) },
                            modifier = Modifier.weight(1f)
                        )

                        ControlDock(
                            textInput = textInput,
                            onTextInputChange = { textInput = it },
                            onSendText = { submitText() },
                            isVoiceSessionActive = isVoiceSessionActive,
                            canStopOrInterrupt = canStopOrInterrupt,
                            assistantState = assistantState,
                            onMicClick = { triggerMicAction() },
                            onStopInterruptClick = { viewModel.onStopOrInterruptClicked() }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ControlDock(
    textInput: String,
    onTextInputChange: (String) -> Unit,
    onSendText: () -> Unit,
    isVoiceSessionActive: Boolean,
    canStopOrInterrupt: Boolean,
    assistantState: AssistantState,
    onMicClick: () -> Unit,
    onStopInterruptClick: () -> Unit
) {
    Surface(
        color = JarvisHudSurface.copy(alpha = 0.92f),
        border = BorderStroke(1.dp, JarvisHudBorder),
        shape = MaterialTheme.shapes.large,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp)
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = textInput,
                    onValueChange = onTextInputChange,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("text_input_field"),
                    placeholder = {
                        Text(
                            text = "Ask JARVIS in English or हिन्दी...",
                            style = MaterialTheme.typography.bodyMedium,
                            color = JarvisTextMuted
                        )
                    },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(onSend = { onSendText() }),
                    shape = MaterialTheme.shapes.medium,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = JarvisCyan,
                        unfocusedBorderColor = JarvisHudBorder,
                        focusedTextColor = JarvisTextPrimary,
                        unfocusedTextColor = JarvisTextPrimary,
                        cursorColor = JarvisCyan
                    )
                )

                FilledIconButton(
                    onClick = onSendText,
                    enabled = textInput.isNotBlank(),
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("send_text_button"),
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = JarvisCyan,
                        contentColor = JarvisVoidBlack,
                        disabledContainerColor = JarvisHudSurfaceElevated,
                        disabledContentColor = JarvisTextMuted
                    )
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.Send,
                        contentDescription = "Send message",
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Microphone Toggle Button
                Button(
                    onClick = onMicClick,
                    modifier = Modifier
                        .weight(1f)
                        .height(50.dp)
                        .testTag("mic_button"),
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (isVoiceSessionActive) JarvisCrimson else JarvisCyan,
                        contentColor = if (isVoiceSessionActive) JarvisTextPrimary else JarvisVoidBlack
                    )
                ) {
                    Icon(
                        imageVector = if (isVoiceSessionActive) Icons.Filled.MicOff else Icons.Filled.Mic,
                        contentDescription = if (isVoiceSessionActive) "End voice session" else "Start voice session",
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (isVoiceSessionActive) "End Voice" else "Talk to JARVIS",
                        style = MaterialTheme.typography.labelLarge
                    )
                }

                Spacer(modifier = Modifier.width(10.dp))

                // Stop / Interrupt Button
                Button(
                    onClick = onStopInterruptClick,
                    enabled = canStopOrInterrupt,
                    modifier = Modifier
                        .height(50.dp)
                        .testTag("stop_interrupt_button"),
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = JarvisAmber,
                        contentColor = JarvisVoidBlack,
                        disabledContainerColor = JarvisHudSurfaceElevated,
                        disabledContentColor = JarvisTextMuted
                    )
                ) {
                    Icon(
                        imageVector = Icons.Filled.Stop,
                        contentDescription = if (assistantState == AssistantState.SPEAKING) "Interrupt JARVIS" else "Stop",
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (assistantState == AssistantState.SPEAKING) "Interrupt" else "Stop",
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }
        }
    }
}

@Composable
fun ActionResultBanner(
    result: ActionResult,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val accent = when (result.status) {
        ActionStatus.SUCCESSFUL -> JarvisEmerald
        ActionStatus.CANCELLED -> JarvisAmber
        ActionStatus.FAILED -> JarvisCrimson
        else -> JarvisCyan
    }
    val icon = when (result.status) {
        ActionStatus.SUCCESSFUL -> Icons.Filled.CheckCircle
        ActionStatus.CANCELLED -> Icons.Filled.Cancel
        ActionStatus.FAILED -> Icons.Filled.ErrorOutline
        else -> Icons.Filled.CheckCircle
    }

    Surface(
        color = accent.copy(alpha = 0.13f),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.6f)),
        shape = MaterialTheme.shapes.medium,
        modifier = modifier
            .fillMaxWidth()
            .testTag("action_result_banner")
    ) {
        Row(
            modifier = Modifier.padding(start = 12.dp, top = 6.dp, bottom = 6.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = result.status.label,
                tint = accent,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "${result.category.label.uppercase()} • ${result.status.label.uppercase()}",
                    style = MaterialTheme.typography.labelSmall,
                    color = accent
                )
                Text(
                    text = result.message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = JarvisTextPrimary
                )
            }
            IconButton(onClick = onDismiss) {
                Icon(
                    imageVector = Icons.Filled.Close,
                    contentDescription = "Dismiss action result",
                    tint = accent,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}
