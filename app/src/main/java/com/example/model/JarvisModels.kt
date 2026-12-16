package com.example.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class AssistantState(val label: String) {
    IDLE("Idle"),
    LISTENING("Listening"),
    PROCESSING("Processing"),
    SPEAKING("Speaking"),
    EXECUTING_TASK("Executing Task"),
    WAITING_PERMISSION("Waiting for Permission"),
    TASK_COMPLETED("Task Completed"),
    ERROR("Error")
}

enum class ConnectionStatus(val label: String) {
    DISCONNECTED("Standby"),
    CONNECTING("Connecting"),
    CONNECTED("Live"),
    RECONNECTING("Reconnecting"),
    ERROR("Offline / Error")
}

enum class LanguagePreference(val displayName: String, val instructionHint: String) {
    AUTO("Auto (English & Hindi)", "Automatically detect whether the user speaks or writes in Hindi, Hinglish, or English, and reply naturally in the matching language."),
    ENGLISH("English", "Respond primarily in clear, natural English."),
    HINDI("Hindi (हिन्दी)", "Respond primarily in natural, conversational Hindi (Devanagari script for text).")
}

enum class JarvisVoice(val apiName: String, val description: String) {
    FENRIR("Fenrir", "Composed & Confident"),
    CHARON("Charon", "Calm & Analytical"),
    ORUS("Orus", "Crisp & Authoritative"),
    PUCK("Puck", "Upbeat & Natural"),
    AOEDE("Aoede", "Warm & Clear"),
    KORE("Kore", "Balanced & Professional");

    companion object {
        fun fromApiName(name: String): JarvisVoice =
            entries.firstOrNull { it.apiName.equals(name, ignoreCase = true) } ?: FENRIR
    }
}

enum class MessageRole {
    USER,
    ASSISTANT,
    SYSTEM,
    ACTION;

    companion object {
        fun safeValueOf(raw: String): MessageRole =
            entries.firstOrNull { it.name == raw } ?: ASSISTANT
    }
}

enum class MessageModality {
    VOICE,
    TEXT,
    ACTION;

    companion object {
        fun safeValueOf(raw: String): MessageModality =
            entries.firstOrNull { it.name == raw } ?: TEXT
    }
}

enum class MemoryCategory(val label: String) {
    PREFERENCE("Preference"),
    FACT("Personal Fact"),
    ROUTINE("Routine"),
    TASK_CONTEXT("Task Context");

    companion object {
        fun safeValueOf(raw: String): MemoryCategory =
            entries.firstOrNull { it.name == raw } ?: PREFERENCE
    }
}

enum class ActionStatus(val label: String) {
    PENDING("Pending"),
    AWAITING_USER_APPROVAL("Awaiting User Approval"),
    EXECUTING("Executing"),
    SUCCESSFUL("Successful"),
    FAILED("Failed"),
    CANCELLED("Cancelled")
}

enum class ActionCategory(val label: String) {
    APP_LAUNCHER("App Launcher"),
    YOUTUBE("YouTube"),
    WHATSAPP("WhatsApp"),
    BROWSER("Browser"),
    BROWSER_NAVIGATE("Web Navigation"),
    BROWSER_FORM_FILL("Form Input"),
    BROWSER_FORM_SUBMIT("Form Submission"),
    AI_VIDEO("AI Video Service"),
    MEDIA("Media Controls"),
    DOWNLOAD("Downloads"),
    MEMORY("Memory"),
    SYSTEM("System")
}

data class TaskProgressInfo(
    val taskId: String,
    val title: String,
    val stepDescription: String,
    val progressFraction: Float? = null,
    val isComplete: Boolean = false,
    val isError: Boolean = false
)

data class ActionRequest(
    val id: String,
    val category: ActionCategory,
    val title: String,
    val summary: String,
    val target: String,
    val parameters: Map<String, String> = emptyMap(),
    val requiresConfirmation: Boolean = true,
    val safetyNote: String = "Confirm to proceed with this action."
)

data class ActionResult(
    val requestId: String,
    val category: ActionCategory,
    val status: ActionStatus,
    val message: String,
    val details: Map<String, String> = emptyMap()
)

data class JarvisSettings(
    val preferredLanguage: LanguagePreference = LanguagePreference.AUTO,
    val voice: JarvisVoice = JarvisVoice.FENRIR,
    val liveModelName: String = DEFAULT_LIVE_MODEL,
    val memoryEnabled: Boolean = true,
    val autoReconnect: Boolean = true,
    val showLiveTranscripts: Boolean = true
) {
    companion object {
        const val DEFAULT_LIVE_MODEL = "gemini-3.1-flash-live-preview"
        val SUPPORTED_LIVE_MODELS = listOf(
            "gemini-3.1-flash-live-preview",
            "gemini-2.5-flash-native-audio-preview-12-2025"
        )
    }
}

data class UiChatMessage(
    val id: String,
    val role: MessageRole,
    val text: String,
    val languageCode: String = "en",
    val modality: MessageModality = MessageModality.TEXT,
    val timestampMillis: Long = System.currentTimeMillis(),
    val pending: Boolean = false
)

@Keep
@IgnoreExtraProperties
data class UserProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "User",
    val email: String = "",
    val preferredLanguage: String = LanguagePreference.AUTO.name,
    val voiceName: String = JarvisVoice.FENRIR.apiName,
    val memoryEnabled: Boolean = true,
    val autoReconnect: Boolean = true,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class UserMemory(
    @DocumentId val id: String = "",
    val userId: String = "",
    val memoryKey: String = "",
    val content: String = "",
    val category: String = MemoryCategory.PREFERENCE.name,
    val approvedByUser: Boolean = true,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class ConversationMessage(
    @DocumentId val id: String = "",
    val userId: String = "",
    val sessionId: String = "",
    val role: String = MessageRole.USER.name,
    val text: String = "",
    val languageCode: String = "en",
    val modality: String = MessageModality.TEXT.name,
    @ServerTimestamp val createdAt: Timestamp? = null
)
