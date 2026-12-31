package com.example.download

import android.content.Context
import com.example.R
import com.example.data.AudioStorageManager
import com.example.data.Reciter
import com.example.data.Surah
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.FileOutputStream
import java.io.IOException

sealed interface DownloadOutcome {
    data object Success : DownloadOutcome
    data object AlreadyLocal : DownloadOutcome
    data object Cancelled : DownloadOutcome
    data class Failure(val message: String, val isOutOfSpace: Boolean = false) : DownloadOutcome
}

class SurahDownloadHelper(
    private val context: Context,
    private val okHttpClient: OkHttpClient,
    private val storageManager: AudioStorageManager
) {
    suspend fun downloadSurah(
        reciter: Reciter,
        surah: Surah,
        isCancelled: () -> Boolean,
        onProgress: suspend (percent: Int) -> Unit
    ): DownloadOutcome = withContext(Dispatchers.IO) {
        if (reciter.isComingSoon) {
            return@withContext DownloadOutcome.Failure(
                message = context.getString(R.string.reciter_coming_soon_message)
            )
        }

        if (storageManager.isAvailableLocally(surah, reciter)) {
            return@withContext DownloadOutcome.AlreadyLocal
        }

        if (!storageManager.hasEnoughSpace(0L)) {
            return@withContext DownloadOutcome.Failure(
                message = context.getString(R.string.error_insufficient_space),
                isOutOfSpace = true
            )
        }

        val tmpFile = storageManager.getTempFile(surah, reciter)
        val targetFile = storageManager.getDownloadedFile(surah, reciter)
        if (tmpFile.exists()) {
            tmpFile.delete()
        }
        tmpFile.parentFile?.mkdirs()

        val request = Request.Builder()
            .url(surah.remoteUrl(reciter))
            .get()
            .build()

        var callCompleted = false
        try {
            val call = okHttpClient.newCall(request)
            val response = call.execute()
            response.use { res ->
                if (!res.isSuccessful) {
                    return@withContext DownloadOutcome.Failure(
                        message = context.getString(R.string.error_download_failed)
                    )
                }

                val body = res.body ?: return@withContext DownloadOutcome.Failure(
                    message = context.getString(R.string.error_download_failed)
                )

                val contentLength = body.contentLength()
                if (contentLength > 0L && !storageManager.hasEnoughSpace(contentLength)) {
                    return@withContext DownloadOutcome.Failure(
                        message = context.getString(R.string.error_insufficient_space),
                        isOutOfSpace = true
                    )
                }

                var totalRead = 0L
                var lastReportedPercent = -1
                val buffer = ByteArray(16 * 1024)

                body.byteStream().use { input ->
                    FileOutputStream(tmpFile).use { output ->
                        while (true) {
                            if (isCancelled()) {
                                return@withContext DownloadOutcome.Cancelled
                            }
                            val read = input.read(buffer)
                            if (read == -1) break
                            output.write(buffer, 0, read)
                            totalRead += read

                            if (contentLength > 0L) {
                                val percent = ((totalRead * 100L) / contentLength).toInt().coerceIn(0, 100)
                                if (percent != lastReportedPercent) {
                                    lastReportedPercent = percent
                                    onProgress(percent)
                                }
                            } else if (lastReportedPercent < 0) {
                                lastReportedPercent = 0
                                onProgress(0)
                            }
                        }
                        output.fd.sync()
                    }
                }

                if (isCancelled()) {
                    return@withContext DownloadOutcome.Cancelled
                }

                if (totalRead <= 0L || (contentLength > 0L && totalRead != contentLength)) {
                    return@withContext DownloadOutcome.Failure(
                        message = context.getString(R.string.error_download_failed)
                    )
                }

                if (storageManager.isAvailableLocally(surah, reciter)) {
                    return@withContext DownloadOutcome.AlreadyLocal
                }

                val renamed = tmpFile.renameTo(targetFile)
                if (!renamed || !targetFile.exists() || targetFile.length() <= 0L) {
                    return@withContext DownloadOutcome.Failure(
                        message = context.getString(R.string.error_download_failed)
                    )
                }

                callCompleted = true
                onProgress(100)
                return@withContext DownloadOutcome.Success
            }
        } catch (e: IOException) {
            if (isCancelled()) {
                return@withContext DownloadOutcome.Cancelled
            }
            return@withContext DownloadOutcome.Failure(
                message = context.getString(R.string.error_download_failed)
            )
        } catch (e: Exception) {
            if (isCancelled()) {
                return@withContext DownloadOutcome.Cancelled
            }
            return@withContext DownloadOutcome.Failure(
                message = context.getString(R.string.error_download_failed)
            )
        } finally {
            if (!callCompleted && tmpFile.exists()) {
                tmpFile.delete()
            }
        }
    }
}
