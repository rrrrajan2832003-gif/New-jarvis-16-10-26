package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SmartToy
import androidx.compose.material.icons.outlined.Keyboard
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.model.AssistantState
import com.example.model.ConnectionStatus
import com.example.model.MessageModality
import com.example.model.MessageRole
import com.example.model.UiChatMessage
import com.example.ui.theme.JarvisAmber
import com.example.ui.theme.JarvisCobalt
import com.example.ui.theme.JarvisCrimson
import com.example.ui.theme.JarvisCyan
import com.example.ui.theme.JarvisEmerald
import com.example.ui.theme.JarvisHudBorder
import com.example.ui.theme.JarvisHudSurface
import com.example.ui.theme.JarvisHudSurfaceElevated
import com.example.ui.theme.JarvisTextMuted
import com.example.ui.theme.JarvisTextPrimary
import com.example.ui.theme.JarvisTextSecondary
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun JarvisTopBar(
    connectionStatus: ConnectionStatus,
    assistantState: AssistantState,
    onSettingsClick: () -> Unit,
    modifier: Modifier = Modifier,
    onOpenWebWorkspace: (() -> Unit)? = null
) {
    val statusColor by animateColorAsState(
        targetValue = when (connectionStatus) {
            ConnectionStatus.CONNECTED -> JarvisEmerald
            ConnectionStatus.CONNECTING, ConnectionStatus.RECONNECTING -> JarvisAmber
            ConnectionStatus.ERROR -> JarvisCrimson
            ConnectionStatus.DISCONNECTED -> JarvisCyan
        },
        label = "connectionStatusColor"
    )

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "JARVIS AI",
                style = MaterialTheme.typography.titleLarge,
                color = JarvisTextPrimary
            )
            Spacer(modifier = Modifier.height(2.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(
                    color = statusColor.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, statusColor.copy(alpha = 0.45f)),
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier.testTag("connection_status_badge")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(statusColor)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = connectionStatus.label.uppercase(),
                            style = MaterialTheme.typography.labelSmall,
                            color = statusColor
                        )
                    }
                }
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "• ${assistantState.label}",
                    style = MaterialTheme.typography.labelSmall,
                    color = JarvisTextSecondary
                )
            }
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            if (onOpenWebWorkspace != null) {
                IconButton(
                    onClick = onOpenWebWorkspace,
                    modifier = Modifier.testTag("open_web_workspace_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Language,
                        contentDescription = "Open JARVIS Web Workspace",
                        tint = JarvisCyan,
                        modifier = Modifier.size(24.dp)
                    )
                }
            }

            IconButton(
                onClick = onSettingsClick,
                modifier = Modifier.testTag("settings_button")
            ) {
                Icon(
                    imageVector = Icons.Filled.Settings,
                    contentDescription = "Open settings",
                    tint = JarvisCyan,
                    modifier = Modifier.size(24.dp)
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ConversationHistoryList(
    messages: List<UiChatMessage>,
    liveUserTranscript: String,
    liveAssistantTranscript: String,
    onQuickPromptClick: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val listState = rememberLazyListState()

    LaunchedEffect(messages.size, liveAssistantTranscript.length, liveUserTranscript.length) {
        val targetIndex = messages.size +
            (if (liveUserTranscript.isNotBlank()) 1 else 0) +
            (if (liveAssistantTranscript.isNotBlank()) 1 else 0)
        if (targetIndex > 0) {
            listState.animateScrollToItem((targetIndex - 1).coerceAtLeast(0))
        }
    }

    if (messages.isEmpty() && liveUserTranscript.isBlank() && liveAssistantTranscript.isBlank()) {
        Column(
            modifier = modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp)
                .testTag("conversation_empty_state"),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = Icons.Filled.GraphicEq,
                contentDescription = null,
                tint = JarvisCyan.copy(alpha = 0.75f),
                modifier = Modifier.size(34.dp)
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "Tap the Mic for Live Voice or type below",
                style = MaterialTheme.typography.titleMedium,
                color = JarvisTextPrimary
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Speak naturally in English or हिन्दी — interrupt anytime.",
                style = MaterialTheme.typography.bodyMedium,
                color = JarvisTextSecondary
            )
            Spacer(modifier = Modifier.height(12.dp))
            val suggestions = listOf(
                "Open Calculator app",
                "Search YouTube for space science",
                "Open WhatsApp and prepare a message",
                "नमस्ते जार्विस, आप कैसे हैं?"
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                suggestions.forEach { prompt ->
                    AssistChip(
                        onClick = { onQuickPromptClick(prompt) },
                        label = {
                            Text(
                                text = prompt,
                                style = MaterialTheme.typography.bodyMedium,
                                color = JarvisTextPrimary
                            )
                        },
                        colors = AssistChipDefaults.assistChipColors(
                            containerColor = JarvisHudSurface
                        ),
                        border = BorderStroke(1.dp, JarvisHudBorder)
                    )
                }
            }
        }
        return
    }

    LazyColumn(
        state = listState,
        modifier = modifier
            .fillMaxWidth()
            .testTag("conversation_history_list"),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        items(items = messages, key = { it.id.ifBlank { "${it.timestampMillis}_${it.text.hashCode()}" } }) { msg ->
            ChatBubble(message = msg)
        }

        if (liveUserTranscript.isNotBlank()) {
            item(key = "live_user_transcript") {
                ChatBubble(
                    message = UiChatMessage(
                        id = "live_user_transcript",
                        role = MessageRole.USER,
                        text = liveUserTranscript,
                        modality = MessageModality.VOICE,
                        pending = true
                    )
                )
            }
        }

        if (liveAssistantTranscript.isNotBlank()) {
            item(key = "live_assistant_transcript") {
                ChatBubble(
                    message = UiChatMessage(
                        id = "live_assistant_transcript",
                        role = MessageRole.ASSISTANT,
                        text = liveAssistantTranscript,
                        modality = MessageModality.VOICE,
                        pending = true
                    )
                )
            }
        }
    }
}

