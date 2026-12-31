package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.AudioStorageManager
import com.example.data.LocalAudioSource
import com.example.data.ReciterCatalog
import com.example.data.SurahCatalog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SurahCatalogAndStorageTest {

    @Test
    fun `catalog has 114 surahs with exact order and urls`() {
        val surahs = SurahCatalog.surahs
        assertEquals(114, surahs.size)
        assertEquals(1, surahs.first().number)
        assertEquals("الفاتحة", surahs.first().name)
        assertEquals("001.opus", surahs.first().fileName)
        assertEquals(
            "https://pub-9a06ee8370eb429fb7977daa0c1815d4.r2.dev/001.opus",
            surahs.first().remoteUrl
        )
        assertEquals(58, surahs[57].number)
        assertEquals("المجادلة", surahs[57].name)
        assertEquals(114, surahs.last().number)
        assertEquals("الناس", surahs.last().name)
        assertEquals("114.opus", surahs.last().fileName)
    }

    @Test
    fun `search matches arabic name normalized alef and western or arabic numbers`() {
        val aliImran = SurahCatalog.getSurah(3)
        val nas = SurahCatalog.getSurah(114)

        assertTrue(SurahCatalog.matchesQuery(aliImran, "آل عمران"))
        assertTrue(SurahCatalog.matchesQuery(aliImran, "ال عمران"))
        assertTrue(SurahCatalog.matchesQuery(aliImran, "3"))
        assertTrue(SurahCatalog.matchesQuery(aliImran, "٣"))
        assertTrue(SurahCatalog.matchesQuery(nas, "114"))
        assertTrue(SurahCatalog.matchesQuery(nas, "١١٤"))
        assertFalse(SurahCatalog.matchesQuery(nas, "الفاتحة"))
    }

    @Test
    fun `missing bundled file is treated as downloadable and private file resolves locally`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val storage = AudioStorageManager(context)
        val surah2 = SurahCatalog.getSurah(2)

        assertFalse(storage.isAvailableLocally(surah2))
        assertEquals(LocalAudioSource.NONE, storage.getLocalSource(surah2))
        assertEquals(surah2.remoteUrl, storage.getPlayableUri(surah2).toString())

        val downloadedFile = storage.getDownloadedFile(surah2)
        downloadedFile.parentFile?.mkdirs()
        downloadedFile.writeBytes(byteArrayOf(1, 2, 3, 4))

        assertTrue(storage.isAvailableLocally(surah2))
        assertEquals(LocalAudioSource.DOWNLOADED_FILE, storage.getLocalSource(surah2))
        assertTrue(storage.getPlayableUri(surah2).toString().startsWith("file://"))

        assertTrue(storage.deleteDownloaded(surah2))
        assertFalse(storage.isAvailableLocally(surah2))
    }

    @Test
    fun `reciters use separate folders and legacy downloads migrate to amer`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val legacyDir = File(context.filesDir, "audio").apply { mkdirs() }
        val legacyFile = File(legacyDir, "003.opus")
        legacyFile.writeBytes(byteArrayOf(5, 6, 7, 8))

        val storage = AudioStorageManager(context)
        val surah3 = SurahCatalog.getSurah(3)

        assertFalse(legacyFile.exists())
        assertTrue(storage.isDownloaded(surah3, ReciterCatalog.AMER))
        assertFalse(storage.isDownloaded(surah3, ReciterCatalog.NUFAIS))
        assertFalse(ReciterCatalog.NUFAIS.isComingSoon)
        assertFalse(ReciterCatalog.NUFAIS.hasBundledAudio)
        assertEquals(
            "https://pub-ad015657eefa4810bde5550bd226b7eb.r2.dev/003.opus",
            surah3.remoteUrl(ReciterCatalog.NUFAIS)
        )
        assertFalse(ReciterCatalog.AMER.isComingSoon)
        assertTrue(ReciterCatalog.AMER.hasBundledAudio)

        storage.deleteDownloaded(surah3, ReciterCatalog.AMER)
    }
}
