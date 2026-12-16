package com.example.ai

import android.annotation.SuppressLint
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.NoiseSuppressor
import android.util.Log
import com.example.actions.ActionExecutionManager
import com.example.model.ActionResult
import com.example.model.ActionStatus
import com.example.model.AssistantState
import com.example.model.ConnectionStatus
import com.example.model.JarvisSettings
import com.google.firebase.Firebase
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.ActivityDetectionConfig
import com.google.firebase.ai.type.AudioTranscriptionConfig
import com.google.firebase.ai.type.FunctionResponsePart
import com.google.firebase.ai.type.GenerativeBackend
import com.google.firebase.ai.type.InlineData
import com.google.firebase.ai.type.InlineDataPart
import com.google.firebase.ai.type.LiveServerContent
import com.google.firebase.ai.type.LiveServerGoAway
import com.google.firebase.ai.type.LiveServerToolCall
import com.google.firebase.ai.type.LiveSession
import com.google.firebase.ai.type.LiveSessionResumptionUpdate
import com.google.firebase.ai.type.PublicPreviewAPI
import com.google.firebase.ai.type.RealtimeInputConfig
import com.google.firebase.ai.type.ResponseModality
import com.google.firebase.ai.type.SessionResumptionConfig
import com.google.firebase.ai.type.SpeechConfig
import com.google.firebase.ai.type.Voice
import com.google.firebase.ai.type.liveGenerationConfig
import com.google.firebase.ai.type.realtimeInputConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.min
import kotlin.math.sqrt

private const val TAG = "GeminiLiveService"
private const val INPUT_SAMPLE_RATE = 16000
private const val OUTPUT_SAMPLE_RATE = 24000

interface LiveSessionListener {
    fun onPartialUserTranscript(text: String)
    fun onPartialAssistantTranscript(text: String)
    fun onTurnCompleted(userText: String, assistantText: String)
    fun onActionResult(result: ActionResult)
    fun onSessionError(message: String)
}