@Composable
private fun ChatBubble(message: UiChatMessage) {
    val isUser = message.role == MessageRole.USER
    val isAction = message.role == MessageRole.ACTION

    val alignment = when {
        isUser -> Alignment.End
        else -> Alignment.Start
    }
    val actionAccent = when {
        !isAction -> JarvisCyan
        message.text.startsWith("[Failed]", ignoreCase = true) -> JarvisCrimson
        message.text.startsWith("[Cancelled]", ignoreCase = true) -> JarvisAmber
        else -> JarvisEmerald
    }
    val containerColor = when {
        isUser -> JarvisCobalt.copy(alpha = 0.24f)
        isAction -> actionAccent.copy(alpha = 0.12f)
        else -> JarvisHudSurfaceElevated
    }
    val borderColor = when {
        isUser -> JarvisCobalt.copy(alpha = 0.55f)
        isAction -> actionAccent.copy(alpha = 0.45f)
        else -> JarvisHudBorder
    }

    val timeLabel = SimpleDateFormat("HH:mm", Locale.getDefault())
        .format(Date(message.timestampMillis))

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = alignment
    ) {
        Surface(
            color = containerColor,
            border = BorderStroke(1.dp, borderColor),
            shape = MaterialTheme.shapes.medium,
            modifier = Modifier.widthIn(max = 420.dp)
        ) {
            Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = when {
                            isAction -> Icons.Filled.Bolt
                            isUser && message.modality == MessageModality.VOICE -> Icons.Outlined.Mic
                            isUser -> Icons.Outlined.Keyboard
                            else -> Icons.Filled.SmartToy
                        },
                        contentDescription = null,
                        tint = if (isAction) actionAccent else JarvisCyan,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = when (message.role) {
                            MessageRole.USER -> "YOU"
                            MessageRole.ASSISTANT -> "JARVIS"
                            MessageRole.ACTION -> "TASK STATUS"
                            MessageRole.SYSTEM -> "SYSTEM"
                        },
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = if (isAction) actionAccent else JarvisCyan
                    )
                    Text(
                        text = "• ${message.languageCode.uppercase()} • $timeLabel" +
                            if (message.pending) " • LIVE" else "",
                        style = MaterialTheme.typography.labelSmall,
                        color = JarvisTextMuted
                    )
                }
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = message.text,
                    style = MaterialTheme.typography.bodyLarge,
                    color = JarvisTextPrimary
                )
            }
        }
    }
}
