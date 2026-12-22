package com.jarvis.app.core.model

import android.content.Context
import androidx.lifecycle.Observer
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import java.io.File

data class DownloadState(
    val progress: Int,
    val downloadedBytes: Long,
    val totalBytes: Long,
    val status: Status
) {
    enum class Status { PENDING, DOWNLOADING, SUCCESS, FAILED }
}

interface ModelDownloadCallback {
    fun onProgress(state: DownloadState)
    fun onComplete(file: File?)
}

/**
 * Downloads are managed by WorkManager, not by an Activity-owned thread.
 * They continue if JARVIS is closed, survive process death, and resume partial files.
 */
class ModelDownloader(private val context: Context) {

    companion object {
        const val MODEL_FILENAME = "mobile-actions_q8_ekv1024.litertlm"
        const val DEFAULT_URL = "https://huggingface.co/JackJ1/functiongemma-270m-it-mobile-actions-litertlm/resolve/main/mobile-actions_q8_ekv1024.litertlm?download=true"
        const val CHAT_MODEL_FILENAME = "gemma-4-E2B-it-gpu.litertlm"
        const val CHAT_MODEL_URL = "https://huggingface.co/litert-community/gemma-4-E2B-it-litert-lm/resolve/main/gemma-4-E2B-it-gpu.litertlm?download=true"
    }

    val modelFile: File
        get() = File(context.filesDir, MODEL_FILENAME)

    val isDownloaded: Boolean
        get() = modelFile.isFile && modelFile.length() >= 1L * 1024L * 1024L

    fun getModelPath(): String? = if (isDownloaded) modelFile.absolutePath else null

    fun download(url: String = DEFAULT_URL, callback: ModelDownloadCallback) =
        downloadTo(url, MODEL_FILENAME, callback)

    private fun minimumBytes(fileName: String): Long =
        if (fileName == CHAT_MODEL_FILENAME) 100L * 1024L * 1024L else 1L * 1024L * 1024L

    fun downloadTo(url: String, fileName: String, callback: ModelDownloadCallback) {
        val target = File(context.filesDir, fileName)
        if (target.exists() && target.length() >= minimumBytes(fileName)) {
            callback.onProgress(DownloadState(100, target.length(), target.length(), DownloadState.Status.SUCCESS))
            callback.onComplete(target)
            return
        }
        // A short/corrupt leftover must never be treated as an installed model.
        if (target.exists()) target.delete()

        val uniqueName = "jarvis-model-$fileName"
        val request = OneTimeWorkRequestBuilder<ModelDownloadWorker>()
            .setInputData(
                Data.Builder()
                    .putString(ModelDownloadWorker.KEY_URL, url)
                    .putString(ModelDownloadWorker.KEY_FILE_NAME, fileName)
                    .build()
            )
            .build()

        val workManager = WorkManager.getInstance(context.applicationContext)
        workManager.enqueueUniqueWork(uniqueName, ExistingWorkPolicy.KEEP, request)

        val liveData = workManager.getWorkInfosForUniqueWorkLiveData(uniqueName)
        lateinit var observer: Observer<List<WorkInfo>>
        var delivered = false
        observer = Observer { infos ->
            val info = infos.lastOrNull() ?: return@Observer
            val progress = info.progress.getInt(ModelDownloadWorker.KEY_PROGRESS, 0)
            val downloaded = info.progress.getLong(ModelDownloadWorker.KEY_DOWNLOADED, 0L)
            val total = info.progress.getLong(ModelDownloadWorker.KEY_TOTAL, -1L)
            when (info.state) {
                WorkInfo.State.SUCCEEDED -> {
                    if (!delivered) {
                        delivered = true
                        callback.onProgress(DownloadState(100, target.length(), target.length(), DownloadState.Status.SUCCESS))
                        callback.onComplete(target.takeIf { it.exists() && it.length() > 0L })
                    }
                    liveData.removeObserver(observer)
                }
                WorkInfo.State.FAILED, WorkInfo.State.CANCELLED -> {
                    if (!delivered) {
                        delivered = true
                        callback.onProgress(DownloadState(progress, downloaded, total, DownloadState.Status.FAILED))
                        callback.onComplete(null)
                    }
                    liveData.removeObserver(observer)
                }
                WorkInfo.State.RUNNING -> callback.onProgress(
                    DownloadState(progress, downloaded, total, DownloadState.Status.DOWNLOADING)
                )
                WorkInfo.State.ENQUEUED, WorkInfo.State.BLOCKED -> callback.onProgress(
                    DownloadState(progress, downloaded, total, DownloadState.Status.PENDING)
                )
            }
        }
        liveData.observeForever(observer)
    }
}
