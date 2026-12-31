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

    fun getSurahState(surah: Surah, activeStatuses: Map<Int, ActiveDownloadStatus>): SurahDownloadState {
        return when (val active = activeStatuses[surah.number]) {
            is ActiveDownloadStatus.Downloading -> SurahDownloadState.Downloading(active.progressPercent)
            is ActiveDownloadStatus.Queued -> SurahDownloadState.Queued
            is ActiveDownloadStatus.Failed -> SurahDownloadState.Failed(active.reason)
            null -> when {
                storageManager.isDownloaded(surah) ->
                    SurahDownloadState.Downloaded(storageManager.getDownloadedSizeBytes(surah))
                storageManager.isBundledAvailable(surah) ->
                    SurahDownloadState.Bundled
                else ->
                    SurahDownloadState.NotDownloaded
            }
        }
    }

    fun scanLocalStates(): Map<Int, SurahDownloadState> {
        val downloadedFiles = storageManager.scanLocalFilesMap()
        val bundledFiles = storageManager.getBundledFileNames()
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

    fun countRemainingToDownload(): Int {
        return SurahCatalog.surahs.count { !storageManager.isAvailableLocally(it) }
    }

    fun countLocallyAvailable(): Int {
        return SurahCatalog.surahs.count { storageManager.isAvailableLocally(it) }
    }

    fun enqueueSurahDownload(surahNumber: Int) {
        val surah = SurahCatalog.getSurah(surahNumber)
        if (storageManager.isAvailableLocally(surah)) {
            registry.clearStatus(surahNumber)
            notifyStorageChanged()
            return
        }

        registry.clearCancellation(surahNumber)
        registry.markQueued(surahNumber)

        val request = OneTimeWorkRequestBuilder<DownloadSurahWorker>()
            .setInputData(workDataOf(DownloadSurahWorker.KEY_SURAH_NUMBER to surahNumber))
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .build()
            )
            .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
            .addTag(TAG_SINGLE_DOWNLOAD)
            .build()

        workManager.enqueueUniqueWork(
            uniqueWorkName(surahNumber),
            ExistingWorkPolicy.KEEP,
            request
        )
    }

    fun retrySurahDownload(surahNumber: Int) {
        registry.clearStatus(surahNumber)
        workManager.cancelUniqueWork(uniqueWorkName(surahNumber))
        enqueueSurahDownload(surahNumber)
    }

    fun cancelSurahDownload(surahNumber: Int) {
        registry.requestCancelSurah(surahNumber)
        workManager.cancelUniqueWork(uniqueWorkName(surahNumber))
        val tmp = storageManager.getTempFile(SurahCatalog.getSurah(surahNumber))
        if (tmp.exists()) tmp.delete()
    }

    fun enqueueDownloadAll() {
        if (countRemainingToDownload() == 0) {
            notifyStorageChanged()
            return
        }

        val request = OneTimeWorkRequestBuilder<DownloadAllWorker>()
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .build()
            )
            .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
            .addTag(TAG_ALL_DOWNLOAD)
            .build()

        workManager.enqueueUniqueWork(
            WORK_NAME_DOWNLOAD_ALL,
            ExistingWorkPolicy.KEEP,
            request
        )
    }

    fun cancelAllDownloads() {
        SurahCatalog.surahs.forEach { registry.requestCancelSurah(it.number) }
        workManager.cancelUniqueWork(WORK_NAME_DOWNLOAD_ALL)
        workManager.cancelAllWorkByTag(TAG_SINGLE_DOWNLOAD)
        registry.clearBatchAndQueued()
        SurahCatalog.surahs.forEach {
            val tmp = storageManager.getTempFile(it)
            if (tmp.exists()) tmp.delete()
        }
    }

    fun deleteDownloadedSurah(surahNumber: Int): Boolean {
        val surah = SurahCatalog.getSurah(surahNumber)
        registry.clearStatus(surahNumber)
        val deleted = storageManager.deleteDownloaded(surah)
        notifyStorageChanged()
        return deleted
    }

    private fun uniqueWorkName(surahNumber: Int): String =
        String.format(Locale.US, "download_surah_%03d", surahNumber)

    companion object {
        private const val TAG_SINGLE_DOWNLOAD = "quran_single_download"
        private const val TAG_ALL_DOWNLOAD = "quran_all_download"
        private const val WORK_NAME_DOWNLOAD_ALL = "download_all_surahs"
    }
}
