package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Security
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.auth.signOutFromJarvis
import com.example.model.JarvisSettings
import com.example.model.JarvisVoice
import com.example.model.LanguagePreference
import com.example.model.MemoryCategory
import com.example.ui.components.ActionApprovalCard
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
import com.google.firebase.Firebase
import com.google.firebase.auth.auth

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    viewModel: JarvisViewModel,
    onNavigateBack: () -> Unit
) {
    BackHandler(onBack = onNavigateBack)

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val memories by viewModel.memories.collectAsStateWithLifecycle()
    val pendingApproval by viewModel.pendingApproval.collectAsStateWithLifecycle()
    val statusBanner by viewModel.statusBanner.collectAsStateWithLifecycle()

    var showClearHistoryDialog by remember { mutableStateOf(false) }
    var showClearMemoriesDialog by remember { mutableStateOf(false) }
    var showAddMemoryDialog by remember { mutableStateOf(false) }
    var memoryKeyInput by remember { mutableStateOf("") }
    var memoryContentInput by remember { mutableStateOf("") }
    var memoryCategoryInput by remember { mutableStateOf(MemoryCategory.PREFERENCE) }

    val currentUser = Firebase.auth.currentUser

    if (showClearHistoryDialog) {
        AlertDialog(
            onDismissRequest = { showClearHistoryDialog = false },
            containerColor = JarvisHudSurfaceElevated,
            title = { Text("Clear Conversation History?", color = JarvisTextPrimary) },
            text = {
                Text(
                    "This permanently deletes all saved voice and text conversation transcripts from your cloud account.",
                    color = JarvisTextSecondary
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showClearHistoryDialog = false
                        viewModel.clearConversationHistory()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = JarvisCrimson)
                ) {
                    Text("Clear History")
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearHistoryDialog = false }) {
                    Text("Cancel", color = JarvisTextSecondary)
                }
            }
        )
    }

    if (showClearMemoriesDialog) {
        AlertDialog(
            onDismissRequest = { showClearMemoriesDialog = false },
            containerColor = JarvisHudSurfaceElevated,
            title = { Text("Clear All Saved Memories?", color = JarvisTextPrimary) },
            text = {
                Text(
                    "JARVIS will no longer remember your saved preferences and personal facts.",
                    color = JarvisTextSecondary
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showClearMemoriesDialog = false
                        viewModel.clearAllMemories()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = JarvisCrimson)
                ) {
                    Text("Clear Memories")
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearMemoriesDialog = false }) {
                    Text("Cancel", color = JarvisTextSecondary)
                }
            }
        )
    }

    if (showAddMemoryDialog) {
        AlertDialog(
            onDismissRequest = { showAddMemoryDialog = false },
            containerColor = JarvisHudSurfaceElevated,
            title = { Text("Add User-Approved Memory", color = JarvisTextPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = memoryKeyInput,
                        onValueChange = { memoryKeyInput = it },
                        label = { Text("Label (e.g., preferred_city)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = memoryContentInput,
                        onValueChange = { memoryContentInput = it },
                        label = { Text("What should JARVIS remember?") },
                        minLines = 2,
                        maxLines = 4,
                        modifier = Modifier.fillMaxWidth()
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        MemoryCategory.entries.forEach { cat ->
                            FilterChip(
                                selected = memoryCategoryInput == cat,
                                onClick = { memoryCategoryInput = cat },
                                label = { Text(cat.label) }
                            )
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val content = memoryContentInput.trim()
                        if (content.isNotEmpty()) {
                            viewModel.requestSaveMemoryWithApproval(
                                key = memoryKeyInput.ifBlank { "custom_note" },
                                content = content,
                                category = memoryCategoryInput
                            )
                            memoryKeyInput = ""
                            memoryContentInput = ""
                            showAddMemoryDialog = false
                        }
                    },
                    enabled = memoryContentInput.isNotBlank(),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = JarvisCyan,
                        contentColor = JarvisVoidBlack
                    )
                ) {
                    Text("Review & Save")
                }
            },
            dismissButton = {
                TextButton(onClick = { showAddMemoryDialog = false }) {
                    Text("Cancel", color = JarvisTextSecondary)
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
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Top bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onNavigateBack,
                    modifier = Modifier.testTag("settings_back_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Back to JARVIS",
                        tint = JarvisCyan
                    )
                }
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = "JARVIS Settings & Memory",
                    style = MaterialTheme.typography.titleLarge,
                    color = JarvisTextPrimary
                )
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Column(
                    modifier = Modifier.widthIn(max = 640.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    if (!statusBanner.isNullOrBlank()) {
                        Surface(
                            color = JarvisEmerald.copy(alpha = 0.14f),
                            border = BorderStroke(1.dp, JarvisEmerald.copy(alpha = 0.6f)),
                            shape = MaterialTheme.shapes.medium,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = statusBanner!!,
                                    color = JarvisEmerald,
                                    style = MaterialTheme.typography.bodyMedium,
                                    modifier = Modifier.weight(1f)
                                )
                                TextButton(onClick = { viewModel.dismissStatusBanner() }) {
                                    Text("OK", color = JarvisEmerald)
                                }
                            }
                        }
                    }

                    pendingApproval?.let { pending ->
                        ActionApprovalCard(
                            pending = pending,
                            onConfirm = { viewModel.approvePendingAction() },
                            onCancel = { viewModel.rejectPendingAction() }
                        )
                    }

                    // Voice & Language Section
                    SettingsSectionCard(
                        title = "Voice & Language",
                        icon = Icons.Filled.RecordVoiceOver
                    ) {
                        Text(
                            text = "Conversation Language",
                            style = MaterialTheme.typography.labelLarge,
                            color = JarvisCyan
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            LanguagePreference.entries.forEach { lang ->
                                FilterChip(
                                    selected = settings.preferredLanguage == lang,
                                    onClick = { viewModel.updateLanguage(lang) },
                                    label = { Text(lang.displayName) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = JarvisCyan.copy(alpha = 0.2f),
                                        selectedLabelColor = JarvisCyan
                                    )
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(14.dp))
                        Text(
                            text = "JARVIS Voice Profile",
                            style = MaterialTheme.typography.labelLarge,
                            color = JarvisCyan
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            JarvisVoice.entries.forEach { voice ->
                                FilterChip(
                                    selected = settings.voice == voice,
                                    onClick = { viewModel.updateVoice(voice) },
                                    label = { Text("${voice.apiName} (${voice.description})") },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = JarvisCyan.copy(alpha = 0.2f),
                                        selectedLabelColor = JarvisCyan
                                    )
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(14.dp))
                        Text(
                            text = "Gemini Live Model",
                            style = MaterialTheme.typography.labelLarge,
                            color = JarvisCyan
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            JarvisSettings.SUPPORTED_LIVE_MODELS.forEach { model ->
                                FilterChip(
                                    selected = settings.liveModelName == model,
                                    onClick = { viewModel.updateLiveModel(model) },
                                    label = { Text(model) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = JarvisCyan.copy(alpha = 0.2f),
                                        selectedLabelColor = JarvisCyan
                                    )
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(12.dp))
                        SettingsToggleRow(
                            title = "Live Transcriptions",
                            subtitle = "Show real-time speech captions for voice turns",
                            checked = settings.showLiveTranscripts,
                            onCheckedChange = { viewModel.updateShowLiveTranscripts(it) }
                        )
                        SettingsToggleRow(
                            title = "Auto-Reconnect Voice Session",
                            subtitle = "Automatically resume Live API session on network drops",
                            checked = settings.autoReconnect,
                            onCheckedChange = { viewModel.updateAutoReconnect(it) }
                        )
                    }

                    // Memory & History Section
                    SettingsSectionCard(
                        title = "Memory & Conversation Controls",
                        icon = Icons.Filled.Psychology
                    ) {
                        SettingsToggleRow(
                            title = "Persistent Cloud Memory",
                            subtitle = "Allow JARVIS to use your user-approved memories across sessions",
                            checked = settings.memoryEnabled,
                            onCheckedChange = { viewModel.updateMemoryEnabled(it) }
                        )

                        Spacer(modifier = Modifier.height(10.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Saved Memories (${memories.size})",
                                style = MaterialTheme.typography.labelLarge,
                                color = JarvisCyan
                            )
                            TextButton(
                                onClick = { showAddMemoryDialog = true },
                                modifier = Modifier.height(48.dp)
                            ) {
                                Icon(Icons.Filled.Add, contentDescription = null, tint = JarvisCyan)
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Add Memory", color = JarvisCyan)
                            }
                        }

                        if (memories.isEmpty()) {
                            Text(
                                text = "No saved memories yet. Ask JARVIS to remember something or tap Add Memory.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = JarvisTextMuted,
                                modifier = Modifier.padding(vertical = 8.dp)
                            )
                        } else {
                            memories.forEach { memory ->
                                Surface(
                                    color = JarvisVoidBlack.copy(alpha = 0.45f),
                                    border = BorderStroke(1.dp, JarvisHudBorder),
                                    shape = MaterialTheme.shapes.small,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 4.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(start = 12.dp, top = 8.dp, bottom = 8.dp, end = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = "${memory.memoryKey} • ${memory.category}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = JarvisCyan
                                            )
                                            Text(
                                                text = memory.content,
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = JarvisTextPrimary
                                            )
                                        }
                                        IconButton(
                                            onClick = { viewModel.deleteMemory(memory.id) }
                                        ) {
                                            Icon(
                                                imageVector = Icons.Filled.Delete,
                                                contentDescription = "Delete memory ${memory.memoryKey}",
                                                tint = JarvisCrimson,
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(12.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedButton(
                                onClick = { showClearMemoriesDialog = true },
                                enabled = memories.isNotEmpty(),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp),
                                border = BorderStroke(1.dp, JarvisAmber.copy(alpha = 0.6f))
                            ) {
                                Text("Clear Memories", color = JarvisAmber)
                            }
                            OutlinedButton(
                                onClick = { showClearHistoryDialog = true },
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("clear_history_button"),
                                border = BorderStroke(1.dp, JarvisCrimson.copy(alpha = 0.6f))
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.DeleteSweep,
                                    contentDescription = null,
                                    tint = JarvisCrimson,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Clear History", color = JarvisCrimson)
                            }
                        }
                    }

                    // Privacy, Safety & Account Section
                    SettingsSectionCard(
                        title = "Privacy, Safety & Account",
                        icon = Icons.Filled.Security
                    ) {
                        Text(
                            text = "• Microphone audio is streamed only during an active voice session—never in the background.\n" +
                                "• Sensitive actions (messages, websites, app launches, memories) require your explicit Confirm tap.\n" +
                                "• Your memories and transcripts are isolated to your signed-in Google account.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = JarvisTextSecondary
                        )

                        Spacer(modifier = Modifier.height(12.dp))
                        HorizontalDivider(color = JarvisHudBorder)
                        Spacer(modifier = Modifier.height(12.dp))

                        Text(
                            text = "Signed in as ${currentUser?.displayName ?: "User"} (${currentUser?.email ?: "Google Account"})",
                            style = MaterialTheme.typography.bodyMedium,
                            color = JarvisTextPrimary
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        OutlinedButton(
                            onClick = {
                                viewModel.endVoiceSessionCompletely()
                                signOutFromJarvis(credentialManager, scope)
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("sign_out_button"),
                            border = BorderStroke(1.dp, JarvisCrimson.copy(alpha = 0.6f))
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.Logout,
                                contentDescription = null,
                                tint = JarvisCrimson,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Sign Out", color = JarvisCrimson, fontWeight = FontWeight.SemiBold)
                        }
                    }

                    Spacer(modifier = Modifier.height(16.dp))
                }
            }
        }
    }
}

@Composable
private fun SettingsSectionCard(
    title: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    content: @Composable () -> Unit
) {
    Surface(
        color = JarvisHudSurface,
        border = BorderStroke(1.dp, JarvisHudBorder),
        shape = MaterialTheme.shapes.large,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = JarvisCyan,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = JarvisTextPrimary
                )
            }
            Spacer(modifier = Modifier.height(12.dp))
            content()
        }
    }
}

@Composable
private fun SettingsToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                color = JarvisTextPrimary
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = JarvisTextSecondary
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = JarvisVoidBlack,
                checkedTrackColor = JarvisCyan
            )
        )
    }
}
