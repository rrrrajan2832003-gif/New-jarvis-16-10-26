package com.example.viewmodel

import android.app.Application
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.R
import com.example.actions.ActionExecutionManager
import com.example.actions.PendingApprovalUi
import com.example.actions.PermissionManager
import com.example.ai.AiConversationManager
import com.example.ai.GeminiLiveService
import com.example.browser.SupportedWebsite
import com.example.browser.WebAutomationController
import com.example.data.FirestoreMemoryManager
import com.example.data.MemoryManager
import com.example.data.SettingsManager
import com.example.model.ActionCategory
import com.example.model.ActionRequest
import com.example.model.ActionResult
import com.example.model.AssistantState
import com.example.model.ConnectionStatus
import com.example.model.JarvisSettings
import com.example.model.JarvisVoice
import com.example.model.LanguagePreference
import com.example.model.MemoryCategory
import com.example.model.MessageModality
import com.example.model.MessageRole
import com.example.model.TaskProgressInfo
import com.example.model.UiChatMessage
import com.example.model.UserMemory
import com.example.voice.VoiceConversationManager
import com.google.firebase.Timestamp
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.UUID

private const val TAG = "JarvisViewModel"

class JarvisViewModel(
    private val userId: String,
    private val userName: String,
    private val userEmail: String?,
    private val settingsManager: SettingsManager,
    private val memoryManager: MemoryManager,
    private val permissionManager: PermissionManager,
    private val actionExecutionManager: ActionExecutionManager,
    private val geminiLiveService: GeminiLiveService,
    private val aiConversationManager: AiConversationManager
) : ViewModel() {

    private val voiceManager = VoiceConversationManager(
        userId = userId,
        userName = userName,
        scope = viewModelScope,
        geminiLiveService = geminiLiveService,
        aiConversationManager = aiConversationManager,
        memoryManager = memoryManager,
        permissionManager = permissionManager,
        actionExecutionManager = actionExecutionManager
    )

    val settings: StateFlow<JarvisSettings> = settingsManager.settingsFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = JarvisSettings()
        )

    private val _cloudError = MutableStateFlow<String?>(null)

    val memories: StateFlow<List<UserMemory>> = memoryManager.observeMemories(userId)
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            val root = firestoreError ?: error
            Log.w(TAG, "Error observing memories", root)
            _cloudError.value = root.localizedMessage ?: "Failed to load saved memories."
            emit(emptyList())
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = emptyList()
        )

    val messages: StateFlow<List<UiChatMessage>> = memoryManager.observeConversationHistory(userId)
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            val root = firestoreError ?: error
            Log.w(TAG, "Error observing conversation history", root)
            _cloudError.value = root.localizedMessage ?: "Failed to load conversation history."
            emit(emptyList())
        }
        .combine(voiceManager.localTransientMessages) { persisted, transient ->
            val mapped = persisted.map { msg ->
                UiChatMessage(
                    id = msg.id,
                    role = MessageRole.safeValueOf(msg.role),
                    text = msg.text,
                    languageCode = msg.languageCode,
                    modality = MessageModality.safeValueOf(msg.modality),
                    timestampMillis = (msg.createdAt ?: Timestamp.now()).toDate().time
                )
            }
            mapped + transient
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = emptyList()
        )

    val assistantState: StateFlow<AssistantState> = voiceManager.assistantState
    val connectionStatus: StateFlow<ConnectionStatus> = voiceManager.connectionStatus
    val audioLevel: StateFlow<Float> = voiceManager.audioLevel
    val liveUserTranscript: StateFlow<String> = voiceManager.liveUserTranscript
    val liveAssistantTranscript: StateFlow<String> = voiceManager.liveAssistantTranscript
    val pendingApproval: StateFlow<PendingApprovalUi?> = voiceManager.pendingApproval
    val lastActionResult: StateFlow<ActionResult?> = voiceManager.lastActionResult

    val webController: WebAutomationController = actionExecutionManager.webAutomationController
    val webCurrentUrl: StateFlow<String> = webController.currentUrl
    val webPageTitle: StateFlow<String> = webController.pageTitle
    val webPageProgress: StateFlow<Int> = webController.pageLoadProgress
    val isWebLoading: StateFlow<Boolean> = webController.isLoading
    val webCanGoBack: StateFlow<Boolean> = webController.canGoBack
    val webCanGoForward: StateFlow<Boolean> = webController.canGoForward
    val activeSupportedSite: StateFlow<SupportedWebsite?> = webController.activeSupportedSite
    val shouldOpenWorkspace: StateFlow<Boolean> = webController.shouldOpenWorkspace
    val taskProgress: StateFlow<TaskProgressInfo?> = webController.taskProgress

    val errorMessage: StateFlow<String?> = combine(
        voiceManager.errorMessage,
        _cloudError
    ) { voiceErr, cloudErr ->
        voiceErr ?: cloudErr
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000L),
        initialValue = null
    )

    private val _showMicRationale = MutableStateFlow(false)
    val showMicRationale: StateFlow<Boolean> = _showMicRationale.asStateFlow()

    private val _statusBanner = MutableStateFlow<String?>(null)
    val statusBanner: StateFlow<String?> = _statusBanner.asStateFlow()

    init {
        viewModelScope.launch {
            memoryManager.ensureUserProfile(
                userId = userId,
                displayName = userName,
                email = userEmail,
                settings = settings.value
            )
        }
    }

    fun microphoneExplanation(): String = permissionManager.microphonePermissionExplanation()

    fun onMicClicked(hasPermission: Boolean) {
        if (geminiLiveService.isSessionActive() ||
            connectionStatus.value == ConnectionStatus.CONNECTING ||
            connectionStatus.value == ConnectionStatus.RECONNECTING
        ) {
            voiceManager.endVoiceSessionCompletely()
            return
        }
        if (!hasPermission) {
            _showMicRationale.value = true
            return
        }
        voiceManager.startVoiceSession(settings.value, memories.value)
    }

    fun onMicPermissionGranted() {
        _showMicRationale.value = false
        voiceManager.startVoiceSession(settings.value, memories.value)
    }

    fun onMicPermissionDenied() {
        _showMicRationale.value = false
        _cloudError.value = "Microphone permission is required for live voice conversations. You can still chat with JARVIS using text input."
    }

    fun dismissMicRationale() {
        _showMicRationale.value = false
    }

    fun onStopOrInterruptClicked() {
        voiceManager.stopOrInterrupt()
    }

    fun sendTextMessage(text: String) {
        voiceManager.sendTextMessage(
            text = text,
            history = messages.value,
            settings = settings.value,
            memories = memories.value
        )
    }

    fun approvePendingAction() {
        voiceManager.approvePendingAction()
    }

    fun rejectPendingAction() {
        voiceManager.rejectPendingAction()
    }

    fun onWhatsAppContactPicked(displayName: String, phoneNumber: String) {
        voiceManager.updatePendingWhatsAppContact(displayName, phoneNumber)
    }

    fun onWhatsAppMessageEdited(newMessage: String) {
        voiceManager.updatePendingWhatsAppMessage(newMessage)
    }

    fun consumeWorkspaceOpenSignal() {
        webController.consumeWorkspaceOpenSignal()
    }

    fun dismissTaskProgress() {
        webController.updateTaskProgress(null)
    }

    fun webGoBack() = webController.goBack()

    fun webGoForward() = webController.goForward()

    fun webReload() = webController.reload()

    fun openSupportedWebsiteFromWorkspace(siteOrUrl: String) {
        viewModelScope.launch {
            val result = actionExecutionManager.browserActions.navigateSupportedSite(siteOrUrl)
            voiceManager.recordExternalActionResult(result)
        }
    }

    fun requestWorkspaceDownload(url: String, suggestedFileName: String) {
        viewModelScope.launch {
            val cleanName = suggestedFileName.trim().ifBlank { "jarvis_download" }
            val request = ActionRequest(
                id = UUID.randomUUID().toString(),
                category = ActionCategory.DOWNLOAD,
                title = "Approve File Download",
                summary = "Download \"$cleanName\" into your device's Downloads/JARVIS folder?",
                target = url,
                parameters = mapOf(
                    "url" to url,
                    "fileName" to cleanName,
                    "fromWorkspace" to "true"
                ),
                requiresConfirmation = true,
                safetyNote = "JARVIS never downloads files or executable packages without your explicit approval."
            )
            val result = actionExecutionManager.executeWithApproval(request, userId)
            voiceManager.recordExternalActionResult(result)
        }
    }

    fun requestFormAssistFromWorkspace(text: String, submit: Boolean) {
        viewModelScope.launch {
            val currentSite = activeSupportedSite.value
            val cleanText = text.trim()
            if (cleanText.isEmpty()) return@launch
            val category = if (submit) ActionCategory.BROWSER_FORM_SUBMIT else ActionCategory.BROWSER_FORM_FILL
            val request = ActionRequest(
                id = UUID.randomUUID().toString(),
                category = category,
                title = if (submit) "Confirm Form Submission" else "Enter Text on Supported Site",
                summary = if (submit) {
                    "Enter \"$cleanText\" into ${currentSite?.displayName ?: "current website"} and submit?"
                } else {
                    "Enter \"$cleanText\" into ${currentSite?.displayName ?: "current website"} without submitting?"
                },
                target = cleanText,
                parameters = mapOf(
                    "siteHint" to (currentSite?.id ?: webCurrentUrl.value),
                    "textValue" to cleanText,
                    "submitForm" to submit.toString()
                ),
                requiresConfirmation = true,
                safetyNote = if (submit) {
                    "Submitting triggers an action on the website. Cancel if you only want to fill the field."
                } else {
                    "JARVIS will enter the text only and leave submission to you."
                }
            )
            val result = actionExecutionManager.executeWithApproval(request, userId)
            voiceManager.recordExternalActionResult(result)
        }
    }

    fun dismissActionResult() {
        voiceManager.dismissActionResult()
    }

    fun dismissError() {
        _cloudError.value = null
        voiceManager.clearError()
    }

    fun dismissStatusBanner() {
        _statusBanner.value = null
    }

    fun updateLanguage(language: LanguagePreference) {
        viewModelScope.launch {
            settingsManager.setPreferredLanguage(language)
            memoryManager.syncSettingsToProfile(userId, settings.value.copy(preferredLanguage = language))
        }
    }

    fun updateVoice(voice: JarvisVoice) {
        viewModelScope.launch {
            settingsManager.setVoice(voice)
            memoryManager.syncSettingsToProfile(userId, settings.value.copy(voice = voice))
        }
    }

    fun updateLiveModel(modelName: String) {
        viewModelScope.launch {
            settingsManager.setLiveModel(modelName)
        }
    }

    fun updateMemoryEnabled(enabled: Boolean) {
        viewModelScope.launch {
            settingsManager.setMemoryEnabled(enabled)
            memoryManager.syncSettingsToProfile(userId, settings.value.copy(memoryEnabled = enabled))
        }
    }

    fun updateAutoReconnect(enabled: Boolean) {
        viewModelScope.launch {
            settingsManager.setAutoReconnect(enabled)
            memoryManager.syncSettingsToProfile(userId, settings.value.copy(autoReconnect = enabled))
        }
    }

    fun updateShowLiveTranscripts(show: Boolean) {
        viewModelScope.launch {
            settingsManager.setShowLiveTranscripts(show)
        }
    }

    fun requestSaveMemoryWithApproval(key: String, content: String, category: MemoryCategory) {
        viewModelScope.launch {
            val request = ActionRequest(
                id = UUID.randomUUID().toString(),
                category = ActionCategory.MEMORY,
                title = "Save Personal Memory",
                summary = "Remember ($key): \"$content\"",
                target = key,
                parameters = mapOf(
                    "memoryKey" to key,
                    "content" to content,
                    "category" to category.name
                ),
                requiresConfirmation = true,
                safetyNote = "Memories are stored privately under your account and used only when Memory is enabled."
            )
            val result = actionExecutionManager.executeWithApproval(request, userId)
            _statusBanner.value = result.message
        }
    }

    fun deleteMemory(memoryId: String) {
        viewModelScope.launch {
            memoryManager.deleteMemory(userId, memoryId)
                .onSuccess { _statusBanner.value = "Memory deleted." }
                .onFailure { _cloudError.value = it.localizedMessage ?: "Failed to delete memory." }
        }
    }

    fun clearAllMemories() {
        viewModelScope.launch {
            memoryManager.clearAllMemories(userId)
                .onSuccess { count -> _statusBanner.value = "Cleared $count saved memories." }
                .onFailure { _cloudError.value = it.localizedMessage ?: "Failed to clear memories." }
        }
    }

    fun clearConversationHistory() {
        viewModelScope.launch {
            memoryManager.clearConversationHistory(userId)
                .onSuccess { count -> _statusBanner.value = "Cleared $count conversation messages." }
                .onFailure { _cloudError.value = it.localizedMessage ?: "Failed to clear conversation history." }
        }
    }

    fun endVoiceSessionCompletely() {
        voiceManager.endVoiceSessionCompletely()
    }

    override fun onCleared() {
        super.onCleared()
        voiceManager.endVoiceSessionCompletely()
    }

    companion object {
        fun factory(
            userId: String,
            userName: String,
            userEmail: String?
        ) = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY])
                val dbId = app.getString(R.string.firestore_database_id)
                val db = FirebaseFirestore.getInstance(dbId)
                val settingsManager = SettingsManager(app)
                val memoryManager = FirestoreMemoryManager(db)
                val permissionManager = PermissionManager()
                val actionManager = ActionExecutionManager(
                    context = app,
                    permissionManager = permissionManager,
                    memoryManager = memoryManager
                )
                val liveService = GeminiLiveService(actionManager)
                val aiManager = AiConversationManager(actionManager)

                JarvisViewModel(
                    userId = userId,
                    userName = userName,
                    userEmail = userEmail,
                    settingsManager = settingsManager,
                    memoryManager = memoryManager,
                    permissionManager = permissionManager,
                    actionExecutionManager = actionManager,
                    geminiLiveService = liveService,
                    aiConversationManager = aiManager
                )
            }
        }
    }
}
