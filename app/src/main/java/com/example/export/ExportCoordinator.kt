package com.example.export

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import com.example.data.local.ExportHistoryEntity
import com.example.data.local.ProjectRepository
import com.example.model.ProjectDocument
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.UUID

sealed class ExportRunState {
    data object Idle : ExportRunState()
    data class Running(
        val projectId: String,
        val projectTitle: String,
        val progressPercent: Int,
        val statusText: String,
    ) : ExportRunState()
    data class Completed(
        val projectId: String,
        val result: CompletedExportResult,
    ) : ExportRunState()
    data class Failed(
        val projectId: String,
        val errorMessage: String,
    ) : ExportRunState()
    data class Cancelled(val projectId: String) : ExportRunState()
}

data class PendingExportRequest(
    val project: ProjectDocument,
    val plan: ExportPlan,
    val outputFileName: String,
    val customDestinationUri: Uri?,
)

class ExportCoordinator(
    private val context: Context,
    private val engine: VideoExportEngine,
    private val projectRepository: ProjectRepository,
) {
    private val _state = MutableStateFlow<ExportRunState>(ExportRunState.Idle)
    val state: StateFlow<ExportRunState> = _state.asStateFlow()

    @Volatile
    var pendingRequest: PendingExportRequest? = null
        private set

    fun startBackgroundExport(
        project: ProjectDocument,
        plan: ExportPlan,
        outputFileName: String,
        customDestinationUri: Uri? = null,
    ) {
        if (_state.value is ExportRunState.Running) return
        pendingRequest = PendingExportRequest(project, plan, outputFileName, customDestinationUri)
        _state.value = ExportRunState.Running(
            projectId = project.id,
            projectTitle = project.title,
            progressPercent = 0,
            statusText = "Starting export service…",
        )
        val intent = Intent(context, ExportForegroundService::class.java).apply {
            action = ExportForegroundService.ACTION_START_EXPORT
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.startForegroundService(intent)
        } else {
            context.startService(intent)
        }
    }

    fun cancelExport() {
        engine.cancelActiveExport()
        val intent = Intent(context, ExportForegroundService::class.java).apply {
            action = ExportForegroundService.ACTION_CANCEL_EXPORT
        }
        context.startService(intent)
    }

    fun resetState() {
        if (_state.value !is ExportRunState.Running) {
            _state.value = ExportRunState.Idle
        }
    }

    internal suspend fun executePendingExport(
        onProgress: (Int, String) -> Unit,
    ): ExportRunState {
        val req = pendingRequest ?: return ExportRunState.Idle
        pendingRequest = null
        val project = req.project
        val plan = req.plan

        val result = engine.exportProject(
            project = project,
            plan = plan,
            outputFileName = req.outputFileName,
            customDestinationUri = req.customDestinationUri,
            onProgress = { pct, msg ->
                _state.value = ExportRunState.Running(project.id, project.title, pct, msg)
                onProgress(pct, msg)
            }
        )

        return if (result.isSuccess) {
            val completed = result.getOrThrow()
            projectRepository.recordExportHistory(
                ExportHistoryEntity(
                    id = UUID.randomUUID().toString(),
                    projectId = project.id,
                    projectTitle = project.title,
                    outputFileName = completed.outputFileName,
                    outputUriString = completed.outputUri.toString(),
                    outputLocationLabel = completed.outputLocationLabel,
                    durationMs = completed.durationMs,
                    width = completed.width,
                    height = completed.height,
                    fileSizeBytes = completed.fileSizeBytes,
                    codecLabel = completed.codecLabel,
                    status = "COMPLETED",
                    createdAtMs = System.currentTimeMillis(),
                )
            )
            ExportRunState.Completed(project.id, completed).also { _state.value = it }
        } else {
            val err = result.exceptionOrNull()
            if (err is ExportCancelledException) {
                projectRepository.recordExportHistory(
                    ExportHistoryEntity(
                        id = UUID.randomUUID().toString(),
                        projectId = project.id,
                        projectTitle = project.title,
                        outputFileName = req.outputFileName,
                        outputUriString = "",
                        outputLocationLabel = "Cancelled",
                        durationMs = project.sourceVideo.durationMs,
                        width = plan.targetWidth,
                        height = plan.targetHeight,
                        fileSizeBytes = 0L,
                        codecLabel = if (plan.videoMimeType.contains("hevc")) "H.265" else "H.264",
                        status = "CANCELLED",
                        createdAtMs = System.currentTimeMillis(),
                    )
                )
                ExportRunState.Cancelled(project.id).also { _state.value = it }
            } else {
                val msg = err?.localizedMessage ?: "Video export failed due to an encoder error."
                projectRepository.recordExportHistory(
                    ExportHistoryEntity(
                        id = UUID.randomUUID().toString(),
                        projectId = project.id,
                        projectTitle = project.title,
                        outputFileName = req.outputFileName,
                        outputUriString = "",
                        outputLocationLabel = "Failed",
                        durationMs = project.sourceVideo.durationMs,
                        width = plan.targetWidth,
                        height = plan.targetHeight,
                        fileSizeBytes = 0L,
                        codecLabel = if (plan.videoMimeType.contains("hevc")) "H.265" else "H.264",
                        status = "FAILED",
                        errorMessage = msg,
                        createdAtMs = System.currentTimeMillis(),
                    )
                )
                ExportRunState.Failed(project.id, msg).also { _state.value = it }
            }
        }
    }
}
