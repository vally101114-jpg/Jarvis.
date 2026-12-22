package com.jarvis.app.core.model

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import android.os.StatFs
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * OS-managed, foreground model download. WorkManager keeps it alive across Activity
 * recreation and process death; the .part file is retained and resumed with HTTP Range.
 */
class ModelDownloadWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val url = inputData.getString(KEY_URL) ?: return@withContext Result.failure()
        val fileName = inputData.getString(KEY_FILE_NAME) ?: return@withContext Result.failure()
        val target = File(applicationContext.filesDir, fileName)
        val minimumModelBytes = if (fileName == ModelDownloader.CHAT_MODEL_FILENAME) {
            100L * 1024L * 1024L
        } else {
            1L * 1024L * 1024L
        }
        if (target.exists() && target.length() >= minimumModelBytes) return@withContext Result.success()
        if (target.exists()) target.delete()

        val partial = File(applicationContext.filesDir, "$fileName.part")
        val legacyPartial = File(applicationContext.filesDir, "$fileName.tmp")
        if (!partial.exists() && legacyPartial.exists()) {
            // Preserve partial data created by the previous in-Activity downloader.
            legacyPartial.renameTo(partial)
        }
        try {
            setForeground(foregroundInfo(0, -1))
            val offset = partial.takeIf { it.exists() }?.length() ?: 0L
            val connection = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = 30000
                readTimeout = 120000
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", "JARVIS-Android/1.0")
                if (offset > 0L) setRequestProperty("Range", "bytes=$offset-")
            }

            val response = connection.responseCode
            if (response == 416) {
                connection.disconnect()
                partial.delete()
                return@withContext Result.retry()
            }
            if (response !in 200..299) {
                connection.disconnect()
                return@withContext if (response >= 500 || response == 429) Result.retry() else Result.failure()
            }

            val append = offset > 0L && response == HttpURLConnection.HTTP_PARTIAL
            val startBytes = if (append) offset else 0L
            val responseLength = connection.contentLengthLong
            val contentType = connection.contentType.orEmpty().lowercase()
            if (contentType.contains("text/html")) {
                connection.disconnect()
                partial.delete()
                return@withContext Result.failure()
            }
            if (responseLength > 0L) {
                val availableBytes = StatFs(applicationContext.filesDir.absolutePath).availableBytes
                val requiredBytes = responseLength + 64L * 1024L * 1024L
                if (availableBytes < requiredBytes) {
                    connection.disconnect()
                    return@withContext Result.failure()
                }
            }
            val totalBytes = if (responseLength > 0L) startBytes + responseLength else -1L
            var downloaded = startBytes
            var lastProgress = -1
            FileOutputStream(partial, append).use { output ->
                connection.inputStream.use { input ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        if (isStopped) throw InterruptedException("Download stopped")
                        val count = input.read(buffer)
                        if (count < 0) break
                        output.write(buffer, 0, count)
                        downloaded += count
                        val progress = if (totalBytes > 0L) ((downloaded * 100L) / totalBytes).toInt().coerceIn(0, 100) else -1
                        if (progress != lastProgress && (progress == 100 || progress - lastProgress >= 2)) {
                            lastProgress = progress
                            setProgress(workDataOf(KEY_PROGRESS to progress, KEY_DOWNLOADED to downloaded, KEY_TOTAL to totalBytes))
                            setForeground(foregroundInfo(progress, totalBytes))
                        }
                    }
                }
                output.fd.sync()
            }
            connection.disconnect()

            if (!partial.exists() || partial.length() < minimumModelBytes) {
                partial.delete()
                return@withContext Result.failure()
            }
            if (totalBytes > 0L && partial.length() != totalBytes) return@withContext Result.retry()
            if (target.exists()) target.delete()
            if (!partial.renameTo(target)) {
                partial.copyTo(target, overwrite = true)
                partial.delete()
            }
            setProgress(workDataOf(KEY_PROGRESS to 100, KEY_DOWNLOADED to target.length(), KEY_TOTAL to target.length()))
            Result.success(workDataOf(KEY_PATH to target.absolutePath))
        } catch (e: InterruptedException) {
            Result.retry()
        } catch (e: IOException) {
            Result.retry()
        } catch (e: Exception) {
            Result.failure()
        }
    }

    private fun foregroundInfo(progress: Int, total: Long): ForegroundInfo {
        val manager = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= 26) {
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "JARVIS model downloads", NotificationManager.IMPORTANCE_LOW)
            )
        }
        val notification = NotificationCompat.Builder(applicationContext, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle("JARVIS is downloading its AI brain")
            .setContentText(if (progress >= 0) "$progress% complete" else "Preparing download…")
            .setProgress(100, progress.coerceAtLeast(0), progress < 0)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .build()
        return if (Build.VERSION.SDK_INT >= 29) {
            ForegroundInfo(NOTIFICATION_ID, notification, android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            ForegroundInfo(NOTIFICATION_ID, notification)
        }
    }

    companion object {
        const val KEY_URL = "url"
        const val KEY_FILE_NAME = "file_name"
        const val KEY_PROGRESS = "progress"
        const val KEY_DOWNLOADED = "downloaded"
        const val KEY_TOTAL = "total"
        const val KEY_PATH = "path"
        private const val CHANNEL_ID = "jarvis_model_downloads"
        private const val NOTIFICATION_ID = 4821
    }
}
