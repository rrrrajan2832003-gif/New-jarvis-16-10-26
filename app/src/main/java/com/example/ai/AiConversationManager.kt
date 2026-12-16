package com.example.ai

import android.util.Log
import com.example.actions.ActionExecutionManager
import com.example.model.ActionResult
import com.example.model.ActionStatus
import com.example.model.LanguagePreference
import com.example.model.MessageRole
import com.example.model.UiChatMessage
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.FunctionResponsePart
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

private const val TAG = "AiConversationMgr"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded"
)

class AiConversationManager(
    private val actionExecutionManager: ActionExecutionManager
) {
    private fun createModel(
        modelName: String,
        level: ThinkingLevel,
        systemInstruction: Content
    ): GenerativeModel = Firebase.ai.generativeModel(
        modelName = modelName,
        generationConfig = generationConfig {
            thinkingConfig = thinkingConfig {
                thinkingLevel = level
            }
        },
        tools = JarvisPersona.buildTools(),
        systemInstruction = systemInstruction
    )

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        primary: GenerativeModel,
        fallback: GenerativeModel,
        block: suspend (GenerativeModel) -> T
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primary) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                throw e
            }
            Log.w(TAG, "Primary model hit transient error; falling back", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback) }
    }

    suspend fun sendTextTurn(
        userId: String,
        userName: String,
        prompt: String,
        historyMessages: List<UiChatMessage>,
        languagePreference: LanguagePreference,
        memoryContext: String,
        onStreamingChunk: (String) -> Unit,
        onActionStatusChanged: (ActionStatus) -> Unit,
        onActionResult: (ActionResult) -> Unit
    ): Result<String> {
        return try {
            val systemInstruction = JarvisPersona.buildSystemInstruction(
                userName = userName,
                languagePreference = languagePreference,
                memoryContext = memoryContext
            )
            // Primary: gemini-4-hydrogen with ThinkingLevel.LOW; Fallback: gemini-3.5-flash-lite with ThinkingLevel.MINIMAL
            val primaryModel by lazy {
                createModel("gemini-4-hydrogen", ThinkingLevel.LOW, systemInstruction)
            }
            val fallbackModel by lazy {
                createModel("gemini-3.5-flash-lite", ThinkingLevel.MINIMAL, systemInstruction)
            }

            val chatHistory = historyMessages
                .filter { it.role == MessageRole.USER || it.role == MessageRole.ASSISTANT }
                .takeLast(20)
                .map { msg ->
                    val role = if (msg.role == MessageRole.USER) "user" else "model"
                    content(role) { text(msg.text) }
                }

            val fullReply = runWithFallback(primaryModel, fallbackModel) { model ->
                val chat = model.startChat(history = chatHistory)
                val accumulated = StringBuilder()
                val detectedFunctionCalls = mutableListOf<com.google.firebase.ai.type.FunctionCallPart>()

                chat.sendMessageStream(prompt).collect { chunk ->
                    val delta = chunk.text
                    if (!delta.isNullOrEmpty()) {
                        accumulated.append(delta)
                        onStreamingChunk(accumulated.toString())
                    }
                    if (chunk.functionCalls.isNotEmpty()) {
                        detectedFunctionCalls.addAll(chunk.functionCalls)
                    }
                }

                if (detectedFunctionCalls.isNotEmpty()) {
                    val toolResponses = mutableListOf<FunctionResponsePart>()
                    for (call in detectedFunctionCalls) {
                        val request = JarvisPersona.toActionRequest(call)
                        if (request == null) {
                            toolResponses.add(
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
                            userId = userId,
                            onStatusChanged = onActionStatusChanged
                        )
                        onActionResult(result)
                        val detailsJson = JsonObject(
                            result.details.mapValues { (_, v) -> JsonPrimitive(v) }
                        )
                        toolResponses.add(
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

                    val responseContent = content("function") {
                        toolResponses.forEach { part(it) }
                    }
                    chat.sendMessageStream(responseContent).collect { chunk ->
                        val delta = chunk.text
                        if (!delta.isNullOrEmpty()) {
                            accumulated.append(delta)
                            onStreamingChunk(accumulated.toString())
                        }
                    }
                }

                accumulated.toString().trim()
            }

            if (fullReply.isNotBlank()) {
                Result.success(fullReply)
            } else {
                Result.failure(IllegalStateException("JARVIS received an empty response. Please try again."))
            }
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Text generation timed out after fallback attempt", e)
            Result.failure(IllegalStateException("Response timed out. Please check your connection and try again."))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Gemini text generation failed", e)
            Result.failure(e)
        }
    }
}
