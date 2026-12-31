package com.example.data

import android.content.Context
import android.net.Uri
import android.os.StatFs
import java.io.File

enum class LocalAudioSource {
    BUNDLED_ASSET,
    DOWNLOADED_FILE,
    NONE
}

class AudioStorageManager(private val context: Context) {

    private val audioDir: File by lazy {
        File(context.filesDir, "audio").apply {
            if (!exists()) mkdirs()
        }
    }

    // Expected bundled numbers: 001 and 058..114, checked dynamically at runtime.
    // If a bundled file is missing from assets/audio, it is treated as downloadable.
    private val bundledFileSet: Set<String> by lazy {
        runCatching {
            context.assets.list("audio")?.toSet() ?: emptySet()
        }.getOrDefault(emptySet())
    }

    fun isBundledAvailable(surah: Surah): Boolean {
        if (!bundledFileSet.contains(surah.fileName)) return false
        return runCatching {
            context.assets.open(surah.assetPath).use { true }
        }.getOrDefault(false)
    }

    fun getDownloadedFile(surah: Surah): File {
        return File(audioDir, surah.fileName)
    }

    fun getTempFile(surah: Surah): File {
        return File(audioDir, "${surah.fileName}.tmp")
    }

    fun isDownloaded(surah: Surah): Boolean {
        val file = getDownloadedFile(surah)
        return file.exists() && file.isFile && file.length() > 0L
    }

    fun getLocalSource(surah: Surah): LocalAudioSource {
        return when {
            isDownloaded(surah) -> LocalAudioSource.DOWNLOADED_FILE
            isBundledAvailable(surah) -> LocalAudioSource.BUNDLED_ASSET
            else -> LocalAudioSource.NONE
        }
    }

    fun isAvailableLocally(surah: Surah): Boolean {
        return getLocalSource(surah) != LocalAudioSource.NONE
    }

    fun getPlayableUri(surah: Surah): Uri {
        val downloadedFile = getDownloadedFile(surah)
        if (downloadedFile.exists() && downloadedFile.isFile && downloadedFile.length() > 0L) {
            return Uri.fromFile(downloadedFile)
        }
        if (isBundledAvailable(surah)) {
            return Uri.parse("asset:///${surah.assetPath}")
        }
        return Uri.parse(surah.remoteUrl)
    }

    fun deleteDownloaded(surah: Surah): Boolean {
        val tmp = getTempFile(surah)
        if (tmp.exists()) tmp.delete()
        val file = getDownloadedFile(surah)
        return if (file.exists()) file.delete() else false
    }

    fun getAvailableFreeBytes(): Long {
        if (!audioDir.exists()) audioDir.mkdirs()
        val stat = StatFs(audioDir.absolutePath)
        return stat.availableBytes
    }

    fun hasEnoughSpace(requiredBytes: Long): Boolean {
        val safetyMarginBytes = 10L * 1024L * 1024L // 10 MB buffer
        val minimumRequired = if (requiredBytes > 0L) {
            requiredBytes + safetyMarginBytes
        } else {
            25L * 1024L * 1024L // 25 MB minimum when server omits Content-Length
        }
        return getAvailableFreeBytes() >= minimumRequired
    }

    fun getDownloadedSizeBytes(surah: Surah): Long {
        val file = getDownloadedFile(surah)
        return if (file.exists() && file.isFile) file.length() else 0L
    }

    fun getTotalDownloadedBytes(): Long {
        val files = audioDir.listFiles() ?: return 0L
        return files.filter { it.isFile && it.name.endsWith(".opus") }.sumOf { it.length() }
    }

    fun scanLocalFilesMap(): Map<String, Long> {
        val files = audioDir.listFiles() ?: return emptyMap()
        val result = HashMap<String, Long>(files.size)
        for (file in files) {
            if (file.isFile && file.name.endsWith(".opus")) {
                val len = file.length()
                if (len > 0L) {
                    result[file.name] = len
                }
            }
        }
        return result
    }

    fun getBundledFileNames(): Set<String> = bundledFileSet
}
