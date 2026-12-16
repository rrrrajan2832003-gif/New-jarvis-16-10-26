package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.Contacts
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.MovieCreation
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.actions.PendingApprovalUi
import com.example.model.ActionCategory
import com.example.ui.theme.JarvisAmber
import com.example.ui.theme.JarvisCyan
import com.example.ui.theme.JarvisEmerald
import com.example.ui.theme.JarvisHudBorder
import com.example.ui.theme.JarvisHudSurfaceElevated
import com.example.ui.theme.JarvisTextMuted
import com.example.ui.theme.JarvisTextPrimary
import com.example.ui.theme.JarvisTextSecondary
import com.example.ui.theme.JarvisVoidBlack

@Composable
fun ActionApprovalCard(
    pending: PendingApprovalUi,
    onConfirm: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
    onPickContact: (() -> Unit)? = null,
    onWhatsAppMessageChange: ((String) -> Unit)? = null
) {
    val request = pending.request
    val categoryIcon = when (request.category) {
        ActionCategory.APP_LAUNCHER -> Icons.Filled.Apps
        ActionCategory.YOUTUBE -> Icons.Filled.PlayCircle
        ActionCategory.WHATSAPP -> Icons.AutoMirrored.Filled.Chat
        ActionCategory.BROWSER -> Icons.Filled.Language
        ActionCategory.BROWSER_NAVIGATE -> Icons.Filled.Public
        ActionCategory.BROWSER_FORM_FILL -> Icons.Filled.EditNote
        ActionCategory.BROWSER_FORM_SUBMIT -> Icons.AutoMirrored.Filled.Send
        ActionCategory.AI_VIDEO -> Icons.Filled.MovieCreation
        ActionCategory.MEDIA -> Icons.Filled.PlayCircle
        ActionCategory.DOWNLOAD -> Icons.Filled.Download
        ActionCategory.MEMORY -> Icons.Filled.BookmarkAdd
        ActionCategory.SYSTEM -> Icons.Filled.Settings
    }

    Card(
        modifier = modifier
            .fillMaxWidth()
            .testTag("action_approval_card"),
        colors = CardDefaults.cardColors(containerColor = JarvisHudSurfaceElevated),
        border = BorderStroke(1.5.dp, JarvisAmber.copy(alpha = 0.85f)),
        shape = MaterialTheme.shapes.large
    ) {
        Column(
            modifier = Modifier
                .verticalScroll(rememberScrollState())
                .padding(16.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(
                    color = JarvisAmber.copy(alpha = 0.16f),
                    shape = MaterialTheme.shapes.small
                ) {
                    Icon(
                        imageVector = categoryIcon,
                        contentDescription = request.category.label,
                        tint = JarvisAmber,
                        modifier = Modifier
                            .padding(8.dp)
                            .size(22.dp)
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "CONFIRMATION REQUIRED • ${request.category.label.uppercase()}",
                        style = MaterialTheme.typography.labelMedium,
                        color = JarvisAmber
                    )
                    Text(
                        text = request.title,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = JarvisTextPrimary
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Text(
                text = request.summary,
                style = MaterialTheme.typography.bodyLarge,
                color = JarvisTextPrimary
            )

            if (request.category == ActionCategory.WHATSAPP) {
                Spacer(modifier = Modifier.height(10.dp))
                val recipientName = request.parameters["recipient"].orEmpty().ifBlank { "Not selected yet" }
                val recipientPhone = request.parameters["recipientPhone"].orEmpty()
                val messageDraft = request.parameters["message"].orEmpty()
                val mode = request.parameters["mode"] ?: "prepare_message"

                Surface(
                    color = JarvisVoidBlack.copy(alpha = 0.65f),
                    shape = MaterialTheme.shapes.small,
                    border = BorderStroke(1.dp, JarvisHudBorder)
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "RECIPIENT",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = JarvisCyan
                                )
                                Text(
                                    text = recipientName,
                                    style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                                    color = JarvisTextPrimary
                                )
                                if (recipientPhone.isNotBlank() && recipientPhone != recipientName) {
                                    Text(
                                        text = recipientPhone,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = JarvisEmerald
                                    )
                                }
                            }
                            if (onPickContact != null) {
                                OutlinedButton(
                                    onClick = onPickContact,
                                    modifier = Modifier
                                        .height(48.dp)
                                        .testTag("whatsapp_pick_contact_button"),
                                    border = BorderStroke(1.dp, JarvisCyan.copy(alpha = 0.7f))
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Contacts,
                                        contentDescription = "Pick contact",
                                        tint = JarvisCyan,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = "Pick Contact",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = JarvisCyan
                                    )
                                }
                            }
                        }

                        if (mode != "open_whatsapp" || messageDraft.isNotBlank()) {
                            HorizontalDivider(
                                modifier = Modifier.padding(vertical = 10.dp),
                                color = JarvisHudBorder.copy(alpha = 0.5f)
                            )
                            Text(
                                text = "MESSAGE TO PREPARE",
                                style = MaterialTheme.typography.labelSmall,
                                color = JarvisCyan
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            if (onWhatsAppMessageChange != null) {
                                OutlinedTextField(
                                    value = messageDraft,
                                    onValueChange = onWhatsAppMessageChange,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("whatsapp_message_editor"),
                                    placeholder = {
                                        Text(
                                            text = "Edit message before opening WhatsApp...",
                                            color = JarvisTextMuted
                                        )
                                    },
                                    maxLines = 4,
                                    shape = MaterialTheme.shapes.small,
                                    colors = OutlinedTextFieldDefaults.colors(
                                        focusedBorderColor = JarvisCyan,
                                        unfocusedBorderColor = JarvisHudBorder,
                                        focusedTextColor = JarvisTextPrimary,
                                        unfocusedTextColor = JarvisTextPrimary,
                                        cursorColor = JarvisCyan
                                    )
                                )
                            } else {
                                Text(
                                    text = messageDraft,
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = JarvisTextPrimary
                                )
                            }
                        }
                    }
                }
            } else if (request.parameters.isNotEmpty()) {
                Spacer(modifier = Modifier.height(10.dp))
                Surface(
                    color = JarvisVoidBlack.copy(alpha = 0.55f),
                    shape = MaterialTheme.shapes.small,
                    border = BorderStroke(1.dp, JarvisHudBorder)
                ) {
                    Column(modifier = Modifier.padding(10.dp)) {
                        request.parameters.entries.forEachIndexed { index, (key, value) ->
                            if (index > 0) {
                                HorizontalDivider(
                                    modifier = Modifier.padding(vertical = 6.dp),
                                    color = JarvisHudBorder.copy(alpha = 0.5f)
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = key,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = JarvisTextSecondary
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Text(
                                    text = value,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = JarvisTextPrimary
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Filled.Security,
                    contentDescription = null,
                    tint = JarvisCyan,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = request.safetyNote,
                    style = MaterialTheme.typography.bodyMedium,
                    color = JarvisTextSecondary
                )
            }

            Spacer(modifier = Modifier.height(14.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedButton(
                    onClick = onCancel,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("action_cancel_button"),
                    border = BorderStroke(1.dp, JarvisHudBorder)
                ) {
                    Text(text = "Cancel", color = JarvisTextPrimary)
                }

                Button(
                    onClick = onConfirm,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("action_confirm_button"),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (request.category == ActionCategory.BROWSER_FORM_SUBMIT || request.category == ActionCategory.DOWNLOAD) {
                            JarvisAmber
                        } else {
                            JarvisCyan
                        },
                        contentColor = JarvisVoidBlack
                    )
                ) {
                    val confirmLabel = when (request.category) {
                        ActionCategory.BROWSER_FORM_SUBMIT -> "Approve Submit"
                        ActionCategory.DOWNLOAD -> "Approve Download"
                        else -> "Confirm"
                    }
                    Text(text = confirmLabel, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}
