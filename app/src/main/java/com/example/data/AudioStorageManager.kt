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

class AudioStorageManager(
    private val context: Context,
    migrateSynchronously: Boolean = true
) {

    private val rootAudioDir: File by lazy {
        File(context.filesDir, "audio").apply {
            if (!exists()) mkdirs()
        }
    }

    @Volatile
    private var migrated = false
    private val migrationLock = Any()

    init {
        if (migrateSynchronously) {
            ensureMigrated()
        }
    }

    fun ensureMigrated() {
        if (migrated) return
        synchronized(migrationLock) {
            if (migrated) return
            migrateLegacyDownloadsToAmer()
            migrated = true
        }
    }

    private fun migrateLegacyDownloadsToAmer() {
        val legacyFiles = rootAudioDir.listFiles() ?: return
        val amerDir = File(rootAudioDir, ReciterCatalog.AMER.id).apply {
            if (!exists()) mkdirs()
        }
        for (file in legacyFiles) {
            if (file.isFile && (file.name.endsWith(".opus") || file.name.endsWith(".opus.tmp"))) {
                val target = File(amerDir, file.name)
                if (!target.exists()) {
                    if (!file.renameTo(target)) {
                        runCatching {
                            file.copyTo(target, overwrite = false)
                            file.delete()
                        }
                    }
                } else {
                    file.delete()
                }
            }
        }
    }

    fun warmUp() {
        ensureMigrated()
        bundledFileSet
    }

    private fun getReciterAudioDir(reciter: Reciter): File {
        ensureMigrated()
        return File(rootAudioDir, reciter.id).apply {
            if (!exists()) mkdirs()
        }
    }

    private val bundledFileSet: Set<String> by lazy {
        runCatching {
            context.assets.list("audio")?.toSet() ?: emptySet()
        }.getOrDefault(emptySet())
    }

    fun isBundledAvailable(surah: Surah, reciter: Reciter = ReciterCatalog.DEFAULT): Boolean {
        if (!reciter.hasBundledAudio) return false
        return bundledFileSet.contains(surah.fileName)
    }

    fun getDownloadedFile(surah: Surah, reciter: Reciter = ReciterCatalog.DEFAULT): File {
        return File(getReciterAudioDir(reciter), surah.fileName)
    }

    fun getTempFile(surah: Surah, reciter: Reciter = ReciterCatalog.DEFAULT): File {
        return File(getReciterAudioDir(reciter), "${surah.fileName}.tmp")
    }

    fun isDownloaded(surah: Surah, reciter: Reciter = ReciterCatalog.DEFAULT): Boolean {
        val file = getDownloadedFile(surah, reciter)
        return file.exists() && file.isFile && file.length() > 0L
    }

    fun getLocalSource(surah: Surah, reciter: Reciter = ReciterCatalog.DEFAULT): LocalAudioSource {
        return when {
            isDownloaded(surah, reciter) -> LocalAudioSource.DOWNLOADED_FILE
            isBundledAvailable(surah, reciter) -> LocalAudioSource.BUNDLED_ASSET
            else -> LocalAudioSource.NONE
        }
    }

    fun isAvailableLocally(surah: Surah, reciter: Reciter = ReciterCatalog.DEFAULT): Boolean {
        return getLocalSource(surah, reciter) != LocalAudioSource.NONE
    }

    fun getPlayableUri(surah: Surah, reciter: Reciter = ReciterCatalog.DEFAULT): Uri {
        val downloadedFile = getDownloadedFile(surah, reciter)
        if (downloadedFile.exists() && downloadedFile.isFile && downloadedFile.length() > 0L) {
            return Uri.fromFile(downloadedFile)
        }
        if (isBundledAvailable(surah, reciter)) {
            return Uri.parse("asset:///${surah.assetPath}")
        }
        return Uri.parse(surah.remoteUrl(reciter))
    }

    fun deleteDownloaded(surah: Surah, reciter: Reciter = ReciterCatalog.DEFAULT): Boolean {
        val tmp = getTempFile(surah, reciter)
        if (tmp.exists()) tmp.delete()
        val file = getDownloadedFile(surah, reciter)
        return if (file.exists()) file.delete() else false
    }

    fun getAvailableFreeBytes(): Long {
        if (!rootAudioDir.exists()) rootAudioDir.mkdirs()
        val stat = StatFs(rootAudioDir.absolutePath)
        return stat.availableBytes
    }

    fun hasEnoughSpace(requiredBytes: Long): Boolean {
        val safetyMarginBytes = 10L * 1024L * 1024L
        val minimumRequired = if (requiredBytes > 0L) {
            requiredBytes + safetyMarginBytes
        } else {
            25L * 1024L * 1024L
        }
        return getAvailableFreeBytes() >= minimumRequired
    }

    fun getDownloadedSizeBytes(surah: Surah, reciter: Reciter = ReciterCatalog.DEFAULT): Long {
        val file = getDownloadedFile(surah, reciter)
        return if (file.exists() && file.isFile) file.length() else 0L
    }

    fun getTotalDownloadedBytes(reciter: Reciter = ReciterCatalog.DEFAULT): Long {
        val files = getReciterAudioDir(reciter).listFiles() ?: return 0L
        return files.filter { it.isFile && it.name.endsWith(".opus") }.sumOf { it.length() }
    }

    fun scanLocalFilesMap(reciter: Reciter = ReciterCatalog.DEFAULT): Map<String, Long> {
        val files = getReciterAudioDir(reciter).listFiles() ?: return emptyMap()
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

    fun getBundledFileNames(reciter: Reciter = ReciterCatalog.DEFAULT): Set<String> =
        if (reciter.hasBundledAudio) bundledFileSet else emptySet()
}