@OptIn(PublicPreviewAPI::class)
class GeminiLiveService(
    private val actionExecutionManager: ActionExecutionManager
) {
    private val _connectionStatus = MutableStateFlow(ConnectionStatus.DISCONNECTED)
    val connectionStatus: StateFlow<ConnectionStatus> = _connectionStatus.asStateFlow()

    private val _assistantState = MutableStateFlow(AssistantState.IDLE)
    val assistantState: StateFlow<AssistantState> = _assistantState.asStateFlow()

    private val _audioLevel = MutableStateFlow(0f)
    val audioLevel: StateFlow<Float> = _audioLevel.asStateFlow()

    private var activeSession: LiveSession? = null
    private var sessionJob: Job? = null
    private var audioRecordJob: Job? = null
    private var audioPlayJob: Job? = null

    private var audioRecord: AudioRecord? = null
    private var audioTrack: AudioTrack? = null
    private var echoCanceler: AcousticEchoCanceler? = null
    private var noiseSuppressor: NoiseSuppressor? = null

    private val playbackQueue = Channel<ByteArray>(Channel.UNLIMITED)
    private val isOutputMuted = AtomicBoolean(false)
    private val isSessionWanted = AtomicBoolean(false)

    private var resumptionHandle: String? = null
    private var currentUserId: String = ""
    private var listener: LiveSessionListener? = null

    private val userTranscriptBuffer = StringBuilder()
    private val assistantTranscriptBuffer = StringBuilder()

    fun setListener(sessionListener: LiveSessionListener?) {
        listener = sessionListener
    }

    fun isSessionActive(): Boolean = isSessionWanted.get() && activeSession != null

    fun startSession(
        scope: CoroutineScope,
        userId: String,
        userName: String,
        settings: JarvisSettings,
        memoryContext: String
    ) {
        if (isSessionWanted.get()) return
        isSessionWanted.set(true)
        currentUserId = userId
        resumptionHandle = null

        sessionJob?.cancel()
        sessionJob = scope.launch {
            var retryCount = 0
            while (isActive && isSessionWanted.get()) {
                try {
                    _connectionStatus.value = if (retryCount == 0) {
                        ConnectionStatus.CONNECTING
                    } else {
                        ConnectionStatus.RECONNECTING
                    }
                    _assistantState.value = AssistantState.PROCESSING

                    val systemInstruction = JarvisPersona.buildSystemInstruction(
                        userName = userName,
                        languagePreference = settings.preferredLanguage,
                        memoryContext = memoryContext
                    )

                    val liveModel = Firebase.ai(backend = GenerativeBackend.googleAI()).liveModel(
                        modelName = settings.liveModelName,
                        generationConfig = liveGenerationConfig {
                            responseModality = ResponseModality.AUDIO
                            speechConfig = SpeechConfig(voice = Voice(settings.voice.apiName))
                            inputAudioTranscription = AudioTranscriptionConfig()
                            outputAudioTranscription = AudioTranscriptionConfig()
                            realtimeInputConfig = realtimeInputConfig {
                                activityHandling = RealtimeInputConfig.ActivityHandling.INTERRUPT
                            }
                        },
                        tools = JarvisPersona.buildTools(),
                        systemInstruction = systemInstruction
                    )

                    val currentHandle = resumptionHandle
                    val session = if (currentHandle != null) {
                        liveModel.connect(SessionResumptionConfig(currentHandle))
                    } else {
                        liveModel.connect(SessionResumptionConfig())
                    }
                    activeSession = session
                    retryCount = 0

                    _connectionStatus.value = ConnectionStatus.CONNECTED
                    _assistantState.value = AssistantState.LISTENING
                    isOutputMuted.set(false)

                    startAudioPlayback(this)
                    val micStarted = startAudioCapture(this, session)
                    if (!micStarted) {
                        throw IllegalStateException("Microphone hardware could not be initialized on this device.")
                    }

                    collectSessionResponses(this, session, settings)

                    // If receive() ended cleanly while session still wanted and autoReconnect enabled
                    if (!isSessionWanted.get() || !settings.autoReconnect) {
                        break
                    }
                    retryCount++
                    cleanupSessionMediaOnly()
                    delay(1000L * min(retryCount, 5))
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.e(TAG, "Live session error", e)
                    cleanupSessionMediaOnly()
                    val msg = e.localizedMessage ?: "Unable to connect to JARVIS Live voice service."
                    if (!isSessionWanted.get()) break

                    val isNonTransient = msg.contains("403") ||
                        msg.contains("App Check", ignoreCase = true) ||
                        msg.contains("Microphone", ignoreCase = true) ||
                        msg.contains("permission", ignoreCase = true)

                    if (!settings.autoReconnect || isNonTransient || retryCount >= 3) {
                        _connectionStatus.value = ConnectionStatus.ERROR
                        _assistantState.value = AssistantState.ERROR
                        _audioLevel.value = 0f
                        isSessionWanted.set(false)
                        listener?.onSessionError(msg)
                        break
                    }
                    retryCount++
                    _connectionStatus.value = ConnectionStatus.RECONNECTING
                    delay(1200L * retryCount)
                }
            }
        }
    }

    suspend fun sendTextDuringSession(text: String): Boolean {
        val session = activeSession ?: return false
        return try {
            _assistantState.value = AssistantState.PROCESSING
            userTranscriptBuffer.clear()
            userTranscriptBuffer.append(text)
            session.send(text, turnComplete = true)
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Failed to send text inside Live session", e)
            false
        }
    }

    fun interruptAssistantOutput() {
        isOutputMuted.set(true)
        drainPlaybackQueue()
        try {
            audioTrack?.let { track ->
                if (track.state == AudioTrack.STATE_INITIALIZED) {
                    track.pause()
                    track.flush()
                    track.play()
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "AudioTrack flush error during interrupt", e)
        }
        finalizeCurrentTurnIfAny()
        if (isSessionWanted.get()) {
            _assistantState.value = AssistantState.LISTENING
        }
        _audioLevel.value = 0f
    }

    suspend fun stopSession() {
        isSessionWanted.set(false)
        finalizeCurrentTurnIfAny()
        sessionJob?.cancel()
        sessionJob = null
        cleanupSessionMediaOnly()
        try {
            activeSession?.close()
        } catch (e: Exception) {
            Log.w(TAG, "Error closing LiveSession", e)
        }
        activeSession = null
        _connectionStatus.value = ConnectionStatus.DISCONNECTED
        _assistantState.value = AssistantState.IDLE
        _audioLevel.value = 0f
    }

    @SuppressLint("MissingPermission")
    private fun startAudioCapture(scope: CoroutineScope, session: LiveSession): Boolean {
        val minBuf = AudioRecord.getMinBufferSize(
            INPUT_SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        )
        if (minBuf == AudioRecord.ERROR || minBuf == AudioRecord.ERROR_BAD_VALUE) {
            return false
        }
        val bufferSize = (minBuf * 2).coerceAtLeast(3200)
        val recorder = try {
            AudioRecord(
                MediaRecorder.AudioSource.VOICE_COMMUNICATION,
                INPUT_SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                bufferSize
            )
        } catch (e: Exception) {
            Log.e(TAG, "AudioRecord creation failed", e)
            return false
        }

        if (recorder.state != AudioRecord.STATE_INITIALIZED) {
            recorder.release()
            return false
        }

        audioRecord = recorder
        try {
            if (AcousticEchoCanceler.isAvailable()) {
                echoCanceler = AcousticEchoCanceler.create(recorder.audioSessionId)?.apply {
                    enabled = true
                }
            }
            if (NoiseSuppressor.isAvailable()) {
                noiseSuppressor = NoiseSuppressor.create(recorder.audioSessionId)?.apply {
                    enabled = true
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Optional audio effects unavailable", e)
        }

        recorder.startRecording()
        audioRecordJob?.cancel()
        audioRecordJob = scope.launch(Dispatchers.IO) {
            val chunkBuffer = ByteArray(3200) // ~100ms of 16kHz 16-bit mono PCM
            while (isActive && isSessionWanted.get()) {
                val bytesRead = recorder.read(chunkBuffer, 0, chunkBuffer.size)
                if (bytesRead > 0) {
                    val payload = chunkBuffer.copyOf(bytesRead)
                    val micLevel = computePcmRms(payload, bytesRead)
                    if (_assistantState.value == AssistantState.LISTENING) {
                        _audioLevel.value = micLevel
                    }
                    try {
                        session.sendAudioRealtime(
                            InlineData(payload, "audio/pcm;rate=16000")
                        )
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Log.w(TAG, "sendAudioRealtime failed", e)
                        break
                    }
                } else if (bytesRead < 0) {
                    Log.w(TAG, "AudioRecord read error code: $bytesRead")
                    delay(50)
                }
            }
        }
        return true
    }

    private fun startAudioPlayback(scope: CoroutineScope) {
        val minBuf = AudioTrack.getMinBufferSize(
            OUTPUT_SAMPLE_RATE,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(4800)

        val track = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ASSISTANT)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(OUTPUT_SAMPLE_RATE)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build()
            )
            .setBufferSizeInBytes(minBuf * 2)
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()

        audioTrack = track
        track.play()

        audioPlayJob?.cancel()
        audioPlayJob = scope.launch(Dispatchers.IO) {
            for (pcmChunk in playbackQueue) {
                if (!isActive || !isSessionWanted.get()) break
                if (isOutputMuted.get()) continue
                _audioLevel.value = computePcmRms(pcmChunk, pcmChunk.size)
                track.write(pcmChunk, 0, pcmChunk.size)
            }
        }
    }

    private suspend fun collectSessionResponses(
        scope: CoroutineScope,
        session: LiveSession,
        settings: JarvisSettings
    ) {
        session.receive().collect { message ->
            when (message) {
                is LiveServerContent -> {
                    if (message.interrupted) {
                        Log.d(TAG, "Model turn interrupted by user speech.")
                        interruptAssistantOutput()
                    } else {
                        val inText = message.inputTranscription?.text
                        if (!inText.isNullOrEmpty()) {
                            userTranscriptBuffer.append(inText)
                            if (settings.showLiveTranscripts) {
                                listener?.onPartialUserTranscript(userTranscriptBuffer.toString())
                            }
                            // Unmute output for next assistant turn when user speaks
                            isOutputMuted.set(false)
                        }

                        val outText = message.outputTranscription?.text
                        if (!outText.isNullOrEmpty()) {
                            isOutputMuted.set(false)
                            assistantTranscriptBuffer.append(outText)
                            if (settings.showLiveTranscripts) {
                                listener?.onPartialAssistantTranscript(assistantTranscriptBuffer.toString())
                            }
                        }

                        val parts = message.content?.parts.orEmpty()
                        for (part in parts) {
                            if (part is InlineDataPart &&
                                part.mimeType.startsWith("audio/pcm", ignoreCase = true)
                            ) {
                                if (!isOutputMuted.get()) {
                                    _assistantState.value = AssistantState.SPEAKING
                                    playbackQueue.trySend(part.inlineData)
                                }
                            }
                        }

                        if (message.turnComplete) {
                            finalizeCurrentTurnIfAny()
                            if (isSessionWanted.get()) {
                                _assistantState.value = AssistantState.LISTENING
                            }
                        }
                    }
                }

                is LiveServerToolCall -> {
                    val calls = message.functionCalls
                    if (calls.isNotEmpty()) {
                        scope.launch {
                            val responses = mutableListOf<FunctionResponsePart>()
                            for (call in calls) {
                                val request = JarvisPersona.toActionRequest(call)
                                if (request == null) {
                                    responses.add(
                                        FunctionResponsePart(
                                            name = call.name,
                                            response = JsonObject(
                                                mapOf(
                                                    "status" to JsonPrimitive("FAILED"),
                                                    "message" to JsonPrimitive("Unsupported tool ${call.name}")
                                                )
                                            ),
                                            id = call.id
                                        )
                                    )
                                    continue
                                }

                                val result = actionExecutionManager.executeWithApproval(
                                    request = request,
                                    userId = currentUserId,
                                    onStatusChanged = { status ->
                                        _assistantState.value = when (status) {
                                            ActionStatus.AWAITING_USER_APPROVAL -> AssistantState.WAITING_PERMISSION
                                            ActionStatus.EXECUTING -> AssistantState.EXECUTING_TASK
                                            ActionStatus.SUCCESSFUL -> AssistantState.TASK_COMPLETED
                                            ActionStatus.FAILED -> AssistantState.ERROR
                                            ActionStatus.CANCELLED -> AssistantState.LISTENING
                                            ActionStatus.PENDING -> AssistantState.PROCESSING
                                        }
                                    }
                                )

                                listener?.onActionResult(result)

                                val detailsJson = JsonObject(
                                    result.details.mapValues { (_, v) -> JsonPrimitive(v) }
                                )
                                responses.add(
                                    FunctionResponsePart(
                                        name = call.name,
                                        response = JsonObject(
                                            mapOf(
                                                "status" to JsonPrimitive(result.status.name),
                                                "message" to JsonPrimitive(result.message),
                                                "details" to detailsJson
                                            )
                                        ),
                                        id = call.id
                                    )
                                )
                            }
                            try {
                                session.sendFunctionResponse(responses)
                            } catch (e: Exception) {
                                Log.e(TAG, "Failed to send function response", e)
                            }
                            if (isSessionWanted.get()) {
                                _assistantState.value = AssistantState.LISTENING
                            }
                        }
                    }
                }

                is LiveSessionResumptionUpdate -> {
                    if (message.resumable == true && !message.newHandle.isNullOrBlank()) {
                        resumptionHandle = message.newHandle
                        Log.d(TAG, "Updated Live session resumption handle.")
                    }
                }

                is LiveServerGoAway -> {
                    Log.w(TAG, "Received LiveServerGoAway (${message.timeLeft}); will resume cleanly.")
                    val currentHandle = resumptionHandle
                    if (settings.autoReconnect && currentHandle != null) {
                        try {
                            _connectionStatus.value = ConnectionStatus.RECONNECTING
                            session.resumeSession(SessionResumptionConfig(currentHandle))
                            _connectionStatus.value = ConnectionStatus.CONNECTED
                        } catch (e: Exception) {
                            Log.w(TAG, "Inline resumeSession failed, loop will reconnect", e)
                        }
                    }
                }
            }
        }
    }

    private fun finalizeCurrentTurnIfAny() {
        val userText = userTranscriptBuffer.toString().trim()
        val assistantText = assistantTranscriptBuffer.toString().trim()
        userTranscriptBuffer.clear()
        assistantTranscriptBuffer.clear()
        if (userText.isNotEmpty() || assistantText.isNotEmpty()) {
            listener?.onTurnCompleted(userText, assistantText)
        }
    }

    private fun drainPlaybackQueue() {
        while (playbackQueue.tryReceive().isSuccess) {
            // Drain queued chunks
        }
    }

    private suspend fun cleanupSessionMediaOnly() = withContext(Dispatchers.IO) {
        audioRecordJob?.cancel()
        audioRecordJob = null
        audioPlayJob?.cancel()
        audioPlayJob = null
        drainPlaybackQueue()

        try {
            echoCanceler?.release()
        } catch (_: Exception) {
        }
        echoCanceler = null

        try {
            noiseSuppressor?.release()
        } catch (_: Exception) {
        }
        noiseSuppressor = null

        try {
            audioRecord?.apply {
                if (recordingState == AudioRecord.RECORDSTATE_RECORDING) stop()
                release()
            }
        } catch (_: Exception) {
        }
        audioRecord = null

        try {
            audioTrack?.apply {
                if (playState == AudioTrack.PLAYSTATE_PLAYING) {
                    pause()
                    flush()
                }
                release()
            }
        } catch (_: Exception) {
        }
        audioTrack = null
    }

    private fun computePcmRms(pcmBytes: ByteArray, length: Int): Float {
        if (length < 2) return 0f
        var sumSq = 0.0
        var count = 0
        var i = 0
        while (i + 1 < length) {
            val sample = ((pcmBytes[i + 1].toInt() shl 8) or (pcmBytes[i].toInt() and 0xFF)).toShort()
            val normalized = sample / 32768.0
            sumSq += normalized * normalized
            count++
            i += 2
        }
        if (count == 0) return 0f
        val rms = sqrt(sumSq / count).toFloat()
        return (rms * 4.2f).coerceIn(0f, 1f)
    }
}
