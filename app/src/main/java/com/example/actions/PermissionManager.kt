package com.example.actions

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import com.example.model.ActionRequest
import com.example.model.ActionStatus
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

data class PendingApprovalUi(
    val request: ActionRequest,
    val status: ActionStatus = ActionStatus.AWAITING_USER_APPROVAL
)

data class ApprovalDecision(
    val approved: Boolean,
    val request: ActionRequest
)

class PermissionManager {
    private val approvalMutex = Mutex()
    private var activeDeferred: CompletableDeferred<ApprovalDecision>? = null
    private var activeRequest: ActionRequest? = null

    private val _pendingApproval = MutableStateFlow<PendingApprovalUi?>(null)
    val pendingApproval: StateFlow<PendingApprovalUi?> = _pendingApproval.asStateFlow()

    fun hasMicrophonePermission(context: Context): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun microphonePermissionExplanation(): String {
        return "JARVIS needs microphone access only while you have an active voice session so you can speak naturally in English or Hindi. Audio is never recorded in the background."
    }

    suspend fun requestUserApproval(request: ActionRequest): ApprovalDecision {
        return approvalMutex.withLock {
            val deferred = CompletableDeferred<ApprovalDecision>()
            activeDeferred = deferred
            activeRequest = request
            _pendingApproval.value = PendingApprovalUi(
                request = request,
                status = ActionStatus.AWAITING_USER_APPROVAL
            )
            try {
                deferred.await()
            } finally {
                if (activeDeferred === deferred) {
                    activeDeferred = null
                    activeRequest = null
                }
                _pendingApproval.value = null
            }
        }
    }

    fun updatePendingRequest(transform: (ActionRequest) -> ActionRequest) {
        val current = activeRequest ?: return
        val updated = transform(current)
        activeRequest = updated
        _pendingApproval.value = PendingApprovalUi(
            request = updated,
            status = ActionStatus.AWAITING_USER_APPROVAL
        )
    }

    fun resolveApproval(approved: Boolean) {
        val finalRequest = activeRequest ?: _pendingApproval.value?.request
        if (finalRequest != null) {
            activeDeferred?.complete(ApprovalDecision(approved = approved, request = finalRequest))
        }
    }

    fun cancelPendingApproval() {
        val finalRequest = activeRequest ?: _pendingApproval.value?.request
        if (finalRequest != null) {
            activeDeferred?.complete(ApprovalDecision(approved = false, request = finalRequest))
        }
    }
}
