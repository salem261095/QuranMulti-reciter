package com.example.download

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.example.QuranAudioApp
import com.example.R
import com.example.data.ReciterCatalog
import com.example.data.SurahCatalog

class DownloadSurahWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val surahNumber = inputData.getInt(KEY_SURAH_NUMBER, -1)
        if (surahNumber !in 1..114) return Result.failure()

        val reciter = ReciterCatalog.getReciter(inputData.getString(KEY_RECITER_ID))
        if (reciter.isComingSoon) return Result.failure()

        val container = (applicationContext as QuranAudioApp).container
        val storageManager = container.storageManager
        val registry = container.downloadRegistry
        val downloadHelper = container.downloadHelper
        val coordinator = container.downloadCoordinator

        val surah = SurahCatalog.getSurah(surahNumber)

        if (storageManager.isAvailableLocally(surah, reciter)) {
            registry.clearStatus(reciter.id, surahNumber)
            coordinator.notifyStorageChanged()
            return Result.success()
        }

        if (registry.isSurahCancelled(reciter.id, surahNumber) || isStopped) {
            registry.clearStatus(reciter.id, surahNumber)
            return Result.success()
        }

        ensureNotificationChannel()
        runCatching {
            setForeground(createForegroundInfo(reciter.name, surah.name, 0))
        }

        registry.markDownloading(reciter.id, surahNumber, 0)
        var lastNotificationPercent = -5

        val outcome = downloadHelper.downloadSurah(
            reciter = reciter,
            surah = surah,
            isCancelled = { isStopped || registry.isSurahCancelled(reciter.id, surahNumber) },
            onProgress = { percent ->
                registry.markDownloading(reciter.id, surahNumber, percent)
                setProgress(workDataOf(KEY_PROGRESS to percent, KEY_SURAH_NUMBER to surahNumber))
                if (percent - lastNotificationPercent >= 5 || percent == 100) {
                    lastNotificationPercent = percent
                    runCatching {
                        setForeground(createForegroundInfo(reciter.name, surah.name, percent))
                    }
                }
            }
        )

        return when (outcome) {
            is DownloadOutcome.Success,
            is DownloadOutcome.AlreadyLocal -> {
                registry.clearCancellation(reciter.id, surahNumber)
                registry.clearStatus(reciter.id, surahNumber)
                coordinator.notifyStorageChanged()
                Result.success()
            }
            is DownloadOutcome.Cancelled -> {
                registry.clearCancellation(reciter.id, surahNumber)
                registry.clearStatus(reciter.id, surahNumber)
                Result.success()
            }
            is DownloadOutcome.Failure -> {
                registry.markFailed(reciter.id, surahNumber, outcome.message)
                Result.failure(workDataOf(KEY_ERROR to outcome.message))
            }
        }
    }

    private fun createForegroundInfo(reciterName: String, surahName: String, progress: Int): ForegroundInfo {
        val channelId = CHANNEL_ID
        val title = applicationContext.getString(R.string.download_notification_title)
        val text = applicationContext.getString(R.string.download_notification_single, surahName, progress)
        val cancelLabel = applicationContext.getString(R.string.cancel)
        val cancelIntent = WorkManager.getInstance(applicationContext).createCancelPendingIntent(id)

        val notification = NotificationCompat.Builder(applicationContext, channelId)
            .setContentTitle(title)
            .setContentText("$reciterName · $text")
            .setSmallIcon(R.drawable.ic_notification_quran)
            .setProgress(100, progress, progress == 0)
            .setOngoing(true)
            .setSilent(true)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, cancelLabel, cancelIntent)
            .build()

        val notificationId = NOTIFICATION_ID_BASE + inputData.getInt(KEY_SURAH_NUMBER, 0)
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(notificationId, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            ForegroundInfo(notificationId, notification)
        }
    }

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (nm.getNotificationChannel(CHANNEL_ID) == null) {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    applicationContext.getString(R.string.download_notification_channel_name),
                    NotificationManager.IMPORTANCE_LOW
                )
                nm.createNotificationChannel(channel)
            }
        }
    }

    companion object {
        const val KEY_SURAH_NUMBER = "surah_number"
        const val KEY_RECITER_ID = "reciter_id"
        const val KEY_PROGRESS = "progress"
        const val KEY_ERROR = "error"
        const val CHANNEL_ID = "quran_downloads"
        private const val NOTIFICATION_ID_BASE = 2000
    }
}
