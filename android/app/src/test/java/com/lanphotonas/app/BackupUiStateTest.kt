package com.lanphotonas.app

import com.lanphotonas.app.upload.UploadTaskStatus
import com.lanphotonas.app.upload.UploadTaskUi
import org.junit.Assert.assertEquals
import org.junit.Test

class BackupUiStateTest {
    @Test
    fun groupsPreserveThreeStageContract() {
        val tasks = listOf(
            task("completed", UploadTaskStatus.COMPLETED, 100),
            task("running", UploadTaskStatus.UPLOADING, 30),
            task("failed", UploadTaskStatus.FAILED, 0),
            task("pending", UploadTaskStatus.PENDING, 0),
            task("merging", UploadTaskStatus.MERGING, 100),
        )
        val state = BackupUiState(
            tasks = tasks,
            totalCount = 5,
            completedCount = 1,
            runningCount = 2,
            pendingCount = 1,
            failedCount = 1,
        )

        assertEquals(
            listOf("running", "merging"),
            state.activeTasks.map(UploadTaskUi::fileName),
        )
        assertEquals(
            listOf("failed", "pending"),
            state.waitingTasks.map(UploadTaskUi::fileName),
        )
        assertEquals(
            listOf("completed"),
            state.completedTasks.map(UploadTaskUi::fileName),
        )
        assertEquals(0.2f, state.overallProgress)
    }

    @Test
    fun availablePendingCountProvidesTotalBeforeRoundStarts() {
        val state = BackupUiState(availablePendingCount = 475)
        assertEquals(0, state.completedCount)
        assertEquals(475, state.availablePendingCount)
    }

    private fun task(
        id: String,
        status: UploadTaskStatus,
        percent: Int,
    ) = UploadTaskUi(
        taskId = id,
        fileHash = id.padEnd(64, 'a'),
        fileName = id,
        mediaUri = "content://media/external/images/media/$id",
        mimeType = "image/jpeg",
        takenAtMillis = 1_796_000_000_000,
        totalBytes = 100,
        uploadedBytes = percent.toLong(),
        uploadedChunks = 0,
        totalChunks = 2,
        progressPercent = percent,
        status = status,
        errorMessage = null,
    )
}

