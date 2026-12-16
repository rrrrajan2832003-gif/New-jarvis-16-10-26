package com.example.browser

import android.util.Log
import com.example.BuildConfig
import com.example.actions.AiVideoServiceActions
import com.example.model.ActionCategory
import com.example.model.ActionResult
import com.example.model.ActionStatus
import com.example.model.TaskProgressInfo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID

private const val TAG = "OfficialAiVideoClient"

class OfficialAiVideoClient(
    private val webController: WebAutomationController
) : AiVideoServiceActions {

    override suspend fun interactWithVideoService(
        serviceName: String,
        prompt: String,
        aspectRatio: String,
        preferApi: Boolean
    ): ActionResult {
        val service = SupportedAiVideoService.resolve(serviceName)
            ?: return ActionResult(
                requestId = "ai_video",
                category = ActionCategory.AI_VIDEO,
                status = ActionStatus.FAILED,
                message = "\"$serviceName\" is not an integrated AI video service. Supported services: ${SupportedAiVideoService.supportedNamesSummary()}."
            )

        if (service == SupportedAiVideoService.GOOGLE_VEO_API || (preferApi && service.supportsDirectApi)) {
            return callOfficialVeoApi(prompt = prompt, aspectRatio = aspectRatio)
        }

        val taskId = "video_web_${UUID.randomUUID().toString().take(8)}"
        webController.updateTaskProgress(
            TaskProgressInfo(
                taskId = taskId,
                title = service.displayName,
                stepDescription = "Opening authorized interface (${service.officialUrl})...",
                progressFraction = 0.25f
            )
        )

        val navResult = webController.navigateSupportedSite(service.officialUrl)
        if (navResult.status != ActionStatus.SUCCESSFUL) {
            return navResult.copy(category = ActionCategory.AI_VIDEO)
        }

        val cleanPrompt = prompt.trim()
        if (cleanPrompt.isNotEmpty()) {
            val fillResult = webController.enterTextIntoSupportedForm(
                textValue = cleanPrompt,
                siteHint = service.id,
                submitAfterFill = false
            )
            return if (fillResult.status == ActionStatus.SUCCESSFUL) {
                webController.updateTaskProgress(
                    TaskProgressInfo(
                        taskId = taskId,
                        title = service.displayName,
                        stepDescription = "Authorized interface open and prompt staged (not submitted).",
                        progressFraction = 1f,
                        isComplete = true
                    )
                )
                ActionResult(
                    requestId = "ai_video",
                    category = ActionCategory.AI_VIDEO,
                    status = ActionStatus.SUCCESSFUL,
                    message = "Opened ${service.displayName} in JARVIS Web Workspace and staged your prompt: \"$cleanPrompt\". Review settings and tap Generate inside the service.",
                    details = mapOf(
                        "service" to service.displayName,
                        "url" to service.officialUrl,
                        "prompt" to cleanPrompt
                    )
                )
            } else {
                // Honest reporting: page opened, but prompt input wasn't visible yet (e.g. user needs to sign in first)
                webController.updateTaskProgress(
                    TaskProgressInfo(
                        taskId = taskId,
                        title = service.displayName,
                        stepDescription = "Opened ${service.displayName}. Sign in if required, then enter your prompt.",
                        progressFraction = 1f,
                        isComplete = true
                    )
                )
                ActionResult(
                    requestId = "ai_video",
                    category = ActionCategory.AI_VIDEO,
                    status = ActionStatus.SUCCESSFUL,
                    message = "Opened ${service.displayName} (${service.officialUrl}) in JARVIS Web Workspace. Please sign in to your account if prompted; your prompt \"$cleanPrompt\" is ready to enter once the workspace loads.",
                    details = mapOf(
                        "service" to service.displayName,
                        "url" to service.officialUrl,
                        "promptPendingSignIn" to cleanPrompt
                    )
                )
            }
        }

        webController.updateTaskProgress(
            TaskProgressInfo(
                taskId = taskId,
                title = service.displayName,
                stepDescription = "Authorized web interface ready.",
                progressFraction = 1f,
                isComplete = true
            )
        )
        return ActionResult(
            requestId = "ai_video",
            category = ActionCategory.AI_VIDEO,
            status = ActionStatus.SUCCESSFUL,
            message = "Opened ${service.displayName} (${service.officialUrl}) in JARVIS Web Workspace.",
            details = mapOf("service" to service.displayName, "url" to service.officialUrl)
        )
    }

    private suspend fun callOfficialVeoApi(
        prompt: String,
        aspectRatio: String
    ): ActionResult = withContext(Dispatchers.IO) {
        val cleanPrompt = prompt.trim()
        if (cleanPrompt.isEmpty()) {
            return@withContext ActionResult(
                requestId = "ai_video_api",
                category = ActionCategory.AI_VIDEO,
                status = ActionStatus.FAILED,
                message = "A video prompt is required to call the Google Veo Official API."
            )
        }

        val apiKey = BuildConfig.AI_VIDEO_API_KEY.trim()
        if (apiKey.isEmpty() || apiKey == "MY_AI_VIDEO_API_KEY") {
            return@withContext ActionResult(
                requestId = "ai_video_api",
                category = ActionCategory.AI_VIDEO,
                status = ActionStatus.FAILED,
                message = "Direct Google Veo API key (AI_VIDEO_API_KEY) is not configured in AI Studio Secrets. You can still use authorized web interfaces like Google Flow, Google AI Studio, Runway, or Luma Dream Machine in JARVIS Web Workspace."
            )
        }

        val taskId = "veo_api_${UUID.randomUUID().toString().take(8)}"
        webController.updateTaskProgress(
            TaskProgressInfo(
                taskId = taskId,
                title = "Google Veo API",
                stepDescription = "Submitting video generation job...",
                progressFraction = 0.15f
            )
        )

        try {
            val payload = JSONObject().apply {
                put(
                    "instances",
                    JSONArray().put(JSONObject().put("prompt", cleanPrompt))
                )
                put(
                    "parameters",
                    JSONObject().put("aspectRatio", aspectRatio.ifBlank { "16:9" })
                )
            }

            val endpoint = "https://generativelanguage.googleapis.com/v1beta/models/veo-2.0-generate-001:predictLongRunning"
            val postConn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 15_000
                readTimeout = 30_000
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
                setRequestProperty("x-goog-api-key", apiKey)
            }
            OutputStreamWriter(postConn.outputStream, Charsets.UTF_8).use { writer ->
                writer.write(payload.toString())
            }

            val status = postConn.responseCode
            val body = (if (status in 200..299) postConn.inputStream else postConn.errorStream)
                ?.bufferedReader()?.use { it.readText() }.orEmpty()
            postConn.disconnect()

            if (status !in 200..299) {
                val errMsg = extractApiError(body).ifBlank { "Veo API returned HTTP $status" }
                webController.updateTaskProgress(
                    TaskProgressInfo(
                        taskId = taskId,
                        title = "Google Veo API",
                        stepDescription = errMsg,
                        progressFraction = 1f,
                        isComplete = true,
                        isError = true
                    )
                )
                return@withContext ActionResult(
                    requestId = "ai_video_api",
                    category = ActionCategory.AI_VIDEO,
                    status = ActionStatus.FAILED,
                    message = "Google Veo API request failed: $errMsg"
                )
            }

            val opJson = JSONObject(body)
            val operationName = opJson.optString("name")
            if (operationName.isBlank()) {
                return@withContext ActionResult(
                    requestId = "ai_video_api",
                    category = ActionCategory.AI_VIDEO,
                    status = ActionStatus.FAILED,
                    message = "Google Veo API did not return a long-running operation ID."
                )
            }

            // Poll operation up to ~90 seconds
            var attempt = 0
            while (attempt < 18) {
                attempt++
                val progress = (0.2f + attempt * 0.04f).coerceAtMost(0.92f)
                webController.updateTaskProgress(
                    TaskProgressInfo(
                        taskId = taskId,
                        title = "Google Veo API",
                        stepDescription = "Generating video (check $attempt/18)...",
                        progressFraction = progress
                    )
                )
                delay(5_000L)

                val pollUrl = "https://generativelanguage.googleapis.com/v1beta/$operationName"
                val pollConn = (URL(pollUrl).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 15_000
                    readTimeout = 20_000
                    setRequestProperty("x-goog-api-key", apiKey)
                }
                val pollCode = pollConn.responseCode
                val pollBody = (if (pollCode in 200..299) pollConn.inputStream else pollConn.errorStream)
                    ?.bufferedReader()?.use { it.readText() }.orEmpty()
                pollConn.disconnect()

                if (pollCode !in 200..299) {
                    val err = extractApiError(pollBody).ifBlank { "HTTP $pollCode" }
                    webController.updateTaskProgress(
                        TaskProgressInfo(
                            taskId = taskId,
                            title = "Google Veo API",
                            stepDescription = err,
                            progressFraction = 1f,
                            isComplete = true,
                            isError = true
                        )
                    )
                    return@withContext ActionResult(
                        requestId = "ai_video_api",
                        category = ActionCategory.AI_VIDEO,
                        status = ActionStatus.FAILED,
                        message = "Failed while polling Veo operation: $err"
                    )
                }

                val pollJson = JSONObject(pollBody)
                if (pollJson.optBoolean("done", false)) {
                    if (pollJson.has("error")) {
                        val opErr = pollJson.getJSONObject("error").optString("message", "Unknown API error")
                        webController.updateTaskProgress(
                            TaskProgressInfo(
                                taskId = taskId,
                                title = "Google Veo API",
                                stepDescription = opErr,
                                progressFraction = 1f,
                                isComplete = true,
                                isError = true
                            )
                        )
                        return@withContext ActionResult(
                            requestId = "ai_video_api",
                            category = ActionCategory.AI_VIDEO,
                            status = ActionStatus.FAILED,
                            message = "Google Veo API error: $opErr"
                        )
                    }

                    val videoUri = extractGeneratedVideoUri(pollJson)
                    webController.updateTaskProgress(
                        TaskProgressInfo(
                            taskId = taskId,
                            title = "Google Veo API",
                            stepDescription = if (videoUri != null) "Video ready!" else "Operation completed.",
                            progressFraction = 1f,
                            isComplete = true
                        )
                    )
                    return@withContext ActionResult(
                        requestId = "ai_video_api",
                        category = ActionCategory.AI_VIDEO,
                        status = ActionStatus.SUCCESSFUL,
                        message = if (videoUri != null) {
                            "Google Veo generated your video. URI: $videoUri"
                        } else {
                            "Google Veo operation $operationName completed."
                        },
                        details = buildMap {
                            put("operationName", operationName)
                            if (videoUri != null) put("videoUri", videoUri)
                        }
                    )
                }
            }

            webController.updateTaskProgress(
                TaskProgressInfo(
                    taskId = taskId,
                    title = "Google Veo API",
                    stepDescription = "Still processing on server (operation: $operationName).",
                    progressFraction = 0.95f,
                    isComplete = true
                )
            )
            ActionResult(
                requestId = "ai_video_api",
                category = ActionCategory.AI_VIDEO,
                status = ActionStatus.SUCCESSFUL,
                message = "Veo video generation is still in progress on Google servers (operation ID: $operationName).",
                details = mapOf("operationName" to operationName)
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Veo API call failed", e)
            webController.updateTaskProgress(
                TaskProgressInfo(
                    taskId = taskId,
                    title = "Google Veo API",
                    stepDescription = e.localizedMessage ?: "API request error",
                    progressFraction = 1f,
                    isComplete = true,
                    isError = true
                )
            )
            ActionResult(
                requestId = "ai_video_api",
                category = ActionCategory.AI_VIDEO,
                status = ActionStatus.FAILED,
                message = "Google Veo API error: ${e.localizedMessage ?: "Connection failed"}"
            )
        }
    }

    private fun extractApiError(body: String): String {
        return try {
            val obj = JSONObject(body)
            obj.optJSONObject("error")?.optString("message").orEmpty()
        } catch (_: Exception) {
            ""
        }
    }

    private fun extractGeneratedVideoUri(pollJson: JSONObject): String? {
        return try {
            val response = pollJson.optJSONObject("response") ?: return null
            val generateResp = response.optJSONObject("generateVideoResponse")
            val samples = generateResp?.optJSONArray("generatedSamples")
                ?: response.optJSONArray("predictions")
                ?: return null
            if (samples.length() == 0) return null
            val first = samples.optJSONObject(0) ?: return null
            first.optJSONObject("video")?.optString("uri")?.takeIf { it.isNotBlank() }
                ?: first.optString("uri").takeIf { it.isNotBlank() }
        } catch (_: Exception) {
            null
        }
    }
}
