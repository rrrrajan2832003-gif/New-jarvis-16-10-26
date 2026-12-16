package com.example.browser

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Log
import com.example.actions.AuthorizedDownloadManager
import com.example.model.ActionCategory
import com.example.model.ActionResult
import com.example.model.ActionStatus
import com.example.model.TaskProgressInfo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import java.util.UUID

private const val TAG = "AuthorizedDownloader"
private const val MAX_REDIRECTS = 3

class AuthorizedFileDownloader(
    private val context: Context,
    private val webController: WebAutomationController
) : AuthorizedDownloadManager {

    override suspend fun requestAuthorizedDownload(url: String, fileName: String): ActionResult {
        return downloadFile(
            url = url,
            fileName = fileName,
            allowWorkspaceHost = false
        )
    }

    suspend fun downloadFile(
        url: String,
        fileName: String,
        allowWorkspaceHost: Boolean = false
    ): ActionResult = withContext(Dispatchers.IO) {
        val validation = DownloadSafetyValidator.validate(
            rawUrl = url,
            requestedFileName = fileName,
            allowAnyHttpsInWorkspace = allowWorkspaceHost
        )
        if (!validation.isValid) {
            return@withContext ActionResult(
                requestId = "download",
                category = ActionCategory.DOWNLOAD,
                status = ActionStatus.FAILED,
                message = validation.reason
            )
        }

        val taskId = "dl_${UUID.randomUUID().toString().take(8)}"
        val safeName = validation.safeFileName
        webController.updateTaskProgress(
            TaskProgressInfo(
                taskId = taskId,
                title = "Downloading $safeName",
                stepDescription = "Connecting to ${SupportedWebsiteRegistry.extractHost(validation.normalizedUrl) ?: "server"}...",
                progressFraction = null
            )
        )

        var connection: HttpURLConnection? = null
        try {
            connection = openValidatedConnection(validation.normalizedUrl)
            val code = connection.responseCode
            if (code !in 200..299) {
                webController.updateTaskProgress(
                    TaskProgressInfo(
                        taskId = taskId,
                        title = "Download Failed",
                        stepDescription = "Server returned HTTP $code",
                        progressFraction = 1f,
                        isComplete = true,
                        isError = true
                    )
                )
                return@withContext ActionResult(
                    requestId = "download",
                    category = ActionCategory.DOWNLOAD,
                    status = ActionStatus.FAILED,
                    message = "Download failed: server responded with HTTP $code."
                )
            }

            val totalBytes = connection.contentLengthLong
            val mimeType = connection.contentType?.substringBefore(';')?.trim()
                ?.takeIf { it.isNotBlank() } ?: "application/octet-stream"

            val destination = createDestinationOutput(safeName, mimeType)
            var bytesWritten = 0L

            try {
                connection.inputStream.use { input ->
                    destination.outputStream.use { output ->
                        val buffer = ByteArray(8192)
                        var lastProgressUpdateBytes = 0L
                        while (true) {
                            currentCoroutineContext().ensureActive()
                            val read = input.read(buffer)
                            if (read == -1) break
                            output.write(buffer, 0, read)
                            bytesWritten += read
                            if (bytesWritten - lastProgressUpdateBytes >= 32_768L || bytesWritten == totalBytes) {
                                lastProgressUpdateBytes = bytesWritten
                                val fraction = if (totalBytes > 0L) {
                                    (bytesWritten.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
                                } else {
                                    null
                                }
                                val percentText = if (fraction != null) {
                                    "${(fraction * 100).toInt()}% (${formatBytes(bytesWritten)} / ${formatBytes(totalBytes)})"
                                } else {
                                    "${formatBytes(bytesWritten)} downloaded"
                                }
                                webController.updateTaskProgress(
                                    TaskProgressInfo(
                                        taskId = taskId,
                                        title = "Downloading $safeName",
                                        stepDescription = percentText,
                                        progressFraction = fraction
                                    )
                                )
                            }
                        }
                        output.flush()
                    }
                }
                destination.commit()
            } catch (e: Exception) {
                destination.abort()
                throw e
            }

            webController.updateTaskProgress(
                TaskProgressInfo(
                    taskId = taskId,
                    title = "Download Complete",
                    stepDescription = "Saved $safeName (${formatBytes(bytesWritten)}) to ${destination.displayLocation}",
                    progressFraction = 1f,
                    isComplete = true
                )
            )

            ActionResult(
                requestId = "download",
                category = ActionCategory.DOWNLOAD,
                status = ActionStatus.SUCCESSFUL,
                message = "Downloaded \"$safeName\" (${formatBytes(bytesWritten)}) to ${destination.displayLocation}.",
                details = mapOf(
                    "fileName" to safeName,
                    "bytes" to bytesWritten.toString(),
                    "location" to destination.displayLocation
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Authorized download failed for ${validation.normalizedUrl}", e)
            webController.updateTaskProgress(
                TaskProgressInfo(
                    taskId = taskId,
                    title = "Download Failed",
                    stepDescription = e.localizedMessage ?: "Network or storage error",
                    progressFraction = 1f,
                    isComplete = true,
                    isError = true
                )
            )
            ActionResult(
                requestId = "download",
                category = ActionCategory.DOWNLOAD,
                status = ActionStatus.FAILED,
                message = "Download failed: ${e.localizedMessage ?: "Unable to download $safeName"}"
            )
        } finally {
            connection?.disconnect()
        }
    }

    private fun openValidatedConnection(initialUrl: String): HttpURLConnection {
        var currentUrl = initialUrl
        repeat(MAX_REDIRECTS + 1) {
            val normalized = SupportedWebsiteRegistry.normalizeHttpUrl(currentUrl)
                ?: throw IllegalArgumentException("Invalid redirect URL scheme")
            val conn = (URL(normalized).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                connectTimeout = 15_000
                readTimeout = 30_000
                requestMethod = "GET"
                setRequestProperty("User-Agent", "JARVIS-AI-Android/1.0")
            }
            val code = conn.responseCode
            if (code in 300..399) {
                val next = conn.getHeaderField("Location")
                conn.disconnect()
                if (next.isNullOrBlank()) {
                    throw IllegalStateException("Redirect missing Location header")
                }
                currentUrl = URL(URL(normalized), next).toString()
            } else {
                return conn
            }
        }
        throw IllegalStateException("Too many HTTP redirects")
    }

    private data class DestinationHandle(
        val outputStream: OutputStream,
        val displayLocation: String,
        val commit: () -> Unit,
        val abort: () -> Unit
    )

    private fun createDestinationOutput(fileName: String, mimeType: String): DestinationHandle {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val resolver = context.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                put(MediaStore.Downloads.MIME_TYPE, mimeType)
                put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/JARVIS")
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val uri: Uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: throw IllegalStateException("Could not create destination file in Downloads")
            val stream = resolver.openOutputStream(uri)
                ?: run {
                    resolver.delete(uri, null, null)
                    throw IllegalStateException("Could not open download output stream")
                }
            return DestinationHandle(
                outputStream = stream,
                displayLocation = "Downloads/JARVIS/$fileName",
                commit = {
                    val done = ContentValues().apply {
                        put(MediaStore.Downloads.IS_PENDING, 0)
                    }
                    resolver.update(uri, done, null, null)
                },
                abort = {
                    try {
                        resolver.delete(uri, null, null)
                    } catch (_: Exception) {
                    }
                }
            )
        } else {
            val baseDir = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
                ?: File(context.filesDir, "downloads")
            val targetDir = File(baseDir, "JARVIS").apply { mkdirs() }
            val targetFile = File(targetDir, fileName)
            check(targetFile.canonicalPath.startsWith(targetDir.canonicalPath)) {
                "Invalid download path"
            }
            return DestinationHandle(
                outputStream = FileOutputStream(targetFile),
                displayLocation = targetFile.absolutePath,
                commit = {},
                abort = { targetFile.delete() }
            )
        }
    }

    private fun formatBytes(bytes: Long): String {
        if (bytes < 1024) return "$bytes B"
        val kb = bytes / 1024.0
        if (kb < 1024) return String.format(Locale.US, "%.1f KB", kb)
        val mb = kb / 1024.0
        return String.format(Locale.US, "%.2f MB", mb)
    }
}
