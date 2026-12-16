package com.example.voice

import com.example.actions.ActionExecutionManager
import com.example.actions.PendingApprovalUi
import com.example.actions.PermissionManager
import com.example.ai.AiConversationManager
import com.example.ai.GeminiLiveService
import com.example.ai.JarvisPersona
import com.example.ai.LiveSessionListener
import com.example.data.MemoryManager
import com.example.model.ActionResult
import com.example.model.ActionStatus
import com.example.model.AssistantState
import com.example.model.ConnectionStatus
import com.example.model.JarvisSettings
import com.example.model.MessageModality
import com.example.model.MessageRole
import com.example.model.UiChatMessage
import com.example.model.UserMemory
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.UUID

class VoiceConversationManager(
    private val userId: String,
    private val userName: String,
    private val scope: CoroutineScope,
    private val geminiLiveService: GeminiLiveService,
    private val aiConversationManager: AiConversationManager,
    private val memoryManager: MemoryManager,
    private val permissionManager: PermissionManager,
    private val actionExecutionManager: ActionExecutionManager
) {
    private val sessionId: String = UUID.randomUUID().toString().take(24)

    val connectionStatus: StateFlow<ConnectionStatus> = geminiLiveService.connectionStatus
    val audioLevel: StateFlow<Float> = geminiLiveService.audioLevel
    val pendingApproval: StateFlow<PendingApprovalUi?> = permissionManager.pendingApproval

    private val _assistantState = MutableStateFlow(AssistantState.IDLE)
    val assistantState: StateFlow<AssistantState> = _assistantState.asStateFlow()

    private val _liveUserTranscript = MutableStateFlow("")
    val liveUserTranscript: StateFlow<String> = _liveUserTranscript.asStateFlow()

    private val _liveAssistantTranscript = MutableStateFlow("")
    val liveAssistantTranscript: StateFlow<String> = _liveAssistantTranscript.asStateFlow()

    private val _localTransientMessages = MutableStateFlow<List<UiChatMessage>>(emptyList())
    val localTransientMessages: StateFlow<List<UiChatMessage>> = _localTransientMessages.asStateFlow()

    private val _errorMessage = MutableStateFlow<String?>(null)
    val errorMessage: StateFlow<String?> = _errorMessage.asStateFlow()

    private val _lastActionResult = MutableStateFlow<ActionResult?>(null)
    val lastActionResult: StateFlow<ActionResult?> = _lastActionResult.asStateFlow()

    private var activeTextJob: Job? = null

    init {
        scope.launch {
            geminiLiveService.assistantState.collect { liveState ->
                if (geminiLiveService.isSessionActive() || liveState == AssistantState.ERROR) {
                    _assistantState.value = liveState
                }
            }
        }

        geminiLiveService.setListener(object : LiveSessionListener {
            override fun onPartialUserTranscript(text: String) {
                _liveUserTranscript.value = text
            }

            override fun onPartialAssistantTranscript(text: String) {
                _liveAssistantTranscript.value = text
            }

            override fun onTurnCompleted(userText: String, assistantText: String) {
                _liveUserTranscript.value = ""
                _liveAssistantTranscript.value = ""
                scope.launch {
                    if (userText.isNotBlank()) {
                        memoryManager.saveConversationMessage(
                            userId = userId,
                            sessionId = sessionId,
                            role = MessageRole.USER,
                            text = userText,
                            languageCode = JarvisPersona.detectLanguageCode(userText),
                            modality = MessageModality.VOICE
                        )
                    }
                    if (assistantText.isNotBlank()) {
                        memoryManager.saveConversationMessage(
                            userId = userId,
                            sessionId = sessionId,
                            role = MessageRole.ASSISTANT,
                            text = assistantText,
                            languageCode = JarvisPersona.detectLanguageCode(assistantText),
                            modality = MessageModality.VOICE
                        )
                    }
                }
            }

            override fun onActionResult(result: ActionResult) {
                _lastActionResult.value = result
                scope.launch {
                    memoryManager.saveConversationMessage(
                        userId = userId,
                        sessionId = sessionId,
                        role = MessageRole.ACTION,
                        text = "[${result.status.label}] ${result.message}",
                        languageCode = "en",
                        modality = MessageModality.ACTION
                    )
                }
            }

            override fun onSessionError(message: String) {
                _errorMessage.value = message
                _assistantState.value = AssistantState.ERROR
            }
        })
    }

    fun startVoiceSession(settings: JarvisSettings, memories: List<UserMemory>) {
        _errorMessage.value = null
        activeTextJob?.cancel()
        val memoryContext = if (settings.memoryEnabled) {
            memoryManager.buildMemoryContextPrompt(memories)
        } else {
            ""
        }
        geminiLiveService.startSession(
            scope = scope,
            userId = userId,
            userName = userName,
            settings = settings,
            memoryContext = memoryContext
        )
    }

    fun stopOrInterrupt() {
        if (geminiLiveService.isSessionActive()) {
            if (_assistantState.value == AssistantState.SPEAKING) {
                geminiLiveService.interruptAssistantOutput()
                return
            }
            scope.launch {
                geminiLiveService.stopSession()
                _liveUserTranscript.value = ""
                _liveAssistantTranscript.value = ""
                _assistantState.value = AssistantState.IDLE
            }
        } else {
            activeTextJob?.cancel()
            activeTextJob = null
            _liveAssistantTranscript.value = ""
            _assistantState.value = AssistantState.IDLE
        }
    }

    fun endVoiceSessionCompletely() {
        permissionManager.cancelPendingApproval()
        scope.launch {
            geminiLiveService.stopSession()
            _liveUserTranscript.value = ""
            _liveAssistantTranscript.value = ""
            _assistantState.value = AssistantState.IDLE
        }
    }

    fun sendTextMessage(
        text: String,
        history: List<UiChatMessage>,
        settings: JarvisSettings,
        memories: List<UserMemory>
    ) {
        val clean = text.trim()
        if (clean.isEmpty()) return
        _errorMessage.value = null

        val lang = JarvisPersona.detectLanguageCode(clean)
        scope.launch {
            memoryManager.saveConversationMessage(
                userId = userId,
                sessionId = sessionId,
                role = MessageRole.USER,
                text = clean,
                languageCode = lang,
                modality = MessageModality.TEXT
            )

            if (geminiLiveService.isSessionActive()) {
                val sent = geminiLiveService.sendTextDuringSession(clean)
                if (sent) return@launch
            }

            // Fallback / standalone text mode via Gemini 4 Hydrogen + 3.5 Flash-Lite failover
            activeTextJob?.cancel()
            activeTextJob = launch {
                _assistantState.value = AssistantState.PROCESSING
                _liveAssistantTranscript.value = ""
                val memoryContext = if (settings.memoryEnabled) {
                    memoryManager.buildMemoryContextPrompt(memories)
                } else {
                    ""
                }

                try {
                    val result = aiConversationManager.sendTextTurn(
                        userId = userId,
                        userName = userName,
                        prompt = clean,
                        historyMessages = history,
                        languagePreference = settings.preferredLanguage,
                        memoryContext = memoryContext,
                        onStreamingChunk = { streamed ->
                            _liveAssistantTranscript.value = streamed
                        },
                        onActionStatusChanged = { status ->
                            _assistantState.value = when (status) {
                                ActionStatus.AWAITING_USER_APPROVAL -> AssistantState.WAITING_PERMISSION
                                ActionStatus.EXECUTING -> AssistantState.EXECUTING_TASK
                                ActionStatus.SUCCESSFUL -> AssistantState.TASK_COMPLETED
                                ActionStatus.FAILED -> AssistantState.ERROR
                                ActionStatus.CANCELLED -> AssistantState.PROCESSING
                                ActionStatus.PENDING -> AssistantState.PROCESSING
                            }
                        },
                        onActionResult = { actionRes ->
                            _lastActionResult.value = actionRes
                            launch {
                                memoryManager.saveConversationMessage(
                                    userId = userId,
                                    sessionId = sessionId,
                                    role = MessageRole.ACTION,
                                    text = "[${actionRes.status.label}] ${actionRes.message}",
                                    languageCode = "en",
                                    modality = MessageModality.ACTION
                                )
                            }
                        }
                    )

                    _liveAssistantTranscript.value = ""
                    result.onSuccess { reply ->
                        memoryManager.saveConversationMessage(
                            userId = userId,
                            sessionId = sessionId,
                            role = MessageRole.ASSISTANT,
                            text = reply,
                            languageCode = JarvisPersona.detectLanguageCode(reply),
                            modality = MessageModality.TEXT
                        )
                        _assistantState.value = AssistantState.IDLE
                    }.onFailure { err ->
                        val msg = err.localizedMessage ?: "Failed to get a response from JARVIS."
                        _errorMessage.value = msg
                        _assistantState.value = AssistantState.ERROR
                    }
                } catch (e: CancellationException) {
                    _liveAssistantTranscript.value = ""
                    _assistantState.value = AssistantState.IDLE
                    throw e
                }
            }
        }
    }

    fun updatePendingWhatsAppContact(displayName: String, phoneNumber: String) {
        val cleanName = displayName.trim()
        val cleanPhone = phoneNumber.trim()
        val label = when {
            cleanName.isNotBlank() && cleanPhone.isNotBlank() -> "$cleanName ($cleanPhone)"
            cleanName.isNotBlank() -> cleanName
            else -> cleanPhone
        }
        permissionManager.updatePendingRequest { req ->
            val updatedParams = req.parameters.toMutableMap().apply {
                put("recipient", cleanName.ifBlank { cleanPhone })
                if (cleanPhone.isNotBlank()) {
                    put("recipientPhone", cleanPhone)
                }
                if (get("mode") == "open_whatsapp") {
                    put("selectContact", "false")
                }
            }
            val msg = updatedParams["message"].orEmpty()
            val updatedSummary = if (msg.isNotBlank()) {
                "Send WhatsApp draft to $label"
            } else {
                "Open WhatsApp chat with $label"
            }
            req.copy(
                target = cleanPhone.ifBlank { cleanName },
                summary = updatedSummary,
                parameters = updatedParams
            )
        }
    }

    fun updatePendingWhatsAppMessage(newMessage: String) {
        permissionManager.updatePendingRequest { req ->
            val updatedParams = req.parameters.toMutableMap().apply {
                put("message", newMessage)
            }
            req.copy(parameters = updatedParams)
        }
    }

    fun dismissActionResult() {
        _lastActionResult.value = null
    }

    fun recordExternalActionResult(result: ActionResult) {
        _lastActionResult.value = result
        scope.launch {
            memoryManager.saveConversationMessage(
                userId = userId,
                sessionId = sessionId,
                role = MessageRole.ACTION,
                text = "[${result.status.label}] ${result.message}",
                languageCode = "en",
                modality = MessageModality.ACTION
            )
        }
    }

    fun approvePendingAction() {
        permissionManager.resolveApproval(true)
    }

    fun rejectPendingAction() {
        permissionManager.resolveApproval(false)
    }

    fun clearError() {
        _errorMessage.value = null
        if (!geminiLiveService.isSessionActive()) {
            _assistantState.value = AssistantState.IDLE
        }
    }
}
