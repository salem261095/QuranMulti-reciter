package com.example.download

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.example.data.AudioStorageManager
import com.example.data.Reciter
import com.example.data.ReciterCatalog
import com.example.data.Surah
import com.example.data.SurahCatalog
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.Locale

class SurahDownloadCoordinator(
    private val context: Context,
    private val storageManager: AudioStorageManager,
    private val registry: DownloadRegistry
) {
    private val workManager: WorkManager by lazy { WorkManager.getInstance(context) }

    private val _storageVersion = MutableStateFlow(0L)
    val storageVersion: StateFlow<Long> = _storageVersion.asStateFlow()

    fun notifyStorageChanged() {
        _storageVersion.update { it + 1L }
    }

    fun getSurahState(
        reciter: Reciter,
        surah: Surah,
        activeStatuses: Map<Int, ActiveDownloadStatus>
    ): SurahDownloadState {
        return when (val active = activeStatuses[surah.number]) {
            is ActiveDownloadStatus.Downloading -> SurahDownloadState.Downloading(active.progressPercent)
            is ActiveDownloadStatus.Queued -> SurahDownloadState.Queued
            is ActiveDownloadStatus.Failed -> SurahDownloadState.Failed(active.reason)
            null -> when {
                storageManager.isDownloaded(surah, reciter) ->
                    SurahDownloadState.Downloaded(storageManager.getDownloadedSizeBytes(surah, reciter))
                storageManager.isBundledAvailable(surah, reciter) ->
                    SurahDownloadState.Bundled
                else ->
                    SurahDownloadState.NotDownloaded
            }
        }
    }

    fun scanLocalStates(reciter: Reciter = ReciterCatalog.DEFAULT): Map<Int, SurahDownloadState> {
        val downloadedFiles = storageManager.scanLocalFilesMap(reciter)
        val bundledFiles = storageManager.getBundledFileNames(reciter)
        val result = HashMap<Int, SurahDownloadState>(SurahCatalog.surahs.size)
        for (surah in SurahCatalog.surahs) {
            val downloadedSize = downloadedFiles[surah.fileName]
            result[surah.number] = when {
                downloadedSize != null && downloadedSize > 0L ->
                    SurahDownloadState.Downloaded(downloadedSize)
                bundledFiles.contains(surah.fileName) ->
                    SurahDownloadState.Bundled
                else ->
                    SurahDownloadState.NotDownloaded
            }
        }
        return result
    }

    fun countRemainingToDownload(reciter: Reciter = ReciterCatalog.DEFAULT): Int {
        if (reciter.isComingSoon) return SurahCatalog.surahs.size
        return SurahCatalog.surahs.count { !storageManager.isAvailableLocally(it, reciter) }
    }

    fun countLocallyAvailable(reciter: Reciter = ReciterCatalog.DEFAULT): Int {
        return SurahCatalog.surahs.count { storageManager.isAvailableLocally(it, reciter) }
    }

    fun enqueueSurahDownload(reciter: Reciter, surahNumber: Int) {
        if (reciter.isComingSoon) return
        val surah = SurahCatalog.getSurah(surahNumber)
        if (storageManager.isAvailableLocally(surah, reciter)) {
            registry.clearStatus(reciter.id, surahNumber)
            notifyStorageChanged()
            return
        }

        registry.clearCancellation(reciter.id, surahNumber)
        registry.markQueued(reciter.id, surahNumber)

        val request = OneTimeWorkRequestBuilder<DownloadSurahWorker>()
            .setInputData(
                workDataOf(
                    DownloadSurahWorker.KEY_SURAH_NUMBER to surahNumber,
                    DownloadSurahWorker.KEY_RECITER_ID to reciter.id
                )
            )
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .build()
            )
            .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
            .addTag(singleTag(reciter.id))
            .build()

        workManager.enqueueUniqueWork(
            uniqueWorkName(reciter.id, surahNumber),
            ExistingWorkPolicy.KEEP,
            request
        )
    }

    fun retrySurahDownload(reciter: Reciter, surahNumber: Int) {
        registry.clearStatus(reciter.id, surahNumber)
        workManager.cancelUniqueWork(uniqueWorkName(reciter.id, surahNumber))
        enqueueSurahDownload(reciter, surahNumber)
    }

    fun cancelSurahDownload(reciter: Reciter, surahNumber: Int) {
        registry.requestCancelSurah(reciter.id, surahNumber)
        workManager.cancelUniqueWork(uniqueWorkName(reciter.id, surahNumber))
        val tmp = storageManager.getTempFile(SurahCatalog.getSurah(surahNumber), reciter)
        if (tmp.exists()) tmp.delete()
    }

    fun enqueueDownloadAll(reciter: Reciter) {
        if (reciter.isComingSoon) return
        if (countRemainingToDownload(reciter) == 0) {
            notifyStorageChanged()
            return
        }

        val request = OneTimeWorkRequestBuilder<DownloadAllWorker>()
            .setInputData(workDataOf(DownloadSurahWorker.KEY_RECITER_ID to reciter.id))
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .build()
            )
            .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
            .addTag(batchTag(reciter.id))
            .build()

        workManager.enqueueUniqueWork(
            batchWorkName(reciter.id),
            ExistingWorkPolicy.KEEP,
            request
        )
    }

    fun cancelAllDownloads(reciter: Reciter) {
        SurahCatalog.surahs.forEach { registry.requestCancelSurah(reciter.id, it.number) }
        workManager.cancelUniqueWork(batchWorkName(reciter.id))
        workManager.cancelAllWorkByTag(singleTag(reciter.id))
        registry.clearBatchAndQueued(reciter.id)
        SurahCatalog.surahs.forEach {
            val tmp = storageManager.getTempFile(it, reciter)
            if (tmp.exists()) tmp.delete()
        }
    }

    fun deleteDownloadedSurah(reciter: Reciter, surahNumber: Int): Boolean {
        val surah = SurahCatalog.getSurah(surahNumber)
        registry.clearStatus(reciter.id, surahNumber)
        val deleted = storageManager.deleteDownloaded(surah, reciter)
        notifyStorageChanged()
        return deleted
    }

    private fun uniqueWorkName(reciterId: String, surahNumber: Int): String =
        String.format(Locale.US, "download_surah_%s_%03d", reciterId, surahNumber)

    private fun batchWorkName(reciterId: String): String =
        "download_all_surahs_$reciterId"

    private fun singleTag(reciterId: String): String =
        "quran_single_download_$reciterId"

    private fun batchTag(reciterId: String): String =
        "quran_all_download_$reciterId"
}
