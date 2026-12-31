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
import com.example.QuranAudioApp
import com.example.R
import com.example.data.SurahCatalog

class DownloadAllWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val container = (applicationContext as QuranAudioApp).container
        val storageManager = container.storageManager
        val registry = container.downloadRegistry
        val downloadHelper = container.downloadHelper
        val coordinator = container.downloadCoordinator

        val targets = SurahCatalog.surahs.filter { !storageManager.isAvailableLocally(it) }
        if (targets.isEmpty()) {
            registry.clearBatchAndQueued()
            coordinator.notifyStorageChanged()
            return Result.success()
        }

        targets.forEach { surah ->
            registry.clearCancellation(surah.number)
            registry.markQueued(surah.number)
        }

        ensureNotificationChannel()
        val total = targets.size
        var completed = 0

        registry.updateBatch(
            BatchDownloadState(
                isRunning = true,
                completedCount = 0,
                totalCount = total,
                currentSurahNumber = targets.first().number,
                currentSurahProgress = 0
            )
        )

        runCatching {
            setForeground(createForegroundInfo(1, total, targets.first().name, 0))
        }

        try {
            for ((index, surah) in targets.withIndex()) {
                if (isStopped) break

                if (registry.isSurahCancelled(surah.number)) {
                    registry.clearCancellation(surah.number)
                    registry.clearStatus(surah.number)
                    completed++
                    continue
                }

                if (storageManager.isAvailableLocally(surah)) {
                    registry.clearStatus(surah.number)
                    completed++
                    continue
                }

                registry.markDownloading(surah.number, 0)
                registry.updateBatch(
                    BatchDownloadState(
                        isRunning = true,
                        completedCount = completed,
                        totalCount = total,
                        currentSurahNumber = surah.number,
                        currentSurahProgress = 0
                    )
                )

                var lastNotifyProgress = -10
                val currentStep = index + 1

                val outcome = downloadHelper.downloadSurah(
                    surah = surah,
                    isCancelled = { isStopped || registry.isSurahCancelled(surah.number) },
                    onProgress = { percent ->
                        registry.markDownloading(surah.number, percent)
                        registry.updateBatch(
                            BatchDownloadState(
                                isRunning = true,
                                completedCount = completed,
                                totalCount = total,
                                currentSurahNumber = surah.number,
                                currentSurahProgress = percent
                            )
                        )
                        if (percent - lastNotifyProgress >= 10 || percent == 100) {
                            lastNotifyProgress = percent
                            runCatching {
                                setForeground(
                                    createForegroundInfo(currentStep, total, surah.name, percent)
                                )
                            }
                        }
                    }
                )

                when (outcome) {
                    is DownloadOutcome.Success,
                    is DownloadOutcome.AlreadyLocal -> {
                        registry.clearCancellation(surah.number)
                        registry.clearStatus(surah.number)
                        completed++
                        coordinator.notifyStorageChanged()
                    }
                    is DownloadOutcome.Cancelled -> {
                        registry.clearCancellation(surah.number)
                        registry.clearStatus(surah.number)
                        if (isStopped) break
                        completed++
                    }
                    is DownloadOutcome.Failure -> {
                        registry.markFailed(surah.number, outcome.message)
                        completed++
                        if (outcome.isOutOfSpace) {
                            // Stop batch if device ran out of storage space
                            break
                        }
                    }
                }
            }
        } finally {
            registry.clearBatchAndQueued()
            coordinator.notifyStorageChanged()
        }

        return Result.success()
    }

    private fun createForegroundInfo(
        currentStep: Int,
        total: Int,
        surahName: String,
        surahProgress: Int
    ): ForegroundInfo {
        val title = applicationContext.getString(R.string.download_notification_title)
        val text = applicationContext.getString(
            R.string.download_notification_batch,
            currentStep,
            total,
            surahName
        )
        val cancelLabel = applicationContext.getString(R.string.cancel)
        val cancelIntent = WorkManager.getInstance(applicationContext).createCancelPendingIntent(id)

        val overallMax = total * 100
        val overallProgress = ((currentStep - 1) * 100 + surahProgress).coerceIn(0, overallMax)

        val notification = NotificationCompat.Builder(
            applicationContext,
            DownloadSurahWorker.CHANNEL_ID
        )
            .setContentTitle(title)
            .setContentText(text)
            .setSmallIcon(R.drawable.ic_notification_quran)
            .setProgress(overallMax, overallProgress, false)
            .setOngoing(true)
            .setSilent(true)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, cancelLabel, cancelIntent)
            .build()

        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            ForegroundInfo(NOTIFICATION_ID, notification)
        }
    }

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (nm.getNotificationChannel(DownloadSurahWorker.CHANNEL_ID) == null) {
                val channel = NotificationChannel(
                    DownloadSurahWorker.CHANNEL_ID,
                    applicationContext.getString(R.string.download_notification_channel_name),
                    NotificationManager.IMPORTANCE_LOW
                )
                nm.createNotificationChannel(channel)
            }
        }
    }

    companion object {
        private const val NOTIFICATION_ID = 1999
    }
}
